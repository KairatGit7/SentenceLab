package org.sentencelab.domain

enum class Outcome { CORRECT, INCORRECT, INCOMPLETE }
data class Evaluation(
    val outcome: Outcome,
    val response: String,
    val correction: String,
    val mismatches: Set<Int>,
    val usedDistractorNotes: Map<String, String> = emptyMap(),
) {
    val points get() = if (outcome == Outcome.CORRECT) 1 else 0
}

sealed interface TemplatePart {
    data class Fixed(val text: String) : TemplatePart
    data class Blank(val number: Int) : TemplatePart
}

/** Template parsing and binary scoring adapted from Free AI TOEFL Practice (MIT). */
object SentenceEngine {
    private val slot = Regex("""\[\[(\d+)]]""")
    private val whitespace = Regex("""\s+""")
    private const val WORD = "[\\p{sc=Latin}0-9]+(?:['’\\-][\\p{sc=Latin}0-9]+)*"
    private val word = Regex(WORD)
    private val phrase = Regex("$WORD(?: $WORD)*")
    private val interiorPunctuation = Regex("""[,;:!?.—–"“”()\[\]]""")
    private val joinedBlank = Regex("""[\p{L}\p{N}]\[\[|]](?:\[\[|[\p{L}\p{N}])""")

    fun parse(template: String): List<TemplatePart> = buildList {
        var cursor = 0
        for (match in slot.findAll(template)) {
            if (match.range.first > cursor) add(TemplatePart.Fixed(template.substring(cursor, match.range.first)))
            add(TemplatePart.Blank(match.groupValues[1].toIntOrNull() ?: 0))
            cursor = match.range.last + 1
        }
        if (cursor < template.length) add(TemplatePart.Fixed(template.substring(cursor)))
    }

    fun count(item: Exercise) = item.answers.size

    fun render(template: String, words: List<String?>): String = normalize(
        parse(template).joinToString("") { part ->
            when (part) {
                is TemplatePart.Fixed -> part.text
                is TemplatePart.Blank -> words.getOrNull(part.number - 1) ?: "_____"
            }
        },
    ).replaceFirstChar { it.titlecase() }

    fun normalize(text: String) = text.replace(whitespace, " ").trim()

    fun tokenLabel(item: Exercise, token: Int, position: Int? = null): String {
        val label = item.bank[token]
        if (item.sentencelab.format == Format.MIXED) {
            return if (position == 0 && item.template.trimStart().startsWith("[[")) {
                label.replaceFirstChar { it.titlecase() }
            } else label
        }
        val firstWord = label.substringBefore(' ')
        val ownsCapital = firstWord == "I" || firstWord.startsWith("I'") || firstWord.startsWith("I’") ||
            (firstWord.length > 1 && firstWord.any { it.isLetter() } && firstWord == firstWord.uppercase()) ||
            (firstWord.first().isUpperCase() &&
                Regex("""(?<![A-Za-z])${Regex.escape(firstWord)}(?![A-Za-z])""").containsMatchIn(item.sentence.drop(1)))
        return when {
            position == 0 && parse(item.template).firstOrNull { it !is TemplatePart.Fixed || it.text.isNotBlank() } is TemplatePart.Blank ->
                label.replaceFirstChar { it.titlecase() }
            ownsCapital -> label
            else -> label.replaceFirstChar { it.lowercase() }
        }
    }

    fun evaluate(item: Exercise, placed: List<Int?>): Evaluation {
        val words = List(count(item)) { i -> placed.getOrNull(i)?.let(item.bank::getOrNull) }
        val ids = placed.filterNotNull()
        val complete = placed.size == count(item) && words.none { it == null } && ids.size == ids.toSet().size
        val closest = item.keys.minBy { key ->
            key.answers.indices.count { i -> item.bank[key.answers[i]] != words[i] }
        }
        val mismatches = closest.answers.indices.filterTo(mutableSetOf()) { i -> item.bank[closest.answers[i]] != words[i] }
        val outcome = when {
            !complete -> Outcome.INCOMPLETE
            mismatches.isEmpty() -> Outcome.CORRECT
            else -> Outcome.INCORRECT
        }
        return Evaluation(
            outcome,
            render(item.template, List(count(item)) { i -> placed.getOrNull(i)?.takeIf { it in item.bank.indices }?.let { tokenLabel(item, it, i) } }),
            closest.sentence,
            mismatches,
            if (outcome == Outcome.INCORRECT) {
                item.sentencelab.distractorNotes.filterKeys { it in words }
            } else emptyMap(),
        )
    }

