package org.sentencelab.ai

import java.net.URI
import kotlinx.serialization.json.*
import org.sentencelab.domain.ReviewLanguage

data class AiConfiguration(
    val baseUrl: String = "https://api.openai.com/v1",
    val model: String = "",
    val language: ReviewLanguage = ReviewLanguage.ENGLISH,
    val hasKey: Boolean = false,
    val saved: Boolean = false,
) {
    val host: String get() = runCatching { URI(baseUrl).host }.getOrNull().orEmpty()
}

enum class AiFailure {
    CONFIGURATION, KEY_DESTINATION, CREDENTIALS, RATE_LIMIT, SERVER, HTTP, NETWORK, RESPONSE, TOO_LARGE, STORAGE,
    SIGN_IN, REAUTHENTICATE, PLAN_PERMISSION, PLAN_LIMIT, PLAN_UNAVAILABLE,
}

class AiException(val failure: AiFailure) : Exception(failure.name)

object AiProtocol {
    const val MAX_RESPONSE_BYTES = 128 * 1024
    const val MAX_PROMPT_BYTES = 32 * 1024

    fun endpoint(baseUrl: String): URI {
        val uri = try { URI(baseUrl.trim().trimEnd('/')) } catch (_: Exception) {
            throw AiException(AiFailure.CONFIGURATION)
        }
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank() ||
            uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            uri.port != -1 && uri.port !in 1..65535 || uri.path.endsWith("/chat/completions")) {
            throw AiException(AiFailure.CONFIGURATION)
        }
        return URI(uri.toASCIIString() + "/chat/completions")
    }

    fun validate(configuration: AiConfiguration, key: String) {
        endpoint(configuration.baseUrl)
        if (configuration.model.isBlank() || configuration.model.length > 160 ||
            configuration.model.any { it.isISOControl() } || key.length > 4096 ||
            key.any { it.isISOControl() }) throw AiException(AiFailure.CONFIGURATION)
    }

    fun request(model: String, instructions: String, data: String): ByteArray {
        if ((instructions + data).toByteArray().size > MAX_PROMPT_BYTES) throw AiException(AiFailure.TOO_LARGE)
        return buildJsonObject {
            put("model", model)
            put("stream", false)
            put("max_tokens", 1200)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", instructions) })
                add(buildJsonObject { put("role", "user"); put("content", data) })
            })
        }.toString().toByteArray(Charsets.UTF_8)
    }

    fun response(raw: String): String {
        try {
            val root = Json.parseToJsonElement(raw).jsonObject
            val message = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
            val content = message?.get("content")
            val text = when (content) {
                is JsonPrimitive -> content.takeIf { it.isString }?.content.orEmpty()
                is JsonArray -> content.mapNotNull { part ->
                    val obj = part.jsonObject
                    if (obj["type"]?.jsonPrimitive?.content == "text") obj["text"]?.jsonPrimitive?.content else null
                }.joinToString("\n")
                else -> ""
            }.trim()
            if (text.isEmpty()) throw AiException(AiFailure.RESPONSE)
            return text
        } catch (_: Exception) {
            // Provider bodies can contain secrets or echoed prompts. Never expose parser errors.
            throw AiException(AiFailure.RESPONSE)
        }
    }

    fun httpFailure(status: Int) = when (status) {
        401, 403 -> AiFailure.CREDENTIALS
        429 -> AiFailure.RATE_LIMIT
        in 500..599 -> AiFailure.SERVER
        else -> AiFailure.HTTP
    }
}
