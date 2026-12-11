package org.sentencelab.ai

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ChatGptHttpTest {
    @Test fun responsesUsePinnedEndpointAndOAuthBearerWithoutRetries(): Unit = runBlocking {
        val connection = FakeConnection(200, stream, "text/event-stream; charset=utf-8")
        var requests = 0
        val client = ChatGptHttp {
            requests++
            assertEquals("https://api.openai.com/v1/responses", it.toString())
            connection
        }
        assertEquals("Hello", client.answer("private-access-token", "selected", "Tutor", listOf(TutorMessage("user", "Hello"))))
        assertEquals(1, requests)
        assertFalse(connection.instanceFollowRedirects)
        assertEquals("Bearer private-access-token", connection.getRequestProperty("Authorization"))
        assertFalse(connection.output.toString("UTF-8").contains("private-access-token"))
        assertTrue(connection.disconnected)
    }

    @Test fun redirectsAreNotFollowedAndStructuredLateLimitErrorsAreNotRetried(): Unit = runBlocking {
        val redirect = FakeConnection(302, "".toByteArray())
        try { ChatGptHttp { redirect }.json(ChatGptProtocol.JWKS); fail("Expected error") }
        catch (error: AiException) { assertEquals(AiFailure.HTTP, error.failure) }
        assertFalse(redirect.instanceFollowRedirects)
        val error = FakeConnection(429, """{"error":{"code":"subscription_sharing_usage_limit_exceeded"}}""".toByteArray())
        var calls = 0
        try { ChatGptHttp { calls++; error }.answer("secret", "selected", "Tutor", listOf(TutorMessage("user", "Help"))); fail("Expected error") }
        catch (failure: AiException) { assertEquals(AiFailure.PLAN_LIMIT, failure.failure) }
        assertEquals(1, calls)
        assertTrue(error.disconnected)
    }

    @Test fun terminalRefreshFailureIsDistinctFromNetworkFailure(): Unit = runBlocking {
        val expired = FakeConnection(400, """{"error":"invalid_grant"}""".toByteArray())
        try { ChatGptHttp { expired }.json(ChatGptProtocol.TOKEN, form = mapOf("refresh_token" to "private-refresh")); fail("Expected error") }
        catch (error: AiException) { assertEquals(AiFailure.REAUTHENTICATE, error.failure) }
        val offline = FakeConnection(200, byteArrayOf(), failure = IOException("private-refresh"))
        try { ChatGptHttp { offline }.json(ChatGptProtocol.TOKEN, form = mapOf("refresh_token" to "private-refresh")); fail("Expected error") }
        catch (error: AiException) {
            assertEquals(AiFailure.NETWORK, error.failure)
            assertFalse(error.toString().contains("private-refresh"))
        }
    }

    @Test fun rejectsNonOpenAiDestinationsBeforeOpeningAConnection(): Unit = runBlocking {
        var opened = false
        try { ChatGptHttp { opened = true; FakeConnection(200, byteArrayOf()) }.json("https://example.org/tokens", token = "secret"); fail("Expected rejection") }
        catch (_: IllegalArgumentException) { }
        assertFalse(opened)
    }

    private class FakeConnection(private val status: Int, private val bytes: ByteArray,
        private val mime: String = "application/json", private val failure: IOException? = null) : HttpURLConnection(URL("https://api.openai.com/v1/responses")) {
        val output = ByteArrayOutputStream()
        var disconnected = false
        override fun connect() = Unit
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun getResponseCode(): Int { failure?.let { throw it }; return status }
        override fun getOutputStream() = output
        override fun getInputStream() = ByteArrayInputStream(bytes)
        override fun getErrorStream() = ByteArrayInputStream(bytes)
        override fun getContentType() = mime
    }

    companion object {
        private val stream = ("data: {\"type\":\"response.output_text.delta\",\"delta\":\"Hello\"}\n\n" +
            "data: {\"type\":\"response.completed\"}\n\n").toByteArray()
    }
}
