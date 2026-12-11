package org.sentencelab.ai

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class AiClient internal constructor(private val openConnection: (URI) -> HttpURLConnection) {
    @Inject constructor() : this({ it.toURL().openConnection() as HttpURLConnection })

    suspend fun explain(configuration: AiConfiguration, key: String, instructions: String, data: String): String =
        withContext(Dispatchers.IO) {
            ensureActive()
            AiProtocol.validate(configuration, key)
            val body = AiProtocol.request(configuration.model, instructions, data)
            val connection = openConnection(AiProtocol.endpoint(configuration.baseUrl))
            try {
                connection.requestMethod = "POST"
                connection.instanceFollowRedirects = false // Never forward a token to a redirect target.
                connection.connectTimeout = 15_000
                connection.readTimeout = 45_000
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("Accept", "application/json")
                if (key.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $key")
                connection.outputStream.use { it.write(body) }
                if (connection.responseCode !in 200..299) throw AiException(AiProtocol.httpFailure(connection.responseCode))
                if (connection.contentLengthLong > AiProtocol.MAX_RESPONSE_BYTES) throw AiException(AiFailure.TOO_LARGE)
                val raw = connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (output.size() + count > AiProtocol.MAX_RESPONSE_BYTES) throw AiException(AiFailure.TOO_LARGE)
                        output.write(buffer, 0, count)
                    }
                    output.toString(Charsets.UTF_8.name())
                }
                ensureActive()
                AiProtocol.response(raw)
            } catch (_: IOException) {
                throw AiException(AiFailure.NETWORK)
            } finally {
                connection.disconnect()
            }
        }
}
