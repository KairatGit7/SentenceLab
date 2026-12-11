package org.sentencelab.unlock

import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.os.LocaleList
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import android.view.Display
import androidx.compose.runtime.getValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.sentencelab.MainActivity
import org.sentencelab.R
import org.sentencelab.domain.*
import org.sentencelab.storage.*
import org.sentencelab.ui.SentenceTheme

object UnlockMonitorStatus {
    private val mutable = MutableStateFlow(false)
    val running = mutable.asStateFlow()
    internal fun update(running: Boolean) { mutable.value = running }
}

@AndroidEntryPoint
class UnlockPracticeService : Service() {
    @Inject lateinit var repository: LabRepository
    @Inject lateinit var preferences: PreferenceStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, _ ->
        dismiss()
        stopSelf()
    })
    private val task = MutableStateFlow<UnlockTask?>(null)
    private val settings = MutableStateFlow(Preferences())
    private var overlay: UnlockOverlay? = null
    private var registered = false
    private var stopping = false
    private var settingsReady = false
    private var showJob: Job? = null
    private var safetyJob: Job? = null
    private var lastExercise: String? = null
    private var catalog = emptyList<LibraryExercise>()
    private lateinit var cycle: UnlockCycle

    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                cycle.screenOff()
                dismiss()
                return
            }
            if (!settingsReady) return
            if (!settings.value.unlockPractice || !UnlockPermissions.ready(this@UnlockPracticeService)) {
                stopSelf()
                return
            }
            if (cycle.userPresent(interactive(), locked())) offer()
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val english = Configuration(newBase.resources.configuration).apply { setLocales(LocaleList(Locale.US)) }
        super.attachBaseContext(newBase.createConfigurationContext(english))
    }

    override fun onCreate() {
        super.onCreate()
        UnlockPermissions.createChannel(this)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, UnlockPracticeService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, UnlockPermissions.CHANNEL)
            .setSmallIcon(R.drawable.ic_unlock_notification)
            .setContentTitle(getString(R.string.unlock_notification_title))
            .setContentText(getString(R.string.unlock_notification_text))
            .setContentIntent(open).setOngoing(true).setSilent(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.unlock_turn_off), stop).build()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        } catch (_: RuntimeException) {
            stopSelf()
            return
        }
        cycle = UnlockCycle(!interactive() || locked())
        ContextCompat.registerReceiver(this, screenEvents, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        UnlockMonitorStatus.update(true)
        scope.launch {
            preferences.settings.collect { value ->
                settings.value = value
                settingsReady = true
                if (!value.unlockPractice || !UnlockPermissions.ready(this@UnlockPracticeService)) {
                    dismiss()
                    stopSelf()
                } else if (cycle.userPresent(interactive(), locked())) {
                    // Recover an unlock that arrived while device-local preferences were loading.
                    offer()
                }
            }
        }
        scope.launch {
            try {
                repository.seed()
                repository.exercises.collect { catalog = it.filter { source -> source.builtIn && !source.archived } }
            } catch (error: CancellationException) { throw error } catch (_: Exception) { stopSelf() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!registered) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) {
            stopping = true
            dismiss()
            scope.launch {
                try { preferences.update { it.copy(unlockPractice = false) } } finally { stopSelf() }
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_PREVIEW) scope.launch {
            // Explicit user preview, not a synthetic unlock event or background activity launch.
            val value = preferences.settings.first()
            settings.value = value
            settingsReady = true
            if (value.unlockPractice) offer()
        }
        return START_STICKY
    }

    private fun interactive() = getSystemService(PowerManager::class.java).isInteractive
    private fun locked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked
    private fun safeToShow(): Boolean {
        val audio = getSystemService(AudioManager::class.java).mode
        return !stopping && interactive() && !locked() && UnlockPermissions.ready(this) &&
            settings.value.unlockPractice && audio == AudioManager.MODE_NORMAL
    }

    private fun offer() {
        if (!safeToShow() || overlay != null || showJob?.isActive == true) return
        showJob = scope.launch {
            val active = repository.loadActive()
            if (!canOfferUnlockPractice(active)) return@launch
            if (catalog.isEmpty()) {
                val available = withTimeoutOrNull(5_000) {
                    repository.exercises.first { sources -> sources.any { it.builtIn && !it.archived } }
                } ?: return@launch
                catalog = available.filter { it.builtIn && !it.archived }
            }
            val source = catalog.filter { it.id != lastExercise }.ifEmpty { catalog }.randomOrNull() ?: return@launch
            if (!safeToShow()) return@launch
            val current = UnlockTask(UUID.randomUUID().toString(), source, Puzzle.create(source.item), System.currentTimeMillis(), SystemClock.elapsedRealtime())
            task.value = current
            val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return@launch
            val displayContext = createDisplayContext(display)
            val windowContext = if (Build.VERSION.SDK_INT >= 30) displayContext.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null) else displayContext
            val panel = UnlockOverlay(windowContext, ::dismiss)
            overlay = panel
            try {
                panel.show {
                    val value by task.collectAsStateWithLifecycle()
                    val prefs by settings.collectAsStateWithLifecycle()
                    SentenceTheme(prefs) {
                        value?.let { UnlockTaskScreen(it, { change -> edit(it.id, change) }, ::dismiss, { save(it.id) }) }
                    }
                }
                lastExercise = source.id
                safetyJob = scope.launch {
                    // Poll only while a question is visible; no wake locks or idle-time polling.
                    while (isActive) {
                        delay(500)
                        if (!safeToShow()) { dismiss(); break }
                    }
                }
            } catch (_: RuntimeException) {
                dismiss()
                stopSelf()
            }
        }
    }

    private fun edit(id: String, change: (Puzzle) -> Puzzle) {
        val before = task.value?.takeIf { it.id == id && !it.puzzle.locked } ?: return
        val next = change(before.puzzle)
        val complete = shouldGrade(before.puzzle, next, instant = true)
        val timed = next.copy(elapsedMillis = (SystemClock.elapsedRealtime() - before.startedElapsed).coerceAtLeast(0))
        task.value = before.copy(puzzle = if (complete) timed.copy(graded = true, undo = emptyList(), focused = null) else timed)
        if (complete) save(id)
    }

    private fun save(id: String) {
        val value = task.value?.takeIf { it.id == id && it.puzzle.graded && !it.saving && !it.saved } ?: return
        task.value = value.copy(saving = true, saveFailed = false)
        scope.launch {
            val saved = try {
                // Closing the overlay or turning monitoring off must not cancel a completed answer's transaction.
                withContext(NonCancellable) {
                    repository.recordUnlockPractice(unlockPracticeSession(value.id, value.source.id, value.puzzle, value.startedAt), System.currentTimeMillis())
                }
                true
            } catch (_: Exception) { false }
            task.update { current -> if (current?.id == id) current.copy(saving = false, saved = saved, saveFailed = !saved) else current }
        }
    }

    private fun dismiss() {
        safetyJob?.cancel()
        safetyJob = null
        showJob?.cancel()
        showJob = null
        overlay?.close()
        overlay = null
        task.value = null
    }

    override fun onDestroy() {
        stopping = true
        if (registered) { unregisterReceiver(screenEvents); registered = false }
        dismiss()
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        UnlockMonitorStatus.update(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 7101
        private const val ACTION_STOP = "org.sentencelab.unlock.STOP"
        private const val ACTION_PREVIEW = "org.sentencelab.unlock.PREVIEW"

        fun start(context: Context, preview: Boolean = false) {
            ContextCompat.startForegroundService(context, Intent(context, UnlockPracticeService::class.java).apply {
                if (preview) action = ACTION_PREVIEW
            })
        }
    }
}
