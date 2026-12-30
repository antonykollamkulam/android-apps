# Dwarf 3 Scheduler (Android)

Native Kotlin + Jetpack Compose Android app for scheduling DWARF 3 astrophotography sessions directly from your phone over Wi-Fi — no computer or server required.

## Features
- **Direct Wi-Fi Control**: Talks directly to your DWARF 3 over HTTP (`/deviceInfo` on port `8082`) and WebSocket (Module 13 Shooting Schedule protobufs on port `9900`).
- **BLE IP Discovery**: Scans nearby Bluetooth LE for your DWARF 3 and queries its Wi-Fi IP via `ResGetconfig`.
- **Smart Planner**: Paste a schedule table (`Time | Target | Filter | Shutter | Gain | Frames`) or type a natural-language request (e.g. `Shoot Rosette tonight`), or use **Auto-Plan**.
- **Astronomy & Safety Checks**: Computes dusk/dawn darkness windows, Moon illumination/separation, target altitude curves, 5-minute task gap checks, and dusk/dawn daylight warnings.
- **Full Schedule Control**: Push with confirmation, conflict replacement (`-16302`), Read schedules from Dwarf, Delete, and prominent Cancel/Stop.
- **Simulator Mode**: Test full protobuf serialization and firmware constraints offline without a telescope.

> **Note:** EQ polar alignment is done in the DwarfLab app first, then push your schedule here.

## Build
```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```
