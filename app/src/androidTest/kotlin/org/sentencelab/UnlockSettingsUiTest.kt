package org.sentencelab

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.storage.PreferenceStore
import org.sentencelab.unlock.UnlockPermissions

@RunWith(AndroidJUnit4::class)
class UnlockSettingsUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun backgroundHelpIsAvailableWithoutEnablingPractice(): Unit = runBlocking {
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-settings"), 45_000)
        ui.onNodeWithTag("nav-settings").performClick()
        ui.onNodeWithTag("unlockBatterySettings").performScrollTo().assertIsDisplayed().assertIsEnabled()
        ui.onNodeWithText(ui.activity.getString(R.string.unlock_background_help)).performScrollTo().assertIsDisplayed()
        assertFalse(PreferenceStore(ui.activity).settings.first().unlockPractice)
    }

    @Test fun optingInRequiresConfirmationAndCancelKeepsItDisabled(): Unit = runBlocking {
        ui.waitUntilAtLeastOneExists(hasTestTag("nav-settings"), 45_000)
        ui.onNodeWithTag("nav-settings").performClick()
        ui.onNodeWithContentDescription("Practice after unlocking").performScrollTo().assertIsOff().performClick()
        ui.onNodeWithTag("unlockEnableConfirm").assertExists()
        if (UnlockPermissions.ready(ui.activity)) ui.onNodeWithTag("unlockEnableConfirm").assertIsEnabled()
        else ui.onNodeWithTag("unlockEnableConfirm").assertIsNotEnabled()
        assertFalse(PreferenceStore(ui.activity).settings.first().unlockPractice)
        ui.onNodeWithText("Cancel", substring = false).performClick()
        ui.onNodeWithContentDescription("Practice after unlocking").assertIsOff()
        assertFalse(PreferenceStore(ui.activity).settings.first().unlockPractice)
    }
}
