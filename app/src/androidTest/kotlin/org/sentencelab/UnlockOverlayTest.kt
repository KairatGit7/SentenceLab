package org.sentencelab

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.domain.*
import org.sentencelab.storage.*
import org.sentencelab.unlock.*

/** Dedicated-emulator tests. Overlay access is restored; notification permission stays granted
 * for the test process because revoking a runtime permission can kill instrumentation. */
@RunWith(AndroidJUnit4::class)
class UnlockOverlayTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext
    private lateinit var repository: LabRepository
    private lateinit var preferences: PreferenceStore
    private var originalOverlay = false
    private var originalNotifications = false
    private var originalEnabled = false
    private var originalSession: SessionDraft? = null
    private lateinit var regularSession: SessionDraft

    @Before fun prepare(): Unit = runBlocking {
        val dependencies = EntryPointAccessors.fromApplication(context, UnlockTestDependencies::class.java)
        repository = dependencies.repository()
        preferences = dependencies.preferences()
        originalOverlay = Settings.canDrawOverlays(context)
        originalNotifications = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        originalEnabled = preferences.settings.first().unlockPractice
        originalSession = repository.loadActive()
        preferences.update { it.copy(unlockPractice = false) }
        context.stopService(Intent(context, UnlockPracticeService::class.java))
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        if (Build.VERSION.SDK_INT >= 33 && !originalNotifications) shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        UnlockPermissions.createChannel(context)
        assertTrue(UnlockPermissions.ready(context))
        repository.seed()
        val source = repository.exercises.first().first { !it.archived }
        regularSession = SessionDraft("unlock-overlay-test-${System.nanoTime()}", PracticeOptions(),
            listOf(QueuedItem(source.id, Puzzle.create(source.item))), openedAtMillis = System.currentTimeMillis())
        repository.start(regularSession)
        preferences.update { it.copy(unlockPractice = true) }
        ui.waitUntil(15_000) { Settings.canDrawOverlays(context) }
    }

    @After fun clean(): Unit = runBlocking {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        if (::preferences.isInitialized) preferences.update { it.copy(unlockPractice = false) }
        context.stopService(Intent(context, UnlockPracticeService::class.java))
        ui.waitUntil(15_000) { !UnlockMonitorStatus.running.value }
        if (::repository.isInitialized) {
            if (originalSession != null) repository.start(originalSession!!) else repository.dismiss()
        }
        if (!originalOverlay) shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW default")
        if (::preferences.isInitialized && originalEnabled) preferences.update { it.copy(unlockPractice = true) }
    }

    @Test fun skipClosesImmediatelyWithoutRecordingOrReplacingTheActiveSession(): Unit = runBlocking {
        val before = repository.attempts.first().size
        ui.runOnIdle { UnlockPracticeService.start(context, preview = true) }
        ui.waitUntilAtLeastOneExists(hasTestTag("unlockSkip"), 20_000)
        ui.onNodeWithTag("unlockSkip").assertTextContains("Skip").performClick()
        ui.waitUntilDoesNotExist(hasTestTag("unlockTask"), 10_000)
        assertEquals(before, repository.attempts.first().size)
        assertEquals(regularSession, repository.loadActive())
        ui.onNodeWithTag("nav-home").assertExists()
    }

    @Test fun oneCompletedReplyIsSavedAndDoneDoesNotStartAnotherExercise(): Unit = runBlocking {
        val before = repository.attempts.first().map { it.id }.toSet()
        ui.runOnIdle { UnlockPracticeService.start(context, preview = true) }
        ui.waitUntilAtLeastOneExists(hasTestTag("unlockSkip"), 20_000)
        val slots = SemanticsMatcher("blank tile") { it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("slot-") }
        val tokens = SemanticsMatcher("bank tile") { it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("token-") }
        val count = ui.onAllNodes(slots).fetchSemanticsNodes().size
        repeat(count) { ui.onAllNodes(tokens).onFirst().performScrollTo().performClick() }
        ui.waitUntilAtLeastOneExists(hasText("Saved to your progress."), 15_000)
        ui.onNodeWithTag("unlockSkip").assertTextContains("Done").performClick()
        ui.waitUntilDoesNotExist(hasTestTag("unlockTask"), 10_000)
        val new = repository.attempts.first().filter { it.id !in before }
        assertEquals(1, new.size)
        assertFalse(new.single().incomplete)
        assertEquals(regularSession, repository.loadActive())
        assertEquals(Mode.UNLOCK, repository.recent.first().first().draft.options.mode)
    }

    @Test fun actualScreenUnlockShowsOneQuestionAndTheNextCycleShowsAnother(): Unit = runBlocking {
        val before = repository.attempts.first().size
        ui.runOnIdle { UnlockPracticeService.start(context) }
        ui.waitUntil(15_000) { UnlockMonitorStatus.running.value }
        repeat(2) {
            shell("input keyevent KEYCODE_SLEEP")
            shell("input keyevent KEYCODE_WAKEUP")
            shell("wm dismiss-keyguard")
            ui.waitUntilAtLeastOneExists(hasTestTag("unlockSkip"), 20_000)
            ui.onNodeWithTag("unlockSkip").performClick()
            ui.waitUntilDoesNotExist(hasTestTag("unlockTask"), 10_000)
        }
        assertEquals(before, repository.attempts.first().size)
        assertEquals(regularSession, repository.loadActive())
    }

    @Test fun backAlsoDismissesWithoutRecordingAnAttempt(): Unit = runBlocking {
        val before = repository.attempts.first().size
        ui.runOnIdle { UnlockPracticeService.start(context, preview = true) }
        ui.waitUntilAtLeastOneExists(hasTestTag("unlockSkip"), 20_000)
        shell("input keyevent KEYCODE_BACK")
        ui.waitUntilDoesNotExist(hasTestTag("unlockTask"), 10_000)
        assertEquals(before, repository.attempts.first().size)
    }

    @Test fun notificationTurnOffDismissesAndPersistsDisabledState(): Unit = runBlocking {
        ui.runOnIdle { UnlockPracticeService.start(context, preview = true) }
        ui.waitUntilAtLeastOneExists(hasTestTag("unlockSkip"), 20_000)
        val notification = context.getSystemService(android.app.NotificationManager::class.java).activeNotifications
            .single { it.notification.actions?.any { action -> action.title.toString() == "Turn off" } == true }
        notification.notification.actions.first { it.title.toString() == "Turn off" }.actionIntent.send()
        ui.waitUntilDoesNotExist(hasTestTag("unlockTask"), 10_000)
        ui.waitUntil(15_000) { !UnlockMonitorStatus.running.value }
        assertFalse(preferences.settings.first().unlockPractice)
        assertEquals(regularSession, repository.loadActive())
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).use { descriptor ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
    }
}
