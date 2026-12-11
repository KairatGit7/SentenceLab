package org.sentencelab.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.net.toUri
import org.sentencelab.LabState
import org.sentencelab.LabViewModel
import org.sentencelab.R
import org.sentencelab.ai.*
import org.sentencelab.domain.*

@Composable
fun ChatGptSettingsCard(state: LabState, model: LabViewModel) {
    val account = state.chatGpt
    val context = LocalContext.current
    var reset by remember { mutableStateOf(false) }
    fun signIn(id: String?) = model.chatGptSignIn(id) { uri ->
        try { context.startActivity(Intent(Intent.ACTION_VIEW, uri.toString().toUri())) }
        catch (_: ActivityNotFoundException) { throw AiException(AiFailure.SIGN_IN) }
    }
    Section(stringResource(R.string.chatgpt_title))
    LabCard(Modifier.testTag("chatGptSettings")) {
        Text(stringResource(R.string.chatgpt_intro))
        if (account.accounts.isNotEmpty()) {
            Text(account.accounts.firstOrNull { it.id == account.active }?.label.orEmpty(), style = MaterialTheme.typography.titleSmall)
        }
        if (account.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.chatgpt_connecting))
            TextButton(onClick = model::cancelChatGptSignIn) { Text(stringResource(R.string.cancel)) }
        } else {
            if (account.accounts.isNotEmpty()) Choice(stringResource(R.string.chatgpt_account), account.active.orEmpty(),
                account.accounts.map { it.id to it.label }) { model.selectChatGpt(it) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { signIn(account.active) }, enabled = account.loaded,
                    modifier = Modifier.testTag("chatGptSignIn")) { Text(stringResource(R.string.chatgpt_continue)) }
                if (account.accounts.isNotEmpty()) TextButton(onClick = { signIn(null) }, enabled = account.accounts.size < 8) {
                    Text(stringResource(R.string.chatgpt_add_account))
                }
                if (account.connected) TextButton(onClick = model::signOutChatGpt) { Text(stringResource(R.string.chatgpt_sign_out)) }
            }
            if (account.connected) {
                Text(stringResource(if (account.planEnabled) R.string.chatgpt_using_plan else R.string.chatgpt_permission_missing))
                if (account.models.isNotEmpty()) Choice(stringResource(R.string.ai_model), account.model,
                    account.models.map { it.id to it.name }) { model.configureChatGpt(model = it) }
                else if (account.model.isNotEmpty()) Text(stringResource(R.string.chatgpt_selected_model, account.model))
                OutlinedButton(onClick = model::refreshChatGptModels, enabled = account.planEnabled,
                    modifier = Modifier.testTag("chatGptModels")) { Text(stringResource(R.string.chatgpt_refresh_models)) }
            }
            Choice(stringResource(R.string.ai_language), account.language.name, ReviewLanguage.entries.map { it.name to it.label }) {
                model.configureChatGpt(language = ReviewLanguage.valueOf(it))
            }
        }
        account.error?.let { Text(stringResource(chatGptFailureMessage(it)), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("chatGptError")) }
        if (account.error == AiFailure.STORAGE) TextButton(onClick = { reset = true }) { Text(stringResource(R.string.chatgpt_reset)) }
        if (account.revocationUnconfirmed) Text(stringResource(R.string.chatgpt_revoke_unconfirmed), color = MaterialTheme.colorScheme.error)
        ChatGptUsageLink()
        Text(stringResource(R.string.chatgpt_privacy), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { model.openTutor() }, enabled = canUseAiTutor(state.session), modifier = Modifier.testTag("openTutor")) {
            Text(stringResource(R.string.tutor_open))
        }
    }
    if (reset) AlertDialog(onDismissRequest = { reset = false },
        title = { Text(stringResource(R.string.chatgpt_reset)) },
        text = { Text(stringResource(R.string.chatgpt_reset_help)) },
        confirmButton = { TextButton(onClick = { reset = false; model.resetChatGptStorage() }) { Text(stringResource(R.string.chatgpt_reset)) } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun ChatGptUsageLink() {
    val context = LocalContext.current
    var unavailable by remember { mutableStateOf(false) }
    TextButton(onClick = {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, "https://chatgpt.com/settings/usage".toUri())) }
        catch (_: ActivityNotFoundException) { unavailable = true }
    }) { Text(stringResource(R.string.chatgpt_manage_usage)) }
    if (unavailable) Text(stringResource(R.string.ai_no_app), color = MaterialTheme.colorScheme.error)
}

