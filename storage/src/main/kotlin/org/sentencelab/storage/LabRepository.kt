package org.sentencelab.storage

import android.content.Context
import androidx.room.withTransaction
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.sentencelab.domain.*

data class LibraryExercise(
    val id: String,
    val packId: String,
    val taskId: String,
    val taskSeconds: Int,
    val item: Exercise,
    val builtIn: Boolean = false,
    val archived: Boolean = false,
)

data class PackInfo(val id: String, val title: String, val builtIn: Boolean, val archived: Boolean)
data class RecentSession(val draft: SessionDraft, val ended: Long)

@Serializable
private data class StoredSession(val draft: SessionDraft, val ended: Long?, val active: Boolean = false)

@Serializable
private data class Backup(
    val format: String,
    val packs: List<String>,
    val attempts: List<AttemptRecord>,
    val bookmarks: List<BookmarkRow>,
    val reviews: List<ReviewRow>,
    val sessions: List<StoredSession> = emptyList(),
    val archivedPacks: List<String> = emptyList(),
)

@Serializable
private data class ProgressExport(
    val format: String,
    val attempts: List<AttemptRecord>,
    val sessions: List<StoredSession>,
)

class DuplicatePack(val detail: String) : IllegalArgumentException(detail)

class LabRepository(private val context: Context, private val db: LabDatabase) {
    private val dao = db.dao()
    private val json = PackCodec.json
    val exercises = dao.exercises().map { rows ->
        withContext(Dispatchers.Default) {
            rows.map { (row, builtIn, archived) ->
                LibraryExercise(row.id, row.packId, row.taskId, row.taskSeconds, json.decodeFromString(row.json), builtIn, archived)
            }
        }
    }
    val packs = dao.packs().map { rows -> rows.map { PackInfo(it.id, it.title, it.builtIn, it.archived) } }
    val attempts = dao.attempts().map { rows -> rows.map { json.decodeFromString<AttemptRecord>(it.json) } }
    val reviews = dao.reviews()
    val bookmarks = dao.bookmarks().map { rows -> rows.mapTo(mutableSetOf()) { it.exerciseId } }
    val recent = dao.recent().map { rows ->
        rows.map { RecentSession(json.decodeFromString(it.json), requireNotNull(it.ended)) }
    }

    suspend fun seed() = withContext(Dispatchers.IO) {
        val installed = dao.packIds().toSet()
        val missing = context.assets.list("packs").orEmpty().filter { it.endsWith(".json") }
            .filterNot { it.removeSuffix(".json") in installed }.sorted()
        if (missing.isNotEmpty()) {
            val packs = missing.map { asset ->
                context.assets.open("packs/$asset").bufferedReader().use { PackCodec.read(it.readText()) }
                    .also { check(it.meta.id == asset.removeSuffix(".json")) }
            }
            db.withTransaction {
                for (pack in packs) if (dao.pack(pack.meta.id) == null) savePack(pack, builtIn = true)
            }
        }
    }

    suspend fun importPack(raw: String): Int = withContext(Dispatchers.Default) {
        val pack = PackCodec.read(raw)
        db.withTransaction { savePack(pack) }
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.encodeToByteArray()).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private suspend fun savePack(pack: QuestionPack, builtIn: Boolean = false, archived: Boolean = false): Int {
        if (dao.pack(pack.meta.id) != null) throw DuplicatePack(pack.meta.id)
        val fingerprints = dao.fingerprints().toMutableSet()
        val rows = pack.writing.tasks.flatMap { task ->
            task.items.map { original ->
                val level = original.sentencelab.level ?: when (pack.meta.difficulty) {
                    "band-4" -> Level.B1
                    "band-5" -> Level.B2
                    "band-6" -> Level.C1
                    else -> null
                }
                val item = original.copy(sentencelab = original.sentencelab.copy(level = level))
                val fingerprint = digest(json.encodeToString(listOf(
                    item.sentencelab.format.name, SentenceEngine.normalize(item.prompt).lowercase(),
                    SentenceEngine.normalize(item.sentence).lowercase(),
                )))
                if (!fingerprints.add(fingerprint)) throw DuplicatePack("${task.id} / ${item.id}")
                ExerciseRow(
                    digest(json.encodeToString(listOf(pack.meta.id, task.id, item.id))),
                    pack.meta.id, task.id, task.durationSeconds, fingerprint, json.encodeToString(item),
                )
            }
        }
        dao.insertPack(PackRow(pack.meta.id, pack.meta.title, PackCodec.write(pack), builtIn, archived))
        dao.insertExercises(rows)
        dao.insertGrammar((grammarTopics + pack.writing.tasks.flatMap { t -> t.items.flatMap { it.sentencelab.tags } })
            .distinct().map(::GrammarRow))
        return rows.size
    }

