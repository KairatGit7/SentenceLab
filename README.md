# SentenceLab

SentenceLab is a native, offline-first Android trainer for the TOEFL iBT Build a Sentence task. In Quick Practice, tapping the word that fills the final blank immediately scores the reply and shows its grammar explanation. The app saves practice history locally and schedules missed questions for later review.

The bundled collection contains **310 original word-based exercises** at levels A2–C1 and **23 optional phrase exercises**. English prompts remain in English. The interface is available in English, Russian, and Kazakh, and the language of grammar explanations can be set independently to English or Russian.

## Install and practice

Install the debug APK on Android 8.0 or later. After opening the app, tap **Quick start**. Tap a bank word to place it, an empty blank to select that position, or a placed word to return it to the bank. Touch and hold a word to drag it. After feedback, tap **Next question** to continue or **Retry** to correct a missed answer.

**Exam mode** runs ten questions under one 6:30 clock by default. Review the explanations after submitting or when time expires. **Practice** also offers individual grammar topics, a custom session, spaced mistake review, and phrase drills.

## Build locally

Install JDK 21 and Android SDK packages `platforms;android-37.2`, `build-tools;36.0.0`, and `platform-tools`. Set `JAVA_HOME` and `ANDROID_HOME` for the terminal session, or point Android Studio at the SDK. The wrapper installs the pinned Gradle version.

Linux or macOS:

```sh
chmod +x gradlew
./gradlew assembleDebug :domain:test testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest
```

Windows PowerShell:

```powershell
.\gradlew.bat assembleDebug :domain:test testDebugUnitTest lintDebug
.\gradlew.bat connectedDebugAndroidTest
```

The instrumented tests require an emulator or an authorized USB device visible to `adb devices`. Without a device, `assembleDebugAndroidTest` builds the test APK. In Android Studio, open this directory, set the Gradle JDK to 21, install SDK 37.2 via SDK Manager, sync Gradle, and run the `app` configuration.

The app build produces `app/build/outputs/apk/debug/app-debug.apk`. Install from a terminal with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Import, export, and generate questions

Open **Library → Import JSON** to pick a file, or **Paste JSON** to use the clipboard. You can also share a JSON document into SentenceLab. A pack must pass local validation before anything is saved. Duplicate pack IDs or equivalent exercises produce an error. Choose a pack in Library to export it.

Under **Settings → Local data**, export progress or create a local backup. Restoring a backup merges its learning data with existing data. Under **Library → Generate AI prompt**, pick a level, question count, and topics. Paste the copied prompt into an AI tool of your choice and import its JSON response. SentenceLab itself makes no network requests.

See [Question schema](QUESTION_SCHEMA.md) for the upstream format, supported extensions, and backup format. See [Architecture](ARCHITECTURE.md) and [Project status](PROJECT_STATUS.md) for implementation and verification details.

SentenceLab is an independent educational application and is not affiliated with Educational Testing Service (ETS). TOEFL is a registered trademark of ETS. All SentenceLab scores are practice scores.
