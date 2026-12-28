# Dwarf EQ Guide

**Real Dwarf 3 hardware EQ polar alignment, phone inclinometer/compass, and live deep-sky target GoTo for Android.**

## What's new in v2.0.0

- **Real Dwarf 3 Wi-Fi & BLE Connection:** Connects directly to your Dwarf 3 over WebSocket (`ws://<ip>:9900`, default AP `192.168.88.1` or STA IP auto-discovered over Bluetooth LE `ReqGetconfig`), acquires master lock, syncs UTC time/timezone, and reads live battery % & EQ/Alt-Az mount status.
- **Live Hardware EQ Polar Alignment Solving (`CMD 11018`):** Triggers Dwarf 3's real on-device plate-solved EQ polar alignment with your GPS coordinates, displays the live Azimuth & Altitude error reticle (`azi_err`, `alt_err`), and gives exact turn-by-turn wedge knob adjustments until within `≤ 0.5°`.
- **One-Click DSO GoTo (`CMD 11013`):** Tap any above-horizon target on the Targets tab and slew/plate-solve directly to it on your connected Dwarf 3.
- **Live Phone Wedge Inclinometer & True North/South Compass:** Uses your phone's real accelerometer + `GeomagneticField`-corrected magnetometer for physical rough wedge setup (`|latitude|°`, Polaris / Sigma Octantis, with low-latitude tips).
- **Real-Time Sky Target Planner (22 Dwarf 3 Targets):** Computes live Local Sidereal Time (LST), Altitude, and Azimuth from J2000 RA/Dec coordinates with Duo-Band vs VIS filter & EQ exposure recipes.
- **Night Vision Red Mode & In-App Auto-Updater:** One-tap red-on-black theme toggle, plus automatic GitHub Releases (`dwarf-eq-guide-v*`) checks with SHA-256 verification and in-app APK installation.

## Requirements

- Android 7.0 (API 24) or newer.
- ~13 MB download. No API keys required.

## Download

**[Download Dwarf-EQ-Guide-v2.0.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/dwarf-eq-guide-v2.0.0/Dwarf-EQ-Guide-v2.0.0.apk)** (version 2.0.0, versionCode 2, 13,679,884 bytes)

Release page: [Dwarf EQ Guide v2.0.0](https://github.com/antonykollamkulam/android-apps/releases/tag/dwarf-eq-guide-v2.0.0)

SHA-256: `f0f62a2386407f786f8ff1c7c5bf84b4d8b11672fc14df430247a8d8d761d3ea`

> **Upgrading from v1.0:** v2.0.0 is signed with a new build key. If Android says "App not installed as package conflicts with an existing package", uninstall v1.0 first and then install v2.0.0. Future updates from v2.0.0 onward are handled in-app via the update button in the top bar.

## How to connect to Dwarf 3

1. Power on your Dwarf 3 and connect your phone to the Dwarf 3 Wi-Fi (`DWARF_XXXXXX`), or connect both to the same home Wi-Fi (STA mode).
2. Open **Dwarf EQ Guide → Setup**. Tap **Find IP (BLE)** to auto-read the telescope's Wi-Fi IP over Bluetooth LE, or keep `192.168.88.1` for AP mode, then tap **Connect Wi-Fi**.
3. Use **EQ Align** Steps 1–2 (phone inclinometer & compass) to rough-align your wedge, then run **Step 3: Start Dwarf 3 EQ Solve** under clear dark sky and adjust knobs until both errors are under `0.5°`.
4. Open **Targets** to pick an above-horizon deep-sky object and tap **Slew & GoTo** on Dwarf 3.

## Build from source (developers)

```bash
./gradlew testDebugUnitTest assembleRelease
```
