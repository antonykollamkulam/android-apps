# Tailspin

**A phone control app: similar to Freefall, but for the phone.**

Freefall is an assistant that operates a computer for you. This app brings the same idea to your Android phone.

## What it does

- Reads what is on your phone's screen, and taps and types for you.
- Can take tasks sent by the assistant, or you can talk to it directly on the phone.
- You choose which apps on your phone it is allowed to work with.
- It asks you before anything that sends, posts, deletes or pays.

## Status

In development. Version 1.5.1 is an early build.

## Requirements

- Android 11 (API 30) or newer.
- About 11 MB download.

## Download

**[Download Tailspin-1.5.1.apk](https://github.com/antonykollamkulam/android-apps/releases/download/tailspin-v1.5.1/Tailspin-1.5.1.apk)** (version 1.5.1, versionCode 7, 11,162,564 bytes)

SHA-256: `e02f3c60f4534abe62b9103b0ce3c876c1529dcbea73d83551ae4e6cae05734a`

Release page: [Tailspin v1.5.1](https://github.com/antonykollamkulam/android-apps/releases/tag/tailspin-v1.5.1)

It updates in place over Tailspin 1.5.0 and keeps your settings. You do not need to uninstall first.

## What's new in 1.5.1

- Voice commands now run.
- Streamed AI commands keep spaces, line breaks and repeated characters.
- Gemini 2.5 Flash replies are no longer cut off.
- Typing into a password or OTP field after you tap "Allow once" now works.
- Remote tasks send a screenshot when the screen's text can't be read, and only if the app on screen is allowed.
- Tapping Stop no longer flashes a confirmation screen when no confirmation is open.
- Allowlist switches keep their setting when you scroll the list.
- Train booking opens an allowed browser even if a disallowed app is listed first.
- Stability and security fixes, including fewer leaked background threads and leftover notifications.

## Install on Android

1. Tap the download link above and save the APK on your phone.
2. Open the downloaded file (from the download notification, or from **Files > Downloads**).
3. If Android says installing from this source isn't allowed, tap **Settings**, turn on **Allow from this source**, then go back.
4. Tap **Install**, then **Open**.

## Source code

The Tailspin v1.5.1 source code is in this folder, next to this README. The project's own README from the source is kept as [README-source.md](README-source.md).

To build a release APK, use your own signing key. The build reads the key from `keystore/keystore.properties` (and the keystore file it names) if that file exists. That folder is not in this repository.

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Version history

Newest first.

### v1.5.1 (28 December 2026)

- **Fixes:** voice commands now run; streamed AI commands keep spaces, line breaks and repeated characters; Gemini 2.5 Flash replies are no longer cut off; typing into a password or OTP field after "Allow once" works; remote tasks send a screenshot when the screen's text can't be read, and only if the app on screen is allowed; Stop no longer flashes a confirmation screen when none is open; allowlist switches keep their setting when you scroll; train booking opens an allowed browser even if a disallowed app is listed first; stability and security fixes.
- Updates in place over 1.5.0 and keeps settings.
- Download: [Tailspin-1.5.1.apk](https://github.com/antonykollamkulam/android-apps/releases/download/tailspin-v1.5.1/Tailspin-1.5.1.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/tailspin-v1.5.1))

### v1.5.0 (21 December 2026)

- First Tailspin version published on GitHub. Phone control app that reads the screen and taps and types for you, works only with the apps you allow, and asks before anything that sends, posts, deletes or pays.
- Download: [Tailspin-1.5.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/tailspin-v1.5.0/Tailspin-1.5.0.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/tailspin-v1.5.0))
