package org.sentencelab

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.ai.*

/** Real encrypted storage with mocked HTTP; no user sign-in or model usage. */
@RunWith(AndroidJUnit4::class)
class ChatGptAccountTest {
    private val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        override fun getPackageName() = super.getPackageName() + ".chatgpt_account_test"
        override fun getSharedPreferences(name: String, mode: Int) = baseContext.getSharedPreferences("account_test_$name", mode)
    }
    private val store = ChatGptStore(context)
    private val registration = ChatGptRegistration("oaiapp_test", "subject", "learner@example.org", "old-access", "old-refresh", "verified-id",
        expiresAt = 0, scopes = setOf(ChatGptProtocol.PLAN_SCOPE), model = "available-model")

    @Before fun prepare() {
        store.clear()
        val saved = store.load()
        store.save(saved.copy(accounts = listOf(registration), active = registration.clientId))
    }
    @After fun clean() = store.clear()

    @Test fun concurrentRequestsSerializeOneRefreshAndAtomicallyPersistTheRotatingToken(): Unit = runBlocking {
        val refreshes = AtomicInteger()
        val answers = AtomicInteger()
        val http = ChatGptHttp { endpoint ->
            if (endpoint.toString() == ChatGptProtocol.TOKEN) {
                refreshes.incrementAndGet()
                FakeConnection(200, """{"token_type":"Bearer","access_token":"new-access","refresh_token":"rotated-refresh","expires_in":3600}""")
            } else {
                answers.incrementAndGet()
                FakeConnection(200, stream, "text/event-stream")
            }
        }
        val account = ChatGptAccount(store, ChatGptOAuth(http), http)
        account.load()
        val expected = account.state.value
        coroutineScope { List(2) { async { account.answer(expected, "Tutor", listOf(TutorMessage("user", "Help"))) } }.awaitAll() }
        assertEquals(1, refreshes.get())
        assertEquals(2, answers.get())
        val persisted = store.load().accounts.single()
        assertEquals("rotated-refresh", persisted.refreshToken)
        assertEquals("new-access", persisted.accessToken)
        assertEquals("verified-id", persisted.idToken)
        assertEquals(registration.subject, persisted.subject)
        assertFalse(account.state.value.toString().contains("rotated-refresh"))
        assertFalse(account.state.value.busy)
    }

    @Test fun terminalRefreshFailureClearsTokensButKeepsTheRegistrationAndDoesNotLeaveUiBusy(): Unit = runBlocking {
        val http = ChatGptHttp { FakeConnection(400, """{"error":"invalid_grant"}""") }
        val account = ChatGptAccount(store, ChatGptOAuth(http), http)
        account.load()
        try { account.answer(account.state.value, "Tutor", listOf(TutorMessage("user", "Help"))); fail("Expected failure") }
        catch (error: AiException) { assertEquals(AiFailure.REAUTHENTICATE, error.failure) }
        assertEquals(registration.clientId, store.load().accounts.single().clientId)
        assertEquals("", store.load().accounts.single().refreshToken)
        assertFalse(account.state.value.connected)
        assertFalse(account.state.value.busy)
    }

    @Test fun temporaryRefreshFailurePreservesCredentialsAndDoesNotFallBackToAnotherBillingMethod(): Unit = runBlocking {
        var requests = 0
        val http = ChatGptHttp { requests++; FakeConnection(503, """{"detail":"temporarily unavailable"}""") }
        val account = ChatGptAccount(store, ChatGptOAuth(http), http)
        account.load()
        try { account.answer(account.state.value, "Tutor", listOf(TutorMessage("user", "Help"))); fail("Expected failure") }
        catch (error: AiException) { assertEquals(AiFailure.SERVER, error.failure) }
        assertEquals(1, requests)
        assertEquals(registration, store.load().accounts.single())
    }

    @Test fun staleAccountOrModelSnapshotIsRejectedBeforeAnyNetworkRequest(): Unit = runBlocking {
        var requests = 0
        val http = ChatGptHttp { requests++; FakeConnection(200, "{}") }
        val account = ChatGptAccount(store, ChatGptOAuth(http), http)
        account.load()
        try { account.answer(account.state.value.copy(model = "other-model"), "Tutor", listOf(TutorMessage("user", "Help"))); fail("Expected failure") }
        catch (error: AiException) { assertEquals(AiFailure.CONFIGURATION, error.failure) }
        assertEquals(0, requests)
    }

    private class FakeConnection(private val status: Int, body: String, private val mime: String = "application/json") : HttpURLConnection(URL("https://api.openai.com/v1/responses")) {
        private val bytes = body.toByteArray()
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = status
        override fun getOutputStream() = ByteArrayOutputStream()
        override fun getInputStream() = ByteArrayInputStream(bytes)
        override fun getErrorStream() = ByteArrayInputStream(bytes)
        override fun getContentType() = mime
    }

    companion object {
        private const val stream = "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Hello\"}\n\ndata: {\"type\":\"response.completed\"}\n\n"
    }
}
