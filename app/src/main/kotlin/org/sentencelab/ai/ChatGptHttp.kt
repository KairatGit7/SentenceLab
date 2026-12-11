package org.sentencelab.ai

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ChatGptHttp internal constructor(private val open: (URI) -> HttpURLConnection) {
    @Inject constructor() : this({ it.toURL().openConnection() as HttpURLConnection })

    suspend fun json(endpoint: String, token: String? = null, form: Map<String, String>? = null): JsonObject =
        request(endpoint, token, form?.let { ChatGptProtocol.form(it).toByteArray(Charsets.UTF_8) }, "application/x-www-form-urlencoded") { connection ->
            Json.parseToJsonElement(readBounded(connection).toString(Charsets.UTF_8)).jsonObject
        }

    suspend fun revoke(endpoint: String, fields: Map<String, String>) {
        request(endpoint, null, ChatGptProtocol.form(fields).toByteArray(Charsets.UTF_8), "application/x-www-form-urlencoded") { Unit }
    }

    suspend fun answer(token: String, model: String, instructions: String, messages: List<TutorMessage>): String =
        request("${ChatGptProtocol.RESOURCE}/responses", token, ChatGptProtocol.request(model, instructions, messages), "application/json") { connection ->
            if (!connection.contentType.orEmpty().startsWith("text/event-stream", ignoreCase = true)) throw AiException(AiFailure.RESPONSE)
            val job = currentCoroutineContext()[Job]
            connection.inputStream.use { ChatGptProtocol.response(it) { job?.ensureActive() } }
        }

    private suspend fun <T> request(endpoint: String, token: String?, body: ByteArray?, type: String,
        read: suspend (HttpURLConnection) -> T): T = coroutineScope {
        // This is deliberately not configurable: tokens never reach a custom provider or redirect.
        val uri = URI(endpoint)
        require(uri.scheme == "https" && uri.host in setOf("auth.openai.com", "api.openai.com") && uri.rawUserInfo == null && uri.port == -1)
        suspendCancellableCoroutine { continuation ->
            val connection = open(uri)
            continuation.invokeOnCancellation { connection.disconnect() }
            launch(Dispatchers.IO) {
                try {
                    ensureActive()
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 45_000
                    connection.requestMethod = if (body == null) "GET" else "POST"
                    connection.setRequestProperty("Accept", if (endpoint.endsWith("/responses")) "text/event-stream" else "application/json")
                    if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
                    if (body != null) {
                        connection.doOutput = true
                        connection.setRequestProperty("Content-Type", type)
                        connection.setFixedLengthStreamingMode(body.size)
                        connection.outputStream.use { it.write(body) }
                    }
                    val status = connection.responseCode
                    if (status !in 200..299) {
                        val root = runCatching { Json.parseToJsonElement(readBounded(connection, error = true).toString(Charsets.UTF_8)).jsonObject }.getOrNull()
                        val code = (root?.get("error") as? JsonPrimitive)?.content
                        val error = root?.get("error") as? JsonObject
                        val structured = error?.let(ChatGptProtocol::errorFailure)
                        val failure = when {
                            endpoint == ChatGptProtocol.TOKEN && (code in terminalRefreshErrors || error?.get("code")?.jsonPrimitive?.content in terminalRefreshErrors) -> AiFailure.REAUTHENTICATE
                            structured != null && structured != AiFailure.RESPONSE -> structured
                            status == 429 -> AiFailure.PLAN_LIMIT
                            status == 401 -> AiFailure.REAUTHENTICATE
                            status == 403 -> AiFailure.PLAN_PERMISSION
                            else -> AiProtocol.httpFailure(status)
                        }
                        throw AiException(failure)
                    }
                    continuation.resume(read(connection))
                } catch (error: CancellationException) {
                    continuation.cancel(error)
                } catch (error: AiException) {
                    continuation.resumeWithException(error)
                } catch (_: Exception) {
                    continuation.resumeWithException(AiException(AiFailure.NETWORK))
                } finally { connection.disconnect() }
            }
        }
    }

    private fun readBounded(connection: HttpURLConnection, error: Boolean = false): ByteArray {
        val input = if (error) connection.errorStream else connection.inputStream
        return input?.use {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                if (output.size() + count > AiProtocol.MAX_RESPONSE_BYTES) throw AiException(AiFailure.TOO_LARGE)
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: byteArrayOf()
    }

    private val terminalRefreshErrors = setOf("invalid_grant", "invalid_refresh_token", "token_expired", "refresh_token_expired", "refresh_token_invalidated", "refresh_token_reused")
}
