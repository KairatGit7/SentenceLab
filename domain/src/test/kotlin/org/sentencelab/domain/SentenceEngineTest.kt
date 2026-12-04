package org.sentencelab.domain

import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SentenceEngineTest {
    private val item = Exercise(
        id = "test",
        prompt = "What did you read for class?",
        template = "[[1]] [[2]] [[3]] [[4]] [[5]] [[6]] [[7]].",
        bank = listOf("I", "read", "the", "notes", "and", "the", "slides", "slide"),
        answers = (0..6).toList(),
        sentence = "I read the notes and the slides.",
        explanation = "Use parallel objects after read.",
        sentencelab = Education(alternatives = listOf(
            AnswerKey(listOf(0, 1, 2, 6, 4, 5, 3), "I read the slides and the notes."),
        )),
    )

    @Test
    fun correctDuplicateAndAlternativeTokensHaveFullCredit() {
        for (answer in listOf(item.answers, listOf(0, 1, 5, 3, 4, 2, 6), item.keys[1].answers)) {
            assertEquals(1, SentenceEngine.evaluate(item, answer).points)
        }
        assertTrue(SentenceEngine.validate(item).isEmpty())
    }

    @Test
    fun wrongOrderMissingWordReusedIndexAndDistractorAreZero() {
        val wrong = SentenceEngine.evaluate(item, listOf(0, 3, 2, 1, 4, 5, 6))
        assertEquals(Outcome.INCORRECT, wrong.outcome)
        assertEquals(setOf(1, 3), wrong.mismatches)
        assertEquals(0, wrong.points)
        assertEquals(Outcome.INCOMPLETE, SentenceEngine.evaluate(item, item.answers.dropLast(1)).outcome)
        assertEquals(0, SentenceEngine.evaluate(item, listOf(0, 1, 2, 3, 4, 2, 6)).points)
        assertEquals("I read the notes and the slide.",
            SentenceEngine.evaluate(item, item.answers.dropLast(1) + 7).response)
        assertEquals(0, SentenceEngine.evaluate(item, item.answers.dropLast(1) + 7).points)
    }

    @Test
    fun normalizesWhitespaceAndOpeningCapitalWithoutRemovingPunctuation() {
        assertEquals("I read _____!", SentenceEngine.render("  [[1]] read   [[2]]!  ", listOf("I", null)))
        val edited = item.copy(bank = item.bank.toMutableList().apply { set(1, "Read") })
        assertEquals("read", SentenceEngine.tokenLabel(edited, 1))
        assertEquals("Read", SentenceEngine.tokenLabel(edited, 1, 0))
        assertEquals("I", SentenceEngine.tokenLabel(edited, 0))
        assertTrue(SentenceEngine.validate(item.copy(sentence = item.sentence.dropLast(1))).any { it.path.endsWith("correct_sentence") })
    }

    @Test
    fun reportsPathsForMalformedExercises() {
        val malformed = item.copy(answers = listOf(0, 1, 2, 3, 4, 5, 99))
        val pack = QuestionPack(PackMeta("test-pack", "A test pack"), Writing(listOf(SentenceTask("bas", "Complete the reply.", listOf(malformed)))) )
        val path = "$.writing.tasks[0].items[0].answers[6]"
        expectInvalid(PackCodec.write(pack), path)
        expectInvalid("{broken", "$")
        expectInvalid(PackCodec.write(pack).replace("build_a_sentence", "write_an_email"), "$.writing.tasks[0].type")
        expectInvalid(PackCodec.write(pack).replace("toefl-2026.v1", "unknown"), "$.meta.schema_version")
        val options = item.copy(sentencelab = Education(alternatives = listOf(AnswerKey(item.answers, "This is wrong."))))
        assertTrue(SentenceEngine.validate(options).any { it.path.endsWith("alternatives[0].correct_sentence") })
    }

    @Test
    fun upstreamDrillRoundTripsAndUsesSharedTiming() {
        val raw = requireNotNull(javaClass.getResource("/upstream-drill.json")).readText()
        val pack = PackCodec.read(raw)
        val task = pack.writing.tasks.single()
        assertEquals(8, task.items.size)
        assertEquals(312, task.durationSeconds)
        assertEquals(390, task.copy(items = List(10) { item }).durationSeconds)
        assertEquals(180, task.copy(totalSeconds = 180).durationSeconds)
        assertEquals(pack, PackCodec.read(PackCodec.write(pack)))
    }

    @Test
    fun everyBundledExerciseIsSolvableWithLocalizedTeachingContent() {
        val dir = File("../storage/src/main/assets/packs")
        val packs = requireNotNull(dir.listFiles()).filter { it.extension == "json" }.map { PackCodec.read(it.readText()) }
        val exercises = packs.flatMap { it.writing.tasks }.flatMap { it.items }
        val words = exercises.filter { it.sentencelab.format == Format.WORDS }
        val counts = words.groupingBy { it.sentencelab.level }.eachCount()
        assertTrue(words.size >= 300)
        assertEquals(Level.entries.toSet(), counts.keys)
        assertTrue(counts.getValue(Level.B1) + counts.getValue(Level.B2) > words.size / 2)
        assertEquals(grammarTopics.toSet(), words.flatMap { it.sentencelab.tags }.toSet())
        assertTrue(exercises.any { it.sentencelab.format == Format.PHRASES })
        val fingerprints = exercises.map { Triple(it.sentencelab.format, it.prompt.lowercase(), it.sentence.lowercase()) }
        assertEquals(fingerprints.size, fingerprints.distinct().size)
        for (exercise in exercises) {
            assertTrue(exercise.id, exercise.explanation.isNotBlank() && exercise.sentencelab.explanationRu.isNotBlank())
            assertTrue(exercise.id, exercise.sentencelab.translationRu.any { it in 'а'..'я' })
            assertTrue(exercise.id, exercise.sentencelab.distractorsRu.isNotBlank() && exercise.sentencelab.distractorsEn.isNotBlank())
            for (key in exercise.keys) assertEquals(exercise.id, 1, SentenceEngine.evaluate(exercise, key.answers).points)
            assertEquals(exercise.id, 0, SentenceEngine.evaluate(exercise, exercise.answers.dropLast(1)).points)
        }
    }

    @Test
    fun puzzleSupportsSelectedBlanksSwapsRemovingUndoAndFinalBlankGrading() {
        val initial = Puzzle.create(item)
        val third = initial.tapSlot(2).place(2)
        assertEquals(2, third.slots[2])
        assertEquals(2, third.move(2, 0).slots[0])
        assertEquals(third.slots, third.move(2, 0).undo().slots)
        assertEquals(initial.slots, third.tapSlot(2).slots)
        assertEquals(initial.slots, third.reset().slots)
        val partial = item.answers.dropLast(1).fold(initial) { puzzle, token -> puzzle.place(token) }
        val full = partial.place(item.answers.last())
        assertFalse(shouldGrade(initial, partial, instant = true))
        assertFalse(shouldGrade(partial, full, instant = false))
        assertTrue(shouldGrade(partial, full, instant = true))
        val graded = full.copy(graded = true)
        assertEquals(graded, graded.tapSlot(0))
        assertFalse(shouldGrade(graded, graded, instant = true))
        val retry = graded.retry()
        assertEquals(1, retry.round)
        assertFalse(retry.locked)
        assertEquals(initial.slots, retry.slots)
    }

    @Test
    fun serializedSessionRestoresTheSameBankAndDeadline() {
        val puzzle = Puzzle.create(item).place(0).place(1)
        val draft = SessionDraft("session", PracticeOptions(mode = Mode.EXAM, instant = false),
            listOf(QueuedItem(item.id, puzzle)), deadlineMillis = 391_000, openedAtMillis = 1_000)
        val restored = PackCodec.json.decodeFromString<SessionDraft>(PackCodec.json.encodeToString(draft))
        assertEquals(draft, restored)
        assertFalse(restored.expired(390_999))
        assertTrue(restored.expired(391_000))
        assertEquals(0, SentenceEngine.evaluate(item, restored.current.puzzle.slots).points)
    }

    @Test
    fun statisticsTrackFirstAttemptsStreakAndReviewUntilDue() {
        val today = LocalDate.parse("2026-12-04")
        fun record(day: Int, n: Int, round: Int, correct: Boolean, incomplete: Boolean = false) = AttemptRecord(
            "s:$n:$round", "s", "example", n, round, 0L, today.minusDays(day.toLong()).toString(),
            correct, 1500, "", Level.B2, listOf("prepositions"), incomplete,
        )
        val rows = listOf(record(3, 0, 0, true), record(1, 1, 0, false), record(0, 2, 0, false),
            record(0, 2, 1, true), record(0, 3, 0, false, incomplete = true))
        val stats = calculateStatistics(rows, today, 7)
        assertEquals(4, stats.answered)
        assertEquals(Totals(4, 1), stats.first)
        assertEquals(2, stats.currentStreak)
        assertEquals(2, stats.longestStreak)
        assertEquals(1500L, stats.averageMillis)
        assertEquals(Totals(2, 0), stats.dailyAccuracy[today.toString()])
        assertEquals(mapOf("example" to 2), stats.repeated)
        assertEquals(Totals(2, 0), calculateStatistics(rows, today, 1).first)
        val missed = ReviewSchedule.update(null, false, today)
        assertEquals(today, missed?.due)
        val firstReview = ReviewSchedule.update(missed, true, today)
        assertEquals(today.plusDays(1), firstReview?.due)
        assertEquals(firstReview, ReviewSchedule.update(firstReview, true, today))
        assertEquals(today.plusDays(4), ReviewSchedule.update(firstReview, true, today.plusDays(1))?.due)
    }

    private fun expectInvalid(raw: String, path: String) {
        val error = assertThrows(InvalidPack::class.java) { PackCodec.read(raw) }
        assertTrue(error.message, error.issues.any { it.path == path })
    }
}
