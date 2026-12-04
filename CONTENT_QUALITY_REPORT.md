# Content quality report — TOEFL iBT Build a Sentence (2026)

## ETS references reviewed

- [TOEFL iBT Test at a Glance](https://www.ets.org/pdfs/toefl/toefl-ibt-test-at-a-glance.pdf): test structure and the Build a Sentence task description and example in the Writing section.
- [TOEFL iBT Writing](https://www.ets.org/toefl/test-takers/ibt/about/content/writing.html): rearranging **words or phrases** into a grammatical sentence or question.
- [Preparing Students](https://www.ets.org/toefl/teachers-advisors-agents/ibt/teaching/preparing-students.html): index of the public 2026 materials; also inspected the [Writing lesson plans](https://www.ets.org/pdfs/toefl/toefl-ibt-lesson-plan-writing.pdf) and [Test Overview](https://www.ets.org/pdfs/toefl/toefl-ibt-test-overview.pdf).
- Full-length student practice tests [1](https://www.ets.org/pdfs/toefl/toefl-ibt-full-length-practice-test-1.pdf) and [2](https://www.ets.org/pdfs/toefl/toefl-ibt-full-length-practice-test-2.pdf); Teacher Resources practice tests [1](https://www.ets.org/pdfs/toefl/toefl-ibt-teachers-resources-practice-test-1.pdf), [2](https://www.ets.org/pdfs/toefl/toefl-ibt-teachers-resources-practice-test-2.pdf), [3](https://www.ets.org/pdfs/toefl/toefl-ibt-teachers-resources-practice-test-3.pdf), [4](https://www.ets.org/pdfs/toefl/toefl-ibt-teachers-resources-practice-test-4.pdf), and [5](https://www.ets.org/pdfs/toefl/toefl-ibt-teachers-resources-practice-test-5.pdf). The review covered the ten Build a Sentence items in each of these seven public PDFs. The exercise bank does not reproduce those items.

## What the public examples show

The first turn can be a question or a conversational statement. The reply can answer, react, or ask for a specific follow-up. Replies are generally short: from a few words in a direct question to a sentence with several clauses. The challenge often comes from deciding where the subject and helping verb go, or linking the inner question to the surrounding sentence. Everyday vocabulary and short movable chunks are common. The writing lesson identifies both composing questions and combining clauses as relevant practice.

| Measure | ETS sample PDFs, 70 items | SentenceLab bank, 300 items |
| --- | ---: | ---: |
| 4 / 5 / 6 / 7 blanks | 5 / 10 / 27 / 28 | 88 / 111 / 64 / 37 |
| No distractor / one / two | 44 / 26 / 0 | 105 / 191 / 4 |
| Reply is a question / statement | 43 / 27 | 76 / 224 |
| No fixed words (ignoring punctuation) | 18 | 107 |
| Fixed words at the start only / middle only / end only | 20 / 16 / 14 | 100 / 14 / 22 |
| Fixed words in more than one position | 2 | 57 |

The individual PDFs vary considerably: the first two teacher sets favor statements, while later sets and the student PDFs favor follow-up questions. The counts describe these documents, not ETS's live item bank or a test specification. No official A2–C1 proportions were inferred. The stock timed sampler deliberately draws longer items and roughly balances statements and questions; it targets seven replies with six or seven blanks and five without extra choices, when available. The larger practice catalog also includes short replies and concentrated grammar practice. The shared 6:30 clock is a SentenceLab setting; the official at-a-glance duration is for the entire Writing section.

## Bundled content

- **300 original dialogues**: A2 **45 (15%)**, B1 **105 (35%)**, B2 **120 (40%)**, C1 **30 (10%)**. These are configurable internal authoring targets.
- **267** replies require at least one phrase, and **33** use words alone. Replies contain **5–17 words**, with a median of **8.5**. Of the first turns, **209** are questions and **91** are statements.
- **10 items** have **11** additional accepted keys. Common alternatives include moving an adverb or moving a separable verb particle. Items with deliberate distractors have a reason for each extra choice.

### Grammar coverage

Counts are for all tags; items can appear in more than one category. The `primary_grammar` output from the generator also provides nonoverlapping counts.

| Grammar | Count | Grammar | Count |
| --- | ---: | --- | ---: |
| Direct questions | 48 | Embedded questions | 60 |
| Relative clauses | 20 | Noun clauses | 50 |
| What-clefts | 10 | That-clauses | 30 |
| Whether and if clauses | 10 | Subject–verb agreement | 44 |
| Direct and indirect objects | 49 | Prepositions | 25 |
| Gerunds and infinitives | 40 | Passive voice | 20 |
| Modal verbs | 29 | Reported speech | 10 |
| Adverb placement | 40 | Comparisons | 10 |
| Conditionals | 20 | Complex sentences | 35 |
| Simple present | 23 | Simple past | 39 |
| Present perfect | 20 | Past perfect | 20 |
| Articles and determiners | 9 | Basic word order | 43 |

### Conversation topics

| Topic | Items | Topic | Items |
| --- | ---: | --- | ---: |
| Classes | 12 | Assignments | 11 |
| Campus facilities | 27 | Libraries | 9 |
| Study groups | 12 | Registration | 9 |
| Internships | 7 | Work | 25 |
| Travel | 23 | Public transit | 12 |
| Shopping | 21 | Restaurants | 24 |
| Sports | 17 | Hobbies | 8 |
| Music | 17 | Movies | 12 |
| Technology | 20 | Social activities | 13 |
| Personal experiences | 16 | Everyday plans | 5 |

## Review method and results

1. **Linguistic review:** Write both turns as a pair. Read the resolved reply in context and check whether it answers the first speaker or follows naturally from their statement. Use everyday American English and choose difficulty by structure rather than vocabulary.
2. **Chunk and distractor review:** Inspect movable pieces and printed text in the author's line before shuffling. Consider changes a learner could reasonably make, especially movable time or manner phrases and pronoun, auxiliary, or preposition substitutions. Anchor ambiguous pieces, revise the wording, or add a validated alternate key. Keep extra choices related to the structure and write a specific English reason for each. Examples of edits include fixing potentially movable `yet`, accepting either position of `off` with a noun object, and excluding `on` as a distractor for `wait for` where it could be idiomatic.
3. **Teaching review:** Check the short rule, the longer contrast, and one or two follow-up examples by construction group. A selected distractor can trigger its own specific note. Other explanations teach the underlying structure without claiming to diagnose every wrong order.
4. **Structural verification:** `python3 tools/build_question_bank.py --check` reproduces all four versioned JSON packs. `./gradlew :domain:test` checks every exercise, rebuilds and scores all 300 canonical keys and 11 alternate keys, tests incomplete responses, verifies the quotas and topic coverage, and checks the untouched upstream fixture and English-only import/export behavior. Both passed locally.

## Limitations

- This is an author-level editorial review, not independent linguistic or psychometric validation. Natural language can admit additional contextual alternatives. The runtime uses documented answer keys and never claims that a position marker identifies the learner's exact misconception.
- Practice intentionally has more short statements and more contrast distractors than the public PDFs. The timed sampler narrows that gap. Device controls, interface, feedback, and timing are adapted for SentenceLab and do not reproduce the official test software or predict ETS scores.
- The import validator checks structure, obvious non-Latin learner-facing content, and selected metadata. It cannot infer fluency or reliably identify Latin-script languages. Review generated packs before using them in timed practice.
