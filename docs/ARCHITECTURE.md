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
| Segmentation | Pure Kotlin `:segmenter` module, unit tested on the JVM |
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

When recording stops, a background job:

1. Decodes the `.m4a` to 16 kHz mono.
2. For each ~0.5 s frame, computes loudness (RMS in dB) and runs YAMNet to get the probabilities of *Music* and *Speech*.
3. Saves those per-frame numbers to a small file next to the recording.

Sensitivity changes later reuse that file, so they're instant and never re-analyze the audio.

## Segmenter

Input: the per-frame numbers. Output: suggested **songs** and smaller **fragments**.

1. **Song-likeness score per frame:** music probability × normalized loudness, minus speech probability.
2. **Smooth** the score, and keep frames above the **threshold**.
3. **Merge** sections separated by less than *min gap*, so a breakdown or short pause doesn't split a song.
4. **Drop** sections shorter than *min song length*: tuning, noodling, practicing "that one part". These are kept as faint fragments you can promote to a slice by hand.
5. **Pad** each edge with a little lead-in and tail.

The sliders are threshold, min gap, min song length and edge padding. Defaults are global, with optional per-session changes. Defaults get tuned against real sessions.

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
3. **Analysis + segmenter:** YAMNet worker, saved per-frame numbers, `:segmenter` module with tests.
4. **Slice editor:** waveform, draggable regions, sliders, playback, saving takes and clips.
5. **Song library + compare:** takes by song, A/B playback, notes and rating, sharing.

Later ideas: suggest a slice's song name by comparing key and tempo with earlier takes, tempo trends, backup to Google Drive, importing recordings from another device.
