# Tailspin

**A phone control app: similar to Freefall, but for the phone.**

Freefall is an assistant that operates a computer for you. This app brings the same idea to your Android phone.

## What it does

- Reads what is on your phone's screen, and taps and types for you.
- Can take tasks sent by the assistant, or you can talk to it directly on the phone.
- You choose which apps on your phone it is allowed to work with.
- It asks you before anything that sends, posts, deletes or pays.

## Status

In development. Version 1.5.2 is an early build.

## Requirements

- Android 11 (API 30) or newer.
- About 11 MB download.

## Download

**[Download Tailspin-1.5.2.apk](https://github.com/antonykollamkulam/android-apps/releases/download/tailspin-v1.5.2/Tailspin-1.5.2.apk)** (version 1.5.2, versionCode 8, 11,188,392 bytes)

SHA-256: `c52cc5f13ac56ccff1c0bd3cc61abb72def120cd2459181ab138b75e1ad45db0`

Release page: [Tailspin v1.5.2](https://github.com/antonykollamkulam/android-apps/releases/tag/tailspin-v1.5.2)

It updates in place over Tailspin 1.5.0 and 1.5.1 and keeps your settings. You do not need to uninstall first.

## What's new in 1.5.2

- Tailspin can now carry out a request across several steps in any app you have allowed. After each step it looks at the screen again and decides what to do next, for up to 10 steps.
- The AI model is told which apps and phone features you allowed, which app is on screen, and what it has done so far. If an app you did not allow is on screen, the model is only told that, not its name or content.
- The model can say when a task is done, ask you a question when it needs something (such as a login code or a missing detail), or wait for a screen to load. When you answer, it carries on with the same task.
- If a step fails for a small reason, such as a slightly different button label, Tailspin tries again instead of giving up straight away.
- When Tailspin asks you a question, short spoken answers like "yes", "no", "ok" or "sure" are now accepted instead of being ignored.
- If the screen stops changing and the task gets stuck, Tailspin waits a moment and checks again. If it is still stuck, it says it stopped and the task was not finished, instead of saying it was done.
- If a media button looks like Send, Post, Delete or Pay, Tailspin still does not tap it, and now stops the task there instead of carrying on.
- When you answer a question about a long request, your answer now always reaches the model.
- While Tailspin is waiting for your answer, saying "cancel" drops the question, and saying "new task …" or giving a clear new command starts a new task. Short or plain replies are still taken as the answer.

Still asks before Send, Post, Delete or Pay, and still stops when you touch the screen or say Stop.

## Install on Android

1. Tap the download link above and save the APK on your phone.
2. Open the downloaded file (from the download notification, or from **Files > Downloads**).
3. If Android says installing from this source isn't allowed, tap **Settings**, turn on **Allow from this source**, then go back.
4. Tap **Install**, then **Open**.

## Source code

The Tailspin v1.5.2 source code is in this folder, next to this README. The project's own README from the source is kept as [README-source.md](README-source.md).

To build a release APK, use your own signing key. The build reads the key from `keystore/keystore.properties` (and the keystore file it names) if that file exists. That folder is not in this repository.

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Version history

Newest first.

### v1.5.2 (28 December 2026)

- **New:** Tailspin can carry out a request across several steps in any allowed app (up to 10 steps); the model is told which apps and phone features you allowed, which app is on screen, and what it has done so far; it can say when a task is done, ask a question, or wait for a screen to load; small step failures are retried.
- **Fixes:** short spoken answers like "yes", "no", "ok" or "sure" are accepted; a stuck task is reported as stopped and not finished; a media button that looks like Send, Post, Delete or Pay is not tapped and the task stops there; your answer to a long request always reaches the model; while waiting for an answer, "cancel" drops the question and "new task …" or a clear new command starts a new task.
- Updates in place over 1.5.0 and 1.5.1 and keeps settings.
- Download: [Tailspin-1.5.2.apk](https://github.com/antonykollamkulam/android-apps/releases/download/tailspin-v1.5.2/Tailspin-1.5.2.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/tailspin-v1.5.2))

### v1.5.1 (28 December 2026)

- **Fixes:** voice commands now run; streamed AI commands keep spaces, line breaks and repeated characters; Gemini 2.5 Flash replies are no longer cut off; typing into a password or OTP field after "Allow once" works; remote tasks send a screenshot when the screen's text can't be read, and only if the app on screen is allowed; Stop no longer flashes a confirmation screen when none is open; allowlist switches keep their setting when you scroll; train booking opens an allowed browser even if a disallowed app is listed first; stability and security fixes.
- Updates in place over 1.5.0 and keeps settings.
- Download: [Tailspin-1.5.1.apk](https://github.com/antonykollamkulam/android-apps/releases/download/tailspin-v1.5.1/Tailspin-1.5.1.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/tailspin-v1.5.1))

### v1.5.0 (21 December 2026)

- First Tailspin version published on GitHub. Phone control app that reads the screen and taps and types for you, works only with the apps you allow, and asks before anything that sends, posts, deletes or pays.
- Download: [Tailspin-1.5.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/tailspin-v1.5.0/Tailspin-1.5.0.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/tailspin-v1.5.0))