    suspend fun toggleBookmark(id: String) = db.withTransaction {
        if (dao.bookmarked(id)) dao.removeBookmark(id) else dao.saveBookmark(BookmarkRow(id))
    }

    suspend fun loadActive(): SessionDraft? = dao.active()?.let { json.decodeFromString(it.json) }

    suspend fun start(draft: SessionDraft) = db.withTransaction {
        dao.clearActive()
        dao.saveSession(row(draft, null, active = true))
    }

    suspend fun dismiss() = dao.clearActive()

    /** An independent, completed one-item session: never touches clearActive or the resumable draft. */
    suspend fun recordUnlockPractice(draft: SessionDraft, now: Long) = db.withTransaction {
        require(draft.options.mode == Mode.UNLOCK && draft.closed && draft.queue.size == 1 && draft.index == 0)
        val queued = draft.current
        val puzzle = queued.puzzle
        require(puzzle.graded && !puzzle.skipped && puzzle.round == 0 && puzzle.elapsedMillis >= 0)
        val source = requireNotNull(dao.exercise(queued.exerciseId))
        val item = json.decodeFromString<Exercise>(source.json)
        val result = SentenceEngine.evaluate(item, puzzle.slots)
        require(result.outcome != Outcome.INCOMPLETE)
        val existing = dao.session(draft.id)
        if (existing != null) {
            require(existing.json == json.encodeToString(draft))
            return@withTransaction
        }
        dao.saveSession(row(draft, now, active = false))
        record(AttemptRecord(
            "${draft.id}:0:0", draft.id, queued.exerciseId, 0, 0, now, activityDate(now),
            result.outcome == Outcome.CORRECT, puzzle.elapsedMillis, result.response,
            item.sentencelab.level, item.sentencelab.tags,
        ), updateReview = true)
    }

    suspend fun commit(draft: SessionDraft, attempts: List<AttemptRecord>, now: Long) = db.withTransaction {
        check(dao.active()?.id == draft.id) { "This practice session is no longer active." }
        dao.saveSession(row(draft, now.takeIf { draft.closed }, active = true))
        for (attempt in attempts) record(attempt, updateReview = true)
    }

    private fun row(draft: SessionDraft, ended: Long?, active: Boolean) =
        SessionRow(draft.id, draft.openedAtMillis, ended, active, json.encodeToString(draft))

    private suspend fun record(attempt: AttemptRecord, updateReview: Boolean) {
        val existing = dao.insertAttempt(AttemptRow(attempt.id, attempt.exerciseId, attempt.date, json.encodeToString(attempt)))
        if (existing == -1L || attempt.incomplete) return
        if (dao.insertDay(DailyRow(attempt.date, 1)) == -1L) dao.incrementDay(attempt.date)
        if (!updateReview || attempt.round > 0) return
        val before = dao.review(attempt.exerciseId)?.let { ReviewSchedule(LocalDate.parse(it.due), it.step) }
        val after = ReviewSchedule.update(before, attempt.correct, LocalDate.parse(attempt.date))
        if (after != null && after != before) dao.saveReview(ReviewRow(attempt.exerciseId, after.due.toString(), after.consecutiveCorrect))
    }

