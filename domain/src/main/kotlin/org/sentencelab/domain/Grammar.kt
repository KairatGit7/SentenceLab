package org.sentencelab.domain

val grammarTopics = listOf(
    "word_order", "agreement", "present_simple", "past_simple", "present_perfect", "past_perfect",
    "passive", "modals", "articles", "prepositions", "relative_clauses", "embedded_questions",
    "indirect_speech", "gerunds_infinitives", "adverbs", "comparisons", "objects", "complex_sentences",
    "clefts", "that_clauses", "whether_if",
)

data class GenerationRequest(val count: Int, val level: Level, val topics: Set<String>)

/** An optional future provider also returns raw JSON for validation by PackCodec. */
fun interface QuestionProvider {
    suspend fun generate(request: GenerationRequest): String
}

fun generationPrompt(request: GenerationRequest): String = """
    Write ${request.count} original TOEFL-style Build a Sentence conversations for CEFR ${request.level}.
    Focus on these grammar tags: ${request.topics.sorted().joinToString().ifBlank { "varied grammar" }}.
    Use campus, workplace and everyday contexts. Output only strict JSON, with no Markdown.
    Root: {"meta":{"schema_version":"toefl-2026.v1","test_id":"unique-pack-id","title":"Your title","scope":"task"},"writing":{"tasks":[{"id":"bas","type":"build_a_sentence","instructions":"Complete the reply.","items":[]}]}}
    Put all exercises in items. Each item needs id (unique within the task), prompt (English),
    optional prompt_speaker, template, bank, answers, correct_sentence and explanation (English).
    The template has consecutive [[1]], [[2]], etc., one blank per word, and at most one fixed
    hint word. Use 8–14 words in the reply and punctuation only at the end. Use a bank of
    bare single words with one or two plausible distractors. Duplicate words have separate
    indices. Use distinct zero-based answers that reconstruct correct_sentence exactly.
    In each item include "sentencelab":{"level":"${request.level}","tags":[],"translation_ru":"…","explanation_ru":"…","distractors_ru":"…","distractors_en":"…"}.
    If another word order is genuinely valid in context, include it in sentencelab.alternatives
    as an object with answers and correct_sentence. Check each conversation and all indices.
""".trimIndent()
