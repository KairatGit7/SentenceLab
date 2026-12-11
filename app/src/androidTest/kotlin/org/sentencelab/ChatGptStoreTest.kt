package org.sentencelab

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.security.KeyStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.ai.*

@RunWith(AndroidJUnit4::class)
class ChatGptStoreTest {
    private val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        override fun getPackageName() = super.getPackageName() + ".chatgpt_store_test"
        override fun getSharedPreferences(name: String, mode: Int) = baseContext.getSharedPreferences("test_$name", mode)
    }

    @Before fun prepare() = clean()
    @After fun clean() {
        context.getSharedPreferences("chatgpt_connection", Context.MODE_PRIVATE).edit().clear().commit()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("sentencelab.chatgpt.v1.${context.packageName}") }
    }

    @Test fun encryptsTokensAndIdentityAndPersistsOneHostAcrossRestarts() {
        val store = ChatGptStore(context)
        val initial = store.load()
        assertTrue(initial.hostId.startsWith("urn:uuid:"))
        val first = ChatGptRegistration("oaiapp_first", "subject-1", "learner@example.org", "access-secret", "refresh-secret", "id-secret", scopes = setOf(ChatGptProtocol.PLAN_SCOPE), model = "model-one")
        val second = first.copy(clientId = "oaiapp_second", subject = "subject-2", accessToken = "another-access")
        store.save(initial.copy(accounts = listOf(first, second), active = first.clientId))
        val raw = context.getSharedPreferences("chatgpt_connection", Context.MODE_PRIVATE).all.toString()
        for (secret in listOf("access-secret", "refresh-secret", "id-secret", "learner@example.org", "oaiapp_first")) assertFalse(raw.contains(secret))
        assertFalse(first.toString().contains("access-secret"))
        val reopened = ChatGptStore(context).load()
        assertEquals(initial.hostId, reopened.hostId)
        assertEquals(listOf(first, second), reopened.accounts)
        store.save(reopened.copy(accounts = listOf(first.signedOut(), second)))
        val signedOut = store.load().accounts.first()
        assertEquals(first.clientId, signedOut.clientId)
        assertEquals(first.subject, signedOut.subject)
        assertEquals("", signedOut.accessToken)
        assertEquals("", signedOut.refreshToken)
        assertEquals("", signedOut.idToken)
        assertEquals("another-access", store.load().accounts.last().accessToken)
    }

    @Test fun corruptedCredentialsAreReportedWithoutBeingSilentlyOverwritten() {
        val prefs = context.getSharedPreferences("chatgpt_connection", Context.MODE_PRIVATE)
        prefs.edit().putString("encrypted", "broken-secret").commit()
        try { ChatGptStore(context).load(); fail("Expected storage error") }
        catch (error: AiException) { assertEquals(AiFailure.STORAGE, error.failure); assertFalse(error.toString().contains("broken-secret")) }
        assertEquals("broken-secret", prefs.getString("encrypted", null))
    }
}
