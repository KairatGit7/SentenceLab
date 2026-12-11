package org.sentencelab.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.sentencelab.LabState
import org.sentencelab.LabViewModel
import org.sentencelab.R
import org.sentencelab.Ticket
import org.sentencelab.domain.*

@Composable
fun PracticeScreen(state: LabState, model: LabViewModel, back: () -> Unit, progress: () -> Unit) {
    val draft = state.session
    if (draft == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TextButton(onClick = back) { Text(stringResource(R.string.back)) }
        }
        return
    }
    if (draft.closed) {
        SessionResults(state, draft, model) { model.dismissResults(); progress() }
        return
    }
    val ticket = Ticket.of(draft)
    val source = state.catalog.firstOrNull { it.id == draft.current.exerciseId } ?: return
    val item = source.item
    val puzzle = draft.current.puzzle
    val exam = draft.options.mode == Mode.EXAM
    val evaluation = remember(item, puzzle.slots, puzzle.graded, exam) {
        if (!exam && puzzle.graded) SentenceEngine.evaluate(item, puzzle.slots) else null
    }
    val correct = evaluation?.outcome == Outcome.CORRECT
    val haptic = LocalHapticFeedback.current
    val scroller = key(draft.id, draft.index) { rememberScrollState() }
    val feedbackAnchor = remember(ticket) { BringIntoViewRequester() }
    var confirm by remember(ticket) { mutableStateOf(false) }
    var feedbackSeen by remember(ticket) { mutableStateOf(false) }
    LaunchedEffect(ticket, evaluation?.outcome) {
        if (evaluation != null && !feedbackSeen) {
            feedbackSeen = true
            if (correct && state.preferences.haptic) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            delay(220)
            feedbackAnchor.bringIntoView()
        }
    }
    LaunchedEffect(ticket, correct, state.preferences.advance) {
        if (correct && state.preferences.advance) {
            delay(10_000)
            model.next(ticket, automatic = true)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val backLabel = stringResource(R.string.back)
            IconButton(onClick = back, modifier = Modifier.semantics { contentDescription = backLabel }) { LabIcon(Mark.BACK) }
            Column(Modifier.weight(1f)) {
                Text(stringResource(modeName(draft.options.mode)), style = MaterialTheme.typography.titleMedium)
                val finite = draft.options.length != null || draft.options.mode in listOf(Mode.EXAM, Mode.REVIEW, Mode.PHRASES)
                Text(if (finite) stringResource(R.string.question_of, draft.index + 1, draft.queue.size)
                    else stringResource(R.string.question_no, draft.index + 1),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            draft.deadlineMillis?.let {
                val seconds = ((it - state.now + 999) / 1000).coerceAtLeast(0L)
                Surface(shape = RoundedCornerShape(16.dp), color = if (seconds <= 30) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LabIcon(Mark.CLOCK, Modifier.size(19.dp))
                        Text(stringResource(R.string.clock_value, seconds / 60, seconds % 60),
                            style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("clock"))
                    }
                }
            }
            if (!exam) {
                val saved = source.id in state.bookmarks
                val label = stringResource(if (saved) R.string.unbookmark else R.string.bookmark)
                IconButton(onClick = { model.bookmark(source.id) }, modifier = Modifier.semantics {
                    contentDescription = label
                }) { LabIcon(Mark.BOOKMARK, color = if (saved) MaterialTheme.colorScheme.primary else LocalContentColor.current) }
            }
        }
        if (draft.options.length != null || !draft.options.instant || draft.options.mode in listOf(Mode.REVIEW, Mode.PHRASES)) {
            LinearProgressIndicator(progress = { (draft.index + 1f) / draft.queue.size }, modifier = Modifier.fillMaxWidth())
        }
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroller), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                LabCard(color = MaterialTheme.colorScheme.secondaryContainer) {
                    val speaker = item.speaker.ifBlank { stringResource(R.string.speaker_one) }
                    Text(speaker, style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(item.prompt, style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.speaker_two), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(R.string.your_reply), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() })
                    if (!exam) Text(pluralStringResource(R.plurals.filled, puzzle.slots.size, puzzle.filled, puzzle.slots.size),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                key(ticket) {
                    SentenceEditor(
                        item, puzzle, evaluation, showHelp = !exam,
                        tapSlot = { at -> model.edit(ticket) { it.tapSlot(at) } },
                        tapToken = { token -> model.edit(ticket) { it.place(token) } },
                        dropToken = { token, at -> model.edit(ticket) { it.place(token, at) } },
                        swap = { from, to -> model.edit(ticket) { it.move(from, to) } },
                    )
                }
                if (!puzzle.locked) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { model.edit(ticket, Puzzle::undo) }, enabled = puzzle.undo.isNotEmpty()) {
                            Text(stringResource(R.string.undo))
                        }
                        TextButton(onClick = { model.edit(ticket, Puzzle::reset) }, enabled = puzzle.filled > 0) {
                            Text(stringResource(R.string.reset))
                        }
                        if (draft.options.instant) TextButton(onClick = { model.next(ticket, skip = true) }) {
                            Text(stringResource(R.string.skip))
                        }
                        if (draft.options.instant && draft.options.length == null) {
                            TextButton(onClick = { model.submit(ticket) }) { Text(stringResource(R.string.finish_session)) }
                        }
                    }
                }
                AnimatedVisibility(visible = evaluation != null) {
                    if (evaluation != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Feedback(item, evaluation, Modifier.bringIntoViewRequester(feedbackAnchor))
                            AiReviewCard(item, evaluation, ticket, state, model)
                            if (!correct) OutlinedButton(onClick = { model.retry(ticket) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.retry))
                            }
                            Button(onClick = { model.next(ticket) }, modifier = Modifier.fillMaxWidth().testTag("next")) {
                                Text(stringResource(R.string.next_question))
                                Spacer(Modifier.width(8.dp))
                                LabIcon(Mark.ARROW, Modifier.size(19.dp))
                            }
                            if (draft.options.length == null) TextButton(onClick = { model.submit(ticket) }) {
                                Text(stringResource(R.string.finish_session))
                            }
                        }
                    }
                }
            }
        }
        if (!draft.options.instant) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    OutlinedButton(onClick = { model.go(ticket, draft.index - 1) }, enabled = draft.index > 0) {
                        Text(stringResource(R.string.previous))
                    }
                    OutlinedButton(onClick = { model.go(ticket, draft.index + 1) }, enabled = draft.index < draft.queue.lastIndex) {
                        Text(stringResource(R.string.next))
                    }
                    Button(onClick = { confirm = true }) { Text(stringResource(R.string.submit)) }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.submit)) },
            text = { Text(stringResource(R.string.submit_explanation)) },
            confirmButton = { TextButton(onClick = { confirm = false; model.submit(ticket) }) { Text(stringResource(R.string.submit)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private data class DragToken(val slot: Int? = null, val token: Int? = null)

@Composable
internal fun SentenceEditor(
    item: Exercise,
    puzzle: Puzzle,
    result: Evaluation?,
    showHelp: Boolean,
    tapSlot: (Int) -> Unit,
    tapToken: (Int) -> Unit,
    dropToken: (Int, Int) -> Unit,
    swap: (Int, Int) -> Unit,
) {
    val slots = remember { mutableMapOf<Int, Rect>() }
    var bankBounds by remember { mutableStateOf(Rect.Zero) }
    var dragged by remember { mutableStateOf<DragToken?>(null) }
    var hovered by remember { mutableStateOf<Int?>(null) }
    var point by remember { mutableStateOf(Offset.Zero) }
    val callbacks = rememberUpdatedState(Triple(tapSlot, dropToken, swap))
    val match = { p: Offset -> slots.entries.firstOrNull { p in it.value }?.key }
    val dragModifier: (DragToken, () -> Offset) -> Modifier = { source, origin ->
        Modifier.pointerInput(source, puzzle.locked) {
            if (!puzzle.locked) detectDragGesturesAfterLongPress(
                onDragStart = { offset -> dragged = source; point = origin() + offset; hovered = match(point) },
                onDrag = { event, movement -> event.consume(); point += movement; hovered = match(point) },
                onDragCancel = { dragged = null; hovered = null },
                onDragEnd = {
                    val at = match(point)
                    when {
                        source.slot != null && at != null -> callbacks.value.third(source.slot, at)
                        source.slot != null && point in bankBounds -> callbacks.value.first(source.slot)
                        source.token != null && at != null -> callbacks.value.second(source.token, at)
                    }
                    dragged = null
                    hovered = null
                },
            )
        }
    }
    FlowRow(
        Modifier.fillMaxWidth().testTag("slots"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        for (part in remember(item.template) { SentenceEngine.parse(item.template) }) when (part) {
            is TemplatePart.Fixed -> if (part.text.isNotBlank()) {
                // Wrap fixed fragments at word boundaries, just as tiles wrap between blanks.
                for (word in SentenceEngine.normalize(part.text).split(' ')) {
                    Text(word, style = MaterialTheme.typography.titleMedium)
                }
            }
            is TemplatePart.Blank -> {
                val at = part.number - 1
                val token = puzzle.slots[at]
                val label = if (token == null) "· · ·" else SentenceEngine.tokenLabel(item, token, at)
                val description = if (token == null) stringResource(R.string.empty_slot, part.number)
                    else stringResource(R.string.occupied_slot, part.number, label)
                val earlier = stringResource(R.string.move_earlier)
                val later = stringResource(R.string.move_later)
                val invalid = result?.mismatches?.contains(at) == true
                val mismatch = stringResource(R.string.mismatch)
                val target = hovered == at || (puzzle.focused == at && !puzzle.locked)
                val color = when {
                    invalid -> MaterialTheme.colorScheme.errorContainer
                    target || dragged?.slot == at -> MaterialTheme.colorScheme.primaryContainer
                    token == null -> MaterialTheme.colorScheme.surface
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                WordTile(label, { tapSlot(at) }, !puzzle.locked,
                    modifier = Modifier.testTag("slot-$at")
                        .onGloballyPositioned { slots[at] = it.boundsInRoot() }
                        .then(if (token == null) Modifier else dragModifier(DragToken(slot = at)) {
                            slots[at]?.topLeft ?: Offset.Zero
                        }).semantics {
                            contentDescription = description
                            if (invalid) stateDescription = mismatch
                            if (token != null && !puzzle.locked) customActions = buildList {
                                if (at > 0) add(CustomAccessibilityAction(earlier) { swap(at, at - 1); true })
                                if (at < puzzle.slots.lastIndex) add(CustomAccessibilityAction(later) { swap(at, at + 1); true })
                            }
                        },
                    color = color, outlined = token == null || target || invalid, wrong = invalid,
                )
            }
        }
    }
    Column(Modifier.fillMaxWidth().onGloballyPositioned { bankBounds = it.boundsInRoot() },
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.bank), style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() })
        val available = puzzle.bankOrder.filter { it !in puzzle.slots }
        if (available.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth().testTag("bank"),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (token in available) key(token) {
                    var origin by remember { mutableStateOf(Offset.Zero) }
                    WordTile(SentenceEngine.tokenLabel(item, token), { tapToken(token) }, !puzzle.locked,
                        modifier = Modifier.testTag("token-$token").onGloballyPositioned { origin = it.boundsInRoot().topLeft }
                            .then(dragModifier(DragToken(token = token)) { origin }),
                        color = if (dragged?.token == token) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                    )
                }
            }
        } else if (!puzzle.locked) {
            Text(stringResource(R.string.bank_empty), style = MaterialTheme.typography.bodyMedium)
        }
        if (showHelp && !puzzle.locked) Text(stringResource(R.string.bank_help), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WordTile(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier,
    color: androidx.compose.ui.graphics.Color,
    outlined: Boolean = false,
    wrong: Boolean = false,
) {
    Surface(
        onClick = onClick, enabled = enabled, modifier = modifier.sizeIn(minWidth = 49.dp, minHeight = 48.dp),
        shape = RoundedCornerShape(13.dp), color = color,
        border = if (outlined) BorderStroke(1.dp, if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline) else null,
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f, fill = false))
            if (wrong) LabIcon(Mark.ERROR, Modifier.size(16.dp), MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
fun Feedback(item: Exercise, evaluation: Evaluation, modifier: Modifier = Modifier) {
    val good = evaluation.outcome == Outcome.CORRECT
    val color = if (good) androidx.compose.ui.graphics.Color(0xFF176344) else MaterialTheme.colorScheme.error
    val successBackground = androidx.compose.ui.graphics.Color(0xFFD3EEDC)
    LabCard(modifier.testTag("feedback").semantics { liveRegion = LiveRegionMode.Polite },
        color = if (good) successBackground else MaterialTheme.colorScheme.errorContainer) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            LabIcon(if (good) Mark.CHECK else Mark.ERROR, color = color)
            Text(stringResource(when (evaluation.outcome) {
                Outcome.CORRECT -> R.string.correct
                Outcome.INCORRECT -> R.string.incorrect
                Outcome.INCOMPLETE -> R.string.incomplete
            }), style = MaterialTheme.typography.titleLarge, color = color,
                modifier = Modifier.semantics { heading() })
        }
        val ink = if (good) androidx.compose.ui.graphics.Color(0xFF153525) else MaterialTheme.colorScheme.onErrorContainer
        if (!good) {
            Text(stringResource(R.string.your_answer), style = MaterialTheme.typography.labelLarge, color = ink)
            Text(evaluation.response, color = ink)
        }
        Text(stringResource(R.string.correct_answer), style = MaterialTheme.typography.labelLarge, color = ink)
        Text(evaluation.correction, style = MaterialTheme.typography.titleMedium, color = ink)
        if (item.explanation.isNotBlank()) Text(item.explanation, color = ink)
        val teaching = item.sentencelab
        val legacyNote = teaching.distractorsEn.takeIf { !good && it.isNotBlank() }
        if (teaching.detail.isNotBlank() || teaching.examples.isNotEmpty() || evaluation.usedDistractorNotes.isNotEmpty() || legacyNote != null) {
            var expanded by rememberSaveable(item.id, evaluation.response) { mutableStateOf(false) }
            OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("learnMore")) {
                Text(stringResource(if (expanded) R.string.show_less else R.string.learn_more), color = ink)
            }
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (teaching.detail.isNotBlank()) Text(teaching.detail, color = ink)
                    evaluation.usedDistractorNotes.forEach { (token, note) ->
                        Text(stringResource(R.string.distractor_note, token, note), color = ink)
                    }
                    if (legacyNote != null) Text(legacyNote, color = ink)
                    if (teaching.examples.isNotEmpty()) {
                        Text(stringResource(R.string.more_examples), style = MaterialTheme.typography.labelLarge, color = ink)
                        teaching.examples.forEach { Text(stringResource(R.string.example_line, it), color = ink) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionResults(state: LabState, draft: SessionDraft, model: LabViewModel, done: () -> Unit) {
    val catalog = remember(state.catalog) { state.catalog.associateBy { it.id } }
    val entries = remember(catalog, draft) {
        draft.queue.mapIndexedNotNull { index, queued ->
            if (draft.options.instant && !queued.puzzle.graded) null else catalog[queued.exerciseId]?.item?.let {
                Triple(it, SentenceEngine.evaluate(it, queued.puzzle.slots), Ticket(draft.id, index, queued.puzzle.round))
            }
        }
    }
    val records = state.records.filter { it.sessionId == draft.id && it.round == 0 }
    val points = if (draft.options.instant) records.count { it.correct } else entries.sumOf { it.second.points }
    val count = if (draft.options.instant) records.size else draft.queue.size
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Heading(stringResource(R.string.results), stringResource(when {
                draft.timedOut -> R.string.time_up
                draft.options.instant -> R.string.practice_score_first
                else -> R.string.practice_score
            }))
            Spacer(Modifier.height(12.dp))
            Section(stringResource(R.string.score_value, points, count))
            Button(onClick = done, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.view_progress)) }
        }
        items(entries.size) { index ->
            val (item, result, ticket) = entries[index]
            Feedback(item, result)
            Spacer(Modifier.height(8.dp))
            AiReviewCard(item, result, ticket, state, model)
        }
    }
}
