package org.sentencelab.storage

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Embedded
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import org.sentencelab.domain.Exercise
import org.sentencelab.domain.PackCodec
import org.sentencelab.domain.QuestionPack

@Entity(tableName = "packs")
data class PackRow(
    @PrimaryKey val id: String,
    val title: String,
    val json: String,
    val builtIn: Boolean,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
)

@Entity(
    tableName = "exercises",
    foreignKeys = [ForeignKey(entity = PackRow::class, parentColumns = ["id"], childColumns = ["packId"])],
    indices = [Index("packId"), Index(value = ["fingerprint"], unique = true)],
)
data class ExerciseRow(
    @PrimaryKey val id: String,
    val packId: String,
    val taskId: String,
    val taskSeconds: Int,
    val fingerprint: String,
    val json: String,
)

data class CatalogRow(@Embedded val exercise: ExerciseRow, val builtIn: Boolean, val archived: Boolean)

@Entity(tableName = "grammar_categories")
data class GrammarRow(@PrimaryKey val id: String)

@Entity(tableName = "sessions")
data class SessionRow(@PrimaryKey val id: String, val started: Long, val ended: Long?, val active: Boolean, val json: String)

@Entity(tableName = "attempts", indices = [Index("exerciseId"), Index("date")])
data class AttemptRow(@PrimaryKey val id: String, val exerciseId: String, val date: String, val json: String)

@Serializable
@Entity(tableName = "bookmarks")
data class BookmarkRow(@PrimaryKey val exerciseId: String)

@Serializable
@Entity(tableName = "reviews")
data class ReviewRow(@PrimaryKey val exerciseId: String, val due: String, val step: Int)

@Entity(tableName = "daily_activity")
data class DailyRow(@PrimaryKey val date: String, val answered: Int)

@Dao
interface LabDao {
    @Query("SELECT * FROM packs ORDER BY builtIn DESC, title")
    fun packs(): Flow<List<PackRow>>
    @Query("SELECT * FROM packs ORDER BY id")
    suspend fun allPacks(): List<PackRow>
    @Query("SELECT id FROM packs")
    suspend fun packIds(): List<String>
    @Query("SELECT * FROM packs WHERE id = :id")
    suspend fun pack(id: String): PackRow?
    @Insert
    suspend fun insertPack(pack: PackRow)
    @Query("SELECT exercises.*, packs.builtIn, packs.archived FROM exercises JOIN packs ON packs.id = exercises.packId ORDER BY exercises.id")
    fun exercises(): Flow<List<CatalogRow>>
    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun exercise(id: String): ExerciseRow?
    @Query("SELECT fingerprint FROM exercises")
    suspend fun fingerprints(): List<String>
    @Insert
    suspend fun insertExercises(rows: List<ExerciseRow>)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGrammar(rows: List<GrammarRow>)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAttempt(attempt: AttemptRow): Long
    @Query("SELECT * FROM attempts ORDER BY date, id")
    fun attempts(): Flow<List<AttemptRow>>
    @Query("SELECT * FROM attempts")
    suspend fun allAttempts(): List<AttemptRow>
    @Query("SELECT * FROM reviews")
    fun reviews(): Flow<List<ReviewRow>>
    @Query("SELECT * FROM reviews")
    suspend fun allReviews(): List<ReviewRow>
    @Query("SELECT * FROM reviews WHERE exerciseId = :id")
    suspend fun review(id: String): ReviewRow?
    @Upsert
    suspend fun saveReview(review: ReviewRow)
    @Query("SELECT * FROM bookmarks")
    fun bookmarks(): Flow<List<BookmarkRow>>
    @Query("SELECT * FROM bookmarks")
    suspend fun allBookmarks(): List<BookmarkRow>
    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE exerciseId = :id)")
    suspend fun bookmarked(id: String): Boolean
    @Upsert
    suspend fun saveBookmark(bookmark: BookmarkRow)
    @Query("DELETE FROM bookmarks WHERE exerciseId = :id")
    suspend fun removeBookmark(id: String)
    @Upsert
    suspend fun saveSession(session: SessionRow)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importSession(session: SessionRow): Long
    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun session(id: String): SessionRow?
    @Query("SELECT * FROM sessions WHERE active = 1 LIMIT 1")
    suspend fun active(): SessionRow?
    @Query("UPDATE sessions SET active = 0 WHERE active = 1")
    suspend fun clearActive()
    @Query("SELECT * FROM sessions WHERE ended IS NOT NULL ORDER BY ended DESC LIMIT 5")
    fun recent(): Flow<List<SessionRow>>
    @Query("SELECT * FROM sessions")
    suspend fun allSessions(): List<SessionRow>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDay(day: DailyRow): Long
    @Query("UPDATE daily_activity SET answered = answered + 1 WHERE date = :date")
    suspend fun incrementDay(date: String)
}

@Database(
    entities = [PackRow::class, ExerciseRow::class, GrammarRow::class, SessionRow::class,
        AttemptRow::class, BookmarkRow::class, ReviewRow::class, DailyRow::class],
    version = 2,
    exportSchema = true,
)
abstract class LabDatabase : RoomDatabase() {
    abstract fun dao(): LabDao
}

val ENGLISH_CATALOG_MIGRATION = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE packs ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE packs SET archived = 1 WHERE builtIn = 1")

        // Keep exercise IDs and token indices: old drafts and attempts refer to both.
        rewriteJson(db, "packs") { PackCodec.write(PackCodec.json.decodeFromString<QuestionPack>(it)) }
        rewriteJson(db, "exercises") { PackCodec.json.encodeToString(PackCodec.json.decodeFromString<Exercise>(it)) }
    }

    private fun rewriteJson(db: SupportSQLiteDatabase, table: String, sanitize: (String) -> String) {
        val rows = db.query("SELECT id, json FROM $table").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getString(1)) }
        }
        val statement = db.compileStatement("UPDATE $table SET json = ? WHERE id = ?")
        statement.use {
            for ((id, raw) in rows) {
                val clean = sanitize(raw)
                if (clean != raw) {
                    it.bindString(1, clean)
                    it.bindString(2, id)
                    it.executeUpdateDelete()
                }
            }
        }
    }
}
