package org.sentencelab.unlock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.sentencelab.storage.PreferenceStore

@AndroidEntryPoint
class UnlockRestartReceiver : BroadcastReceiver() {
    @Inject lateinit var preferences: PreferenceStore

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(8_000) {
                    if (preferences.settings.first().unlockPractice && UnlockPermissions.ready(context)) UnlockPracticeService.start(context)
                }
            } catch (_: Exception) {
                // OEM/background-start restrictions can require reopening the app. Never crash boot.
            } finally { pending.finish() }
        }
    }
}
