# Jam Capture

An Android app for recording a whole jam session on your phone, then slicing it into songs.

- **Record** the full session (about an hour) with the screen off.
- **Get suggested song slices.** The app tells music apart from talking, tuning and quiet, so it finds songs even when the gaps between them aren't silent.
- **Adjust** the suggestions: drag the edges, split or merge slices, and use sensitivity sliders.
- **Save** each slice as a take of a song, and **compare** takes of the same song over time.

Everything runs on the phone. There's no server or account.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for how it works and the roadmap.

## Status

Milestone 4 of 7: **the new look.** Record a session with the screen off (hold the stop key for a second to end it); when you stop, the app analyzes it in the background and suggests where each song is. Open a session to see a timeline of the whole recording, tap a song's pad to play it, share it as an audio file, and adjust the sensitivity faders. The app is dark by default, with a theme key on the Sessions screen, and each song has its own colour and pattern. The design is in [docs/DESIGN.md](docs/DESIGN.md). When a suggested song is a little off, **EDIT** it: drag its start and end, or cut it in two at the playhead (for one song running straight into the next); edits are kept, and that session then stops following the faders. Next: a better recording view (a between-songs marker button, an input sensitivity knob, a smooth waveform), then editing and saving slices, then a song library for comparing takes over time.

[TESTING.md](TESTING.md) lists what to look for in each test build. App Info on the phone shows the build as version `0.1.<build number>`.

Recordings are stored in the app's own storage, about 58 MB per hour. They're deleted if you uninstall the app, but kept when you install a newer test build over it.

### Importing recordings

Recordings you already have, such as band practices made with the phone's recorder app (in `Recordings/` on the phone), can become sessions too. On **Sessions**, tap the **import key** (an arrow into a tray) at the top, or **IMPORT RECORDINGS** when the list is empty, and pick one or more audio files. Each one is copied into the app's storage (`Android/data/io.github.adagar.jamcapture/files/recordings/imported/`), dated by when it was recorded, and analyzed for songs like a new recording. The originals are only read, never moved, changed or deleted, and deleting an imported session deletes only the app's copy. The copies take up as much space again as the originals (a 45-minute recorder file is about 32 MB), so you can delete the originals once they're imported if you need the room. Importing the same file twice is harmless: a file matching a session's recording time and length is skipped as "already here". WAV and FLAC files work too, at any bit depth.

## Installing a test build

Every change to `main` is published as a release.

1. On your phone, open **https://github.com/adagar/jam-capture/releases/latest**.
2. Under **Assets**, tap `jam-capture-build-<number>.apk` to download it.
3. Open the downloaded file. The first time, Android asks you to allow installs from your browser.

(Builds of other branches are only available as zipped artifacts on the Actions tab, which needs a GitHub sign-in.)

Each build is signed with the same debug key (`app/debug.keystore`), so newer builds install over older ones and keep your recordings. That key is only for test builds and is public on purpose.

## Building locally

You need JDK 17 and the Android SDK (Android Studio includes both).

```bash
./gradlew assembleDebug
```

The APK ends up in `app/build/outputs/apk/debug/`.
