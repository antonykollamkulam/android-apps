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
- About 81 MB download.

## Download

**[Download Sightline-v1.0.2.apk](https://github.com/antonykollamkulam/android-apps/releases/download/sightline-v1.0.2/Sightline-v1.0.2.apk)** (version 1.0.2, versionCode 3, 81,445,895 bytes)

Release page: [Sightline v1.0.2](https://github.com/antonykollamkulam/android-apps/releases/tag/sightline-v1.0.2)

SHA-256: `b13dc106244f348f3651b1c10f42b3105f30ca71910cf83634c4249e7fd9f534`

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
