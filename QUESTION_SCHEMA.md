# Question schema

Word packs use the original `toefl-2026.v1` JSON envelope. SentenceLab accepts a task drill, or a writing-only section that contains Build a Sentence tasks exclusively. A mixed or unsupported task produces an error with its JSON path. To bring exercises from a mixed upstream test, copy the Build a Sentence tasks into a task drill with a distinct pack ID.

```json
{
  "meta": {
    "schema_version": "toefl-2026.v1",
    "test_id": "campus-printing-1",
    "title": "Campus printing",
    "scope": "task"
  },
  "writing": {
    "tasks": [{
      "id": "printing",
      "type": "build_a_sentence",
      "instructions": "Complete the reply.",
      "items": [{
        "id": "q1",
        "prompt": "Do I still have to print the sign?",
        "template": "We [[1]] [[2]] [[3]] [[4]] [[5]].",
        "bank": ["printed", "sign", "yet", "already", "the", "have"],
        "answers": [5, 3, 0, 4, 1],
        "correct_sentence": "We have already printed the sign.",
        "explanation": "Put already between have and the past participle.",
        "sentencelab": {
          "level": "B1",
          "tags": ["present_perfect", "adverbs"],
          "translation_ru": "Мы уже распечатали объявление.",
          "explanation_ru": "Already можно поставить между have и причастием printed.",
          "alternatives": [{
            "answers": [3, 5, 0, 4, 1],
            "correct_sentence": "We already have printed the sign."
          }]
        }
      }]
    }]
  }
}
```

- Use `[[1]]` through `[[n]]` in order. In word mode use at least four blanks and at most one printed hint word. Each bank entry is a single bare word. Put final punctuation in the template.
- The bank has one entry per blank plus one or two distractors. `answers` is a list of distinct zero-based bank indices. Use separate indices for repeated words. All answer keys must reconstruct their stated sentences, ignoring spacing and case during pack validation.
- `prompt_speaker` and `explanation` are optional upstream fields. SentenceLab displays English or Russian explanations when available. It displays translations only when the learner allows them.
- `total_seconds` in a writing task sets its shared timer. The upstream fallback is 39 seconds per item. A generic ten-question exam assembled from the library defaults to 390 seconds. A ten-question exam selected from a single imported task uses that task's timing.
- Pack IDs are unique in the library. Task IDs are unique within the pack. Item IDs are unique within a task. SentenceLab additionally compares normalized prompts and correct replies to detect repeated content across packs.
- Android metadata lives in the optional `sentencelab` object. `level` accepts A2, B1, B2, or C1. `tags` holds taxonomy IDs used for filtering. `translation_ru`, `explanation_ru`, `distractors_en`, and `distractors_ru` are optional. `alternatives` lists extra, explicitly authored answer keys. The original upstream grader recognizes the canonical `answers` field.
- `format: "PHRASES"` is a SentenceLab extension for multi-word tokens. Phrase exercises go to Phrase Practice and have no upstream word-mode compatibility.

The bundled packs are generated from `tools/question_bank.txt`. A heading defines the shared grammar pattern, bilingual feedback, and a default distractor. Each row specifies a conversation prompt, reply, Russian translation, and optional distractor override or accepted alternatives. Run `python3 tools/build_question_bank.py` or `py tools/build_question_bank.py` to regenerate the JSON, then run `:domain:test`. The generator checks lengths and token structure. The JVM suite checks the full grammar taxonomy, all key reconstructions, all distractor counts, complete metadata, and exercise uniqueness.

## Backup and progress formats

A `sentencelab.backup.v1` document contains imported packs, attempt records, session drafts, bookmarks, and due review records. The bundled packs are available from the installed app. Restore merges rows in one database transaction and preserves existing settings, progress, and active session. It rejects conflicting pack definitions and dangling exercise references. Version 1 accepts UTF-8 JSON up to 8 MiB through the Android file picker.

A `sentencelab.progress.v1` document contains attempts and sessions, including dates, response time, first-attempt or retry round, response text, and binary score. This export is intended for inspection. Use a backup for restore.
