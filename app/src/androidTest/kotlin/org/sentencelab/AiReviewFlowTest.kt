package org.sentencelab

import android.content.ClipboardManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.ai.AiSettingsStore
import org.sentencelab.domain.PackCodec

@RunWith(AndroidJUnit4::class)
class AiReviewFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val item by lazy {
        ui.activity.assets.open("packs/toefl-a2-v2.json").bufferedReader().use { PackCodec.read(it.readText()) }
            .writing.tasks.first().items.first()
    }

    @Test fun savesConnectionWithoutSendingAndDeletesItAfterRecreation() {
        configureApi()
        val store = AiSettingsStore(ui.activity)
        try {
            assertEquals("test-model", store.load().first.model)
            assertEquals("ui-test-secret", store.load().second)
            ui.activityRule.scenario.recreate()
            ui.waitUntilAtLeastOneExists(hasTestTag("nav-settings"), 45_000)
            ui.onNodeWithTag("nav-settings").performClick()
            ui.onNodeWithText("example.invalid · test-model").performScrollTo().assertExists()
            ui.onNodeWithText("Delete API connection").performScrollTo().performClick()
            ui.waitUntilDoesNotExist(hasText("Delete API connection"), 15_000)
            assertFalse(store.load().first.saved)
        } finally { store.clear() }
    }

    @Test fun apiReviewPreviewsDestinationAndCanBeCanceledWithoutSending() {
        configureApi()
        try {
            openExercise()
            placeWrongAnswer()
            ui.onNodeWithTag("aiAsk").performScrollTo().performClick()
            ui.onNodeWithText("Send this exercise to AI?").assertExists()
            ui.onNodeWithText("https://example.invalid/v1").assertExists()
            ui.onNodeWithTag("aiSend").assertExists()
            ui.onAllNodesWithText("ui-test-secret", substring = true).assertCountEquals(0)
            ui.onNodeWithText("Cancel", substring = false).performClick()
            ui.onNodeWithTag("aiSend").assertDoesNotExist()
            ui.onNodeWithTag("aiExplanation").assertDoesNotExist()
            ui.onNodeWithTag("aiAsk").assertIsEnabled()
        } finally { AiSettingsStore(ui.activity).clear() }
    }

    private fun configureApi() {
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-settings"), 45_000)
        ui.onNodeWithTag("nav-settings").performClick()
        ui.onNodeWithTag("aiConfigure").performScrollTo().performClick()
        ui.onNodeWithTag("aiSave").assertIsNotEnabled()
        ui.onNodeWithTag("aiBaseUrl").performScrollTo().performTextReplacement("http://example.invalid/v1")
        ui.onNodeWithTag("aiModel").performScrollTo().performTextInput("test-model")
        ui.onNodeWithTag("aiSave").assertIsNotEnabled()
        ui.onNodeWithTag("aiBaseUrl").performScrollTo().performTextReplacement("https://example.invalid/v1")
        ui.onNodeWithTag("aiKey").performScrollTo().performTextInput("ui-test-secret")
        ui.onNodeWithTag("aiSave").performClick()
        ui.waitUntilDoesNotExist(hasTestTag("aiSave"), 15_000)
    }

    @Test fun mistakeCanBeTakenToAnAccountWithoutAnApiKey() {
        openExercise()
        ui.onNodeWithTag("aiReview").assertDoesNotExist()
        placeWrongAnswer()
        ui.onNodeWithTag("aiAccount").performScrollTo().performClick()
        ui.onNodeWithText("English", substring = false).performScrollTo().performClick()
        ui.onNodeWithText("Русский", substring = false).performClick()
        ui.onNodeWithTag("aiCopyPrompt").performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasText("Prompt copied"), 10_000)
        ui.runOnIdle {
            val prompt = ui.activity.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
            assertTrue(prompt.contains("Explain in Russian"))
            assertTrue(prompt.contains(item.prompt))
            assertTrue(prompt.contains("learner_reply"))
            assertFalse(prompt.contains("ui-test-secret"))
        }
    }

    @Test fun checkedMistakeCanBeDiscussedWithoutAutomaticallySendingIt() {
        openExercise()
        placeWrongAnswer()
        ui.onNodeWithTag("aiDiscuss").performScrollTo().performClick()
        ui.onNodeWithTag("tutorChat").assertExists()
        ui.onNodeWithTag("tutorContext").performScrollTo().assertTextContains(item.prompt, substring = true)
        ui.onNodeWithTag("tutorSend").assertIsNotEnabled()
        ui.onNodeWithText("Close tutor").performClick()
        ui.onNodeWithTag("aiReview").assertExists()
    }

    private fun openExercise() {
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-library"), 45_000)
        ui.onNodeWithTag("nav-library").performClick()
        ui.waitUntilAtLeastOneExists(hasText("Search prompts or tags"), 15_000)
        ui.onNodeWithText("Search prompts or tags").performTextInput(item.prompt)
        ui.waitUntilAtLeastOneExists(hasText(item.prompt, substring = false), 15_000)
        ui.onAllNodesWithText(item.prompt, substring = false).onLast().performScrollTo().performClick()
        ui.waitUntilAtLeastOneExists(hasTestTag("bank"), 15_000)
    }

    private fun placeWrongAnswer() {
        val wrong = item.answers.toMutableList().apply { val first = this[0]; this[0] = this[1]; this[1] = first }
        for (token in wrong) {
            ui.onNodeWithTag("token-$token").performScrollTo().performClick()
        }
        ui.waitUntilAtLeastOneExists(hasText("Incorrect"), 15_000)
        ui.onNodeWithTag("aiReview").assertExists()
    }
}