@Composable
fun ChatGptWelcome(state: LabState, model: LabViewModel) {
    if (state.chatGpt.welcome) AlertDialog(
        onDismissRequest = model::dismissChatGptWelcome,
        title = { Text(stringResource(R.string.chatgpt_welcome)) },
        text = { Column { Text(stringResource(R.string.chatgpt_welcome_help)); ChatGptUsageLink() } },
        confirmButton = { TextButton(onClick = model::dismissChatGptWelcome) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
fun TutorDialog(state: LabState, model: LabViewModel) {
    val tutor = state.tutor
    if (!tutor.visible) return
    var connection by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(tutor.messages.size, tutor.sending) { scroll.animateScrollTo(scroll.maxValue) }
    Dialog(onDismissRequest = model::closeTutor,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(Modifier.fillMaxSize().testTag("tutorChat")) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = model::closeTutor) { Text(stringResource(R.string.tutor_close)) }
                    TextButton(onClick = model::newTutorChat) { Text(stringResource(R.string.tutor_new)) }
                }
                Text(stringResource(R.string.tutor_title), Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.tutor_intro), style = MaterialTheme.typography.bodySmall)
                    Text(state.chatGpt.accounts.firstOrNull { it.id == state.chatGpt.active }?.label.orEmpty())
                    OutlinedButton(onClick = { connection = true }) { Text(stringResource(R.string.tutor_connection)) }
                    if (tutor.context.isNotEmpty()) {
                        Text(stringResource(R.string.tutor_attached), style = MaterialTheme.typography.titleSmall)
                        SelectionContainer { Text(tutor.context, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("tutorContext")) }
                    }
                    tutor.messages.forEach { message ->
                        LabCard(color = if (message.role == "user") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                            Text(stringResource(if (message.role == "user") R.string.tutor_you else R.string.tutor_assistant), style = MaterialTheme.typography.labelLarge)
                            SelectionContainer { Text(message.text) }
                        }
                    }
                    if (tutor.sending) {
                        Text(tutor.draft)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        TextButton(onClick = model::cancelTutor) { Text(stringResource(R.string.cancel)) }
                    }
                    tutor.error?.let {
                        Text(stringResource(chatGptFailureMessage(it)), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("tutorError"))
                        if (it == AiFailure.TOO_LARGE) Text(stringResource(R.string.tutor_full))
                    }
                }
                HorizontalDivider()
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(if (state.chatGpt.connected && state.chatGpt.planEnabled) R.string.chatgpt_using_plan else R.string.chatgpt_permission_missing), style = MaterialTheme.typography.labelMedium)
                    Text(stringResource(R.string.tutor_send_notice), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(tutor.draft, model::tutorDraft, label = { Text(stringResource(R.string.tutor_message)) },
                            enabled = !tutor.sending, maxLines = 3, modifier = Modifier.weight(1f).testTag("tutorInput"))
                        Button(onClick = model::sendTutor, enabled = tutor.draft.isNotBlank() && !tutor.sending && state.aiActive == null &&
                            state.chatGpt.connected && state.chatGpt.planEnabled && state.chatGpt.model.isNotBlank() && !state.chatGpt.busy && canUseAiTutor(state.session),
                            modifier = Modifier.testTag("tutorSend")) { Text(stringResource(R.string.tutor_send)) }
                    }
                    ChatGptUsageLink()
                }
            }
        }
    }
    if (connection) AlertDialog(
        onDismissRequest = { connection = false },
        title = { Text(stringResource(R.string.tutor_connection)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { ChatGptSettingsCard(state, model) } },
        confirmButton = { TextButton(onClick = { connection = false }) { Text(stringResource(R.string.ok)) } },
    )
}

internal fun chatGptFailureMessage(failure: AiFailure): Int = when (failure) {
    AiFailure.STORAGE -> R.string.chatgpt_error_storage
    AiFailure.CONFIGURATION -> R.string.chatgpt_error_configuration
    AiFailure.HTTP -> R.string.chatgpt_error_request
    AiFailure.RESPONSE -> R.string.chatgpt_error_response
    AiFailure.CREDENTIALS -> R.string.chatgpt_error_reauthenticate
    else -> aiFailureMessage(failure)
}
