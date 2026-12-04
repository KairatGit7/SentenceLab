package org.sentencelab.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.sentencelab.ExportKind
import org.sentencelab.LabState
import org.sentencelab.LabViewModel
import org.sentencelab.Notice
import org.sentencelab.R
import org.sentencelab.domain.*

@Composable
fun LibraryScreen(
    state: LabState,
    model: LabViewModel,
    start: (PracticeOptions, String?, String?) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedPack by rememberSaveable { mutableStateOf<String?>(null) }
    var level by rememberSaveable { mutableStateOf<Level?>(null) }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var missedOnly by rememberSaveable { mutableStateOf(false) }
    var paste by rememberSaveable { mutableStateOf(false) }
    var generate by rememberSaveable { mutableStateOf(false) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(OpenDocument()) { if (it != null) model.importFile(it) }
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) {
        if (it != null) model.export(it, ExportKind.PACK, exportId)
    }
    val missed = remember(state.reviews) { state.reviews.mapTo(mutableSetOf()) { it.exerciseId } }
    val choices = remember(state.catalog, query, selectedPack, level, state.bookmarks, savedOnly, missedOnly, missed) {
        state.catalog.filter {
            (selectedPack == null || it.packId == selectedPack) &&
                (level == null || it.item.sentencelab.level == level) &&
                (!savedOnly || it.id in state.bookmarks) &&
                (!missedOnly || it.id in missed) &&
                (it.item.prompt.contains(query.trim(), ignoreCase = true) ||
                    it.item.sentencelab.tags.any { tag -> tag.contains(query.trim(), ignoreCase = true) })
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 740.dp).fillMaxSize().testTag("libraryList"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Heading(stringResource(R.string.nav_library), stringResource(R.string.library_intro))
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                        Text(stringResource(R.string.import_json))
                    }
                    OutlinedButton(onClick = { paste = true }) { Text(stringResource(R.string.paste_json)) }
                    OutlinedButton(onClick = { generate = true }) { Text(stringResource(R.string.generate_prompt)) }
                }
            }
            item {
                LabCard {
                    Choice(stringResource(R.string.question_packs), selectedPack ?: "",
                        listOf("" to stringResource(R.string.all_packs)) + state.packs.map { it.id to it.title }) {
                        selectedPack = it.ifEmpty { null }
                    }
                    if (selectedPack != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val packId = selectedPack
                            OutlinedButton(onClick = {
                                val mode = if (state.catalog.any { it.packId == packId && it.item.sentencelab.format == Format.WORDS }) {
                                    Mode.QUICK
                                } else Mode.PHRASES
                                start(PracticeOptions(mode = mode, length = 10, level = level), packId, null)
                            }) { Text(stringResource(R.string.practice_pack)) }
                            if (choices.count { it.item.sentencelab.format == Format.WORDS } >= 10) {
                                OutlinedButton(onClick = { start(PracticeOptions(mode = Mode.EXAM, level = level), packId, null) }) {
                                    Text(stringResource(R.string.exam))
                                }
                            }
                            TextButton(onClick = { exportId = packId; export.launch("sentencelab-pack.json") }) {
                                Text(stringResource(R.string.export_pack))
                            }
                        }
                    }
                    OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                        label = { Text(stringResource(R.string.search)) }, modifier = Modifier.fillMaxWidth())
                    LevelOptions(level) { level = it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(savedOnly, { savedOnly = !savedOnly }, label = { Text(stringResource(R.string.bookmarks)) })
                        FilterChip(missedOnly, { missedOnly = !missedOnly }, label = { Text(stringResource(R.string.missed_exercises)) })
                    }
                }
            }
            if (choices.isEmpty()) item { Text(stringResource(R.string.no_matching)) }
            items(choices, key = { it.id }) { source ->
                val item = source.item
                ElevatedCard(
                    onClick = {
                        start(PracticeOptions(mode = if (item.sentencelab.format == Format.PHRASES) Mode.PHRASES else Mode.QUICK,
                            length = 1), source.packId, source.id)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.prompt, style = MaterialTheme.typography.titleMedium)
                            val tags = item.sentencelab.tags.take(2).map { topicName(it) }
                            val meta = listOfNotNull(item.sentencelab.level?.name,
                                if (item.sentencelab.format == Format.PHRASES) stringResource(R.string.phrase_mode) else null) + tags
                            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val saved = source.id in state.bookmarks
                        val description = stringResource(if (saved) R.string.unbookmark else R.string.bookmark)
                        IconButton(onClick = { model.bookmark(source.id) }, modifier = Modifier.semantics {
                            contentDescription = description
                        }) { LabIcon(Mark.BOOKMARK, color = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline) }
                    }
                }
            }
        }
    }
    if (paste) PasteDialog({ paste = false }) { model.importText(it); paste = false }
    if (generate) GeneratorDialog({ generate = false }) { model.notice(Notice(R.string.prompt_copied)); generate = false }
}

