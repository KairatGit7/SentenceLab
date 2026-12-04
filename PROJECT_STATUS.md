# Project status

## Delivered

- Native SentenceLab app with Quick Practice, a ten-question timed exam, grammar practice, mistake review, custom practice, and optional phrase drills.
- Local binary scoring, immediate feedback in practice, deferred scoring in exams, undo, reset, drag-to-reorder, retries, and persisted session drafts.
- Room progress and history with DataStore preferences. Settings and explanations can use different languages.
- English, Russian, and Kazakh interface resources. The built-in English exercises include English and Russian teaching notes and Russian translations.
- 310 word-based exercises and 23 phrase exercises. The word bank contains 40 A2, 100 B1, 130 B2, and 40 C1 exercises across 21 grammar topics.
- System file and clipboard import, Android share intake, pack and progress exports, local backup, and a prompt generator that works without an AI account.
- Debug APK, Gradle wrapper, JVM and Compose test source, Room schema, and a GitHub Actions workflow.

## Verification

| Check | Result |
| --- | --- |
| `assembleDebug` | Passed. The APK is at `app/build/outputs/apk/debug/app-debug.apk`. |
| `:domain:test` | Passed 9 tests, including checks of every bundled exercise and the original project's sample drill. |
| `testDebugUnitTest` | Passed the Android app JVM test. |
| `lintDebug` | Passed with zero errors. |
| `assembleDebugAndroidTest` | Passed. The Compose and Room test APK compiled and packaged. |
| Upstream Zod validator | All four word-based question packs passed against the inspected upstream commit. |
| APK inspection | Android's APK signer verified the debug signature. The manifest declares minimum API 26 and no internet permission. |
| `connectedDebugAndroidTest` | Blocked on the Windows host. ADB reported no online devices after startup attempts with hardware acceleration unavailable and software-emulated devices failing to boot. The device-only tests remain unverified here. |

GitHub Actions defines emulator tests for phone and tablet profiles in light and dark themes. The workflow has not been executed on GitHub from this workspace.

The build was verified through the Gradle 9.9.3 wrapper with JDK 21 and Android SDK 37.2. The debug APK SHA-256 is `e3a7b551885d49eda72d0e183ce95133d7487084f038e4e39d69ec1c5e0766a6`.

Bundled exercises were authored by grammar pattern and reviewed for conversational context, bilingual feedback, and answer reconstruction. The validation suite cannot establish that it covers every natural alternative reply. Independent linguistic, TalkBack, and device performance testing remain outstanding.

The Kotlin compiler is pinned to 2.4.21. Hilt 2.61 rejected 2.5.0 metadata during compilation. The database begins at schema version 1 and has no earlier installed schema to migrate. The local backup restores learning data and keeps device-specific interface preferences.
