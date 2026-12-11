package org.sentencelab.ai

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AiClientTest {
    private val configuration = AiConfiguration(baseUrl = "https://example.org/v1", model = "test")
    private val success = """{"choices":[{"message":{"content":"Use is with it."}}]}""".toByteArray()

    @Test fun sendsOneBoundedRequestWithAuthAndDisconnects(): Unit = runBlocking {
        val connection = FakeConnection(200, success)
        var opens = 0
        val client = AiClient { endpoint ->
            opens++
            assertEquals("https://example.org/v1/chat/completions", endpoint.toString())
            connection
        }
        assertEquals("Use is with it.", client.explain(configuration, "secret", "Tutor", "Exercise"))
        assertEquals(1, opens)
        assertEquals("POST", connection.requestMethod)
        assertEquals("Bearer secret", connection.getRequestProperty("Authorization"))
        assertFalse(connection.instanceFollowRedirects)
        assertTrue(connection.connectTimeout > 0)
        assertTrue(connection.readTimeout > 0)
        val body = connection.output.toString(Charsets.UTF_8.name())
        assertTrue(body.contains("Exercise"))
        assertFalse(body.contains("secret"))
        assertTrue(connection.disconnected)
    }

    @Test fun doesNotSendEmptyAuthorization(): Unit = runBlocking {
        val connection = FakeConnection(200, success)
        AiClient { connection }.explain(configuration, "", "Tutor", "Exercise")
        assertNull(connection.getRequestProperty("Authorization"))
    }

    @Test fun doesNotFollowRedirectsOrReadErrorBodiesOrRetry(): Unit = runBlocking {
        for (status in listOf(302, 400, 401, 403, 429, 500)) {
            val connection = FakeConnection(status, "secret-provider-body".toByteArray())
            var opens = 0
            try {
                AiClient { opens++; connection }.explain(configuration, "secret", "Tutor", "Exercise")
                fail("Expected failure for $status")
            } catch (e: AiException) {
                assertEquals(AiProtocol.httpFailure(status), e.failure)
                assertFalse(e.message.orEmpty().contains("secret"))
            }
            assertEquals(1, opens)
            assertFalse(connection.read)
            assertTrue(connection.disconnected)
        }
    }

    @Test fun boundsResponsesEvenWithoutContentLength(): Unit = runBlocking {
        val connection = FakeConnection(200, ByteArray(AiProtocol.MAX_RESPONSE_BYTES + 1))
        try {
            AiClient { connection }.explain(configuration, "secret", "Tutor", "Exercise")
            fail("Expected response size bound")
        } catch (e: AiException) { assertEquals(AiFailure.TOO_LARGE, e.failure) }
        assertTrue(connection.disconnected)
    }

    @Test fun networkErrorsCannotEchoSecrets(): Unit = runBlocking {
        val connection = FakeConnection(200, success, IOException("secret-api-key"))
        try {
            AiClient { connection }.explain(configuration, "secret", "Tutor", "Exercise")
            fail("Expected network failure")
        } catch (e: AiException) {
            assertEquals(AiFailure.NETWORK, e.failure)
            assertFalse(e.message.orEmpty().contains("secret"))
        }
        assertTrue(connection.disconnected)
    }

    private class FakeConnection(private val status: Int, private val body: ByteArray, private val error: IOException? = null) :
        HttpURLConnection(URL("https://example.org/v1/chat/completions")) {
        val output = ByteArrayOutputStream()
        var disconnected = false
        var read = false
        override fun connect() = Unit
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun getOutputStream() = output
        override fun getResponseCode(): Int { error?.let { throw it }; return status }
        override fun getContentLengthLong() = -1L
        override fun getInputStream(): ByteArrayInputStream { read = true; return ByteArrayInputStream(body) }
    }
}
