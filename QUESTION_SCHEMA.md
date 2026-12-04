# Question schema

SentenceLab accepts the `toefl-2026.v1` JSON envelope from Free AI TOEFL Practice: a task drill or a writing-only section with Build a Sentence tasks. For a full or mixed test, extract its `build_a_sentence` tasks into a new task drill. Unsupported sections and task types produce validation errors with JSON paths.

```json
{
  "meta": {
    "schema_version": "toefl-2026.v1",
    "test_id": "campus-lab-1",
    "title": "Lab hours",
    "scope": "task"
  },
  "writing": {
    "tasks": [{
      "id": "lab-hours",
      "type": "build_a_sentence",
      "instructions": "Arrange the words and phrases to complete the reply.",
      "items": [{
        "id": "q1",
        "prompt": "The building is open on Saturdays now.",
        "template": "Could [[1]] [[2]] whether [[3]] [[4]] on Saturdays?",
        "bank": ["is open", "you", "the computer lab", "are open", "tell me"],
        "answers": [1, 4, 2, 0],
        "correct_sentence": "Could you tell me whether the computer lab is open on Saturdays?",
        "explanation": "After whether, put the computer lab before is open. Only the outer question starts with could you.",
        "sentencelab": {
          "format": "MIXED",
          "level": "B1",
          "tags": ["embedded_questions", "whether_if"],
          "topic": "campus",
          "detail": "A question inside a sentence keeps statement order. Say whether the lab is open, not whether is the lab open.",
          "examples": ["Can you tell me whether the shuttle is running?"],
          "distractor_notes": {"are open": "The computer lab is one place, so use is open."}
        }
      }]
    }]
  }
}
```

## Authoring rules

- For contemporary TOEFL iBT–style items, set `sentencelab.format` to `MIXED`. Aim for **4–7** blanks. The validator accepts 2–30. Each blank holds one choice: a single word or a short phrase. Fixed words can occur anywhere; use consecutive `[[1]]`, `[[2]]`, etc. Add spaces at word boundaries and put punctuation in `template`, ending with a period or question mark. Keep choices unpunctuated apart from word-internal marks such as apostrophes and hyphens.
- Supply one choice per blank plus zero, one, or two distractors. Prefer zero or one. Shuffle choices and supply distinct zero-based indices in `answers`. Repeated words have separate indices; scoring treats identical labels interchangeably. SentenceLab capitalizes the opening character when rendering, but checks capitalization elsewhere in `MIXED` keys. Keys must reconstruct `correct_sentence`, including punctuation.
- Use natural English in both turns, explanations, and all other displayed text. Optional `prompt_speaker` labels the first speaker. `explanation` is the short rule and rationale. `sentencelab.detail` and up to two `examples` supply the expanded lesson. Use `distractor_notes` to associate an unused choice with its reason; use the exact label from the bank.
- `level` is the internal A2–C1 band. `topic` is a situation slug such as `transit` or `workplace`; `tags` are grammar taxonomy IDs. Explicit `alternatives` have their own `answers` and `correct_sentence`. The grader accepts only validated keys.
- When absent, `format` defaults to legacy `WORDS`, which retains upstream single-word rules. Old SentenceLab `PHRASES` items also remain importable. The upstream application does not accept the new mixed-format rules. Legacy translation and non-English explanation metadata is ignored and not written on export.
- Pack IDs are unique in the library. Task IDs are unique within a pack, and item IDs are unique within a task. `total_seconds`, if supplied, sets the shared timer for a ten-item session from one task. The default SentenceLab exam timer is 390 seconds.

## Bundled bank

`tools/content/{a2,b1,b2,c1}.txt` contains the authored dialogue and grammar notes. A heading defines a teaching pattern. Each row supplies a topic, first speaker, and `/`-separated pieces of the second speaker's reply. `{Braces}` mark fixed text. Optional fields list extra choices with individual reasons and explicit alternate orders.

Run `python3 tools/build_question_bank.py` to regenerate the JSON, `python3 tools/build_question_bank.py --check` to check exact reproducibility, and `./gradlew :domain:test` to validate every item with the app's parser and scoring engine. `--counts A2 B1 B2 C1` changes the authoring quota check. See [CONTENT_QUALITY_REPORT.md](CONTENT_QUALITY_REPORT.md) for the separate linguistic review.

## Backups and progress

- `sentencelab.backup.v2` contains imported packs, attempts, sessions, bookmarks, reviews, and archived built-in packs needed to resolve legacy exercise IDs. Current built-in packs are supplied by the app. Restore merges in one transaction and does not overwrite conflicting packs or an active session.
- Version 1 backups remain readable. They did not embed the then-current built-in packs. When restoring such a backup on a fresh installation, attempts and review records are retained, but a draft referencing an unavailable old item cannot be resumed.
- `sentencelab.progress.v1` is an inspection export of attempts and sessions. Use a backup for restore. Import and restore accept UTF-8 JSON files up to 8 MiB.
