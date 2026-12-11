# SentenceLab

SentenceLab is a native, offline-first Android trainer for the TOEFL iBT Build a Sentence task. In Quick Practice, tapping the word that fills the final blank immediately scores the reply and shows its grammar explanation. The app saves practice history locally and schedules missed questions for later review.

The bundled collection contains **300 original TOEFL iBT–style dialogues** at levels A2–C1. Exercises mix movable words and short phrases with fixed text, questions and statements, and optional distractors. The app and its teaching content are in English regardless of the device language. See [the content quality report](CONTENT_QUALITY_REPORT.md) for the ETS sources and the bank audit.

Optional **AI mistake review** can explain a checked reply in English, Russian, or Kazakh using your own API, or prepare a prompt for an AI service where you already have an account. Normal practice and scoring remain offline.

Optional **Unlock practice** offers one offline exercise after unlocking your phone, with an immediate, penalty-free **Skip** button.

## Install and practice

Install the debug APK on Android 8.0 or later. After opening the app, tap **Quick start**. Tap a word or phrase to place it, an empty blank to select it, or a placed choice to return it to the bank. Touch and hold a choice to drag it. Filling the last blank checks the reply immediately. Tap **Learn more** for examples and details, **Next question** to continue, or **Try again** to correct a missed answer.

**Exam mode** runs ten items of varied structures under one 6:30 SentenceLab practice clock by default. Correctness and explanations are revealed after submission or timeout. **Practice** also offers individual grammar topics, custom sessions, and spaced mistake review. Upgrades preserve existing progress, bookmarks, and resumable sessions; older built-in packs appear under their archived Library entries.

### One exercise after unlocking

1. Open **Settings → Unlock practice → Practice after unlocking**.
2. Read the explanation and grant Android's **Display over other apps** access and notification permission. Then confirm **Practice after unlocking**. The mode is off by default; simply granting permissions does not enable it.
3. Use **Preview one exercise** to try it. On subsequent screen-off/unlock cycles, one exercise appears over your current app. Fill the last blank to check the answer, then tap **Done** to return to your phone.

**Skip** is fixed at the top and works immediately, even with an incomplete reply. Back also dismisses the exercise. There is no countdown, penalty, or requirement to answer before using the phone. Skipped or unfinished questions create no attempt. Completed answers update progress and mistake review as separate one-question sessions; your active practice session is never replaced.

Disable the mode in Settings or with **Turn off** in its persistent notification. Exercises are not shown on the lock screen or during an unfinished exam. They are suppressed when Android reports ringtone/call/communication audio, and a visible exercise closes if the screen locks, turns off, or call audio starts. The feature does not use accessibility access, phone-state access, full-screen intents, wake locks, or network requests.

Android may suppress overlays over sensitive system screens. Phone-maker battery restrictions, force stop, revoked permissions, or system service management can pause monitoring, so appearance after absolutely every unlock cannot be guaranteed. Reopen SentenceLab, check permissions, and use **Check and resume** if needed. Monitoring attempts to resume after reboot/app updates only if you previously enabled it. An idle monitor does not poll; brief safety checks run only while a question is visible. The ongoing foreground service can still use extra battery. Google Play distribution additionally requires review of the declared `specialUse` foreground-service use case.

## Build locally

Install a standard full JDK 21, such as OpenJDK or Eclipse Temurin (including `javac` and `jlink`, not just the Java runtime), and Android SDK packages `platforms;android-37.2`, `build-tools;36.0.0`, and `platform-tools`. GraalVM 21 is incompatible with Android's JDK image transform. Set `JAVA_HOME` and `ANDROID_HOME` for the terminal session, or point Android Studio at the SDK. The wrapper installs the pinned Gradle version and downloads the Maven dependencies; no system Gradle or Kotlin installation is needed. The question-bank checker uses Python 3 and its standard library, with no pip dependencies.

Linux or macOS:

```sh
. ./tools/env.sh
chmod +x gradlew
./gradlew assembleDebug :domain:test testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest
```