    fun validate(item: Exercise, path: String = "$"): List<Issue> = buildList {
        fun issue(field: String, reason: String) = add(Issue("$path.$field", reason))
        if (item.id.isBlank() || item.id.length > 160) issue("id", "Use a nonempty ID of at most 160 characters.")
        if (item.prompt.isBlank()) issue("prompt", "A conversation prompt is required.")
        val education = item.sentencelab
        for ((field, text) in mapOf(
            "prompt" to item.prompt, "prompt_speaker" to item.speaker, "explanation" to item.explanation,
            "sentencelab.detail" to education.detail, "sentencelab.examples" to education.examples.joinToString(" "),
            "sentencelab.tags" to education.tags.joinToString(" "), "sentencelab.topic" to education.topic,
            "sentencelab.distractors_en" to education.distractorsEn,
            "sentencelab.distractor_notes" to education.distractorNotes.values.joinToString(" "),
        )) if (hasNonLatinLetters(text)) issue(field, "Use English text.")
        val parts = parse(item.template)
        val slots = parts.filterIsInstance<TemplatePart.Blank>().map { it.number }
        val fixed = parts.filterIsInstance<TemplatePart.Fixed>().joinToString(" ") { it.text }
        if (fixed.any { it == '[' || it == ']' } || slots != (1..slots.size).toList()) {
            issue("template", "Use consecutive blanks [[1]], [[2]], and so on in order.")
        }
        val wordMode = education.format == Format.WORDS
        val mixed = education.format == Format.MIXED
        val minSlots = if (wordMode) 4 else 2
        if (slots.size !in minSlots..30) issue("template", "Use $minSlots to 30 blanks.")
        if (wordMode && word.findAll(fixed).count() > 1) issue("template", "Print at most one hint word.")
        val minDistractors = if (mixed) 0 else 1
        if (item.bank.size - slots.size !in minDistractors..2) {
            issue("bank", "Supply one token per blank plus $minDistractors to 2 distractors.")
        }
        if (mixed && (joinedBlank.containsMatchIn(item.template) || item.template.trim().lastOrNull() !in listOf('.', '?'))) {
            issue("template", "Separate word boundaries with spaces and end the template with a period or question mark.")
        }
        item.bank.forEachIndexed { i, token ->
            if (token.length > 80 || !(if (wordMode) word else phrase).matches(token)) {
                issue("bank[$i]", if (wordMode) "Expected a bare single word." else "Expected a word or phrase without punctuation.")
            }
        }
        if (education.examples.size > 2 || education.examples.any(String::isBlank)) {
            issue("sentencelab.examples", "Supply up to two complete, nonempty examples.")
        }
        val usedLabels = item.possibleTokens.mapNotNull(item.bank::getOrNull).map { it.lowercase() }.toSet()
        for ((token, note) in education.distractorNotes) {
            if (token !in item.bank || token.lowercase() in usedLabels || note.isBlank()) {
                issue("sentencelab.distractor_notes", "Only give notes for unused bank entries.")
            }
        }
        item.keys.forEachIndexed { i, key ->
            val prefix = if (i == 0) "" else "sentencelab.alternatives[${i - 1}]."
            if (wordMode && interiorPunctuation.containsMatchIn(key.sentence.trim().dropLast(1))) {
                issue(prefix + "correct_sentence", "Use punctuation only at the end of the reply.")
            }
            if (key.answers.size != slots.size) issue(prefix + "answers", "Expected ${slots.size} answer indices.")
            if (key.answers.toSet().size != key.answers.size) issue(prefix + "answers", "A bank entry can fill only one blank.")
            key.answers.forEachIndexed { j, index ->
                if (index !in item.bank.indices) issue(prefix + "answers[$j]", "Bank index is out of range.")
            }
            if (key.sentence.isBlank() || hasNonLatinLetters(key.sentence) || (key.answers.all { it in item.bank.indices } &&
                    !render(item.template, key.answers.map(item.bank::get)).equals(normalize(key.sentence), ignoreCase = !mixed))) {
                issue(prefix + "correct_sentence", "The template and answer indices must rebuild the exact sentence.")
            }
        }
    }
}
