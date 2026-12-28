# Little Grandmaster

**An offline chess learning app for children.**

Little Grandmaster teaches chess step by step, from a complete beginner course to stronger play. It works offline: from v3.3.0 it uses the internet only to check for and download app updates. It works on Android phones and tablets, in portrait and landscape.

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

**[Download Little-Grandmaster-v3.3.0-release.apk](https://github.com/antonykollamkulam/android-apps/releases/download/little-grandmaster-v3.3.0/Little-Grandmaster-v3.3.0-release.apk)** (version 3.3.0, versionCode 12, 39,585,771 bytes)

Release page: [Little Grandmaster v3.3.0](https://github.com/antonykollamkulam/android-apps/releases/tag/little-grandmaster-v3.3.0)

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

## Version history

Newest first.

### v3.3.0 (28 December 2026)

- **Move commentary while you play:** live commentary now works in games against the computer as well as Two players, in two styles: **Kid Fun** (playful, with jokes and tips) or **Broadcast** (calmer, for grown-ups).
- **New bonus unit "Real-World Weapons":** 6 lessons on early traps (Scholar's Mate, Fried Liver), back-rank mates, deflection, trades and famous checkmate patterns, plus a unit test. It is marked "Bonus" and never locks the other units.
- **520 puzzles unlocked:** 8 puzzle sets that were locked before now open after the matching bonus lesson.
- **Chess Detective:** 5 new cases (8 in total).
- **Board colours:** 3 new colours (Ocean, Walnut, Lavender), chosen from small colour previews.
- **Board feel:** castling rook slide, highlight under a dragged piece, shadow under a lifted piece, en passant capture rings, tap vibration, and a "+N" badge for who is ahead on pieces.
- **"Pick bot":** choose any unlocked computer level, or "Auto".
- **Scrapbook:** tap a saved final board to enlarge it.
- **After a game:** "Review my game" after a win, and "Try another move" on the full board with Undo and Reset.
- **App updates for Grown-ups:** daily check of GitHub, Wi-Fi pre-download (can be switched off), checked download, automatic progress backup, and install from inside the app.
- **Fixes and polish:** more accurate commentary (no false fork praise, always says "Check!"), a bonus-unit lesson that faced the wrong side, promotion choices, scrolling on small screens and large text, dark mode card colours, and tidier tour, tab, Masters and Grown-ups screens.
- Note: from this version the app uses the internet only to check for and download updates. Everything else still works offline.
- Download: [Little-Grandmaster-v3.3.0-release.apk](https://github.com/antonykollamkulam/android-apps/releases/download/little-grandmaster-v3.3.0/Little-Grandmaster-v3.3.0-release.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/little-grandmaster-v3.3.0))

### v3.2.3 (21 December 2026)

- First Little Grandmaster version published on GitHub. Offline chess learning app for children, with lessons, puzzles, challenges and games against the computer.
- Download: [Little-Grandmaster-v3.2.3-release.apk](https://github.com/antonykollamkulam/android-apps/releases/download/little-grandmaster-v3.2.3/Little-Grandmaster-v3.2.3-release.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/little-grandmaster-v3.2.3))
