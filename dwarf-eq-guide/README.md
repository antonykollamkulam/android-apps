# Dwarf EQ Guide

**Guided setup screens for putting a Dwarf 3 smart telescope into EQ mode.**

## What it is

From the project's own description: "An intuitive mobile app to help set the Dwarf 3 telescope in EQ mode with visual alignment guides, star-field verification, and object suggestions."

It is a native Android app (Kotlin + Jetpack Compose), version 1.0, for Android 7.0 (API 24) and newer.

The app has three screens, in order:

1. **Dwarf 3 Setup (connect).** Asks for Location and Bluetooth permissions, then a **Scan & Connect** button that shows "Searching for Dwarf 3..." and "Connected to Dwarf-3-XYZ".
2. **EQ alignment.** Uses the phone camera preview. Steps shown: *Rough Alignment* ("Manually point Dwarf 3 near Polaris using the mount controls"), *Automated Polar Alignment* ("Solving star-field... calculating correction vectors..."), *Fine Adjustment* ("Adjust altitude and azimuth knobs to center the reticle"), and *Alignment Complete*.
3. **Observation Deck (tracking).** Shows GPS latitude and longitude and local time, a "Tonight's Best Targets" list (Orion Nebula M42, Andromeda Galaxy M31, Pleiades M45, Ring Nebula M57, Dumbbell Nebula M27, Omega Centauri, Tarantula Nebula, Lagoon Nebula M8) sorted by how close each object's listed latitude is to yours, and a firmware update card.

## Current status: early preview (prototype)

Please read this before relying on the app:

- In the source, the Bluetooth connection is simulated (the code waits a fixed delay and then reports "Connected"). It does not talk to the telescope.
- The plate-solving step is also simulated with a fixed delay.
- The installable APK is attached to the [Dwarf EQ Guide v1.0 release](https://github.com/antonykollamkulam/android-apps/releases/tag/dwarf-eq-guide-v1.0). It does not include any API key, and the app does not need one.

## Download

**[Download Dwarf-EQ-Guide-v1.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/dwarf-eq-guide-v1.0/Dwarf-EQ-Guide-v1.0.apk)** (version 1.0, versionCode 1, 17,716,396 bytes)

Release page: [Dwarf EQ Guide v1.0](https://github.com/antonykollamkulam/android-apps/releases/tag/dwarf-eq-guide-v1.0)

SHA-256: `364d8a96d48f6c1f7b33889681a6f61cb18c23935252e56c04bf3112c92577f9`

## Install on Android

1. Tap the download link above and save the APK on your Android phone.
2. Open the downloaded file (from the download notification, or from **Files > Downloads**). If Android says installing from this source isn't allowed, tap **Settings**, turn on **Allow from this source**, then go back.
3. Tap **Install**, then **Open**.
4. Allow the Location, Bluetooth and Camera permissions when asked.

## Build from source (developers)

1. Install [Android Studio](https://developer.android.com/studio).
2. Open this project folder and let Android Studio sync Gradle.
3. Build with **Build > Build App Bundle(s) / APK(s) > Build APK(s)**. The debug build is signed with a local `debug.keystore`, which is not in the repository.

## App icon

The launcher icons in `app/src/main/res/mipmap-*dpi/` were regenerated from the app's adaptive icon (`ic_launcher_background.xml` and `ic_launcher_foreground.xml`), because the original icon files were damaged when the project was copied.
