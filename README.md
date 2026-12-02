# Jam Capture

An Android app for recording a whole jam session on your phone, then slicing it into songs.

- **Record** the full session (about an hour) with the screen off.
- **Get suggested song slices.** The app tells music apart from talking, tuning and quiet, so it finds songs even when the gaps between them aren't silent.
- **Adjust** the suggestions: drag the edges, split or merge slices, and use sensitivity sliders.
- **Save** each slice as a take of a song, and **compare** takes of the same song over time.

Everything runs on the phone. There's no server or account.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for how it works and the roadmap.

## Status

Milestone 1 of 5: the project skeleton and automatic APK builds. The app opens, but its screens are placeholders.

## Installing a test build

Every push builds a debug APK with GitHub Actions.

1. Open the repo's **Actions** tab and click the latest green **Android build** run.
2. Under **Artifacts**, download `jam-capture-debug-<number>` (a zip file), and unzip it to get `app-debug.apk`.
3. Copy the APK to your phone (or download it there directly) and open it. Android asks you to allow installing apps from that source the first time.

Each build is signed with the same debug key (`app/debug.keystore`), so newer builds install over older ones and keep your recordings. That key is only for test builds and is public on purpose.

## Building locally

You need JDK 17 and the Android SDK (Android Studio includes both).

```bash
./gradlew assembleDebug
```

The APK ends up in `app/build/outputs/apk/debug/`.