@Composable
private fun PasteDialog(close: () -> Unit, import: (String) -> Unit) {
    val context = LocalContext.current
    var json by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.paste_json)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                    json = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
                }) { Text(stringResource(R.string.paste_clipboard)) }
                OutlinedTextField(value = json, onValueChange = { json = it }, label = { Text(stringResource(R.string.json_text)) },
                    minLines = 4, maxLines = 7, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { import(json) }, enabled = json.isNotBlank()) { Text(stringResource(R.string.import_json)) } },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun GeneratorDialog(close: () -> Unit, copied: () -> Unit) {
    var count by rememberSaveable { mutableIntStateOf(10) }
    var level by rememberSaveable { mutableStateOf(Level.B2) }
    var selected by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val context = LocalContext.current
    val clipLabel = stringResource(R.string.generate_prompt)
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.generate_prompt)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(stringResource(R.string.generator_detail))
                Text(stringResource(R.string.question_count, count), style = MaterialTheme.typography.titleMedium)
                CountSlider(count, 1..30) { count = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Level.entries.forEach { choice -> FilterChip(choice == level, { level = choice }, label = { Text(choice.name) }) }
                }
                TopicOptions(grammarTopics, selected.toSet()) {
                    selected = if (it in selected) selected - it else selected + it
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val request = GenerationRequest(count, level, selected.toSet())
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(clipLabel, generationPrompt(request)))
                copied()
            }) { Text(stringResource(R.string.copy_prompt)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun SettingsScreen(state: LabState, model: LabViewModel) {
    val prefs = state.preferences
    val context = LocalContext.current
    var showLicense by rememberSaveable { mutableStateOf(false) }
    var exportKind by rememberSaveable { mutableStateOf(ExportKind.BACKUP) }
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) {
        if (it != null) model.export(it, exportKind)
    }
    val load = rememberLauncherForActivityResult(OpenDocument()) { if (it != null) model.importFile(it, restore = true) }
    val system = stringResource(R.string.system)
    StudyColumn {
        Heading(stringResource(R.string.nav_settings))
        Section(stringResource(R.string.appearance))
        LabCard {
            Choice(stringResource(R.string.theme), prefs.theme,
                listOf("system" to system, "light" to stringResource(R.string.light), "dark" to stringResource(R.string.dark))) {
                model.settings { current -> current.copy(theme = it) }
            }
            Toggle(R.string.dynamic_colors, prefs.dynamic) { enabled -> model.settings { it.copy(dynamic = enabled) } }
        }
        Section(stringResource(R.string.languages))
        LabCard {
            Choice(stringResource(R.string.app_language), prefs.language,
                listOf("system" to system, "en" to "English", "ru" to "Русский", "kk" to "Қазақша")) {
                model.settings { current -> current.copy(language = it) }
            }
            Choice(stringResource(R.string.explanation_language), prefs.explanations,
                listOf("system" to system, "en" to "English", "ru" to "Русский")) {
                model.settings { current -> current.copy(explanations = it) }
            }
            Choice(stringResource(R.string.translations), prefs.translation,
                listOf("after" to stringResource(R.string.after_answer), "always" to stringResource(R.string.always),
                    "never" to stringResource(R.string.never))) { value -> model.settings { it.copy(translation = value) } }
        }
        Section(stringResource(R.string.study_preferences))
        LabCard {
            Toggle(R.string.haptics, prefs.haptic) { enabled -> model.settings { it.copy(haptic = enabled) } }
            Toggle(R.string.auto_advance, prefs.advance) { enabled -> model.settings { it.copy(advance = enabled) } }
            Choice(stringResource(R.string.daily_goal), prefs.goal.toString(),
                listOf(5, 10, 15, 20, 30, 50).map { it.toString() to pluralCount(it) }) {
                model.settings { current -> current.copy(goal = it.toInt()) }
            }
        }
        Section(stringResource(R.string.local_data))
        LabCard {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportKind = ExportKind.BACKUP; save.launch("sentencelab-backup.json") }) {
                    Text(stringResource(R.string.create_backup))
                }
                OutlinedButton(onClick = { load.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                    Text(stringResource(R.string.restore_backup))
                }
                OutlinedButton(onClick = { exportKind = ExportKind.PROGRESS; save.launch("sentencelab-progress.json") }) {
                    Text(stringResource(R.string.export_progress))
                }
            }
        }
        Text(stringResource(R.string.privacy))
        Text(stringResource(R.string.disclaimer), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { showLicense = true }) { Text(stringResource(R.string.license_notices)) }
    }
    if (showLicense) {
        val license = remember(context) { context.assets.open("notices/upstream-mit.txt").bufferedReader().use { it.readText() } }
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text(stringResource(R.string.license_notices)) },
            text = { Text(license, Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text(stringResource(R.string.ok)) } },
        )
    }
}

@Composable
private fun pluralCount(count: Int) = androidx.compose.ui.res.pluralStringResource(R.plurals.answers_count, count, count)

@Composable
fun Choice(label: String, value: String, choices: List<Pair<String, String>>, choose: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text(choices.firstOrNull { it.first == value }?.second ?: value) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                choices.forEach { (id, text) ->
                    DropdownMenuItem(text = { Text(text) }, onClick = { expanded = false; choose(id) })
                }
            }
        }
    }
}

fun Modifier.toggleLabel(label: String): Modifier = semantics { contentDescription = label }
