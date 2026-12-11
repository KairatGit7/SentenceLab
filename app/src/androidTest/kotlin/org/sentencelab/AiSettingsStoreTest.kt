package org.sentencelab

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.ai.*
import org.sentencelab.domain.ReviewLanguage

@RunWith(AndroidJUnit4::class)
class AiSettingsStoreTest {
    // Run with the target UID, but use isolated preferences and a separate Keystore alias.
    private val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        override fun getPackageName() = super.getPackageName() + ".ai_store_test"
        override fun getSharedPreferences(name: String, mode: Int) = baseContext.getSharedPreferences("ai_test_$name", mode)
    }
    private val store = AiSettingsStore(context)

    @Before fun prepare() = store.clear()
    @After fun clean() = store.clear()

    @Test fun encryptsConnectionAndPreservesKeyWithoutExposingItToUi() {
        val configuration = AiConfiguration("https://example.org/v1", "private-model", ReviewLanguage.RUSSIAN)
        val saved = store.save(configuration, "test-secret-key", false)
        assertTrue(saved.hasKey)
        assertTrue(saved.saved)
        assertFalse(saved.toString().contains("test-secret-key"))
        val raw = context.getSharedPreferences("ai_connection", Context.MODE_PRIVATE).all.toString()
        assertFalse(raw.contains("test-secret-key"))
        assertFalse(raw.contains("example.org"))
        assertFalse(raw.contains("private-model"))
        val reopened = AiSettingsStore(context)
        assertEquals(saved to "test-secret-key", reopened.load())
        reopened.save(saved.copy(language = ReviewLanguage.KAZAKH), null, false)
        assertEquals("test-secret-key", reopened.load().second)
        assertEquals(ReviewLanguage.KAZAKH, reopened.load().first.language)
    }

    @Test fun requiresExplicitKeyDecisionWhenDestinationChanges() {
        val saved = store.save(AiConfiguration(model = "test"), "test-secret-key", false)
        val next = saved.copy(baseUrl = "https://other.example/v1")
        try { store.save(next, null, false); fail("Must not reuse a key for a changed URL") } catch (e: AiException) {
            assertEquals(AiFailure.KEY_DESTINATION, e.failure)
        }
        assertEquals(saved, store.load().first)
        store.save(next, null, true)
        assertEquals("", store.load().second)
        assertFalse(store.load().first.hasKey)
        store.save(next, "new-secret", false)
        assertEquals("new-secret", store.load().second)
    }

    @Test fun corruptStorageCanBeClearedAndReconfigured() {
        context.getSharedPreferences("ai_connection", Context.MODE_PRIVATE).edit().putString("encrypted", "broken").commit()
        try { store.load(); fail("Corruption must be reported safely") } catch (e: AiException) {
            assertEquals(AiFailure.STORAGE, e.failure)
        }
        store.clear()
        assertFalse(store.load().first.saved)
        store.save(AiConfiguration(model = "test"), "replacement", false)
        assertEquals("replacement", store.load().second)
        store.clear()
        assertEquals(AiConfiguration() to "", store.load())
    }
}
