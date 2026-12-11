package org.sentencelab.ai

import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.math.BigInteger
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable data class TutorMessage(val role: String, val text: String)
@Serializable data class ChatGptModel(val id: String, val name: String)
data class ChatGptIdentity(val subject: String, val email: String)

/** Only fixed OpenAI endpoints receive OAuth credentials; custom API destinations are unrelated. */
object ChatGptProtocol {
    const val ISSUER = "https://auth.openai.com"
    const val AUTHORIZE = "$ISSUER/api/accounts/authorize"
    const val TOKEN = "$ISSUER/api/accounts/oauth/token"
    const val JWKS = "$ISSUER/.well-known/jwks.json"
    const val DISCOVERY = "$ISSUER/.well-known/openid-configuration"
    const val RESOURCE = "https://api.openai.com/v1"
    const val PLAN_SCOPE = "chatgpt.tokens.use.direct"
    const val SCOPES = "openid profile email offline_access resource.invoke $PLAN_SCOPE"
    const val DYNAMIC_CLIENT = "dynamic_agent_client"
    const val CALLBACK_PATH = "/auth/callback"
    const val MAX_STREAM_BYTES = 2 * 1024 * 1024

    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()
    fun random(): String = ByteArray(32).also { SecureRandom().nextBytes(it) }.let(encoder::encodeToString)
    fun challenge(verifier: String): String = encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
    fun form(values: Map<String, String>): String = values.entries.joinToString("&") {
        URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
    }

    fun authorization(redirect: String, host: String, state: String, nonce: String, verifier: String,
        clientId: String? = null, idToken: String? = null, consent: Boolean = false): URI {
        val values = linkedMapOf("client_id" to (clientId ?: DYNAMIC_CLIENT), "redirect_uri" to redirect,
            "response_type" to "code", "scope" to SCOPES, "resource" to RESOURCE,
            "ext_agent_host_id" to host, "state" to state, "nonce" to nonce,
            "code_challenge_method" to "S256", "code_challenge" to challenge(verifier))
        if (clientId == null) values["agent_name_hint"] = "SentenceLab"
        if (clientId != null && !idToken.isNullOrEmpty()) values["id_token_hint"] = idToken
        if (consent) values["prompt"] = "consent"
        return URI("$AUTHORIZE?${form(values)}")
    }

    /** Reject duplicate parameters, unexpected callback locations, and substituted registrations. */
    fun callback(target: String, expectedState: String, clientId: String?): Pair<String, String> {
        try {
            val uri = URI(target)
            require(!uri.isAbsolute && uri.rawAuthority == null && uri.path == CALLBACK_PATH && uri.fragment == null)
            val values = mutableMapOf<String, String>()
            require(target.length <= 8192)
            for (part in uri.rawQuery.orEmpty().split('&')) {
                val pieces = part.split('=', limit = 2)
                val name = URLDecoder.decode(pieces[0], "UTF-8")
                val value = URLDecoder.decode(pieces.getOrElse(1) { "" }, "UTF-8")
                require(values.put(name, value) == null)
            }
            require(MessageDigest.isEqual(expectedState.toByteArray(), values["state"].orEmpty().toByteArray()))
            if (values.containsKey("error")) throw AiException(AiFailure.PLAN_PERMISSION)
            val issued = values["client_id"] ?: clientId
            require(!issued.isNullOrBlank() && issued != DYNAMIC_CLIENT && issued.length <= 256 && issued.none { it.isISOControl() })
            require(clientId == null || issued == clientId)
            val code = values["code"]
            require(!code.isNullOrBlank() && code.length <= 4096)
            return code to issued
        } catch (error: AiException) { throw error } catch (_: Exception) { throw AiException(AiFailure.SIGN_IN) }
    }

