package org.sentencelab.ai

import java.net.URLDecoder
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ChatGptProtocolTest {
    @Test fun pkceMatchesTheRfc7636Vector() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            ChatGptProtocol.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        assertNotEquals(ChatGptProtocol.random(), ChatGptProtocol.random())
    }

    @Test fun newRegistrationAndReturningSignInHaveDistinctClientRules() {
        val first = ChatGptProtocol.authorization("http://127.0.0.1:1234/auth/callback", "urn:uuid:host", "state", "nonce", "verifier")
        assertEquals("auth.openai.com", first.host)
        val params = first.rawQuery.split('&').associate { val pair = it.split('=', limit = 2); pair[0] to URLDecoder.decode(pair[1], "UTF-8") }
        assertEquals(ChatGptProtocol.DYNAMIC_CLIENT, params["client_id"])
        assertEquals("SentenceLab", params["agent_name_hint"])
        assertEquals(ChatGptProtocol.SCOPES, params["scope"])
        assertEquals("urn:uuid:host", params["ext_agent_host_id"])
        assertFalse(params.containsKey("client_secret"))
        val returning = ChatGptProtocol.authorization("http://127.0.0.1:4321/auth/callback", "urn:uuid:host", "state2", "nonce2", "verifier2", "oaiapp_saved", "hint")
        assertFalse(returning.rawQuery.contains("agent_name_hint"))
        assertTrue(returning.rawQuery.contains("client_id=oaiapp_saved"))
        assertTrue(returning.rawQuery.contains("id_token_hint=hint"))
    }

    @Test fun callbackValidatesStateLocationDuplicatesAndIssuedClient() {
        assertEquals("code" to "oaiapp_new", ChatGptProtocol.callback("/auth/callback?code=code&state=expected&client_id=oaiapp_new", "expected", null))
        assertEquals("code" to "oaiapp_saved", ChatGptProtocol.callback("/auth/callback?code=code&state=expected", "expected", "oaiapp_saved"))
        for (target in listOf(
            "/auth/callback?code=code&state=wrong&client_id=oaiapp_new",
            "/auth/callback?code=code&state=expected&state=expected&client_id=oaiapp_new",
            "/auth/callback?code=code&state=expected&client_id=dynamic_agent_client",
            "/auth/callback?code=code&state=expected",
            "/callback?code=code&state=expected&client_id=oaiapp_new",
            "http://evil.test/auth/callback?code=code&state=expected&client_id=oaiapp_new",
        )) failure(AiFailure.SIGN_IN) { ChatGptProtocol.callback(target, "expected", null) }
        failure(AiFailure.SIGN_IN) { ChatGptProtocol.callback("/auth/callback?code=code&state=expected&client_id=other", "expected", "oaiapp_saved") }
        failure(AiFailure.PLAN_PERMISSION) { ChatGptProtocol.callback("/auth/callback?error=access_denied&state=expected", "expected", null) }
    }

    @Test fun verifiesRsaSignatureIssuerAudienceExpiryAndNonce() {
        val claims = buildJsonObject {
            put("iss", ChatGptProtocol.ISSUER); put("sub", "subject"); put("email", "learner@example.org")
            put("aud", "oaiapp_test"); put("exp", 2000); put("nonce", "nonce")
        }
        val identity = ChatGptProtocol.verifyIdentity(jwt(claims), jwks, "oaiapp_test", "nonce", 1000)
        assertEquals("subject", identity.subject)
        assertEquals("learner@example.org", identity.email)
        failure(AiFailure.SIGN_IN) { ChatGptProtocol.verifyIdentity(jwt(claims), jwks, "other", "nonce", 1000) }
        failure(AiFailure.SIGN_IN) { ChatGptProtocol.verifyIdentity(jwt(claims), jwks, "oaiapp_test", "wrong", 1000) }
        failure(AiFailure.SIGN_IN) { ChatGptProtocol.verifyIdentity(jwt(claims), jwks, "oaiapp_test", "nonce", 2000) }
        val altered = JsonObject(claims.toMutableMap().apply { put("iss", JsonPrimitive("https://attacker.test")) })
        failure(AiFailure.SIGN_IN) { ChatGptProtocol.verifyIdentity(jwt(altered), jwks, "oaiapp_test", "nonce", 1000) }
        val original = jwt(claims).split('.')
        failure(AiFailure.SIGN_IN) { ChatGptProtocol.verifyIdentity("${original[0]}.${encode(altered.toString().toByteArray())}.${original[2]}", jwks, "oaiapp_test", "nonce", 1000) }
    }

    @Test fun responsesUseThePlanRouteWithoutUnsupportedOrStoredConversationFields() {
        val request = Json.parseToJsonElement(ChatGptProtocol.request("available-model", "Tutor", listOf(TutorMessage("user", "Help"), TutorMessage("assistant", "Example"))).decodeToString()).jsonObject
        assertFalse(request.getValue("store").jsonPrimitive.boolean)
        assertTrue(request.getValue("stream").jsonPrimitive.boolean)
        assertEquals(setOf("model", "instructions", "input", "store", "stream"), request.keys)
        assertEquals(2, request.getValue("input").jsonArray.size)
        failure(AiFailure.TOO_LARGE) { ChatGptProtocol.request("model", "Tutor", listOf(TutorMessage("user", "x".repeat(AiProtocol.MAX_PROMPT_BYTES)))) }
    }

    @Test fun usesVisibleAccountModelsAndServerOrdering() {
        val root = Json.parseToJsonElement("""{"models":[{"slug":"b","display_name":"Second","visibility":"list"},{"slug":"secret","display_name":"Hidden","visibility":"hide"},{"slug":"a","display_name":"First","visibility":"list"}]}""").jsonObject
        assertEquals(listOf("b", "a"), ChatGptProtocol.models(root).map { it.id })
    }

    @Test fun requiresCompletedEventAndRejectsLatePlanFailureWithoutReturningPartialText() {
        val delta = "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Use is.\"}\n\n"
        val completed = "data: {\"type\":\"response.completed\"}\n\n"
        assertEquals("Use is.", ChatGptProtocol.response((": heartbeat\r\n\r\n" + delta + completed).byteInputStream()))
        failure(AiFailure.RESPONSE) { ChatGptProtocol.response(delta.byteInputStream()) }
        failure(AiFailure.RESPONSE) { ChatGptProtocol.response((delta + "data: [DONE]\n\n").byteInputStream()) }
        failure(AiFailure.PLAN_LIMIT) { ChatGptProtocol.response((delta + "data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"subscription_sharing_usage_limit_exceeded\"}}}\n\n").byteInputStream()) }
        failure(AiFailure.RESPONSE) { ChatGptProtocol.response((delta + "data: {\"type\":\"response.incomplete\"}\n\n").byteInputStream()) }
        failure(AiFailure.TOO_LARGE) { ChatGptProtocol.response(("data: " + "x".repeat(65536)).byteInputStream()) }
    }

    private fun failure(expected: AiFailure, action: () -> Unit) {
        try { action(); fail("Expected $expected") } catch (error: AiException) { assertEquals(expected, error.failure) }
    }

    private fun jwt(claims: JsonObject): String {
        val head = encode("""{"alg":"RS256","kid":"test-key"}""".toByteArray())
        val payload = encode(claims.toString().toByteArray())
        val unsigned = "$head.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply { initSign(keyPair.private); update(unsigned.toByteArray()) }.sign()
        return "$unsigned.${encode(signature)}"
    }

    companion object {
        private val keyPair by lazy { KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }
        private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        private val jwks: JsonObject get() {
            val key = keyPair.public as RSAPublicKey
            fun unsigned(bytes: ByteArray) = if (bytes.first() == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
            return buildJsonObject { put("keys", buildJsonArray { add(buildJsonObject {
                put("kid", "test-key"); put("kty", "RSA"); put("use", "sig"); put("alg", "RS256")
                put("n", encode(unsigned(key.modulus.toByteArray()))); put("e", encode(unsigned(key.publicExponent.toByteArray())))
            }) }) }
        }
    }
}
