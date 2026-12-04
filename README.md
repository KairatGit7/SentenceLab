# SentenceLab

SentenceLab is a native, offline-first Android trainer for the TOEFL iBT Build a Sentence task. In Quick Practice, tapping the word that fills the final blank immediately scores the reply and shows its grammar explanation. The app saves practice history locally and schedules missed questions for later review.

The bundled collection contains **300 original TOEFL iBT–style dialogues** at levels A2–C1. Exercises mix movable words and short phrases with fixed text, questions and statements, and optional distractors. The app and its teaching content are in English regardless of the device language. See [the content quality report](CONTENT_QUALITY_REPORT.md) for the ETS sources and the bank audit.

## Install and practice

Install the debug APK on Android 8.0 or later. After opening the app, tap **Quick start**. Tap a word or phrase to place it, an empty blank to select it, or a placed choice to return it to the bank. Touch and hold a choice to drag it. Filling the last blank checks the reply immediately. Tap **Learn more** for examples and details, **Next question** to continue, or **Try again** to correct a missed answer.

**Exam mode** runs ten items of varied structures under one 6:30 SentenceLab practice clock by default. Correctness and explanations are revealed after submission or timeout. **Practice** also offers individual grammar topics, custom sessions, and spaced mistake review. Upgrades preserve existing progress, bookmarks, and resumable sessions; older built-in packs appear under their archived Library entries.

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

### Command-line emulator and GitHub

On Linux with KVM available, install Android SDK Command-line Tools 24 or newer. Set `ANDROID_HOME` and add its `cmdline-tools/latest/bin`, `platform-tools`, and `emulator` directories to `PATH`:

```sh
android sdk install emulator 'system-images;android-35;google_apis;x86_64'
avdmanager create avd --name SentenceLab_API_35 --package 'system-images;android-35;google_apis;x86_64' --device pixel_2
emulator -avd SentenceLab_API_35
```

Once the device has finished booting, run `./gradlew connectedDebugAndroidTest` in another terminal. To check the workflow definition locally, run `actionlint .github/workflows/android.yml`. To inspect runs with GitHub CLI, authenticate with `gh auth login --hostname github.com --web`, then run `gh run list` from the repository.

If the emulator reports a modem address-resolution error for `::1`, retry with `-feature -ModemSimulator`. SentenceLab and its tests do not use the virtual modem.

## Import, export, and generate questions

Open **Library → Import JSON** to pick a file, or **Paste JSON** to use the clipboard. You can also share a JSON document into SentenceLab. A pack must pass local validation before anything is saved. Duplicate pack IDs or equivalent exercises produce an error. Choose a pack in Library to export it.

Under **Settings → Local data**, export progress or create a local backup. Restoring a backup merges its learning data with existing data. Under **Library → Generate AI prompt**, pick a level, question count, and topics. Paste the copied prompt into an AI tool of your choice and import its JSON response. SentenceLab itself makes no network requests.

See [Question schema](QUESTION_SCHEMA.md) for the upstream format, supported extensions, and backup format. See [Architecture](ARCHITECTURE.md) and [Project status](PROJECT_STATUS.md) for implementation and verification details.

SentenceLab is an independent educational application and is not affiliated with Educational Testing Service (ETS). TOEFL is a registered trademark of ETS. All SentenceLab scores are practice scores.
