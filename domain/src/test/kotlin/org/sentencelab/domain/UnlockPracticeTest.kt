package org.sentencelab.domain

import org.junit.Assert.*
import org.junit.Test

class UnlockPracticeTest {
    @Test fun enablingWhileUnlockedDoesNotImmediatelyInterrupt() {
        val cycle = UnlockCycle(initiallyLocked = false)
        assertFalse(cycle.userPresent(interactive = true, locked = false))
    }

    @Test fun oneOfferPerUnlockEvenIfScreenOnAndUserPresentBothArrive() {
        val cycle = UnlockCycle(initiallyLocked = false)
        cycle.screenOff()
        assertTrue(cycle.userPresent(interactive = true, locked = false))
        repeat(5) { assertFalse(cycle.userPresent(interactive = true, locked = false)) }
        cycle.screenOff()
        assertTrue(cycle.userPresent(interactive = true, locked = false))
    }

    @Test fun neverConsumesAnUnlockWhileScreenIsOffOrKeyguardIsLocked() {
        val cycle = UnlockCycle(initiallyLocked = true)
        assertFalse(cycle.userPresent(interactive = false, locked = false))
        assertFalse(cycle.userPresent(interactive = true, locked = true))
        assertTrue(cycle.userPresent(interactive = true, locked = false))
    }

    @Test fun repeatedScreenOffEventsStillProduceOneOffer() {
        val cycle = UnlockCycle(initiallyLocked = true)
        repeat(3) { cycle.screenOff() }
        assertTrue(cycle.userPresent(interactive = true, locked = false))
        assertFalse(cycle.userPresent(interactive = true, locked = false))
    }

    private val puzzle = Puzzle(listOf(0, 1, 2, 3), listOf(0, 1, 2, 3), graded = true)

    @Test fun completedOneItemSessionsAreClosedAndHaveTheirOwnMode() {
        val draft = unlockPracticeSession("unlock-id", "exercise-id", puzzle, 100)
        assertEquals(Mode.UNLOCK, draft.options.mode)
        assertTrue(draft.closed)
        assertEquals(1, draft.options.length)
        assertEquals(listOf(QueuedItem("exercise-id", puzzle)), draft.queue)
        assertEquals(100L, draft.openedAtMillis)
    }

    @Test fun skipIncompleteAndRetryCannotBeCountedAsAnUnlockAnswer() {
        for (invalid in listOf(puzzle.copy(graded = false), puzzle.copy(skipped = true),
            puzzle.copy(slots = listOf(null, 1, 2, 3)), puzzle.copy(round = 1))) {
            try { unlockPracticeSession("id", "exercise", invalid, 100); fail("Expected invalid attempt") } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun activeExamsAreNeverInterruptedButPracticeIsNotReplaced() {
        val draft = unlockPracticeSession("id", "exercise", puzzle, 100)
        assertTrue(canOfferUnlockPractice(null))
        assertTrue(canOfferUnlockPractice(draft))
        assertTrue(canOfferUnlockPractice(draft.copy(closed = false)))
        assertFalse(canOfferUnlockPractice(draft.copy(closed = false, options = PracticeOptions(mode = Mode.EXAM))))
        assertTrue(canOfferUnlockPractice(draft.copy(options = PracticeOptions(mode = Mode.EXAM))))
    }
}
