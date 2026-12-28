# Sightline

**Point your phone. Find the place.**

Sightline turns your phone's camera into a viewfinder for places. Search for a place, peak or saved pin, point the phone, and Sightline draws a dotted line to where it is, with the distance, bearing and elevation. If the spot is hidden behind a ridge, the line shows that. If it is off-screen, Sightline tells you which way to turn.

<p align="center">
<img src="screenshots/main.png" width="240" alt="Dotted line to a saved place, with distance, bearing and elevation">
<img src="screenshots/offscreen.png" width="240" alt="Turn guidance when the target is off-screen">
<img src="screenshots/tap.png" width="240" alt="Tapping a spot shows distance, elevation and terrain profile">
</p>

## What it does

- **Find a place:** search places, peaks and your pins. Results show distance and direction. You can also drop a pin on the map or save where you are standing.
- **Line to the target:** a dotted line runs from you to the chosen spot, labelled with its name and distance. It marks when the spot is behind higher ground.
- **Turn guidance:** when the target is off-screen, an arrow and "Turn 70° left" style prompt guide you, and the phone vibrates when the target comes into view.
- **Tap a spot:** tap in the camera view to identify the ground point, with distance, elevation, height above you and a terrain profile. You can save it as a pin or set it as the target.
- **Compass fix:** if the compass is off, Sightline asks you to wave the phone in a figure 8, then lets you lock the heading by aligning with the Sun or a known peak. A gyro hold option is available.
- **Directions:** open the target in Google Maps.
- **Offline terrain and places:** includes a Central Kerala terrain model and an offline places list. Online search adds more results when connected. Google Places search is optional and stays hidden unless a Places API key is added in Settings.

## Requirements

- Android 12 (API 31) or newer.
- Camera, location and compass sensors.
- About 51 MB download.

## Download

**[Download Sightline-v2.1.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/sightline-v2.1.0/Sightline-v2.1.0.apk)** (version 2.1.0, 51,236,670 bytes)

Release page: [Sightline v2.1.0](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v2.1.0)

SHA-256: `cebdba1c07f425aca5469375188206cb250918d9676030669aca93b9de7c8672`

## Install on Android

1. Tap the download link above and save the APK on your phone.
2. Open the downloaded file (from the download notification, or from **Files > Downloads**).
3. If Android says installing from this source isn't allowed, tap **Settings**, turn on **Allow from this source**, then go back.
4. Tap **Install**, then **Open**.
5. Allow camera and location access when asked.

## How to use it

1. Go outside to a viewpoint with a clear view, and hold the phone upright in portrait or landscape.
2. If Sightline says the compass needs a fix, wave the phone in a figure 8, then align with the Sun or a known peak and tap **Done**.
3. Tap **Search places, pins, peaks**, type a name, and pick a result. Or tap **Save where I'm standing** to make a pin.
4. Follow the turn prompt until the dotted line is in view.
5. Tap any spot in the view to see what it is, how far it is and how high it is.

## Accuracy

From the app's own Settings screen: an uncorrected phone compass is often 5–10° off, which is about 360 m sideways at 20 km. After aligning with the Sun or a peak, expect about 1–2°. The terrain model is about 30 m resolution, and village points are centres, not houses. Save a pin for an exact spot.

## Source code

Only part of the source is included, in [`source-partial/`](source-partial/): five Kotlin files covering camera projection, sensors and parts of the camera screen. The full project (Gradle files, resources, other screens) is not available here, so the app cannot be rebuilt from this folder. The installable build is on the [Sightline v1.0.2 release page](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v1.0.2).

## Credits

Terrain and place data and photos are credited in the app's Settings screen: SRTM, OpenStreetMap contributors, OpenFreeMap, MapLibre, and Wikimedia Commons.

## Version history

Newest first.

### v2.1.0 (28 December 2026)

- **New:** a 3D shaded mountain relief view built from real terrain data (sunlit slopes, shaded valleys, haze, bright ridge outlines), switched on and off with the cyan Camera button at the top left; up to 14 smooth ridge lines from 60 m to 115 km that hide correctly behind nearer hills; slim slanted peak labels so 8 to 14 peaks fit cleanly; a cleaner layout with the compass rose and field-of-view cone at the top right, Search and one-tap Find Home at the bottom left, a coordinates and elevation bar at the bottom centre, and Layers with one-tap drag-to-align at the bottom right.
- Updates in place from v2.0.3 (Settings > Check for Updates). From v2.0.2 or earlier, uninstall Sightline once first, because those builds used a different signing key.
- Download: [Sightline-v2.1.0.apk](https://github.com/antonykollamkulam/android-apps/releases/download/sightline-v2.1.0/Sightline-v2.1.0.apk) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v2.1.0))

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
- Download: [Sightline-v2.0.0.apk](https://github.com/antonykollamkulam/android-apps/releases/d
