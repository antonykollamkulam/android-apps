# Dwarf EQ Guide

**Real-sensor equatorial (EQ) setup guide and live deep-sky target planner for the Dwarf 3 smart telescope.**

## What's new in v2.0.0

- **Live Phone Wedge Inclinometer:** Uses your phone's real gravity/accelerometer sensor to dial in the exact EQ wedge tilt angle (`|latitude|°`) with side-level feedback and lock indicator.
- **Declination-Corrected True North / South Compass:** Uses `GeomagneticField` to convert magnetic north into True North (`0°`, Polaris) or True South (`180°`, Sigma Octantis), with low-latitude alignment hints.
- **Real-Time Sky Target Planner (22 Dwarf 3 Targets):** Computes live Local Sidereal Time (LST), Altitude, and Azimuth from real J2000 RA/Dec coordinates, filters by what's above the horizon right now, and shows recommended Dwarf 3 filters (Duo-Band vs VIS/Astro) and EQ exposures.
- **Night Vision Red Mode:** One-tap red-on-black theme toggle in the top bar to protect dark adaptation at the telescope.
- **In-App Auto-Updater:** Automatically checks GitHub Releases (`dwarf-eq-guide-v*`), verifies APK SHA-256 checksums, and installs updates in-app.
- **Bug fixes:** Fixed Android 12+ approximate-location permission trap, GPS `lastLocation` null fallback + manual coordinates entry, CameraX lifecycle cleanup, persistent tab navigation, and broken unit tests.

## Requirements

- Android 7.0 (API 24) or newer.
- ~13 MB download. No API keys required.

## Download

**[Download Dwarf-EQ-Guide-v2.0.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/dwarf-eq-guide-v2.0.0/Dwarf-EQ-Guide-v2.0.0.apk)** (version 2.0.0, versionCode 2, 13,630,420 bytes)

Release page: [Dwarf EQ Guide v2.0.0](https://github.com/antonykollamkulam/android-apps/releases/tag/dwarf-eq-guide-v2.0.0)

SHA-256: `f080941720aa99ebf0625da69ea51a4f6c5f36b49b3ee8d2372c569d2c7ef995`

> **Upgrading from v1.0:** v2.0.0 is signed with a new build key. If Android says "App not installed as package conflicts with an existing package", uninstall v1.0 first and then install v2.0.0. Future updates from v2.0.0 onward are handled in-app via the update button in the top bar.

## Install on Android

1. Tap the download link above and save the APK on your Android phone.
2. Open the downloaded file (from the download notification, or from **Files > Downloads**). If Android says installing from this source isn't allowed, tap **Settings**, turn on **Allow from this source**, then go back.
3. Tap **Install**, then **Open**.

## Build from source (developers)

```bash
./gradlew testDebugUnitTest assembleRelease
```

Set `DWARF_KEYSTORE_PATH`, `DWARF_STORE_PASSWORD`, `DWARF_KEY_ALIAS`, and `DWARF_KEY_PASSWORD` to sign with a custom release keystore; otherwise the release build falls back to the local debug keystore.