`tools/env.sh` selects a compatible installed JDK 21 and Android SDK (including common Linux, macOS, Jabba, and SDKMAN locations, and a user-local JDK at `~/.local/share/sentencelab/jdk-21`), and adds the Android tools to this shell's `PATH`. Source it in each new terminal; it does not change your system Java default or shell startup files. Custom locations can be supplied through `JAVA_HOME` and `ANDROID_HOME` before sourcing it. On Arch Linux, `jre21-openjdk` is only a runtime; use `jdk21-openjdk` or another full JDK 21.

If SDK packages are missing, install Android SDK Command-line Tools through Android Studio's SDK Manager, then run:

```sh
. ./tools/env.sh
sdkmanager 'platforms;android-37.2' 'build-tools;36.0.0' 'platform-tools'
```

Windows PowerShell:

```powershell
.\gradlew.bat assembleDebug :domain:test testDebugUnitTest lintDebug
.\gradlew.bat connectedDebugAndroidTest
```

The instrumented tests require an emulator or an authorized USB device visible to `adb devices`. Without a device, `assembleDebugAndroidTest` builds the test APK. In Android Studio, open this directory, set the Gradle JDK to 21, install SDK 37.2 via SDK Manager, sync Gradle, and run the `app` configuration.

If the pinned KSP version reports `Number of loaded files in snapshots differs` when switching between build/test task sets, retry with `-Pksp.incremental=false` (or do a clean build). The unlock/overlay instrumented tests should run on a dedicated emulator: they grant overlay/notification access and exercise screen-off/unlock events. Overlay access is restored; notification permission stays granted for the test process because revocation can kill instrumentation.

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

Under **Settings → Local data**, export progress or create a local backup. Restoring a backup merges its learning data with existing data. Under **Library → Generate AI prompt**, pick a level, question count, and topics. Paste the copied prompt into an AI tool of your choice and import its JSON response. Generating this question-pack prompt does not make a network request.

## AI mistake review

After an incorrect answer, or after submitting an exam, use the **AI mistake review** card:

- **Explain via API:** first configure **Settings → AI mistake review → Configure AI API** with your provider's HTTPS base URL, exact model ID, API key, and explanation language. Examples of base URLs are `https://api.openai.com/v1` and `https://openrouter.ai/api/v1`. The model must support OpenAI-compatible `POST /chat/completions`, text responses, and `max_tokens`. Native Anthropic Messages and Responses-only models are not supported; use a compatible gateway or the account option instead. Your own server may omit a key, but must use HTTPS with a trusted certificate.
- **Use my AI account:** choose a language, copy or share the prepared prompt, and paste it into ChatGPT, Claude, or another service where you are logged in. Buttons can open ChatGPT or Claude in your browser. Your existing subscription works in that service, subject to its limits; the answer stays there. This is a manual handoff, not embedded OAuth or an in-app subscription integration. SentenceLab never asks for an account password or browser session token.

API subscriptions and chat subscriptions are generally billed separately. Saving a connection makes no API request. Before each API review, SentenceLab shows the destination and exercise data and asks for confirmation. It sends only that exercise, your reply, and its reference explanation—not your progress or history. There are no automatic requests or retries. Canceling locally may not stop provider processing or billing once a request has been sent.

Connection details and API keys are encrypted using Android Keystore, are excluded from exports/backups, and can be deleted in Settings. Changing a base URL requires explicitly re-entering or removing its saved key. Redirects and plaintext HTTP are not allowed. AI answers are advisory, may be wrong, never alter local scores, and are kept only in memory for the current session. Review is unavailable during an active exam.

See [Question schema](QUESTION_SCHEMA.md) for the upstream format, supported extensions, and backup format. See [Architecture](ARCHITECTURE.md) and [Project status](PROJECT_STATUS.md) for implementation and verification details.

SentenceLab is an independent educational application and is not affiliated with Educational Testing Service (ETS). TOEFL is a registered trademark of ETS. All SentenceLab scores are practice scores.
