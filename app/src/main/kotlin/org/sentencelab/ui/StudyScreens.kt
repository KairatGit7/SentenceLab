package org.sentencelab.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.sentencelab.LabState
import org.sentencelab.R
import org.sentencelab.domain.*

@StringRes
fun modeName(mode: Mode): Int = when (mode) {
    Mode.QUICK -> R.string.quick
    Mode.EXAM -> R.string.exam
    Mode.GRAMMAR -> R.string.grammar
    Mode.REVIEW -> R.string.review
    Mode.CUSTOM -> R.string.custom_mode
    Mode.PHRASES -> R.string.phrase_mode
    Mode.UNLOCK -> R.string.unlock_practice
}

@Composable
fun topicName(id: String): String {
    val resource = when (id) {
        "word_order" -> R.string.topic_word_order
        "agreement" -> R.string.topic_agreement
        "present_simple" -> R.string.topic_present_simple
        "past_simple" -> R.string.topic_past_simple
        "present_perfect" -> R.string.topic_present_perfect
        "past_perfect" -> R.string.topic_past_perfect
        "passive" -> R.string.topic_passive
        "modals" -> R.string.topic_modals
        "articles" -> R.string.topic_articles
        "prepositions" -> R.string.topic_prepositions
        "relative_clauses" -> R.string.topic_relative
        "embedded_questions" -> R.string.topic_embedded
        "indirect_speech" -> R.string.topic_indirect
        "gerunds_infinitives" -> R.string.topic_gerunds
        "adverbs" -> R.string.topic_adverbs
        "comparisons" -> R.string.topic_comparisons
        "objects" -> R.string.topic_objects
        "complex_sentences" -> R.string.topic_complex
        "clefts" -> R.string.topic_clefts
        "that_clauses" -> R.string.topic_that
        "whether_if" -> R.string.topic_whether
        "direct_questions" -> R.string.topic_direct_questions
        "noun_clauses" -> R.string.topic_noun_clauses
        "conditionals" -> R.string.topic_conditionals
        else -> return id
    }
    return stringResource(resource)
}

