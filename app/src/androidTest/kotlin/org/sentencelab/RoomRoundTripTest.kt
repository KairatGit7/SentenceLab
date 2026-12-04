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
class RoomRoundTripTest {
    @Test
    fun importDuplicateRecordBackupAndRestoreAreAtomic() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LabDatabase::class.java).build()
        val restoredDb = Room.inMemoryDatabaseBuilder(context, LabDatabase::class.java).build()
        try {
            val repository = LabRepository(context, db)
            val restored = LabRepository(context, restoredDb)
            val imported = Exercise(
                id = "one", prompt = "What would you like me to read?", template = "[[1]] [[2]] [[3]] [[4]]?",
                bank = listOf("Can", "you", "read", "this", "reads"), answers = listOf(0, 1, 2, 3),
                sentence = "Can you read this?",
            )
            val pack = QuestionPack(PackMeta("integration", "Integration test"),
                Writing(listOf(SentenceTask("test", "Complete the reply.", listOf(imported)))))
            val originalJson = PackCodec.write(pack)
            assertEquals(1, repository.importPack(originalJson))
            assertEquals(pack, PackCodec.read(repository.exportPack(pack.meta.id)))
            try {
                repository.importPack(originalJson)
                fail("A duplicate pack should be rejected.")
            } catch (_: DuplicatePack) {
                assertEquals(1, repository.exercises.first().size)
            }
            val source = repository.exercises.first().single()
            val puzzle = Puzzle.create(source.item).place(4)
            val session = SessionDraft("integration-session", PracticeOptions(),
                listOf(QueuedItem(source.id, puzzle)), openedAtMillis = 50L)
            repository.start(session)
            val attempt = AttemptRecord("${session.id}:0:0", session.id, source.id, 0, 0, 100L,
                "2026-12-04", false, 50L, "Some answer", Level.B1, listOf("word_order"))
            repository.commit(session, listOf(attempt), 100L)
            repository.commit(session, listOf(attempt), 100L)
            repository.toggleBookmark(source.id)
            assertEquals(session, repository.loadActive())
            assertEquals(listOf(attempt), repository.attempts.first())
            assertEquals(source.id, repository.reviews.first().single().exerciseId)
            assertTrue(repository.exportProgress().contains("sentencelab.progress.v1"))
            val backup = repository.backup()
            restored.restore(backup)
            restored.restore(backup)
            assertEquals(listOf(attempt), restored.attempts.first())
            assertEquals(setOf(source.id), restored.bookmarks.first())
            assertEquals(session, restored.loadActive())
        } finally {
            db.close()
            restoredDb.close()
        }
    }
}