    suspend fun exportPack(id: String): String = PackCodec.write(json.decodeFromString<QuestionPack>(requireNotNull(dao.pack(id)).json))

    suspend fun exportProgress(): String = db.withTransaction {
        json.encodeToString(ProgressExport("sentencelab.progress.v1", attemptsForExport(), sessionsForExport()))
    }

    suspend fun backup(): String = db.withTransaction {
        val packs = dao.allPacks()
        json.encodeToString(Backup(
            format = "sentencelab.backup.v2",
            packs = packs.filterNot { it.builtIn }.map { it.json },
            attempts = attemptsForExport(),
            bookmarks = dao.allBookmarks(),
            reviews = dao.allReviews(),
            sessions = sessionsForExport(),
            archivedPacks = packs.filter { it.archived }.map { it.json },
        ))
    }

    private suspend fun attemptsForExport() = dao.allAttempts().map { json.decodeFromString<AttemptRecord>(it.json) }

    private suspend fun sessionsForExport() = dao.allSessions().map {
        StoredSession(json.decodeFromString(it.json), it.ended, it.active)
    }

    suspend fun restore(raw: String): Int = withContext(Dispatchers.Default) {
        val backup = json.decodeFromString<Backup>(raw)
        require(backup.format in setOf("sentencelab.backup.v1", "sentencelab.backup.v2")) { "Unsupported backup version." }
        val packs = backup.packs.map(PackCodec::read)
        val archivedPacks = backup.archivedPacks.map(PackCodec::read)
        db.withTransaction {
            for ((pack, archived) in packs.map { it to false } + archivedPacks.map { it to true }) {
                val existing = dao.pack(pack.meta.id)
                if (existing == null) savePack(pack, builtIn = archived, archived = archived)
                else if (json.decodeFromString<QuestionPack>(existing.json) != pack) throw DuplicatePack(pack.meta.id)
            }
            val exerciseIds = (backup.attempts.map { it.exerciseId } + backup.bookmarks.map { it.exerciseId } +
                backup.reviews.map { it.exerciseId } + backup.sessions.flatMap { it.draft.queue.map(QueuedItem::exerciseId) }).toSet()
            val sources = exerciseIds.associateWith { id ->
                dao.exercise(id)?.let { json.decodeFromString<Exercise>(it.json) }
            }
            require(backup.sessions.count { it.active } <= 1)
            for ((draft, ended, active) in backup.sessions) {
                require(draft.index in draft.queue.indices && draft.closed == (ended != null))
                var resumable = true
                draft.queue.forEach {
                    val item = sources.getValue(it.exerciseId)
                    val puzzle = it.puzzle
                    if (item == null) {
                        // Version 1 backups did not embed the old built-in packs.
                        resumable = false
                        return@forEach
                    }
                    require(puzzle.slots.size == item.answers.size && puzzle.bankOrder.distinct() == puzzle.bankOrder)
                    require(puzzle.bankOrder.all { token -> token in item.bank.indices })
                    require(puzzle.slots.filterNotNull().all { token -> token in puzzle.bankOrder })
                }
                dao.importSession(row(draft, ended, active = active && resumable && dao.active() == null))
            }
            for (attempt in backup.attempts) {
                if (attempt.id != "${attempt.sessionId}:${attempt.question}:${attempt.round}" ||
                    attempt.question < 0 || attempt.round < 0 || attempt.elapsedMillis < 0 ||
                    (attempt.incomplete && attempt.correct)) throw IllegalArgumentException("Malformed backup attempt.")
                LocalDate.parse(attempt.date)
                record(attempt, updateReview = false)
            }
            for (bookmark in backup.bookmarks) dao.saveBookmark(bookmark)
            for (review in backup.reviews) {
                LocalDate.parse(review.due)
                require(review.step in 0..5)
                if (dao.review(review.exerciseId) == null) dao.saveReview(review)
            }
            backup.attempts.size
        }
    }
}

fun activityDate(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()
