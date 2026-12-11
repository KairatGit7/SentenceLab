# SentenceLab

SentenceLab is a native, offline-first Android trainer for the TOEFL iBT Build a Sentence task. In Quick Practice, tapping the word that fills the final blank immediately scores the reply and shows its grammar explanation. The app saves practice history locally and schedules missed questions for later review.

The bundled collection contains **300 original TOEFL iBT–style dialogues** at levels A2–C1. Exercises mix movable words and short phrases with fixed text, questions and statements, and optional distractors. The app and its teaching content are in English regardless of the device language. See [the content quality report](CONTENT_QUALITY_REPORT.md) for the ETS sources and the bank audit.

Optional **AI mistake review** and **AI tutor chat** explain grammar in English, Russian, or Kazakh. Connect an eligible ChatGPT account to use its plan inside SentenceLab, use your own API for explanations, or share a prompt to another AI service. Normal practice and scoring remain offline.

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

**Huawei, including Pura 70:** if exercises appear only while SentenceLab is open, search phone Settings for **App launch**, select SentenceLab, turn off **Manage automatically**, and enable **Auto-launch**, **Secondary launch**, and **Run in background**. In **Battery optimization → All apps → SentenceLab**, choose **Don't allow** (battery optimization). Menu names vary by firmware. Unlock practice settings include shortcuts with fallback screens and these instructions; the app cannot read or change Huawei's background switches. Android's battery-optimization status does not verify Huawei access. Return to SentenceLab, tap **Check and resume**, go to the home screen, then lock and unlock to test. Allowing background activity can increase battery use. See [Huawei's background-app troubleshooting](https://consumer.huawei.com/en/support/content/en-us00428704/).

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

## ChatGPT account, mistake review, and tutor chat

1. Open **Settings → ChatGPT account → Continue with ChatGPT**. Finish sign-in and consent in the system browser on the same phone, then return to SentenceLab. No API key, account password, or browser cookie is entered in SentenceLab.
2. The app loads the models available to that account; choose a model and explanation language. **Refresh available models** checks the catalog again. Saved accounts/workspace registrations can be selected separately. Reconnecting reuses the registration instead of registering a new agent every time.
3. After an incorrect checked answer, select **Explain with ChatGPT**, inspect the exercise preview, and confirm. The response appears in SentenceLab. **Discuss with tutor** opens a new conversation with that checked exercise attached; it does not send anything until you tap **Send**.
4. For general grammar questions and follow-ups, open **Chat with AI tutor** from Home or Settings. Each **Send** shares the current conversation and any explicitly attached exercise—not other practice history. **New chat** clears both the thread and attachment. Conversations are in-memory only, do not become saved ChatGPT conversations, and reset on process restart, practice-session changes, or account/model/language changes.

This uses OpenAI's documented [Sign in with ChatGPT for open-source/local apps](https://developers.openai.com/siwc/token-sharing-open-source), including dynamic agent registration, browser PKCE sign-in with a temporary IPv4-loopback callback, and OAuth-authenticated Responses requests. It is not browser automation or an unofficial `backend-api` integration. The browser must run on the same phone; if sign-in is canceled, times out, or the process is killed, start a new attempt. Availability depends on the selected account, workspace, region, and OpenAI's rollout. For a paid or remotely hosted distribution, check OpenAI's separate registration requirements.

Eligible requests use your ChatGPT plan or credits if enabled there, subject to shared and per-app limits; they never automatically switch to your API key or another billing method. Use **Manage usage in ChatGPT** to review limits and access. Only terminally completed responses are displayed as successful: interrupted streams and late quota failures are errors, not partial explanations. AI advice never changes local scores. Both tutor chat and mistake review are unavailable during an unfinished exam.

OAuth credentials and account identity are encrypted using Android Keystore and excluded from learning-data exports and Android backups. Sign-out attempts to revoke the selected renewable session, clears its local tokens, and retains the account/client mapping for reconnecting. If revocation cannot be confirmed, the app tells you to disconnect SentenceLab in ChatGPT settings. Other saved registrations stay separate. No existing ChatGPT conversation history is accessible to SentenceLab.

After an incorrect answer, or after submitting an exam, use the **AI mistake review** card:

- **Explain via API:** first configure **Settings → AI mistake review → Configure AI API** with your provider's HTTPS base URL, exact model ID, API key, and explanation language. Examples of base URLs are `https://api.openai.com/v1` and `https://openrouter.ai/api/v1`. The model must support OpenAI-compatible `POST /chat/completions`, text responses, and `max_tokens`. Native Anthropic Messages and Responses-only models are not supported; use a compatible gateway or the account option instead. Your own server may omit a key, but must use HTTPS with a trusted certificate.
- **Use my AI account:** this separate, legacy option copies/shares a prepared prompt to ChatGPT, Claude, or another service where you are logged in. Its answer stays in that external service. For in-app ChatGPT answers, use **Continue with ChatGPT** and **Explain with ChatGPT** instead.

The custom API connection has separate provider billing. Saving an API connection makes no network request. Before each explanation, SentenceLab shows the destination and exercise data and asks for confirmation. It sends only that exercise, your reply, and its reference explanation—not your progress or history. No inference request is sent automatically or retried automatically. ChatGPT sign-in, token refresh when needed, model refresh, and sign-out make the corresponding authentication/catalog requests. Canceling locally may not stop provider processing or usage once a request has been sent.

Connection details and API keys are encrypted using Android Keystore, are excluded from exports/backups, and can be deleted in Settings. Changing a custom API base URL requires explicitly re-entering or removing its saved key. Provider redirects and plaintext HTTP are not allowed; the only HTTP endpoint is the temporary local OAuth callback listener, which receives a code protected by PKCE and state rather than tokens. AI answers are advisory, may be wrong, never alter local scores, and are kept only in memory.

See [Question schema](QUESTION_SCHEMA.md) for the upstream format, supported extensions, and backup format. See [Architecture](ARCHITECTURE.md) and [Project status](PROJECT_STATUS.md) for implementation and verification details.

SentenceLab is an independent educational application and is not affiliated with Educational Testing Service (ETS). TOEFL is a registered trademark of ETS. All SentenceLab scores are practice scores.
