package org.sentencelab

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.domain.*
import org.sentencelab.storage.*

@RunWith(AndroidJUnit4::class)
class UnlockRepositoryTest {
    @Test fun independentAnswersPreserveActiveSessionAndAreAtomicAndIdempotent(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LabDatabase::class.java).build()
        val restoredDb = Room.inMemoryDatabaseBuilder(context, LabDatabase::class.java).build()
        try {
            val repository = LabRepository(context, db)
            repository.seed()
            val source = repository.exercises.first().first { !it.archived }
            val item = source.item
            val puzzle = Puzzle.create(item)
            val active = SessionDraft("normal-session", PracticeOptions(), listOf(QueuedItem(source.id, puzzle)), openedAtMillis = 10)
            repository.start(active)
            val graded = puzzle.copy(slots = item.answers, graded = true, elapsedMillis = 500)
            val micro = unlockPracticeSession("unlock-test", source.id, graded, 20)
            repository.recordUnlockPractice(micro, 1000)
            repository.recordUnlockPractice(micro, 1000)
            assertEquals(active, repository.loadActive())
            val answer = repository.attempts.first().single()
            assertEquals("unlock-test:0:0", answer.id)
            assertTrue(answer.correct)
            assertEquals(1, db.dao().allAttempts().size)
            assertEquals(1, db.dao().allSessions().count { it.id == "unlock-test" })
            assertEquals(1, calculateStatistics(repository.attempts.first(), java.time.LocalDate.parse(answer.date)).today)
            assertFalse(db.dao().session("unlock-test")!!.active)
            val restored = LabRepository(context, restoredDb)
            restored.seed()
            restored.restore(repository.backup())
            assertEquals(active, restored.loadActive())
            assertEquals(listOf(answer), restored.attempts.first())
            assertEquals(Mode.UNLOCK, restored.recent.first().single().draft.options.mode)
        } finally { db.close(); restoredDb.close() }
    }

    @Test fun incompleteAnswersCannotCreateASessionOrChangeStatistics(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LabDatabase::class.java).build()
        try {
            val repository = LabRepository(context, db)
            repository.seed()
            val source = repository.exercises.first().first { !it.archived }
            val incomplete = Puzzle.create(source.item).copy(graded = true)
            val draft = SessionDraft("invalid-unlock", PracticeOptions(mode = Mode.UNLOCK, length = 1),
                listOf(QueuedItem(source.id, incomplete)), openedAtMillis = 0, closed = true)
            try { repository.recordUnlockPractice(draft, 100); fail("Incomplete reply must not count") } catch (_: IllegalArgumentException) { }
            assertTrue(repository.attempts.first().isEmpty())
            assertNull(db.dao().session("invalid-unlock"))
        } finally { db.close() }
    }
}
