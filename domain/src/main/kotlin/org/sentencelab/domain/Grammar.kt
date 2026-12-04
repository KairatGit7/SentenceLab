package org.sentencelab.domain

val grammarTopics = listOf(
    "word_order", "agreement", "present_simple", "past_simple", "present_perfect", "past_perfect",
    "passive", "modals", "articles", "prepositions", "relative_clauses", "embedded_questions",
    "indirect_speech", "gerunds_infinitives", "adverbs", "comparisons", "objects", "complex_sentences",
    "clefts", "that_clauses", "whether_if", "direct_questions", "noun_clauses", "conditionals",
)

data class GenerationRequest(val count: Int, val level: Level, val topics: Set<String>)

/** An optional future provider also returns raw JSON for validation by PackCodec. */
fun interface QuestionProvider {
    suspend fun generate(request: GenerationRequest): String
}

fun generationPrompt(request: GenerationRequest): String = """
    Write ${request.count} original TOEFL iBT (2026) Build a Sentence conversations for CEFR ${request.level}.
    Internal grammar targets: ${request.topics.sorted().joinToString().ifBlank { "varied grammar" }}.
    Use natural contemporary American English in both speaker turns. Vary campus, transit,
    work, shopping, social plans, food and hobbies. A first speaker may ask a question or
    make a statement; the reply can be a statement or a natural follow-up question.
    Match the 2026 task structure without copying or paraphrasing ETS questions. Let syntax,
    not specialized vocabulary, drive difficulty. Output only strict JSON, with no Markdown.
    Root: {"meta":{"schema_version":"toefl-2026.v1","test_id":"unique-pack-id","title":"Your title","scope":"task"},"writing":{"tasks":[{"id":"bas","type":"build_a_sentence","instructions":"Complete the reply.","items":[]}]}}
    Put all exercises in items. Each item needs id (unique within the task), prompt (English),
    optional prompt_speaker, template, bank, answers, correct_sentence and explanation (English).
    Target 4–7 consecutive blanks [[1]], [[2]], etc.; one blank takes one bank entry, which
    may be a single word or a short natural phrase. Keep movable phrases meaningful, not
    arbitrary adjacent words. Vary the length, placement of fixed words (start, middle, end,
    or none), and question versus statement forms. Put periods, question marks and any internal
    commas in the template, not the bank. Shuffle the bank; use distinct zero-based indices,
    even for repeated entries. Use lowercase movable words except I, proper names and acronyms.
    Capitalize the completed sentence. Use zero or one plausible extra choice in most items;
    use two only if neither creates another sensible answer. Prefer a related form or function
    word (such as was/were or to/for) to an unrelated word. Explain each extra choice.
    Each item has "sentencelab":{"format":"MIXED","level":"${request.level}","tags":[],"topic":"campus",
    "detail":"Explain the grammar in plain English and contrast a plausible mistake.",
    "examples":["A new example sentence."],"distractor_notes":{}}.
    Use an English topic slug and grammar tags. Write a short rule and word-order rationale
    in explanation, then a fuller contrast in detail and one or two original English examples.
    In distractor_notes map the exact extra token to its specific English explanation.
    Check each conversation, punctuation, case and index. Consider plausible alternative word
    orders; rewrite an ambiguous item or list every intended alternative in sentencelab.alternatives
    as an object with answers and correct_sentence. Do not include translations.
""".trimIndent()
