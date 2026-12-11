# Project status

## Delivered

- Native SentenceLab app with unlimited Quick Practice, a ten-question timed exam, grammar practice, mistake review, and custom practice.
- ETS-informed mixed word and phrase choices, fixed fragments at any position, question and statement replies, and optional distractors. Local binary scoring, immediate feedback in practice, and deferred feedback in exams.
- English-only interface and grammar feedback, with concise explanations and optional **Learn more** examples and distractor notes. No language or translation settings.
- 300 original exercises: 45 A2, 105 B1, 120 B2, and 30 C1, across 24 grammar tags and 20 conversation topics. See [CONTENT_QUALITY_REPORT.md](CONTENT_QUALITY_REPORT.md) for official references, distribution and editorial review.
- Room 1→2 migration preserves attempts, bookmarks, reviews, and session drafts. Retired built-in packs stay accessible as archived items. DataStore removes obsolete language keys and preserves the other settings. Legacy upstream packs remain importable; legacy translation metadata is ignored.
- System file and clipboard import, Android share intake, pack and progress exports, local backup, and a prompt generator that works without an AI account.
- Debug APK, Gradle wrapper, JVM and Compose test source, Room schema, and a GitHub Actions workflow.

## Verification (baseline, before optional AI review)

| Check | Result |
| --- | --- |
| `assembleDebug` | Passed. The APK is at `app/build/outputs/apk/debug/app-debug.apk`. |
| `:domain:test` | Passed 13 tests, including all 300 bundled exercises, alternate keys, mixed-bank validation, the simulated-exam distribution, and the upstream sample drill. |
| `testDebugUnitTest` | Passed the Android app JVM test. |
| `lintDebug` | Zero errors; the three dependency-version warnings refer to the intentionally pinned Kotlin version. |
| `assembleDebugAndroidTest` | Passed. The Compose and Room test APK compiled and packaged. |
| `python3 tools/build_question_bank.py --check` | Passed; all active packs reproduce exactly from the English reviewed source. The mixed extension is validated by SentenceLab. |
| APK inspection | Android's APK signer verified the debug signature. The manifest declares minimum API 26 and no internet permission. |
| `connectedDebugAndroidTest` | All 7 tests passed on the Pixel 2 API 35 emulator in airplane mode and light theme. Covers immediate feedback after recreation, retry, English resources, deferred exam feedback, Room backup, and a real version-1 database upgrade. |

