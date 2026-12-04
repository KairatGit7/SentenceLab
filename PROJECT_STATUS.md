# Project status

## Delivered

- Native SentenceLab app with unlimited Quick Practice, a ten-question timed exam, grammar practice, mistake review, and custom practice.
- ETS-informed mixed word and phrase choices, fixed fragments at any position, question and statement replies, and optional distractors. Local binary scoring, immediate feedback in practice, and deferred feedback in exams.
- English-only interface and grammar feedback, with concise explanations and optional **Learn more** examples and distractor notes. No language or translation settings.
- 300 original exercises: 45 A2, 105 B1, 120 B2, and 30 C1, across 24 grammar tags and 20 conversation topics. See [CONTENT_QUALITY_REPORT.md](CONTENT_QUALITY_REPORT.md) for official references, distribution and editorial review.
- Room 1→2 migration preserves attempts, bookmarks, reviews, and session drafts. Retired built-in packs stay accessible as archived items. DataStore removes obsolete language keys and preserves the other settings. Legacy upstream packs remain importable; legacy translation metadata is ignored.
- System file and clipboard import, Android share intake, pack and progress exports, local backup, and a prompt generator that works without an AI account.
- Debug APK, Gradle wrapper, JVM and Compose test source, Room schema, and a GitHub Actions workflow.

## Verification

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
