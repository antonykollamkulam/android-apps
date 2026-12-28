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

## Version history

Newest first.

### v2.0.3 (27 December 2026)

- **New:** the Moon's path across the sky is drawn as a dashed line; departure-time buttons (Now, +3h, +6h, +12h, +18h) for the flight seat advice; a list of downloaded offline areas in Settings with "Fly to region" and "Remove region"; peak names shown on the photo preview before export; N/S/E/W labels on the radar map; "Tilt up" / "Tilt down" guidance; help to grant Camera or Location again if it was denied; the Back button closes panels instead of closing the app; the update banner moved to the bottom and shows download progress.
- **Fixes:** the 3D dotted line to the target, tapping peak labels, ridges showing in Flight Mode, ridge lines crossing North, search spelling variations, shared map links, GPX import, GPS fixes, Gyro Hold horizon, the Magnetic North setting shifting the AR view, ridge-aware sunset, Flight Mode seat advice, Sun/Moon alignment, landscape snapshots, S/W coordinates, sideways gallery photos, the updater, and many small stability fixes.
- Download: [Sightline-v2.0.3.apk](https://github.com/antonykollamkulam/android-apps/releases/download/sightline-v2.0.3/Sightline-v2.0.3.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v2.0.3))

### v2.0.2 (25 December 2026)

- Teleport and Lift Over now switch to a full 3D mountain world, with a sky that follows the Sun (day, golden hour, or starry night).
- The live camera view shows three high-contrast ridge lines: near hills, middle ridges and the far skyline.
- Peak labels avoid overlapping each other and the target card, including with large text.
- Lift Over uses a bigger safety margin over the ridge, and the altitude boost goes up to 4,000 m.
- Download: [Sightline-v2.0.2.apk](https://github.com/antonykollamkulam/android-apps/releases/download/sightline-v2.0.2/Sightline-v2.0.2.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v2.0.2))

### v2.0.1 (24 December 2026)

- Fixed the built-in terrain data being read with its rows and columns swapped.
- Fixed direction tracking when the phone is turned to landscape.
- Starts in live GPS mode instead of showing the app as if it were at a virtual viewpoint.
- The turn card is no longer shown when you are standing at the target.
- Cleaner view: one thin skyline line over the live camera, fewer labels, one combined GPS and elevation pill, and the search bar hidden in landscape while the target card is showing.
- The mini radar and the panorama overlay now start switched off.
- Download: [Sightline-v2.0.1.apk](https://github.com/antonykollamkulam/android-apps/releases/download/sightline-v2.0.1/Sightline-v2.0.1.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v2.0.1))

### v2.0.0 (23 December 2026)

- Major update: mountain skyline lines drawn over the camera with a slider to a full offline panorama, and labels for the peaks, places and pins in view.
- One-tap **Home** with a 3D dotted line to your Home pin.
- **Lift Over Ridge**, altitude boost, **Virtual Teleport** to another viewpoint, and Touch-Pan to look around by dragging.
- Telescope zoom, 360° viewshed radar and map, and Sun and Moon paths with a time slider and ridge-aware sunrise and sunset.
- More ways to fix the compass: drag-to-align skyline, Sun, Moon or known peak, magnetic interference warning, and 3D Gyro Hold.
- AR snapshots, 360° panorama export, labelling mountains in photos from the gallery, Google Maps sharing, summit log, and GPX backup of pins.
- Worldwide terrain and places, display modes (Dark Glass, Sunlight, Night Red), and Airplane Window (Flight) Mode.
- Accuracy fixes compared with v1.0.2, and a new in-app auto-updater.
- Tidier side buttons: a 3-button dock with a tools drawer.
- Download: [Sightline-v2.0.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/sightline-v2.0.0/Sightline-v2.0.0.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v2.0.0))

### v1.0.2 (21 December 2026)

- First Sightline version published on GitHub. Point your phone at the landscape and see where a place, peak or saved pin is, with its distance, bearing and elevation.
- Download: [Sightline-v1.0.2.apk](https://github.com/antonykollamkulam/android-apps/releases/download/sightline-v1.0.2/Sightline-v1.0.2.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v1.0.2))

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
