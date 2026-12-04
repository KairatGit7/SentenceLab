package org.sentencelab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.sentencelab.domain.PracticeOptions
import org.sentencelab.domain.Puzzle
import org.sentencelab.domain.QueuedItem
import org.sentencelab.domain.SessionDraft

class TicketTest {
    @Test
    fun editsKeepTheSameTicketAndRetriesOrNewQuestionsChangeIt() {
        val puzzle = Puzzle(List(4) { null }, listOf(0, 1, 2, 3, 4))
        val draft = SessionDraft("s", PracticeOptions(),
            listOf(QueuedItem("a", puzzle), QueuedItem("b", puzzle)), openedAtMillis = 15)
        val original = Ticket.of(draft)
        assertEquals(original, Ticket.of(draft.withPuzzle(puzzle.place(0))))
        assertNotEquals(original, Ticket.of(draft.withPuzzle(puzzle.retry())))
        assertNotEquals(original, Ticket.of(draft.copy(index = 1)))
        assertNotEquals(original, Ticket.of(draft.copy(id = "other")))
    }
}
