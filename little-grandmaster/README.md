# Little Grandmaster

**An offline chess learning app for children.**

Little Grandmaster teaches chess step by step, from a complete beginner course to stronger play. It is fully offline: the app does not ask for internet access. It works on Android phones and tablets, in portrait and landscape.

## What's inside

- **Learn:** 66 lessons in 13 units and 5 phases, with a "My board" progress grid.
- **Puzzles:** 2,700 puzzles, plus checkmate practice.
- **Challenges** and **Brain games**.
- **Play:** games against the computer (Stockfish chess engine) at different difficulty levels, and **Two players** on one device.
- **Masters:** grandmaster games to watch and learn from.
- **Spoken guidance and commentary:** a voice guides lessons and comments on games, offline.
- **Trophies** and a **Scrapbook** of progress.
- **Grown-ups:** a parent area, behind a grown-up check, with daily time and games limits and a progress report.

## Requirements

- Android 7.0 (API 24) or newer.
- About 40 MB download, plus space to install.

## Download

**[Download Little-Grandmaster-v3.2.3-release.apk](https://github.com/antonykollamkulam/android-apps/releases/download/little-grandmaster-v3.2.3/Little-Grandmaster-v3.2.3-release.apk)** (version 3.2.3, versionCode 11, 39,521,527 bytes)

Release page: [Little Grandmaster v3.2.3](https://github.com/antonykollamkulam/android-apps/releases/tag/little-grandmaster-v3.2.3)

SHA-256: `4af2f38fe3ddbe257da4c02889405a4fe011e0a91e4d2816d71e964e9a131756`

## Install on Android

1. Tap the download link above and save the APK on your phone or tablet.
2. Open the downloaded file (from the download notification, or from **Files > Downloads**).
3. If Android says installing from this source isn't allowed, tap **Settings**, turn on **Allow from this source**, then go back.
4. Tap **Install**. If Google Play Protect asks, choose to install anyway only if you downloaded the file from this page.
5. Tap **Open**.

### Updating from an older Little Grandmaster

Install the new APK over the old one the same way. Do not uninstall the old version first, or saved progress will be lost. If Android says the app conflicts with an existing package, the installed copy was signed with a different key; keep your progress notes before uninstalling.

## First steps

1. Open the app. A short tour shows the main areas.
2. Start in **Learn** with the first lesson.
3. Try **Puzzles**, then **Play** a game against the computer.
4. Grown-ups can open **Grown-ups** to set daily time and games limits.

## Source code

The source is in this folder:

- `v3/`: the Android Studio project (Kotlin + Jetpack Compose), including the Stockfish native libraries, voice clips and content.
- `content/`: the grandmaster game library (`gm_library.pgn`, `gm_library.json`).

To build: open `v3/` in [Android Studio](https://developer.android.com/studio), or run `./gradlew assembleDebug` from `v3/`.

Stockfish is licensed under GPL-3.0; its license is in `v3/app/src/main/assets/licenses/STOCKFISH_GPL3.txt`.

## Licence

Little Grandmaster is licensed under the GNU General Public License v3.0 (GPL-3.0), because it includes the Stockfish chess engine, which is GPL-3.0. See [LICENSE](LICENSE) in this folder. The rest of the android-apps repository is MIT licensed.
