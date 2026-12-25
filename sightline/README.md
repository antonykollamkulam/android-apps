# Sightline v2.0

**Point your phone. Discover every ridge, peak, and place — and find Home in one tap.**

Sightline v2.0 transforms your phone into a **PeakFinder-class 360° topographic viewfinder + precision AR landmark locator** that works completely offline out of the box across Central Kerala and automatically caches worldwide terrain and OpenStreetMap peaks anywhere on Earth.

<p align="center">
<img src="screenshots/main.png" width="220" alt="Dotted line to a saved place, with distance, bearing and elevation">
<img src="screenshots/offscreen.png" width="220" alt="Turn guidance when the target is off-screen">
<img src="screenshots/tap.png" width="220" alt="Tapping a spot shows distance, elevation and terrain profile">
</p>

## What's New in v2.0

### PeakFinder-Class & Groundbreaking Features
- **Live 360° 5-Layer Terrain Silhouettes & Blend Slider:** Real-time DEM ray-marching overlays crisp topographic ridges directly onto your camera feed — or slide smoothly from live AR to a **100% pure offline panorama** for foggy days, cloudy peaks, or indoor planning.
- **Simultaneous Multi-Peak & Landmark AR Labeling:** Automatically labels every visible peak, village, viewpoint, lake, and saved pin in view with smart anti-overlap layout, prominence priority, distance, and elevation.
- **One-Tap "Find Home" & True 3D Sightline:** Dedicated **Home** button on the top HUD immediately aims a true 3D perspective dotted sightline at your Home pin (defaulting to Pezhathamavu; tap *Set where I'm standing as Home* or mark any pin as Home). Includes progressive haptic homing ticks and a double-tap lock buzz when aligned.
- **"Lift Over Ridge" & "Fly Like a Bird" Virtual Viewpoints:**
  - If your target is hidden behind a mountain, tap **Lift Over** to glide virtually upward just enough to see over the blocking ridge — or drag the **Altitude Boost** slider up to `+2,000 m`.
  - **Virtual Teleport:** Fly to any peak, saved pin, or tap on the Viewshed Radar to preview the 360° horizon from there.
  - **Touch-Pan Mode:** Drag 360° smoothly with one finger indoors or when holding the phone flat.
- **Digital Telescope / Binocular Loupe:** Optical reticle mode supporting ultrawide (`0.5×`) through telephoto zoom, increasing label density to spot faint, distant peaks.
- **360° Viewshed Mini-Radar & Interactive Radar Map:** Live visibility envelope, camera FOV cone, and tap-to-aim / tap-to-fly / drop-pin controls, plus a **Visible Around You** directory.
- **Terrain-Aware Sun & Moon Engine + Time-Travel Scrubber:** Live 3D solar and lunar orbital arcs over your mountains, Moon phase & illumination %, Golden Hour times, **ridge-aware true sunrise/sunset** computed against real DEM ridges, and an interactive hour/day scrubber.
- **Drag-to-Align Skyline Calibration + Magnetic Interference Guard:** Slide the rendered mountain wireframe onto real ridges to lock both heading and pitch to **<0.5° accuracy**, alongside Figure-8, Sun Lock, Moon Lock, Known-Peak Lock, real-time magnetic field µT interference warnings, and full **3D Gyro Hold**.
- **AR Snapshot Studio & Post-Hike Photo Peak Identifier:** Capture shareable AR postcards with telemetry watermarks, export printable **360° SVG panoramas**, or import any photo from your gallery (reading EXIF GPS/heading/focal length) to label mountains after your hike.
- **Worldwide Terrain & Places:** Includes Central Kerala 30 m & 90 m SRTM DEM + offline OSM places out of the box, plus automatic local caching of **AWS Terrarium DEM** tiles and **Overpass OSM** peaks anywhere in the world (and an Offline Pack Downloader in Settings).
- **Peak Bagger Summit Log, Google Maps Share & GPX Backup:** Share any Google Maps link or coordinates directly into Sightline, auto-log summits when within 90 m of a peak pin, and export/import all pins as standard **GPX 1.1**.
- **Field Display Modes:** Dark Glass, **Sunlight High-Contrast** (crisp outdoor ink mode), and **Night Red-Light** (preserves night vision), plus Metric/Imperial and True/Magnetic North toggles.
- **Airplane Window Mode (400 km High-Altitude AR):** Built-in offline global airport & landmark catalog, **Pre-Flight Left vs. Right Window Seat & Sun Advisor**, **Offline Flight Corridor** tile downloader for Airplane Mode, **Fuselage-Proof 3D Window Gyro Lock**, **400 km Earth-Curvature Horizon Dip Line**, real barometer **Cabin Pressure Altitude**, live **"Passing Home"** countdown alert, **Anti-Reflection Night-Flight HUD**, and flight-stamped window postcards.
- **In-App Auto-Updater:** Checks GitHub Releases (`sightline-v*`), verifies optional SHA-256 checksums, downloads with a live progress bar, and launches the Android installer directly inside Sightline.

### Accuracy, Bug Fixes & Failure-Proofing (vs. v1.0.2)
- **Fixed Tap-to-Inspect 5 m near-ground bug:** Replaced fixed-step raycast with adaptive ray-marching + bisection refinement + nearest-peak snapping and elevation cross-section.
- **Fixed `DemSet` SRTM VOID (`-32768`) fallback:** Voids in the 30 m tile now cleanly fall through to the 90 m tile and bilinear-average valid neighboring corners.
- **Fixed CameraX `FILL_CENTER` FOV crop & ultrawide zoom:** Computes exact displayed horizontal FOV from active sensor dimensions, viewport aspect ratio, and zoom (including `<1.0×`).
- **Zero-gimbal-lock 3D projection & true 3D dotted sightline:** Orthonormal camera basis eliminates zenith/nadir jumps, and sightline dots project in true 3D perspective so the solid→hollow ridge transition lands on the exact ridge pixel.
- **60–120 Hz adaptive Quaternion SLERP sensor fusion + EGM96 Geoid correction:** Smooths jitter without lag, anchors full 3D Gyro Hold, falls back gracefully on phones missing a gyroscope/compass, and corrects the ~92 m WGS84-vs-SRTM altitude mismatch in Kerala.

## Building from Source

The complete Android/Kotlin/Jetpack Compose project now lives directly under `sightline/`:

```bash
cd sightline
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

### Signed Releases & Auto-Update

To sign release APKs so future releases auto-update in place on installed devices, provide your signing keystore via environment variables (or GitHub Actions secrets `SIGHTLINE_KEYSTORE_BASE64`, `SIGHTLINE_STORE_PASSWORD`, `SIGHTLINE_KEY_ALIAS`, `SIGHTLINE_KEY_PASSWORD`):

```bash
export SIGHTLINE_KEYSTORE_PATH=/path/to/sightline-release.jks
export SIGHTLINE_STORE_PASSWORD=...
export SIGHTLINE_KEY_ALIAS=sightline
export SIGHTLINE_KEY_PASSWORD=...
./gradlew assembleRelease
```

Once a signed `sightline-v2.x.x` release with an attached `.apk` (and `SHA-256` line in the release notes) is published on GitHub Releases, installed Sightline v2.0+ apps automatically detect, verify, download, and install the update.

> **Upgrading from v1.0.2:** Because v1.0.2 did not include an in-app updater, install v2.0.0 once manually (signed with your original v1.0.2 keystore to keep existing data in-place, or as a fresh install). Every release after v2.0.0 will auto-update right from inside the app.

## Requirements

- Android 10 (API 29) or newer (optimized for Android 12–15).
- Works even without a gyroscope or camera via automatic sensor fallbacks and Touch-Pan offline panorama mode.

## Credits

Terrain and place data: NASA SRTM, AWS Terrain Tiles (Mapzen Terrarium), OpenStreetMap contributors (ODbL), Nominatim, and Wikimedia Commons.
