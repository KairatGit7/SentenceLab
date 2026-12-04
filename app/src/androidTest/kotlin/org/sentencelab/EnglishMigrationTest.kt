package org.sentencelab

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.sentencelab.domain.*
import org.sentencelab.storage.*

@RunWith(AndroidJUnit4::class)
class EnglishMigrationTest {
    @Test
    fun v1UpgradeArchivesOldBankWithoutChangingDraftOrProgress(): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "migration-v1-test.db"
        val oldPack = "core-a2-v1"
        val digest: (List<String>) -> String = { parts ->
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(PackCodec.json.encodeToString(parts).encodeToByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        val itemId = digest(listOf(oldPack, "group", "old"))
        val oldItem = """{"id":"old","prompt":"Where is the old bookstore?","template":"[[1]] [[2]] [[3]] [[4]].","bank":["It","is","by","campus","are"],"answers":[0,1,2,3],"correct_sentence":"It is by campus.","explanation":"Use is with it.","sentencelab":{"translation_ru":"перевод","explanation_ru":"пояснение","level":"A2"}}"""
        val legacy = PackCodec.json.decodeFromString<Exercise>(oldItem)
        val oldJson = """{"meta":{"test_id":"$oldPack","schema_version":"toefl-2026.v1","title":"Old bank"},"writing":{"tasks":[{"id":"group","instructions":"Complete the reply.","items":[$oldItem]}]}}"""
        val puzzle = Puzzle.create(legacy, randomized = false).place(0)
        val draft = SessionDraft("legacy-session", PracticeOptions(), listOf(QueuedItem(itemId, puzzle)), openedAtMillis = 1)
        val attempt = AttemptRecord("legacy-session:0:0", draft.id, itemId, 0, 0, 3L, "2026-11-02", false, 2L,
            "It are by campus.", Level.A2, listOf("agreement"))
        context.deleteDatabase(name)
        try {
            val schema = instrumentation.context.assets.open("org.sentencelab.storage.LabDatabase/1.json")
                .bufferedReader().use { PackCodec.json.parseToJsonElement(it.readText()).jsonObject.getValue("database").jsonObject }
            val file = context.getDatabasePath(name)
            check(file.parentFile?.mkdirs() == true || file.parentFile?.isDirectory == true)
            SQLiteDatabase.openOrCreateDatabase(file, null).use { v1 ->
                createV1(v1, schema)
                v1.execSQL("INSERT INTO packs VALUES (?, ?, ?, ?)", arrayOf<Any>(oldPack, "Old bank", oldJson, 1))
                v1.execSQL("INSERT INTO exercises VALUES (?, ?, ?, ?, ?, ?)", arrayOf<Any>(itemId, oldPack, "group", 39,
                    digest(listOf("WORDS", legacy.prompt.lowercase(), legacy.sentence.lowercase())), oldItem))
                v1.execSQL("INSERT INTO sessions VALUES (?, ?, NULL, 1, ?)", arrayOf<Any>(draft.id, 1, PackCodec.json.encodeToString(draft)))
                v1.execSQL("INSERT INTO attempts VALUES (?, ?, ?, ?)", arrayOf(attempt.id, itemId, attempt.date, PackCodec.json.encodeToString(attempt)))
                v1.execSQL("INSERT INTO bookmarks VALUES (?)", arrayOf(itemId))
                v1.execSQL("INSERT INTO reviews VALUES (?, ?, ?)", arrayOf<Any>(itemId, attempt.date, 0))
                v1.execSQL("INSERT INTO daily_activity VALUES (?, ?)", arrayOf<Any>(attempt.date, 1))
                v1.version = 1
            }
            val db = Room.databaseBuilder(context, LabDatabase::class.java, name).addMigrations(ENGLISH_CATALOG_MIGRATION).build()
            try {
                val repository = LabRepository(context, db)
                repository.seed()
                assertEquals(draft, repository.loadActive())
                assertEquals(listOf(attempt), repository.attempts.first())
                assertEquals(setOf(itemId), repository.bookmarks.first())
                assertEquals(itemId, repository.reviews.first().single().exerciseId)
                assertTrue(repository.exercises.first().single { it.id == itemId }.archived)
                assertEquals(300, repository.exercises.first().count { !it.archived })
                assertFalse(repository.exportPack(oldPack).contains("translation_ru"))
                assertFalse(db.dao().exercise(itemId)!!.json.contains("explanation_ru"))
                val fresh = Room.inMemoryDatabaseBuilder(context, LabDatabase::class.java).build()
                try {
                    val restored = LabRepository(context, fresh)
                    restored.restore(repository.backup())
                    assertEquals(draft, restored.loadActive())
                    assertEquals(listOf(attempt), restored.attempts.first())
                } finally {
                    fresh.close()
                }
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun createV1(db: SQLiteDatabase, schema: JsonObject) {
        for (entry in schema.getValue("entities").jsonArray) {
            val entity = entry.jsonObject
            val name = entity.getValue("tableName").jsonPrimitive.content
            val objects = listOf(entity) + entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
            objects.forEach { db.execSQL(it.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", name)) }
        }
        schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
    }
}