@Composable
fun HomeScreen(
    state: LabState,
    resume: () -> Unit,
    start: (PracticeOptions) -> Unit,
    viewProgress: () -> Unit,
    openTutor: () -> Unit,
) {
    val stats = remember(state.records, state.today) { calculateStatistics(state.records, state.today) }
    val overall = remember(state.records) { Totals(state.records.size, state.records.count { it.correct }) }
    val availableIds = remember(state.catalog) { state.catalog.mapTo(mutableSetOf()) { it.id } }
    val due = state.reviews.count { it.exerciseId in availableIds && it.due <= state.today.toString() }
    val recommended = stats.topics.entries
        .filter { it.value.count >= 2 && it.value.correct < it.value.count }
        .sortedBy { it.value.percentage }.take(3).map { it.key }
    StudyColumn {
        Heading(stringResource(R.string.app_name), stringResource(R.string.home_intro))
        OutlinedButton(onClick = openTutor, enabled = canUseAiTutor(state.session), modifier = Modifier.testTag("homeTutor")) {
            Text(stringResource(R.string.tutor_open))
        }
        LabCard(color = MaterialTheme.colorScheme.primaryContainer) {
            val active = state.session != null
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                LabIcon(Mark.PRACTICE, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(stringResource(R.string.build_sentence), style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(stringResource(R.string.home_practice_detail), color = MaterialTheme.colorScheme.onPrimaryContainer)
            Button(
                onClick = { if (active) resume() else start(PracticeOptions()) },
                modifier = Modifier.fillMaxWidth().testTag(if (active) "resume" else "quickStart"),
                enabled = state.catalog.isNotEmpty(),
            ) {
                Text(stringResource(when {
                    state.session?.closed == true -> R.string.results
                    active -> R.string.continue_practice
                    else -> R.string.quick_start
                }))
                Spacer(Modifier.width(10.dp))
                LabIcon(Mark.ARROW, Modifier.size(18.dp))
            }
            if (active) OutlinedButton(onClick = { start(PracticeOptions()) }, modifier = Modifier.fillMaxWidth().testTag("quickStart")) {
                Text(stringResource(R.string.quick_start))
            }
        }
        Section(stringResource(R.string.today))
        LabCard {
            Text(stringResource(R.string.goal_value, stats.today, state.preferences.goal), style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(
                progress = { (stats.today.toFloat() / state.preferences.goal).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric(stringResource(R.string.streak), pluralStringResource(R.plurals.days_count, stats.currentStreak, stats.currentStreak))
                Metric(stringResource(R.string.overall_accuracy), percent(overall))
            }
        }
        OutlinedButton(
            onClick = { start(PracticeOptions(mode = Mode.REVIEW)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            LabIcon(Mark.REVIEW, Modifier.size(20.dp))
            Spacer(Modifier.width(9.dp))
            Text(pluralStringResource(R.plurals.review_due, due, due))
        }
        if (recommended.isNotEmpty()) {
            Section(stringResource(R.string.recommended))
            TopicOptions(recommended, emptySet()) { start(PracticeOptions(mode = Mode.GRAMMAR, topics = setOf(it))) }
        }
        Section(stringResource(R.string.recent_sessions))
        if (state.recent.isEmpty()) Text(stringResource(R.string.no_sessions), color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.recent.forEach { session ->
            val rows = state.records.filter { it.sessionId == session.draft.id && it.round == 0 }
            ListItem(
                supportingContent = { Text(stringResource(R.string.score_value, rows.count { it.correct }, rows.size)) },
                trailingContent = { Text(org.sentencelab.storage.activityDate(session.ended)) },
            ) { Text(stringResource(modeName(session.draft.options.mode))) }
        }
        TextButton(onClick = viewProgress) { Text(stringResource(R.string.view_progress)) }
    }
}

@Composable
fun ModeScreen(state: LabState, start: (PracticeOptions) -> Unit, resume: () -> Unit) {
    var topics by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var level by rememberSaveable { mutableStateOf<Level?>(null) }
    var length by rememberSaveable { mutableIntStateOf(10) }
    var minutes by rememberSaveable { mutableIntStateOf(0) }
    var timed by rememberSaveable { mutableStateOf(false) }
    var distractors by rememberSaveable { mutableStateOf(true) }
    var instant by rememberSaveable { mutableStateOf(true) }
    var random by rememberSaveable { mutableStateOf(true) }
    StudyColumn {
        Heading(stringResource(R.string.nav_practice), stringResource(R.string.modes_intro))
        if (state.session != null) {
            Button(onClick = resume, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (state.session.closed) R.string.results else R.string.continue_practice))
            }
        }
        ModeCard(Mode.QUICK, R.string.quick_detail, Mark.PRACTICE) { start(PracticeOptions()) }
        ModeCard(Mode.EXAM, R.string.exam_detail, Mark.CLOCK) { start(PracticeOptions(mode = Mode.EXAM)) }
        ModeCard(Mode.REVIEW, R.string.review_detail, Mark.REVIEW) { start(PracticeOptions(mode = Mode.REVIEW)) }
        Section(stringResource(R.string.grammar))
        LabCard {
            Text(stringResource(R.string.grammar_detail))
            TopicOptions(state.topicIds, emptySet()) { start(PracticeOptions(mode = Mode.GRAMMAR, topics = setOf(it))) }
        }
        Section(stringResource(R.string.custom_mode))
        LabCard {
            Text(stringResource(R.string.select_level), style = MaterialTheme.typography.titleMedium)
            LevelOptions(level) { level = it }
            Text(stringResource(R.string.question_count, length), style = MaterialTheme.typography.titleMedium)
            CountSlider(length, 1..50) { length = it }
            Text(stringResource(R.string.select_topics), style = MaterialTheme.typography.titleMedium)
            TopicOptions(state.topicIds, topics.toSet()) {
                topics = if (it in topics) topics - it else topics + it
            }
            Toggle(R.string.timer, timed) { timed = it; if (minutes == 0) minutes = 5 }
            if (timed) {
                Text(pluralStringResource(R.plurals.minutes_count, minutes, minutes))
                CountSlider(minutes, 1..30) { minutes = it }
            }
            Toggle(R.string.distractors, distractors) { distractors = it }
            Toggle(R.string.immediate, instant) { instant = it }
            Toggle(R.string.randomize, random) { random = it }
            Button(
                onClick = { start(PracticeOptions(Mode.CUSTOM, length, level, topics.toSet(),
                    if (timed) minutes * 60 else null, distractors, instant, random)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.start_custom)) }
        }
    }
}

@Composable
private fun ModeCard(mode: Mode, @StringRes detail: Int, mark: Mark, action: () -> Unit) {
    ElevatedCard(onClick = action, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            LabIcon(mark, color = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(modeName(mode)), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LabIcon(Mark.ARROW, Modifier.size(20.dp))
        }
    }
}

@Composable
fun StudyColumn(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 740.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp), content = content)
    }
}

@Composable
fun LevelOptions(value: Level?, choose: (Level?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(value == null, { choose(null) }, label = { Text(stringResource(R.string.all)) })
        Level.entries.forEach { level ->
            FilterChip(value == level, { choose(level) }, label = { Text(level.name) })
        }
    }
}

@Composable
fun TopicOptions(topics: List<String>, selected: Set<String>, toggle: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        topics.forEach { topic -> FilterChip(topic in selected, { toggle(topic) }, label = { Text(topicName(topic)) }) }
    }
}

@Composable
fun CountSlider(value: Int, range: IntRange, change: (Int) -> Unit) {
    val state = remember(range) {
        SliderState(
            value = value.toFloat(),
            steps = range.last - range.first - 1,
            trackRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
    Slider(state = state, onValueChange = {
        state.value = it
        change(kotlin.math.round(it).toInt())
    })
}

@Composable
fun Toggle(@StringRes label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    val text = stringResource(label)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = change, modifier = Modifier.toggleLabel(text))
    }
}

@Composable
fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun percent(totals: Totals) = totals.percentage?.let { stringResource(R.string.percent, it) }
    ?: stringResource(R.string.no_stat)

@Composable
fun ProgressScreen(state: LabState, review: () -> Unit) {
    var days by rememberSaveable { mutableStateOf<Int?>(7) }
    val stats = remember(state.records, state.today, days) { calculateStatistics(state.records, state.today, days) }
    val chartDates = remember(stats.daily, state.today, days) {
        if (days == null) stats.daily.keys.toList().takeLast(30)
        else (0 until (days ?: 7)).reversed().map { state.today.minusDays(it.toLong()).toString() }
    }
    StudyColumn {
        Heading(stringResource(R.string.nav_progress), stringResource(R.string.progress_intro))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf(1 to R.string.day, 7 to R.string.week, 30 to R.string.month, null to R.string.all_time)
                .forEach { (period, label) ->
                    FilterChip(days == period, { days = period }, label = { Text(stringResource(label)) })
                }
        }
        LabCard {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric(stringResource(R.string.total_answered), stats.answered.toString())
                Metric(stringResource(R.string.accuracy), percent(stats.first))
                Metric(stringResource(R.string.avg_time), stats.averageMillis?.let {
                    stringResource(R.string.seconds_value, it / 1000.0)
                } ?: stringResource(R.string.no_stat))
            }
            HorizontalDivider()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Metric(stringResource(R.string.streak), pluralStringResource(R.plurals.days_count, stats.currentStreak, stats.currentStreak))
                Metric(stringResource(R.string.longest_streak), pluralStringResource(R.plurals.days_count, stats.longestStreak, stats.longestStreak))
            }
        }
        Section(stringResource(R.string.activity))
        if (stats.daily.values.sum() == 0) Text(stringResource(R.string.no_activity))
        else LabCard {
            if (days == null && stats.daily.size > chartDates.size) {
                Text(stringResource(R.string.recent_active_days), style = MaterialTheme.typography.bodySmall)
            }
            val max = (chartDates.maxOfOrNull { stats.daily[it] ?: 0 } ?: 0).coerceAtLeast(1)
            chartDates.forEach { date ->
                val answered = stats.daily[date] ?: 0
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(date, style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(progress = { answered.toFloat() / max }, modifier = Modifier.weight(1f))
                        Text(pluralStringResource(R.plurals.answers_count, answered, answered), style = MaterialTheme.typography.bodySmall)
                    }
                    stats.dailyAccuracy[date]?.let {
                        Text(stringResource(R.string.daily_accuracy, percent(it)), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (stats.topics.isNotEmpty()) {
            Section(stringResource(R.string.by_topic))
            LabCard { stats.topics.entries.sortedBy { it.key }.forEach { AccuracyRow(topicName(it.key), it.value) } }
        }
        if (stats.levels.isNotEmpty()) {
            Section(stringResource(R.string.by_level))
            LabCard { stats.levels.entries.sortedBy { it.key }.forEach { AccuracyRow(it.key.name, it.value) } }
        }
        if (stats.repeated.isNotEmpty()) {
            Section(stringResource(R.string.repeated_mistakes))
            LabCard {
                stats.repeated.entries.take(5).forEach { (id, count) ->
                    val item = state.catalog.firstOrNull { it.id == id }
                    if (item != null) Text(pluralStringResource(R.plurals.repeated_value, count, item.item.prompt, count))
                }
            }
        }
        OutlinedButton(onClick = review, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.review)) }
    }
}

@Composable
private fun AccuracyRow(label: String, totals: Totals) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LinearProgressIndicator(progress = { totals.correct.toFloat() / totals.count }, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.score_value, totals.correct, totals.count))
        }
    }
}
