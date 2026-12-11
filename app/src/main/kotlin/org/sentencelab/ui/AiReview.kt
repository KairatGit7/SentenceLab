package org.sentencelab.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import org.sentencelab.LabState
import org.sentencelab.LabViewModel
import org.sentencelab.Notice
import org.sentencelab.R
import org.sentencelab.Ticket
import org.sentencelab.ai.*
import org.sentencelab.domain.*

@Composable
fun AiSettingsCard(state: LabState, model: LabViewModel) {
    ChatGptSettingsCard(state, model)
    var configure by remember { mutableStateOf(false) }
    val settings = state.aiSettings
    Section(stringResource(R.string.ai_tutor))
    LabCard {
        Text(stringResource(R.string.ai_settings_intro))
        if (settings.configuration.saved) Text(
            stringResource(R.string.ai_connection_summary, settings.configuration.host, settings.configuration.model),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(stringResource(R.string.ai_account_note), style = MaterialTheme.typography.bodySmall)
        settings.error?.let { Text(stringResource(aiFailureMessage(it)), color = MaterialTheme.colorScheme.error) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { configure = true }, enabled = settings.loaded && !settings.saving,
                modifier = Modifier.testTag("aiConfigure")) { Text(stringResource(R.string.ai_configure)) }
            if (settings.configuration.saved || settings.error == AiFailure.STORAGE) {
                TextButton(onClick = model::disconnectAi, enabled = !settings.saving) {
                    Text(stringResource(R.string.ai_disconnect))
                }
            }
        }
    }
    if (configure) AiSettingsDialog(state, model) { configure = false }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun AiSettingsDialog(state: LabState, model: LabViewModel, close: () -> Unit) {
    val settings = state.aiSettings
    val saved = settings.configuration
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var modelId by remember { mutableStateOf(saved.model) }
    var language by remember { mutableStateOf(saved.language) }
    // Deliberately not saveable: the token must not enter saved instance state or backups.
    val keyState = remember { TextFieldState() }
    val key = keyState.text.toString()
    var removeKey by remember { mutableStateOf(false) }
    val configuration = AiConfiguration(baseUrl, modelId, language)
    val valid = runCatching { AiProtocol.validate(configuration, key) }.isSuccess
    AlertDialog(
        onDismissRequest = { if (!settings.saving) close() },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(stringResource(R.string.ai_configure)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.ai_api_help))
                OutlinedTextField(baseUrl, { baseUrl = it }, label = { Text(stringResource(R.string.ai_base_url)) },
                    singleLine = true, enabled = !settings.saving, modifier = Modifier.fillMaxWidth().testTag("aiBaseUrl"),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri))
                OutlinedTextField(modelId, { modelId = it }, label = { Text(stringResource(R.string.ai_model)) },
                    singleLine = true, enabled = !settings.saving, modifier = Modifier.fillMaxWidth().testTag("aiModel"),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
                SecureTextField(keyState,
                    label = { Text(stringResource(if (saved.hasKey) R.string.ai_replace_key else R.string.ai_key)) },
                    enabled = !settings.saving, modifier = Modifier.fillMaxWidth().testTag("aiKey"),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password))
                if (saved.hasKey) {
                    Text(stringResource(R.string.ai_key_saved), style = MaterialTheme.typography.bodySmall)
                    FilterChip(removeKey && key.isBlank(), {
                        removeKey = !removeKey
                        keyState.edit { replace(0, length, "") }
                    }, enabled = !settings.saving,
                        label = { Text(stringResource(R.string.ai_remove_key)) })
                }
                Text(stringResource(R.string.ai_key_privacy), style = MaterialTheme.typography.bodySmall)
                Choice(stringResource(R.string.ai_language), language.name, ReviewLanguage.entries.map { it.name to it.label }) {
                    if (!settings.saving) language = ReviewLanguage.valueOf(it)
                }
                settings.error?.let { Text(stringResource(aiFailureMessage(it)), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                model.saveAiSettings(configuration, key.takeIf { it.isNotBlank() }, removeKey && key.isBlank()) {
                    keyState.edit { replace(0, length, "") }
                    close()
                }
            }, enabled = valid && !settings.saving, modifier = Modifier.testTag("aiSave")) {
                Text(stringResource(R.string.ai_save))
            }
        },
        dismissButton = { TextButton(onClick = close, enabled = !settings.saving) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun AiReviewCard(item: Exercise, result: Evaluation, ticket: Ticket, state: LabState, model: LabViewModel) {
    if (result.outcome == Outcome.CORRECT) return
    var configure by remember(ticket) { mutableStateOf(false) }
    var consent by remember(ticket) { mutableStateOf(false) }
    var account by remember(ticket) { mutableStateOf(false) }
    var chatGptSetup by remember(ticket) { mutableStateOf(false) }
    var useChatGpt by remember(ticket) { mutableStateOf(false) }
    val configuration = state.aiSettings.configuration
    val review = state.aiReviews[ticket]
    val loading = state.aiActive == ticket
    val data = remember(item, result) { AiReviewPrompt.data(item, result) }
    val prompt = remember(item, result, configuration.language) { AiReviewPrompt.forSharing(item, result, configuration.language) }
    val tooLarge = prompt.toByteArray().size > AiProtocol.MAX_PROMPT_BYTES
    LabCard(Modifier.testTag("aiReview")) {
        Text(stringResource(R.string.ai_tutor), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.ai_review_intro), style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                useChatGpt = true
                if (state.chatGpt.connected && state.chatGpt.planEnabled && state.chatGpt.model.isNotBlank()) consent = true else chatGptSetup = true
            }, enabled = state.aiActive == null && !state.tutor.sending && !state.chatGpt.busy && !tooLarge,
                modifier = Modifier.testTag("aiAskChatGpt")) { Text(stringResource(R.string.chatgpt_explain)) }
            OutlinedButton(onClick = { useChatGpt = false; if (configuration.saved) consent = true else configure = true },
                enabled = state.aiSettings.loaded && !state.aiSettings.saving && state.aiActive == null && !state.tutor.sending && !tooLarge,
                modifier = Modifier.testTag("aiAsk")) { Text(stringResource(R.string.ai_ask)) }
            TextButton(onClick = { account = true }, enabled = !tooLarge, modifier = Modifier.testTag("aiAccount")) {
                Text(stringResource(R.string.ai_use_account))
            }
            TextButton(onClick = { model.openTutor(ticket) }, enabled = !tooLarge, modifier = Modifier.testTag("aiDiscuss")) {
                Text(stringResource(R.string.tutor_discuss))
            }
        }
        if (tooLarge) Text(stringResource(R.string.ai_error_size), color = MaterialTheme.colorScheme.error)
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.ai_loading))
            TextButton(onClick = model::cancelAiReview) { Text(stringResource(R.string.cancel)) }
        }
        review?.error?.let {
            Text(stringResource(if (review.chatGpt) chatGptFailureMessage(it) else aiFailureMessage(it)), color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (!review?.text.isNullOrEmpty()) {
            Text(stringResource(R.string.ai_generated_notice), style = MaterialTheme.typography.labelMedium)
            SelectionContainer {
                Text(review.text, modifier = Modifier.testTag("aiExplanation").semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
    if (configure) AiSettingsDialog(state, model) { configure = false }
    if (chatGptSetup) AlertDialog(
        onDismissRequest = { chatGptSetup = false },
        title = { Text(stringResource(R.string.chatgpt_title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { ChatGptSettingsCard(state, model) } },
        confirmButton = { TextButton(onClick = { chatGptSetup = false }) { Text(stringResource(R.string.ok)) } },
    )
    if (consent) {
        AlertDialog(
            onDismissRequest = { consent = false },
            title = { Text(stringResource(R.string.ai_send_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (useChatGpt) {
                        Text(stringResource(R.string.chatgpt_review_consent, state.chatGpt.model))
                        Text(state.chatGpt.accounts.firstOrNull { it.id == state.chatGpt.active }?.label.orEmpty())
                        ChatGptUsageLink()
                    } else {
                        Text(stringResource(R.string.ai_send_consent, configuration.host, configuration.model))
                        Text(configuration.baseUrl, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(stringResource(R.string.ai_data_preview), style = MaterialTheme.typography.titleSmall)
                    SelectionContainer(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        Text(data, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { consent = false; model.requestAiReview(ticket, useChatGpt) }, modifier = Modifier.testTag("aiSend")) {
                    Text(stringResource(R.string.ai_send))
                }
            },
            dismissButton = { TextButton(onClick = { consent = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (account) AiAccountDialog(item, result, configuration.language, model) { account = false }
}

@Composable
private fun AiAccountDialog(item: Exercise, result: Evaluation, initialLanguage: ReviewLanguage, model: LabViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.ai_use_account)
    var language by remember { mutableStateOf(initialLanguage) }
    val prompt = remember(item, result, language) { AiReviewPrompt.forSharing(item, result, language) }
    fun open(intent: Intent) {
        try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {
            model.notice(Notice(R.string.ai_no_app))
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.ai_use_account)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.ai_account_help))
                Choice(stringResource(R.string.ai_language), language.name, ReviewLanguage.entries.map { it.name to it.label }) {
                    language = ReviewLanguage.valueOf(it)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SentenceLab review", prompt))
                        model.notice(Notice(R.string.prompt_copied))
                    }, modifier = Modifier.testTag("aiCopyPrompt")) { Text(stringResource(R.string.copy_prompt)) }
                    OutlinedButton(onClick = {
                        open(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, prompt)
                        }, shareTitle))
                    }) { Text(stringResource(R.string.ai_share_prompt)) }
                    TextButton(onClick = { open(Intent(Intent.ACTION_VIEW, "https://chatgpt.com/".toUri())) }) {
                        Text(stringResource(R.string.ai_open_chatgpt))
                    }
                    TextButton(onClick = { open(Intent(Intent.ACTION_VIEW, "https://claude.ai/".toUri())) }) {
                        Text(stringResource(R.string.ai_open_claude))
                    }
                }
                Text(stringResource(R.string.ai_data_preview), style = MaterialTheme.typography.titleSmall)
                SelectionContainer(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    Text(prompt, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.ok)) } },
    )
}

@StringRes
internal fun aiFailureMessage(failure: AiFailure): Int = when (failure) {
    AiFailure.CONFIGURATION -> R.string.ai_error_configuration
    AiFailure.KEY_DESTINATION -> R.string.ai_error_destination
    AiFailure.CREDENTIALS -> R.string.ai_error_credentials
    AiFailure.RATE_LIMIT -> R.string.ai_error_rate_limit
    AiFailure.SERVER -> R.string.ai_error_server
    AiFailure.HTTP -> R.string.ai_error_http
    AiFailure.NETWORK -> R.string.ai_error_network
    AiFailure.RESPONSE -> R.string.ai_error_response
    AiFailure.TOO_LARGE -> R.string.ai_error_size
    AiFailure.STORAGE -> R.string.ai_error_storage
    AiFailure.SIGN_IN -> R.string.chatgpt_error_sign_in
    AiFailure.REAUTHENTICATE -> R.string.chatgpt_error_reauthenticate
    AiFailure.PLAN_PERMISSION -> R.string.chatgpt_error_permission
    AiFailure.PLAN_LIMIT -> R.string.chatgpt_error_limit
    AiFailure.PLAN_UNAVAILABLE -> R.string.chatgpt_error_unavailable
}
