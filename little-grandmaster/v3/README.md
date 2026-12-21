<div align="center">
<img width="1200" height="475" alt="GHBanner" src="https://ai.google.dev/static/site-assets/images/share-ais-513315318.png" />
</div>

# Run and deploy your AI Studio app

This contains everything you need to run your app locally.

View your app in AI Studio: https://ai.studio/apps/f030ef6c-ea4e-4689-a6bc-a8af62d31169

## Run Locally

**Prerequisites:**  [Android Studio](https://developer.android.com/studio)


1. Open Android Studio
2. Select **Open** and choose the directory containing this project
3. Allow Android Studio to fix any incompatibilities as it imports the project.
4. Create a file named `.env` in the project directory and set `GEMINI_API_KEY` in that file to your Gemini API key (see `.env.example` for an example)
5. Remove this line from the app's `build.gradle.kts` file: `signingConfig = signingConfigs.getByName("debugConfig")`
6. Run the app on an emulator or physical device
7. If you have already published your app in AI Studio, please [request upload key reset](https://support.google.com/googleplay/android-developer/answer/9842756#zippy=%2Crequest-an-upload-key-reset) in Google Play Console.

## Build notes
- 3.2.1 (versionCode 10), fix round 13 Nov 2026 19:30 IST: QA UI-A..UI-G, compact rail font fit, 2-player clock no-wrap. Source: branch lgm-3.2.0-fixes.

### Build note: 3.2.2 design build (versionCode 10 unchanged)
Board-dominant game layout on every board screen (AI, 2-player, puzzles, lessons, brain games, Detective); Home A (fixed cards, scrolls only at font > 1.3 on a phone); Learn island row on tablet landscape; tablet Play/Puzzles use the slim rail (landscape) or bottom bar (portrait).