The first [GitHub Actions run](https://github.com/KairatGit7/SentenceLab/actions/runs/47343124262) stopped at SDK setup before running the build or tests. The local workflow now uses `android-actions/setup-android@v4.0.4` and passes `actionlint`; the updated workflow still needs a hosted run. The CI matrix covers phone and tablet profiles in light and dark themes.

The Linux build uses the Gradle 9.9.3 wrapper with JDK 21 and Android SDK 37.2. The signed debug APK SHA-256 is `57ff783a41d2cb20d8994f57a072720d047604296ec63efbed089613b2405b9a`.

The bundled exercises were reviewed for conversational context, English feedback, and alternative readings. The validation suite cannot establish that it covers every natural alternative reply. Independent linguistic, TalkBack, and device performance testing remain outstanding.

The Kotlin compiler is pinned to 2.4.21. Hilt 2.61 rejected 2.5.0 metadata during compilation. The local backup restores learning data and keeps device-specific settings on the device.

## Optional AI mistake review — 1.1.0

- Added user-configured OpenAI-compatible HTTPS Chat Completions with a base URL, model ID, optional API key, and English/Russian/Kazakh explanation language.
- Added copy/share and browser handoff to existing AI accounts. This is not embedded OAuth: chat subscriptions remain in the external service and do not supply API credits.
- Added per-request data preview and consent, post-grading/post-exam eligibility checks, Android Keystore encryption, explicit key decisions on destination changes, safe errors, response limits, and no automatic requests/retries. Normal scoring and practice remain offline. The app now declares internet permission for optional API review.
- `assembleDebug`, `:domain:test`, `testDebugUnitTest`, `lintDebug`, and `assembleDebugAndroidTest` passed. All **33 JVM tests** and **13 instrumented tests** passed on the read-only Pixel 7 API 33 emulator. Lint has zero errors and four existing warnings (locale bundles and pinned Kotlin versions).
- Tests cover prompt content, stale retry rounds, active-exam restrictions, HTTP transport and response handling using mock connections, encrypted storage, key replacement/removal, settings persistence, consent cancellation, and account prompt copying. No live paid-provider call or external-account login was made; real-provider compatibility still needs verification with user credentials.
- The question-bank reproducibility check passed. APK signature verification passed; the package is version code **2**, version name **1.1.0**. APK: `app/build/outputs/apk/debug/app-debug.apk`; SHA-256: `30aed1ff98d71dfd6934904fd5b498d1d9d0cde4c349057dbd55bb0494778e47`.

## Opt-in unlock practice — 1.2.0

- Added one offline exercise after a screen-off/unlock cycle, shown in a dismissible overlay with an always-visible **Skip** button, then **Done** after checking. Back/Escape also dismiss. Skipping or leaving an incomplete answer does not affect progress.
- Added explicit settings consent, overlay and notification permission checks, preview/resume controls, a persistent notification with **Turn off**, and best-effort restart after reboot/app updates. The mode is off by default and never replaces the system lock screen. Monitoring uses a declared `specialUse` foreground service, not accessibility access or full-screen intents.
- Completed replies are recorded once as independent closed `Mode.UNLOCK` sessions, without changing the active practice draft. Active exams and non-normal call/communication audio suppress offers. Screen-off/relocking dismisses the current overlay; duplicate screen events do not stack questions. No idle polling, wake locks, or network requests are used.
- Build, unit tests, lint, and test APK assembly passed. **40 JVM tests** passed. All **21 instrumented tests** passed on both the Pixel 7 **API 33** and Medium Phone **API 37** read-only emulators, including real screen sleep/wake/unlock cycles, immediate Skip/Back, answer persistence, notification disable, settings consent cancellation, independent-session backup restore, and the existing AI/practice/migration tests. Lint has zero errors and the same four pre-existing warnings.
- Verification used `-Pksp.incremental=false` to avoid the pinned KSP version's incremental snapshot mismatch when switching Gradle task sets. No library versions were changed. Physical-device/OEM battery-management behavior and reboot recovery remain to be verified outside emulators; Google Play distribution requires review of the special-use foreground-service declaration.
- APK signature verification passed. Package version code **3**, version name **1.2.0**. APK: `app/build/outputs/apk/debug/app-debug.apk`; SHA-256: `9c16eda046ce1c087048062edb0107006f118067e9daadbddd01d76c2aac9410`. This APK has not been published to GitHub.

## ChatGPT account integration and conversational tutor

- Added OpenAI's documented OSS/local-app Sign in with ChatGPT flow: system browser, PKCE, bounded loopback callback, dynamic client registration, stable host ID, signed ID-token validation, separate saved account/workspace registrations, and encrypted rotating OAuth credentials. No API key or browser cookie is required, and no private ChatGPT backend endpoint is used.
- Added account-specific model selection, explanation language, first-use plan confirmation, usage links, refresh/reconnect, and selected-account sign-out with a warning when remote revocation cannot be confirmed. Existing custom API and manual prompt-sharing paths remain available; requests never switch billing methods automatically.
- Added **Explain with ChatGPT** with a per-exercise consent preview, **Discuss with tutor** with explicit checked-exercise attachment, and a general **Chat with AI tutor** entry on Home and Settings. Threads support follow-up questions, cancellation, and New chat. They remain bounded and in-memory; account/model/language/session changes clear them. Both entry points enforce unfinished-exam restrictions outside the UI. AI cannot change scores or device state.
- The debug APK and Android test APK build successfully. All **53 JVM tests** pass, including new PKCE, callback validation, signed JWT, Responses payload, bounded SSE, late quota failure, pinned HTTP transport, and tutor eligibility tests. Lint has zero errors and the same four existing warnings. Android test source also covers the actual loopback listener with mocked OpenAI responses, encrypted storage, refresh rotation/serialization, terminal vs. transient refresh errors, and tutor UI/attachment behavior.
- Instrumented tests were compiled but not executed in this environment: the local emulator failed to boot (`could not load PC BIOS 'bios-256k.bin'`), and no physical device was attached. No live ChatGPT login or subscription-backed inference was performed. Account/region/rollout eligibility and physical-device browser callbacks still need verification with a user's account. Commercial/remote distribution must follow OpenAI's separate registration requirements.
- Windows validation uses the existing ASCII 8.3 project path, JDK 21, and quoted `'-Pandroid.overridePathCheck=true'` / `'-Pksp.incremental=false'` command arguments. No repository build configuration or dependency version was changed to bypass the Windows path check. The generated APK is `app/build/outputs/apk/debug/app-debug.apk`; this is a local build, not a published release.
