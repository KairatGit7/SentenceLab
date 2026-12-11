# Architecture

SentenceLab uses three Gradle modules. Each feature has its own screen and depends on shared state and design components.

| Module | Responsibility |
| --- | --- |
| `:domain` | Pure Kotlin sentence parsing, validation, binary scoring, editor state, attempt statistics, and review scheduling |
| `:storage` | Room entities and DAO, transactional repository, bundled packs, DataStore preferences, and backup serialization |
| `:app` | Hilt graph, AndroidX Navigation 3, adaptive Material 3 UI, localized resources, Android file pickers, and ViewModel |

The Android app uses Jetpack Compose and switches between bottom navigation and a rail at 600 dp. Practice removes the primary navigation and wraps both blanks and available word or phrase choices. The root ViewModel accepts actions and exposes an immutable StateFlow. Navigation and lifecycle visibility are distinct from the persisted practice session. The activity uses an English resource configuration; UI copy stays in Android resources for future localization, and obsolete language settings are removed by a DataStore migration.

## Grading and persistence

Each imported exercise is validated before saving. Answer slots hold unique bank indices. The engine compares the text behind those indices so identical copies are interchangeable. A complete reply is worth one point if it matches any validated key. Every other reply is worth zero. Feedback selects the accepted key with the fewest differing positions. A slot marker shows that difference and does not diagnose its cause. The expanded English explanation can give item-specific reasons for extra bank choices actually used; for other mistakes it teaches the relevant construction without guessing what the learner meant.

The ViewModel serializes mutations. A transition from an incomplete to a complete reply grades in immediate practice. Each action targets a session ID, question index, and retry round. Room writes the draft, attempt, daily count, and review update in one transaction. The attempt key is `sessionId:questionIndex:round`. A repeated insert cannot increment the counts twice. A retry increments the round, so it cannot change first-attempt statistics.

Room persists selected tokens, stable bank order, undo history, item position, and the shared deadline. A visible-item clock uses monotonic elapsed time for response duration. An exam uses a wall-clock deadline, so backgrounding or recreating the app does not restart the exam. When it expires, the attempt is finalized at the next timer check or foreground load. Its elapsed time can be affected by a manual device clock change.

Database version 2 has exported Room schemas under `storage/schemas`. The 1→2 migration keeps primary keys, bank indices, attempts, bookmarks, daily totals, review schedules, and drafts. It strips obsolete educational metadata from stored JSON and marks retired built-in packs archived. The new catalog is seeded in one transaction using versioned IDs; it does not replace existing rows in place. Retired items remain available through saved sessions, mistake review, and explicit Library selection. The database factory refuses unhandled version changes.

The default exam sampler uses the current curated catalog and varies slot counts, questions and statements, distractor presence, grammar and difficulty. For a pack-specific session, imports can still be practiced under a shared timer. Exam mode never uses the immediate feedback renderer before completion.

## Spaced review and statistics

A complete incorrect first attempt makes an exercise due today. A correct first attempt on or after the due date advances the interval through 1, 3, 7, 14, and 30 days. Another mistake resets the interval. An immediate retry does not alter the schedule. Study streaks count consecutive local dates with at least one complete response and can continue from yesterday if there has been no practice yet today.

The progress screen measures first attempts per question visit. Incomplete exam items contribute zero to first-attempt accuracy and are omitted from the count of questions answered and the average response time. Repeated mistakes are complete incorrect first attempts grouped by exercise. Topic recommendations use observed first-attempt accuracy in tagged exercises with at least two first attempts and at least one miss.

## Optional AI review

The `:domain` module builds a grammar-review prompt from the exercise and evaluated reply and enforces post-grading/post-exam eligibility. `:app` owns the OpenAI-compatible HTTPS Chat Completions transport, Android Keystore–encrypted connection store, settings UI, consent preview, and account handoff. No new third-party networking or security dependency is required.

The ViewModel snapshots the selected provider at consent time and checks the session ID, queue position, and retry round before invoking a model. Requests run outside the session-mutation mutex so the exam clock and persistence are not blocked. A single request can be active, with bounded request/response sizes and timeouts, no redirects, and no automatic retries. Provider errors are mapped to fixed messages; raw provider bodies and secrets are not logged or shown. Keys never enter observable UI state or saved instance state. The settings dialog uses a secure text field and secure window.

AI responses are plain selectable text, not rendered HTML or executable links. Up to twelve explanations remain in memory; starting/dismissing a session or changing/deleting the connection clears them. Requests cannot change scoring or database history. Copy/share is a user-driven alternative for accounts/subscriptions: it does not collect login credentials, call undocumented account APIs, or return the external chat response to SentenceLab.

### ChatGPT plan integration and conversational tutor

`ChatGptOAuth` implements OpenAI's documented dynamic OSS-agent registration with a stable per-installation host ID, issued per-user/workspace client IDs, a system-browser PKCE authorization-code flow, and a bounded callback listener bound exclusively to `127.0.0.1`. State, callback location, duplicate query fields, returning client ID, RS256 ID-token signature against the pinned OpenAI JWKS, issuer, audience, expiration, and nonce are verified before replacing any saved account. An identity-only grant is retained but cannot perform inference without `chatgpt.tokens.use.direct`. Pending attempts live only in memory and are canceled or expire, never restored without their verifier.

