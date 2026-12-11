package org.sentencelab.domain

import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable
enum class Mode { QUICK, EXAM, GRAMMAR, REVIEW, CUSTOM, PHRASES, UNLOCK }

const val DEFAULT_EXAM_SECONDS = 390

/** Internal simulation mix based on public samples. Input order breaks ties (normally randomized). */
fun examOrder(pool: List<Exercise>): List<Int> {
    data class Shape(val level: Level, val slots: Int, val question: Boolean, val spare: Boolean)
    val plan = listOf(
        Shape(Level.A2, 4, true, false), Shape(Level.B2, 7, true, false),
        Shape(Level.B1, 6, false, true), Shape(Level.B2, 6, true, false),
        Shape(Level.B1, 5, true, false), Shape(Level.B2, 7, false, true),
        Shape(Level.A2, 5, false, true), Shape(Level.C1, 7, false, true),
        Shape(Level.B1, 6, true, false), Shape(Level.B2, 6, false, true),
    )
    val available = pool.indices.toMutableList()
    val seenGrammar = mutableMapOf<String?, Int>()
    return plan.mapNotNull { target ->
        val index = available.minByOrNull { i ->
            val item = pool[i]
            (if (item.sentencelab.level == target.level) 0 else 25) +
                4 * kotlin.math.abs(item.answers.size - target.slots) +
                (if (item.sentence.endsWith('?') == target.question) 0 else 5) +
                (if ((item.bank.size > item.answers.size) == target.spare) 0 else 4) +
                2 * seenGrammar.getOrDefault(item.sentencelab.tags.firstOrNull(), 0)
        } ?: return@mapNotNull null
        available.remove(index)
        val tag = pool[index].sentencelab.tags.firstOrNull()
        seenGrammar[tag] = seenGrammar.getOrDefault(tag, 0) + 1
        index
    }
}

@Serializable
data class PracticeOptions(
    val mode: Mode = Mode.QUICK,
    val length: Int? = null,
    val level: Level? = null,
    val topics: Set<String> = emptySet(),
    val seconds: Int? = null,
    val distractors: Boolean = true,
    val instant: Boolean = true,
    val randomized: Boolean = true,
)

@Serializable
data class Puzzle(
    val slots: List<Int?>,
    val bankOrder: List<Int>,
    val focused: Int? = null,
    val undo: List<List<Int?>> = emptyList(),
    val round: Int = 0,
    val graded: Boolean = false,
    val skipped: Boolean = false,
    val elapsedMillis: Long = 0,
) {
    val locked get() = graded || skipped
    val filled get() = slots.count { it != null }

    fun place(token: Int, destination: Int? = null): Puzzle {
        if (locked || token !in bankOrder || token in slots) return this
        val target = destination ?: focused ?: slots.indexOf(null)
        if (target !in slots.indices) return this
        return edit(target) { it[target] = token }
    }

    fun tapSlot(position: Int): Puzzle {
        if (locked || position !in slots.indices) return this
        return if (slots[position] == null) copy(focused = position)
        else edit(position) { it[position] = null }.copy(focused = position)
    }

    fun move(from: Int, to: Int): Puzzle {
        if (locked || from == to || from !in slots.indices || to !in slots.indices || slots[from] == null) return this
        return edit(to) {
            it[from] = slots[to]
            it[to] = slots[from]
        }
    }

    fun reset(): Puzzle = if (locked || filled == 0) this else
        copy(slots = List(slots.size) { null }, undo = (undo + listOf(slots)).takeLast(40), focused = null)

    fun undo(): Puzzle = if (locked || undo.isEmpty()) this else
        copy(slots = undo.last(), undo = undo.dropLast(1), focused = null)

    fun retry(): Puzzle = copy(
        slots = List(slots.size) { null },
        focused = null,
        undo = emptyList(),
        round = round + 1,
        graded = false,
        skipped = false,
        elapsedMillis = 0,
    )

    private inline fun edit(target: Int, change: (MutableList<Int?>) -> Unit): Puzzle {
        val updated = slots.toMutableList().also(change).toList()
        val next = updated.indices.firstOrNull { it > target && updated[it] == null }
            ?: updated.indices.firstOrNull { updated[it] == null }
        return copy(slots = updated, focused = next, undo = (undo + listOf(slots)).takeLast(40))
    }

    companion object {
        fun create(item: Exercise, distractors: Boolean = true, randomized: Boolean = true): Puzzle {
            val tokens = if (distractors) item.bank.indices.toList() else item.bank.indices.filter { it in item.possibleTokens }
            val shuffled = if (randomized) tokens.shuffled() else tokens.shuffled(kotlin.random.Random(item.id.hashCode()))
            val order = if (shuffled == item.answers) shuffled.asReversed() else shuffled
            return Puzzle(List(item.answers.size) { null }, order)
        }
    }
}

