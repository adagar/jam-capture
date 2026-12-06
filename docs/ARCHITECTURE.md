# Architecture

## The problem

The band plays for about an hour once a week. The phone records the whole session from somewhere in the room. Between songs there's mostly **talking and tuning**, sometimes noodling, reworking a short part, or real silence. That means quiet alone can't find song boundaries: the app has to tell **music** apart from **speech and noise**, and it has to ignore short bursts of playing that aren't songs.

## Overview

One native Android app, with everything on the phone and no server.

| Piece | Choice |
| --- | --- |
| UI | Kotlin, Jetpack Compose, Material 3 (minSdk 29) |
| Recording | Foreground service (`microphone` type), `AudioRecord` → `MediaCodec` AAC → `MediaMuxer` `.m4a`, mono 48 kHz ~128 kbps (about 58 MB/hour) |
| Analysis | `WorkManager` job after recording: per-frame loudness + YAMNet music/speech probabilities (LiteRT/TFLite, ~4 MB model) |
| Segmentation | Pure Kotlin `analysis-core` build (included into the app), unit tested on the JVM |
| Playback | Media3 ExoPlayer, clipped to a region |
| Storage | Room database, plus audio files in app storage |
| Builds | GitHub Actions builds a debug APK on every push |

## Recording

- Use the `UNPROCESSED` audio source when the phone supports it (otherwise `MIC`), so automatic gain control doesn't keep changing the volume. That matters for a loud band and for finding song edges.
- A live level meter and a clipping warning help you find a good spot for the phone.
- It's a foreground service (with a partial wake lock), so it keeps recording with the screen off.
- **Crash-safe file format.** While recording, each encoded AAC frame is written to `session-<startedAt>.aac` with its own ADTS header, so the file is playable up to the last frame even if the app is killed or the battery dies. On stop, the frames are copied into `session-<startedAt>.m4a` without re-encoding (for precise seeking later) and the `.aac` is deleted. If the app finds a leftover `.aac` at launch, it runs the same step to recover that recording.
- Recordings live in the app-specific external files folder (`Android/data/io.github.adagar.jamcapture/files/recordings`).

## Analysis

When a recording is saved (and at app start, for any session still waiting), a WorkManager job (`AnalysisWorker`, running in the foreground with a progress notification, one session at a time):

1. Decodes the audio (`AudioDecoder`: `MediaExtractor` + `MediaCodec`) and converts 48 kHz to 16 kHz (`Decimator`, a 79-tap anti-aliasing filter).
2. Cuts it into 0.5 s frames (`FrameWindower`). For each frame it measures the RMS level and runs **YAMNet** (`yamnet.tflite`, LiteRT) on the 0.975 s window centered on the frame.
3. Reduces YAMNet's 521 class scores to two numbers (`YamnetClasses`): **music** is the highest score among Music, every instrument and genre class, and singing; **speech** is the highest among talking-type classes (speech, conversation, chatter, laughter…). Bells and tuning forks are left out of music so tuning doesn't count as playing.
4. Saves the frames to `session-<startedAt>.features` next to the audio (`FeatureFile`, binary, written atomically).

Sensitivity changes reuse that file, so they're instant and never re-analyze the audio. A session's `analysisState` (pending, running, done, failed) is stored in the database; failed sessions are retried from the session screen rather than automatically.

The pure-Kotlin parts (`Decimator`, `FrameWindower`, `FeatureFile`, `Segmenter`) live in `analysis-core/`, a separate Gradle build with its own tests that runs without the Android SDK:

```bash
./gradlew -p analysis-core test
```

## Segmenter

Input: the per-frame numbers. Output: suggested **songs** and smaller **fragments**, plus the smoothed score for drawing the timeline. An hour (7,200 frames) takes about a millisecond, so it re-runs on every slider move.

1. **Relative loudness:** how close each frame is to the band's playing level (the session's 90th percentile), on a 12–24 dB scale. This works however near or far the phone was.
2. **Song-likeness:** `music × (0.25 + 0.75 × loudness) − 0.5 × speech`, clamped to 0..1. Talking scores about 0, tuning about 0.2, songs 0.7–0.9.
3. **Smooth** over 3 s and keep frames at or above the **threshold**.
4. **Merge** sections less than *min gap* apart, so a breakdown doesn't split a song.
5. Sections shorter than *min song length* become **fragments** (tuning, noodling, practicing a part); blips under 3 s are dropped.
6. **Pad** both ends; padded neighbors meet in the middle instead of overlapping.

A segue (one song straight into the next) comes out as one long song, to be split by hand in the slice editor.

Defaults: threshold 30%, min gap 10 s, min song length 1:15, padding 2 s. They're global (saved when you move a slider) and will be tuned against real sessions using the session screen's **Share analysis (CSV)**.

## Data model

```
Song    (id, name)
Session (id, startedAt, durationMs, audioPath, analysisState)
Take    (id, sessionId, songId?, startMs, endMs, clipPath?, rating, notes)
```

Suggestions aren't stored; they're recomputed from the per-frame numbers and the current settings. Saving a take cuts a standalone `.m4a` clip **without re-encoding** (`MediaExtractor` → `MediaMuxer`), so takes survive if you delete the hour-long recording to free space.

## Screens

1. **Record:** big start/stop button, timer, level meter, clipping warning.
2. **Sessions:** sessions by date, with analysis status.
3. **Slice editor:** waveform of the whole session with suggested songs as colored regions and fragments shown faintly. Drag edges, tap to play, split, merge, add, delete. The sensitivity sliders are below. Save a slice as a take of a song (autocomplete from your song list; naming is optional).
4. **Songs:** your song list, then one song's takes by date. A/B playback of two takes, durations over time, rating, notes, sharing.

## Roadmap

1. ✅ **Skeleton + CI:** Gradle project, placeholder Compose app, Actions workflow producing an APK.
2. ✅ **Recording:** foreground service, crash-safe AAC file, level meter with clipping warning, sessions list with playback and delete, permissions.
3. ✅ **Finding songs:** YAMNet analysis job, saved per-frame features, `analysis-core` with tests, a session screen with a timeline, suggested songs you can play, and sensitivity sliders.
4. **Restyle, inspired by Teenage Engineering apps:** an original look in that spirit: high-contrast monochrome, one bright accent, monospaced or pixel type, a visible grid, hardware-like controls (knobs or faders), big numeric readouts. Theme and shared components first, then the existing screens.
5. **Slice editor:** draggable edges on the timeline, split, merge, add and delete, saving takes as standalone clips. Built in the new style.
6. **Song library + compare:** takes by song, A/B playback, notes and rating, sharing. Built in the new style.

Later ideas: suggest a slice's song name by comparing key and tempo with earlier takes, tempo trends, backup to Google Drive, importing recordings from another device.
