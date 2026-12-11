package org.sentencelab.unlock

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri

/** Optional, user-opened settings. OEM background access cannot be granted or verified by the app. */
object UnlockBackgroundSettings {
    fun isHuawei(manufacturer: String = Build.MANUFACTURER) = manufacturer.equals("huawei", ignoreCase = true)

    fun batteryUnrestricted(context: Context) =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    fun appLaunch(context: Context) = listOf(
        Intent().setComponent(ComponentName("com.huawei.systemmanager",
            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
        Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
        appDetails(context),
        Intent(Settings.ACTION_SETTINGS),
    )

    fun batteryOptimization(context: Context) = listOf(
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        appDetails(context),
        Intent(Settings.ACTION_SETTINGS),
    )

    private fun appDetails(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())

    // Some firmware versions remove or protect the vendor screen. Try public settings instead.
    fun open(intents: List<Intent>, launch: (Intent) -> Unit): Boolean {
        for (intent in intents) {
            try {
                launch(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Try the next supported settings screen.
            } catch (_: SecurityException) {
                // A vendor settings activity may not be exported.
            }
        }
        return false
    }
}