@Serializable
data class QueuedItem(val exerciseId: String, val puzzle: Puzzle)

@Serializable
data class SessionDraft(
    val id: String,
    val options: PracticeOptions,
    val queue: List<QueuedItem>,
    val index: Int = 0,
    val deadlineMillis: Long? = null,
    val openedAtMillis: Long,
    val closed: Boolean = false,
    val timedOut: Boolean = false,
) {
    val current get() = queue[index]
    fun withPuzzle(puzzle: Puzzle) = copy(queue = queue.toMutableList().apply {
        this[index] = current.copy(puzzle = puzzle)
    })
    fun expired(now: Long) = deadlineMillis?.let { now >= it } ?: false
}

/** Only a new edit that fills every slot can trigger immediate grading. */
fun shouldGrade(previous: Puzzle, next: Puzzle, instant: Boolean): Boolean =
    instant && !previous.locked && previous.slots != next.slots &&
        previous.filled < previous.slots.size && next.filled == next.slots.size

data class ReviewSchedule(val due: LocalDate, val consecutiveCorrect: Int) {
    companion object {
        fun update(previous: ReviewSchedule?, correct: Boolean, today: LocalDate): ReviewSchedule? {
            if (!correct) return ReviewSchedule(today, 0)
            if (previous == null || today < previous.due) return previous
            val step = (previous.consecutiveCorrect + 1).coerceAtMost(5)
            return ReviewSchedule(today.plusDays(listOf(1L, 3L, 7L, 14L, 30L)[step - 1]), step)
        }
    }
}

@Serializable
data class AttemptRecord(
    val id: String,
    val sessionId: String,
    val exerciseId: String,
    val question: Int,
    val round: Int,
    val scoredAt: Long,
    val date: String,
    val correct: Boolean,
    val elapsedMillis: Long,
    val response: String,
    val level: Level?,
    val topics: List<String>,
    val incomplete: Boolean = false,
)

data class Totals(val count: Int, val correct: Int) {
    val percentage get() = if (count == 0) null else kotlin.math.round(correct * 100.0 / count).toInt()
}

data class StudyStatistics(
    val answered: Int,
    val first: Totals,
    val today: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val averageMillis: Long?,
    val daily: Map<String, Int>,
    val dailyAccuracy: Map<String, Totals>,
    val topics: Map<String, Totals>,
    val levels: Map<Level, Totals>,
    val repeated: Map<String, Int>,
)

fun calculateStatistics(records: List<AttemptRecord>, today: LocalDate, days: Int? = null): StudyStatistics {
    val allAnswered = records.filterNot { it.incomplete }
    val daily = allAnswered.groupingBy { it.date }.eachCount().toSortedMap()
    val dates = daily.keys.map(LocalDate::parse).toSet()
    var current = 0
    var cursor = if (today in dates) today else today.minusDays(1)
    while (cursor in dates) {
        current++
        cursor = cursor.minusDays(1)
    }
    var longest = 0
    var run = 0
    var previous: LocalDate? = null
    for (date in dates.sorted()) {
        run = if (previous?.plusDays(1) == date) run + 1 else 1
        longest = maxOf(run, longest)
        previous = date
    }
    val start = days?.let { today.minusDays(it - 1L).toString() }
    val filtered = records.filter { it.date <= today.toString() && (start == null || it.date >= start) }
    val answered = filtered.filterNot { it.incomplete }
    val first = filtered.filter { it.round == 0 }
    fun totals(rows: List<AttemptRecord>) = Totals(rows.size, rows.count { it.correct })
    return StudyStatistics(
        answered.size,
        totals(first),
        daily[today.toString()] ?: 0,
        current,
        longest,
        answered.takeIf { it.isNotEmpty() }?.map { it.elapsedMillis }?.average()?.toLong(),
        daily.filterKeys { start == null || it >= start },
        first.groupBy { it.date }.mapValues { totals(it.value) },
        first.flatMap { row -> row.topics.distinct().map { it to row } }
            .groupBy({ it.first }, { it.second }).mapValues { totals(it.value) },
        first.filter { it.level != null }.groupBy { requireNotNull(it.level) }.mapValues { totals(it.value) },
        first.filter { !it.correct && !it.incomplete }.groupingBy { it.exerciseId }.eachCount()
            .filterValues { it > 1 }.entries.sortedByDescending { it.value }.associate { it.toPair() },
    )
}