    fun verifyIdentity(token: String, jwks: JsonObject, clientId: String, nonce: String, nowSeconds: Long): ChatGptIdentity {
        try {
            require(token.length <= 32768)
            val pieces = token.split('.')
            require(pieces.size == 3)
            val header = Json.parseToJsonElement(decoder.decode(pieces[0]).toString(Charsets.UTF_8)).jsonObject
            require(header.string("alg") == "RS256")
            val kid = header.string("kid")
            val key = jwks.getValue("keys").jsonArray.map { it.jsonObject }.single { it.string("kid") == kid && it.string("kty") == "RSA" }
            require(key["use"] == null || key.string("use") == "sig")
            require(key["alg"] == null || key.string("alg") == "RS256")
            val spec = RSAPublicKeySpec(BigInteger(1, decoder.decode(key.string("n"))), BigInteger(1, decoder.decode(key.string("e"))))
            require(spec.modulus.bitLength() >= 2048)
            val verifier = Signature.getInstance("SHA256withRSA")
            verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(spec))
            verifier.update("${pieces[0]}.${pieces[1]}".toByteArray(Charsets.US_ASCII))
            require(verifier.verify(decoder.decode(pieces[2])))
            val claims = Json.parseToJsonElement(decoder.decode(pieces[1]).toString(Charsets.UTF_8)).jsonObject
            require(claims.string("iss") == ISSUER)
            val audience = claims.getValue("aud")
            val audiences = if (audience is JsonArray) audience.map { it.jsonPrimitive.content } else listOf(audience.jsonPrimitive.content)
            require(clientId in audiences)
            if (audiences.size > 1 || claims["azp"] != null) require(claims.string("azp") == clientId)
            require(claims.getValue("exp").jsonPrimitive.long > nowSeconds)
            require(claims["iat"]?.jsonPrimitive?.long?.let { it <= nowSeconds + 60 } != false)
            require(claims["nbf"]?.jsonPrimitive?.long?.let { it <= nowSeconds } != false)
            require(MessageDigest.isEqual(nonce.toByteArray(), claims.string("nonce").toByteArray()))
            val subject = claims.string("sub")
            require(subject.isNotBlank() && subject.length <= 256)
            return ChatGptIdentity(subject, claims["email"]?.jsonPrimitive?.content.orEmpty().take(320))
        } catch (_: Exception) { throw AiException(AiFailure.SIGN_IN) }
    }

    fun models(root: JsonObject): List<ChatGptModel> = try {
        root.getValue("models").jsonArray.map { it.jsonObject }.filter { it.string("visibility") == "list" }
            .map { ChatGptModel(it.string("slug"), it.string("display_name")) }
            .filter { it.id.isNotBlank() && it.id.length <= 160 && it.id.none(Char::isISOControl) && it.name.isNotBlank() && it.name.length <= 200 }
            .distinctBy { it.id }.take(100).also { if (it.isEmpty()) throw AiException(AiFailure.CONFIGURATION) }
    } catch (error: AiException) { throw error } catch (_: Exception) { throw AiException(AiFailure.RESPONSE) }

    fun request(model: String, instructions: String, messages: List<TutorMessage>): ByteArray {
        require(messages.all { it.role == "user" || it.role == "assistant" })
        if (model.isBlank() || model.length > 160) throw AiException(AiFailure.CONFIGURATION)
        val body = buildJsonObject {
            put("model", model); put("instructions", instructions); put("store", false); put("stream", true)
            put("input", buildJsonArray { messages.forEach { message ->
                add(buildJsonObject { put("role", message.role); put("content", message.text) })
            } })
        }.toString().toByteArray(Charsets.UTF_8)
        if (body.size > AiProtocol.MAX_PROMPT_BYTES) throw AiException(AiFailure.TOO_LARGE)
        return body
    }

    /** Read bounded SSE records through the terminal event. Partial text is never a successful answer. */
    fun response(input: InputStream, checkActive: () -> Unit = {}): String {
        val text = StringBuilder()
        val data = StringBuilder()
        var total = 0
        fun event(): String? {
            if (data.isEmpty()) return null
            val raw = data.toString(); data.setLength(0)
            if (raw.trim() == "[DONE]") throw AiException(AiFailure.RESPONSE)
            val value = try { Json.parseToJsonElement(raw).jsonObject } catch (_: Exception) { throw AiException(AiFailure.RESPONSE) }
            when (value["type"]?.jsonPrimitive?.content) {
                "response.output_text.delta" -> {
                    text.append(value.string("delta"))
                    if (text.length > AiProtocol.MAX_RESPONSE_BYTES) throw AiException(AiFailure.TOO_LARGE)
                }
                "response.completed" -> {
                    val result = text.toString().trim()
                    if (result.isEmpty()) throw AiException(AiFailure.RESPONSE)
                    return result
                }
                "response.failed", "response.incomplete", "error" -> {
                    val error = value["response"]?.jsonObject?.get("error") as? JsonObject ?: value["error"] as? JsonObject ?: value
                    throw AiException(errorFailure(error))
                }
            }
            return null
        }
        val buffered = input.buffered()
        while (true) {
            val line = java.io.ByteArrayOutputStream()
            while (true) {
                checkActive()
                val byte = buffered.read()
                if (byte == -1) throw AiException(AiFailure.RESPONSE)
                if (++total > MAX_STREAM_BYTES || line.size() >= 64 * 1024) throw AiException(AiFailure.TOO_LARGE)
                if (byte == 10) break
                line.write(byte)
            }
            val value = line.toString("UTF-8").removeSuffix("\r")
            if (value.isEmpty()) event()?.let { return it }
            else if (value.startsWith("data:")) {
                if (data.isNotEmpty()) data.append('\n')
                data.append(value.substring(5).removePrefix(" "))
                if (data.length > 64 * 1024) throw AiException(AiFailure.TOO_LARGE)
            }
        }
    }

    fun errorFailure(error: JsonObject): AiFailure = when (error["code"]?.jsonPrimitive?.content) {
        "subscription_sharing_usage_limit_exceeded" -> AiFailure.PLAN_LIMIT
        "subscription_sharing_user_not_eligible", "subscription_sharing_usage_unavailable",
        "subscription_sharing_user_unavailable" -> AiFailure.PLAN_UNAVAILABLE
        "chatpass_v2_scope_not_authorized", "chatpass_v2_invalid_authorization_context" -> AiFailure.PLAN_PERMISSION
        else -> AiFailure.RESPONSE
    }

    internal fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
}
