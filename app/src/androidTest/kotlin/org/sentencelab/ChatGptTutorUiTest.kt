package org.sentencelab

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** No browser sign-in, model calls, or subscription usage in these tests. */
@RunWith(AndroidJUnit4::class)
class ChatGptTutorUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun tutorCanOpenWithoutCredentialsButCannotSendUntilConnected() {
        ui.waitUntilAtLeastOneExists(hasTestTag("homeTutor"), 45_000)
        ui.onNodeWithTag("homeTutor").performClick()
        ui.onNodeWithTag("tutorChat").assertExists()
        ui.onNodeWithTag("tutorInput").performTextInput("Explain subject-verb agreement")
        ui.onNodeWithTag("tutorInput").assertTextContains("Explain subject-verb agreement")
        ui.onNodeWithTag("tutorSend").assertIsNotEnabled()
        ui.onNodeWithText("New chat").performClick()
        ui.onNode(hasTestTag("tutorInput") and hasText("Explain subject-verb agreement", substring = true)).assertDoesNotExist()
        ui.onNodeWithText("Close tutor").performClick()
        ui.onNodeWithTag("tutorChat").assertDoesNotExist()
    }
}