`ChatGptStore` encrypts separate account records, token sets, registration mappings, selected model, language, and host ID using a separate Android Keystore key. Tokens and ID-token hints do not enter `LabState`, saved instance state, logs, exports, or backups. `ChatGptAccount` serializes account changes and refresh-token rotation under a mutex, atomically persists refresh replacements, preserves credentials after transient errors, and clears terminally unusable refresh grants while retaining the registration. Sign-out discovers and validates OpenAI's revocation endpoint, attempts remote revocation, then clears local tokens and reports unconfirmed revocation. An explicit reset is available for unreadable local credential storage without deleting practice data.

The OAuth transport only accepts fixed OpenAI hosts, never follows redirects, closes connections on cancellation, bounds bodies/SSE records, and makes no automatic inference retries or billing fallback. Models come from the selected account's visible `/v1/models` catalog. Inference uses `/v1/responses` with `store: false`, `stream: true`, complete explicit input history, and no unsupported sampling/output-limit/conversation fields. Only `response.completed` makes text successful; late plan-limit failures, incomplete streams, and interrupted responses remain errors. First-use confirmation and links to ChatGPT Usage identify when the user's plan is in use.

The ViewModel shares the existing post-grading guard for ChatGPT explanations. General tutor chat is separately guarded against unfinished exams in both UI and ViewModel. It offers text-only grammar help, not autonomous device tools. Exercise context is attached only through an explicit action and remains untrusted user-role data, never instruction-role content. Each send contains only the bounded in-memory conversation and attachment, not global practice history. Scores and database history cannot be modified by model output. Account/model/language/session changes cancel work and clear conversations; close/cancel preserves the unsent draft, while New chat removes the thread and attachment. At most twelve tutor exchanges are retained before the user starts a new conversation; the input byte bound can be reached earlier. No chat is persisted across process death.

## Opt-in unlock practice

`UnlockPracticeService` is a user-enabled `specialUse` foreground service with a persistent, low-importance notification and a Turn off action. A runtime-only receiver observes `SCREEN_OFF`, `SCREEN_ON`, and `USER_PRESENT`; the pure-domain `UnlockCycle` deduplicates events into one offer per screen-off/unlock cycle. Starting/resuming the service while unlocked does not itself show a question; Preview is an explicit exception. Boot and package-update receivers only attempt to restore a previously enabled monitor with all permissions granted.

The UI is a `TYPE_APPLICATION_OVERLAY` Compose window on a display/window-specific context with its own lifecycle and saved-state owners. It uses the existing sentence editor and feedback, keeps Skip/Done outside the scroll area, handles Back/Escape, and never calls a keyguard-dismissal or background-activity-launch API. System bars remain available. The service checks interactive/keyguard state, overlay/notification access, active exams, and call audio before offering a question. While a question is visible, a short safety check dismisses it on locking, permission loss, or non-normal audio modes. There is no idle polling or wake lock.

Only complete, graded answers are written using `LabRepository.recordUnlockPractice`, in a transaction with a unique one-item session and idempotent attempt ID. These sessions use `Mode.UNLOCK` and `active = false`; the normal active draft is untouched. Daily totals and review scheduling reuse normal attempt recording. Skip, screen-off, and incomplete replies never create attempts. A completed answer's transaction is not canceled merely by closing its window or stopping monitoring. No Room schema change is needed; the opt-in boolean is a device-local preference, excluded from learning-data exports/backups. OEM background limits and Play foreground-service approval remain deployment constraints.

Unlock setup and settings expose optional background-running help, Android battery-optimization status refreshed on resume, and user-opened settings shortcuts. Huawei devices receive App launch instructions and a vendor shortcut with public-settings fallbacks for missing or protected activities. No battery-exemption permission is requested, no OEM setting is changed automatically, and battery status is not a prerequisite for opt-in or proof that Huawei background access is granted. Running status describes only the service, not a guarantee of future overlay delivery.

## Upstream reuse

The original project was inspected at commit `3de6c7dcbad3df4b3a7565a3199e5fd522290a86`. The Kotlin engine adapts `src/lib/sentence.ts`, the Build a Sentence parts of `src/schema/test.ts`, `src/engine/scoring.ts`, and `src/engine/timing.ts`. The editor follows the upstream numbered-blank and word-bank model and adapts bank capitalization. The JSON intake and external generation prompt follow the upstream documentation and generation workflow. The upstream sample drill is included as a compatibility test fixture under its MIT license. See [Third-party notices](THIRD_PARTY_NOTICES.md).

The Android application, Room storage, settings, built-in content, feedback UI, study modes, backup system, localization, and native tests were implemented for SentenceLab. Presentation and task storage can grow by introducing a new exercise type, course catalog mapper, keyed scoring or human feedback policy, and renderer alongside the current implementation. Future AI providers can implement `QuestionProvider` and return raw JSON for the same local validator.
