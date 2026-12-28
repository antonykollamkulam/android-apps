# Tailspin

**A phone control app: similar to Freefall, but for the phone.**

Freefall is an assistant that operates a computer for you. This app brings the same idea to your Android phone.

## What it does

- Reads what is on your phone's screen, and taps and types for you.
- Can take tasks sent by the assistant, or you can talk to it directly on the phone.
- You choose which apps on your phone it is allowed to work with.
- It asks you before anything that sends, posts, deletes or pays.

## Status

In development. Version 1.5.0 is an early build.

## Requirements

- Android 11 (API 30) or newer.
- About 11 MB download.

## Download

**[Download Tailspin-1.5.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/tailspin-v1.5.0/Tailspin-1.5.0.apk)** (version 1.5.0, versionCode 6, 11,157,624 bytes)

SHA-256: `7016afc65628b470d07ccb4fe82c2a03008efc53d83e5dc3620248a84a7f1335`

Release page: [Tailspin v1.5.0](https://github.com/antonykollamkulam/android-apps/releases/tag/tailspin-v1.5.0)

## Install on Android

1. Tap the download link above and save the APK on your phone.
2. Open the downloaded file (from the download notification, or from **Files > Downloads**).
3. If Android says installing from this source isn't allowed, tap **Settings**, turn on **Allow from this source**, then go back.
4. Tap **Install**, then **Open**.

## Source code

The Tailspin v1.5.0 source code is in this folder, next to this README. The project's own README from the source is kept as [README-source.md](README-source.md).

To build a release APK, use your own signing key. The build reads the key from `keystore/keystore.properties` (and the keystore file it names) if that file exists. That folder is not in this repository.

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.
