# Dwarf EQ Guide

**Real Dwarf 3 hardware EQ polar alignment, phone inclinometer/compass, and live deep-sky target GoTo for Android.**

## What's new in v2.0.1

- **No More Silent Default Location:** Removed the hardcoded Delhi (`28.61° N`) fallback. If your location isn't set yet, **EQ Align** and **Targets** now stop and prompt you to grant GPS (with immediate auto-refresh on approval) or enter your coordinates manually, and **EQ Solve** / **GoTo** will never transmit placeholder coordinates to your Dwarf 3.
- **Remembered Observing Site & Coordinate Readout:** Saves your last GPS or manual coordinates across app launches (`SharedPreferences`) and displays the exact `Lat / Lon` sent to Dwarf 3 on Step 1, Step 3, and Step 4.
- **UI Fixes from On-Device Testing:** Replaced the clipped top step chips with a compact 4-segment step bar (`1 Tilt`, `2 N/S`, `3 Solve`, `4 Done`), aligned the `BLE Scan` and `Connect Wi-Fi` / `Disconnect` buttons to a single line of equal height, and clarified the daytime EQ solve failure message (`code -11516`).

## Highlights (v2.0.x)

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

**[Download Dwarf-EQ-Guide-v2.0.1.apk](https://github.com/antonykollamkulam/android-apps/releases/download/dwarf-eq-guide-v2.0.1/Dwarf-EQ-Guide-v2.0.1.apk)** (version 2.0.1, versionCode 3, 13,679,884 bytes)

Release page: [Dwarf EQ Guide v2.0.1](https://github.com/antonykollamkulam/android-apps/releases/tag/dwarf-eq-guide-v2.0.1)

SHA-256: `772adab17c157f65dbf2f078a6bb1dc62eb4c2e25b2959a6585402ce4975f844`

> **Upgrading:** Upgrades in-place over v2.0.0 without uninstalling. If upgrading from v1.0, uninstall v1.0 first because v2.0+ uses a new build key. Future updates are handled in-app via the update button in the top bar.

## How to connect to Dwarf 3

1. Power on your Dwarf 3 and connect your phone to the Dwarf 3 Wi-Fi (`DWARF_XXXXXX`), or connect both to the same home Wi-Fi (STA mode).
2. Open **Dwarf EQ Guide → Setup**. Tap **BLE Scan** to auto-read the telescope's Wi-Fi IP over Bluetooth LE, or keep `192.168.88.1` for AP mode, then tap **Connect Wi-Fi**.
3. Tap **Use GPS** (or **Set Manually**) to lock your observing coordinates.
4. Use **EQ Align** Steps 1–2 (phone inclinometer & compass) to rough-align your wedge, then run **Step 3: Start Dwarf 3 EQ Solve** under clear dark sky and adjust knobs until both errors are under `0.5°`.
5. Open **Targets** to pick an above-horizon deep-sky object and tap **Slew & GoTo** on Dwarf 3.

## Build from source (developers)

```bash
./gradlew testDebugUnitTest assembleRelease
```
