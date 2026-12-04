package org.sentencelab.domain

import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SentenceEngineTest {
    private fun bundled() = requireNotNull(File("../storage/src/main/assets/packs").listFiles())
        .filter { it.extension == "json" }.flatMap { PackCodec.read(it.readText()).writing.tasks }.flatMap { it.items }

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
    fun everyBundledExerciseIsSolvableWithEnglishTeachingContent() {
        val exercises = bundled()
        assertEquals(mapOf(Level.A2 to 45, Level.B1 to 105, Level.B2 to 120, Level.C1 to 30),
            exercises.groupingBy { it.sentencelab.level }.eachCount())
        assertEquals(grammarTopics.toSet(), exercises.flatMap { it.sentencelab.tags }.toSet())
        assertEquals(20, exercises.map { it.sentencelab.topic }.distinct().size)
        assertEquals(exercises.size, exercises.distinctBy { it.sentence.lowercase() }.size)
        assertEquals((4..7).toSet(), exercises.map { it.answers.size }.toSet())
        assertTrue(exercises.any { it.bank.size == it.answers.size })
        assertTrue(exercises.any { it.bank.size > it.answers.size })
        assertTrue(exercises.any { it.bank.any { token -> ' ' in token } })
        assertTrue(exercises.any { it.bank.all { token -> ' ' !in token } })
        for (exercise in exercises) {
            assertEquals(Format.MIXED, exercise.sentencelab.format)
            assertTrue(exercise.id, exercise.explanation.isNotBlank() && exercise.sentencelab.detail.isNotBlank())
            assertTrue(exercise.id, exercise.sentencelab.examples.size in 1..2)
            assertEquals(exercise.id, exercise.bank.filterIndexed { i, _ -> i !in exercise.possibleTokens }.toSet(),
                exercise.sentencelab.distractorNotes.keys)
            for (key in exercise.keys) assertEquals(exercise.id, 1, SentenceEngine.evaluate(exercise, key.answers).points)
            assertEquals(exercise.id, 0, SentenceEngine.evaluate(exercise, exercise.answers.dropLast(1)).points)
        }
    }

    @Test
    fun examSimulationSelectsTenDistinctItemsWithVariedStructures() {
        val pool = bundled()
        val selected = examOrder(pool).map(pool::get)
        assertEquals(10, selected.distinctBy { it.id }.size)
        assertEquals(mapOf(Level.A2 to 2, Level.B1 to 3, Level.B2 to 4, Level.C1 to 1),
            selected.groupingBy { it.sentencelab.level }.eachCount())
        assertTrue(selected.count { it.answers.size in 6..7 } >= 6)
        assertTrue(selected.count { it.sentence.endsWith('?') } in 4..6)
        assertTrue(selected.count { it.answers.size == it.bank.size } in 4..7)
        assertTrue(selected.map { it.sentencelab.tags.first() }.distinct().size >= 5)
    }

    @Test
    fun mixedReplyUsesPhrasesAndFixedMiddleAndFinalTextWithoutRequiringADistractor() {
        val mixed = Exercise(id = "mixed", prompt = "The game is outdoors this weekend.",
            template = "Could [[1]] [[2]] whether [[3]] [[4]] this Saturday?",
            bank = listOf("is open", "you", "the ticket office", "tell me"), answers = listOf(1, 3, 2, 0),
            sentence = "Could you tell me whether the ticket office is open this Saturday?",
            sentencelab = Education(format = Format.MIXED))
        assertTrue(SentenceEngine.validate(mixed).isEmpty())
        assertEquals(mixed.sentence, SentenceEngine.evaluate(mixed, mixed.answers).response)
        assertEquals(1, SentenceEngine.evaluate(mixed, mixed.answers).points)
        assertEquals(0, SentenceEngine.evaluate(mixed, mixed.answers.dropLast(1)).points)
        assertTrue(SentenceEngine.validate(mixed.copy(sentence = mixed.sentence.replace("office", "Office")))
            .any { it.path.endsWith("correct_sentence") })
        assertTrue(SentenceEngine.validate(mixed.copy(template = mixed.template.replace(" whether ", "whether ")))
            .any { it.path.endsWith("template") })
    }

    @Test
    fun targetedFeedbackOnlyNamesDistractorsActuallyUsed() {
        val mixed = Exercise(id = "mixed", prompt = "How did the practice matches go?", template = "The teams [[1]] [[2]] [[3]] [[4]].",
            bank = listOf("were", "not", "ready", "to play", "was", "playing"), answers = listOf(0, 1, 2, 3),
            sentence = "The teams were not ready to play.", sentencelab = Education(format = Format.MIXED,
                distractorNotes = mapOf("was" to "Teams is plural and takes were.", "playing" to "Use to play after ready.")))
        assertTrue(SentenceEngine.validate(mixed).isEmpty())
        assertEquals(setOf("was"), SentenceEngine.evaluate(mixed, listOf(4, 1, 2, 3)).usedDistractorNotes.keys)
        assertTrue(SentenceEngine.evaluate(mixed, listOf(1, 0, 2, 3)).usedDistractorNotes.isEmpty())
        assertTrue(SentenceEngine.evaluate(mixed, mixed.answers).usedDistractorNotes.isEmpty())
    }

    @Test
    fun oldTranslationMetadataIsIgnoredAndNeverExported() {
        val raw = requireNotNull(javaClass.getResource("/upstream-drill.json")).readText()
        val pack = PackCodec.read(raw)
        val extended = PackCodec.write(pack).replace("\"sentencelab\": {",
            "\"sentencelab\": {\"translation_ru\":\"перевод\",\"explanation_ru\":\"пояснение\",\"distractors_ru\":\"слово\",")
        assertEquals(pack, PackCodec.read(extended))
        assertFalse(PackCodec.write(PackCodec.read(extended)).contains("translation_ru"))
        assertTrue(SentenceEngine.validate(item.copy(prompt = "Привет!")).any { it.path.endsWith("prompt") })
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
