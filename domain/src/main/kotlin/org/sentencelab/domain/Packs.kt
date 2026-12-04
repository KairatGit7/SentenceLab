package org.sentencelab.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

const val UPSTREAM_SCHEMA = "toefl-2026.v1"
const val MAX_FILE_BYTES = 8 * 1024 * 1024

@Serializable
enum class Level { A2, B1, B2, C1 }
@Serializable
enum class Format { WORDS, PHRASES, MIXED }

@Serializable
data class Education(
    val level: Level? = null,
    val tags: List<String> = emptyList(),
    val topic: String = "",
    val detail: String = "",
    val examples: List<String> = emptyList(),
    @SerialName("distractor_notes") val distractorNotes: Map<String, String> = emptyMap(),
    @SerialName("distractors_en") val distractorsEn: String = "",
    val alternatives: List<AnswerKey> = emptyList(),
    val format: Format = Format.WORDS,
)

@Serializable
data class AnswerKey(
    val answers: List<Int>,
    @SerialName("correct_sentence") val sentence: String,
)

@Serializable
data class Exercise(
    val id: String,
    @SerialName("prompt_speaker") val speaker: String = "",
    val prompt: String,
    val template: String,
    val bank: List<String>,
    val answers: List<Int>,
    @SerialName("correct_sentence") val sentence: String,
    val explanation: String = "",
    val sentencelab: Education = Education(),
) {
    val keys get() = listOf(AnswerKey(answers, sentence)) + sentencelab.alternatives
    val possibleTokens get() = keys.flatMap { it.answers }.toSet()
}

@Serializable
data class SentenceTask(
    val id: String,
    val instructions: String,
    val items: List<Exercise>,
    @SerialName("total_seconds") val totalSeconds: Int? = null,
    val type: String = "build_a_sentence",
) {
    val durationSeconds get() = totalSeconds ?: (items.size * 39).coerceAtLeast(30)
}

@Serializable
data class PackMeta(
    @SerialName("test_id") val id: String,
    val title: String,
    val difficulty: String? = null,
    val created: String? = null,
    val timing: JsonObject? = null,
    @SerialName("schema_version") val version: String = UPSTREAM_SCHEMA,
    val scope: String = "task",
)

@Serializable
data class Writing(val tasks: List<SentenceTask>)

@Serializable
data class QuestionPack(val meta: PackMeta, val writing: Writing)

data class Issue(val path: String, val reason: String)
class InvalidPack(val issues: List<Issue>) : IllegalArgumentException(
    issues.joinToString("\n") { "${it.path}: ${it.reason}" },
)

object PackCodec {
    val json = Json { ignoreUnknownKeys = true }
    private val exportJson = Json(json) { prettyPrint = true; encodeDefaults = true; explicitNulls = false }

    fun read(raw: String): QuestionPack {
        val root = try {
            json.parseToJsonElement(raw.trim().removePrefix("\uFEFF")) as? JsonObject
        } catch (error: SerializationException) {
            throw InvalidPack(listOf(Issue("$", error.message.orEmpty().lineSequence().first().take(200))))
        } ?: throw InvalidPack(listOf(Issue("$", "Expected a JSON object.")))
        val issues = mutableListOf<Issue>()
        val metaObject = root["meta"] as? JsonObject
        val meta = decode<PackMeta>(metaObject, "$.meta", issues)
        if (metaObject?.get("schema_version") == null) {
            issues += Issue("$.meta.schema_version", "Required. Use toefl-2026.v1.")
        }
        for (section in listOf("reading", "listening", "speaking")) {
            if (section in root) issues += Issue("$.$section", "This section is unsupported. Import a Build a Sentence drill.")
        }
        val tasks = ((root["writing"] as? JsonObject)?.get("tasks") as? JsonArray)
        if (tasks.isNullOrEmpty()) issues += Issue("$.writing.tasks", "Provide at least one Build a Sentence task.")
        val taskIds = mutableSetOf<String>()
        val parsed = tasks.orEmpty().mapIndexedNotNull { index, entry ->
            val path = "$.writing.tasks[$index]"
            val obj = entry as? JsonObject
            val type = (obj?.get("type") as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (type != "build_a_sentence") {
                issues += Issue("$path.type", "Unsupported task type ${type.orEmpty()}. Expected build_a_sentence.")
                return@mapIndexedNotNull null
            }
            val task = decode<SentenceTask>(JsonObject(obj.orEmpty() - "items" + ("items" to JsonArray(emptyList()))), path, issues)
            val items = obj["items"] as? JsonArray
            if (items.isNullOrEmpty()) issues += Issue("$path.items", "Provide at least one exercise.")
            val ids = mutableSetOf<String>()
            val exercises = items.orEmpty().mapIndexedNotNull { i, value ->
                val itemPath = "$path.items[$i]"
                decode<Exercise>(value, itemPath, issues)?.also {
                    if (!ids.add(it.id)) issues += Issue("$itemPath.id", "Duplicate item ID in this task.")
                    issues += SentenceEngine.validate(it, itemPath)
                }
            }
            task?.copy(items = exercises)?.also {
                if (it.id.isBlank() || !taskIds.add(it.id)) issues += Issue("$path.id", "Use a unique nonempty task ID.")
                if (it.instructions.isBlank() || hasNonLatinLetters(it.instructions)) {
                    issues += Issue("$path.instructions", "Provide instructions in English.")
                }
                if (it.totalSeconds != null && it.totalSeconds !in 1..86_400) {
                    issues += Issue("$path.total_seconds", "Use a positive timer of at most 86400 seconds.")
                }
            }
        }
        if (meta != null) {
            if (meta.version != UPSTREAM_SCHEMA) issues += Issue("$.meta.schema_version", "Expected $UPSTREAM_SCHEMA.")
            if (meta.id.isBlank() || meta.id.length > 160) issues += Issue("$.meta.test_id", "Use a nonempty ID of at most 160 characters.")
            if (meta.title.isBlank()) issues += Issue("$.meta.title", "Title is required.")
            if (hasNonLatinLetters(meta.title)) issues += Issue("$.meta.title", "Use English text.")
            if (meta.scope !in listOf("task", "section")) issues += Issue("$.meta.scope", "Use task or a writing-only section.")
        }
        if (issues.isNotEmpty() || meta == null) throw InvalidPack(issues.take(100))
        return QuestionPack(meta, Writing(parsed))
    }

    fun write(pack: QuestionPack): String = exportJson.encodeToString(pack)

    private inline fun <reified T> decode(value: JsonElement?, path: String, issues: MutableList<Issue>): T? =
        try {
            if (value == null) throw SerializationException("Required object is missing.")
            json.decodeFromJsonElement<T>(value)
        } catch (error: SerializationException) {
            val message = error.message.orEmpty().lineSequence().first().take(200)
            val suffix = Regex("""path: \$(\S*)""").find(message)?.groupValues?.get(1).orEmpty()
            val field = Regex("""Field(?:s)? '([^']+)'""").find(message)?.groupValues?.get(1)
            issues += Issue(path + suffix.ifEmpty { field?.let { ".$it" }.orEmpty() }, message)
            null
        }
}

/** Detect obvious non-English scripts while allowing accents in names and loanwords. */
internal fun hasNonLatinLetters(text: String): Boolean = text.codePoints().anyMatch {
    Character.isLetter(it) && Character.UnicodeScript.of(it) != Character.UnicodeScript.LATIN
}
