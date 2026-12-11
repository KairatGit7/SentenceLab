package org.sentencelab.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.sentencelab.LabState
import org.sentencelab.LabViewModel
import org.sentencelab.Notice
import org.sentencelab.R
import org.sentencelab.unlock.UnlockBackgroundSettings
import org.sentencelab.unlock.UnlockMonitorStatus
import org.sentencelab.unlock.UnlockPermissions

@Composable
fun UnlockSettingsCard(state: LabState, model: LabViewModel) {
    val context = LocalContext.current
    var setup by rememberSaveable { mutableStateOf(false) }
    var overlays by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var notifications by remember { mutableStateOf(UnlockPermissions.notificationsAllowed(context)) }
    var batteryUnrestricted by remember { mutableStateOf(UnlockBackgroundSettings.batteryUnrestricted(context)) }
    val running by UnlockMonitorStatus.running.collectAsStateWithLifecycle()
    fun refresh() {
        overlays = Settings.canDrawOverlays(context)
        notifications = UnlockPermissions.notificationsAllowed(context)
        batteryUnrestricted = UnlockBackgroundSettings.batteryUnrestricted(context)
    }
    LifecycleResumeEffect(Unit) {
        UnlockPermissions.createChannel(context)
        refresh()
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }
    fun openSettings(intents: List<Intent>) {
        if (!UnlockBackgroundSettings.open(intents) { settings.launch(it) }) model.notice(Notice(R.string.unlock_settings_unavailable))
    }
    fun open(intent: Intent) = openSettings(listOf(intent))
    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            open(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, UnlockPermissions.CHANNEL)
            })
        }
    }
    Section(stringResource(R.string.unlock_practice))
    LabCard(Modifier.testTag("unlockSettings")) {
        Text(stringResource(R.string.unlock_intro))
        Toggle(R.string.unlock_enable, state.preferences.unlockPractice) {
            if (it) setup = true else model.unlockPractice(false)
        }
        if (state.preferences.unlockPractice) {
            Text(stringResource(if (running && overlays && notifications) R.string.unlock_running else R.string.unlock_paused))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { if (overlays && notifications) model.resumeUnlockPractice() else setup = true }) {
                    Text(stringResource(R.string.unlock_resume))
                }
                OutlinedButton(onClick = { model.resumeUnlockPractice(preview = true) }, enabled = running && overlays && notifications,
                    modifier = Modifier.testTag("unlockPreview")) { Text(stringResource(R.string.unlock_preview)) }
            }
        }
        Text(stringResource(R.string.unlock_limitations), style = MaterialTheme.typography.bodySmall)
        UnlockBackgroundHelp(batteryUnrestricted, open = ::openSettings)
    }
    if (setup) AlertDialog(
        onDismissRequest = { setup = false },
        title = { Text(stringResource(R.string.unlock_practice)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.unlock_consent))
                Text(stringResource(if (overlays) R.string.unlock_overlay_allowed else R.string.unlock_overlay_needed))
                if (!overlays) OutlinedButton(onClick = {
                    open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()))
                }) { Text(stringResource(R.string.unlock_allow_overlay)) }
                Text(stringResource(if (notifications) R.string.unlock_notifications_allowed else R.string.unlock_notifications_needed))
                if (!notifications) OutlinedButton(onClick = ::requestNotifications) { Text(stringResource(R.string.unlock_allow_notifications)) }
                UnlockBackgroundHelp(batteryUnrestricted, open = ::openSettings)
                Text(stringResource(R.string.unlock_limitations), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { setup = false; model.unlockPractice(true) }, enabled = overlays && notifications,
                modifier = Modifier.testTag("unlockEnableConfirm")) { Text(stringResource(R.string.unlock_enable)) }
        },
        dismissButton = { TextButton(onClick = { setup = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun UnlockBackgroundHelp(
    batteryUnrestricted: Boolean,
    huawei: Boolean = UnlockBackgroundSettings.isHuawei(),
    open: (List<Intent>) -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("unlockBackgroundHelp")) {
        Text(stringResource(R.string.unlock_background_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.unlock_background_help), style = MaterialTheme.typography.bodySmall)
        if (huawei) {
            Text(stringResource(R.string.unlock_huawei_help), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { open(UnlockBackgroundSettings.appLaunch(context)) },
                modifier = Modifier.testTag("unlockAppLaunch")) { Text(stringResource(R.string.unlock_app_launch)) }
        }
        Text(stringResource(if (batteryUnrestricted) R.string.unlock_battery_unrestricted else R.string.unlock_battery_optimized),
            style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { open(UnlockBackgroundSettings.batteryOptimization(context)) },
            modifier = Modifier.testTag("unlockBatterySettings")) { Text(stringResource(R.string.unlock_battery_settings)) }
    }
}
