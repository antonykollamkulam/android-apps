# Dwarf 3 Scheduler

**A phone app that plans and pushes shooting schedules straight to a DWARF 3 smart telescope over Wi-Fi.**

Paste a schedule table or type a request such as `Shoot Rosette tonight`. The app checks dusk and dawn, warns when a slot runs into daylight, and can Cancel/Stop a schedule on the telescope. No computer or server is required.

It is a native Android app (Kotlin + Jetpack Compose), version 1.0.2, for Android 8.0 (API 26) and newer.

> **EQ alignment is done in the DwarfLab app first.** Polar-align the DWARF 3 in DwarfLab, then push your schedule from this app.

## What it does

- Talks directly to the DWARF 3 over Wi-Fi (HTTP on port 8082 and WebSocket on port 9900).
- Optional **Scan BLE for IP** to find the telescope and fill in its Wi-Fi address.
- **Plan** tab: paste a table (`Time | Target | Filter | Shutter | Gain | Frames`) or type a request, or tap **Auto-Plan**.
- Astronomy checks: dusk/dawn darkness window, Moon, target altitude, and daylight warnings.
- **Push to Dwarf 3** with a confirmation step. If the telescope already has an overlapping schedule, the app asks whether to replace it.
- **Dwarf** tab: read schedules stored on the telescope, delete one, or **Cancel / Stop Active Schedule**.
- **Simulator Mode** on the Setup tab lets you try planning without a telescope.

## Requirements

- Android 8.0 (API 26) or newer.
- A DWARF 3 on the same Wi-Fi network as the phone (or Simulator Mode for offline practice).
- About 17 MB download.

## Download

**[Download Dwarf3-Scheduler-v1.0.2.apk](https://github.com/antonykollamkulam/android-apps/releases/download/dwarf3-scheduler-v1.0.2/Dwarf3-Scheduler-v1.0.2.apk)** (version 1.0.2, versionCode 3, 17,027,490 bytes)

Release page: [Dwarf 3 Scheduler v1.0.2](https://github.com/antonykollamkulam/android-apps/releases/tag/dwarf3-scheduler-v1.0.2)

SHA-256: `5bb4f79b6f00fa7b13bbe09a74afc0c719ebb0c5bf662fa2899fae522b1fe880`

## What's new in v1.0.2

- Preserves parsed mosaic framing (`mosaic 140%x120%`, `1.3x1.5`) instead of dropping it.
- Distinguishes bare minute durations (`90 min`) from shutters (`<= 2 min`).
- Protects `Caldwell`, `Messier`, `Barnard`, `LDN`/`LBN`/`UGC`/`PGC`/`Abell`, and `Part 2` numbers from being read as Gain.
- Merges wrapped continuation lines starting with `(M31)` or containing `mosaic`, `UV/IR cut`, `HO`, or `clear`.
- Handles cropped headers (missing `Time`) even when `Frames` comes before `Gain`.
- Rejects invalid `0:xx am/pm` times cleanly and reliably flags fuzzy-matched typos for review.
- Fixes overflowing multi-alias target titles (e.g., `Great Nebula in Orion (M 42)` and `Beehive Cluster (M 44)`).
- *Note:* If upgrading from a `v1.0.1` APK signed with a different release keystore, uninstall `v1.0.1` first (or rebuild with your own `KEYSTORE_PATH`).

## Install on Android

These apps are not on Google Play, so Android asks for permission to install them from your browser or Files app.

1. Tap the download link above and save the APK on your phone.
2. Open the downloaded file (from the download notification, or from **Files > Downloads**).
3. If Android says installing from this source isn't allowed, tap **Settings**, turn on **Allow from this source**, then go back.
4. Tap **Install**, then **Open**.
5. Allow Bluetooth (and Location on older Android versions) if you use **Scan BLE for IP**.

## Setup

1. Put the DWARF 3 and the phone on the same Wi-Fi network. Complete **EQ polar alignment in the DwarfLab app first** if you will shoot in EQ mode.
2. Open Dwarf 3 Scheduler and go to the **Setup** tab.
3. Enter the **Dwarf 3 Wi-Fi IP**. Leave WS Port `9900` and HTTP Port `8082` unless you know they differ. You can also tap **Scan BLE for IP**.
4. Tap **Test Connection**. A successful check shows the telescope name, IP and Wi-Fi details.
5. Set **Observing Location**: site or city name, latitude, longitude, and timezone (for example `Asia/Kolkata`). The app uses this for dusk, dawn, Moon and altitude.

Default ports and a sample location are filled in; change the IP and location to match your telescope and site.

## How to use it

1. On **Plan**, choose **EQ Mode** or **Alt-Az Mode**. The reminder on that screen is the same as above: do EQ alignment in DwarfLab first.
2. Paste a schedule table, type a request, or tap **Auto-Plan**, then tap **Parse Plan**.
3. Review the tasks. Amber warnings flag dusk/dawn daylight, low altitude, and similar issues. Edit or remove a task if needed.
4. Tap **Push to Dwarf 3**, check the confirmation, then **Confirm Push**.
5. On **Dwarf**, tap **Read Schedules from Dwarf** to see what is stored. Use **Cancel** on one schedule, or **Cancel / Stop Active Schedule** to stop the loaded plans.

## Source code

The Dwarf 3 Scheduler v1.0.1 source is in this folder. To build, open the project in Android Studio, or from this folder run:

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

Release signing reads `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` from the environment. Keystores, `key.properties` and `local.properties` are not in this repository.
