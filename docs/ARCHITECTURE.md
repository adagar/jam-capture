# Architecture

## The problem

The band plays for about an hour once a week. The phone records the whole session from somewhere in the room. Between songs there's mostly **talking and tuning**, sometimes noodling, reworking a short part, or real silence. That means quiet alone can't find song boundaries: the app has to tell **music** apart from **speech and noise**, and it has to ignore short bursts of playing that aren't songs.

## Overview

One native Android app, with everything on the phone and no server.

| Piece | Choice |
| --- | --- |
| UI | Kotlin, Jetpack Compose with a custom design system over Material 3 (minSdk 29); see [DESIGN.md](DESIGN.md) |
| Recording | Foreground service (`microphone` type), `AudioRecord` → `MediaCodec` AAC → `MediaMuxer` `.m4a`, mono 48 kHz ~128 kbps (about 58 MB/hour) |
| Analysis | `WorkManager` job after recording: per-frame loudness + YAMNet music/speech probabilities (LiteRT/TFLite, ~4 MB model) |
| Segmentation | Pure Kotlin `analysis-core` build (included into the app), unit tested on the JVM |
| Playback | `MediaPlayer` over the whole recording (`ScrubPlayer`): plays from any point on to the end, not stopping at a song's end, with scrubbing that plays short throttled snippets |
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

1. Decodes the audio (`AudioDecoder`: `MediaExtractor` + `MediaCodec`) at whatever rate it has and converts it to 16 kHz. The converter is picked on the first decoded chunk from the decoder's actual output rate (`converterFor`): the `Decimator` (a 79-tap anti-aliasing filter) for the app's own 48 kHz recordings, a `Resampler` for other rates such as 44.1 kHz imports. A rate change partway through fails the analysis.
2. Cuts it into 0.5 s frames (`FrameWindower`). For each frame it measures the RMS level and runs **YAMNet** (`yamnet.tflite`, LiteRT) on the 0.975 s window centered on the frame.
3. Reduces YAMNet's 521 class scores to two numbers (`YamnetClasses`): **music** is the highest score among Music, every instrument and genre class, and singing; **speech** is the highest among talking-type classes (speech, conversation, chatter, laughter…). Bells and tuning forks are left out of music so tuning doesn't count as playing.
4. Saves the frames to `session-<startedAt>.features` (or `import-<startedAt>-<importedAt>.features`) next to the audio (`FeatureFile`, binary, written atomically).

Sensitivity changes reuse that file, so they're instant and never re-analyze the audio. A session's `analysisState` (pending, running, done, failed) is stored in the database; failed sessions are retried from the session screen rather than automatically. A failure stores why with the session (`analysisError`, a sentence for the screen, and `analysisErrorDetail`, a report with the stage, how far it got, the phone, the stack trace and the process's recent log), built by `AnalysisFailure`. For now (temporary diagnostics) `LogRecorder` runs `logcat` beside the app to keep its log in rolling files under `files/logs/`, and `DiagnosticsExporter` zips those, the failure reports and a session summary into Downloads/Jam Capture for review.

The pure-Kotlin parts (`Decimator`, `FrameWindower`, `FeatureFile`, `Segmenter`) live in `analysis-core/`, a separate Gradle build with its own tests that runs without the Android SDK:

```bash
./gradlew -p analysis-core test
```

## Importing recordings

Existing recordings (for example the phone recorder app's AAC `.m4a` files, 44.1 kHz) are imported from the Sessions screen (`SessionImporter`):

1. The system document picker (`OpenMultipleDocuments`, `audio/*`) returns content URIs. Their read access is made persistable at once (it would otherwise end with the Activity, while the import can outlive it) and released as each file finishes.
2. For each file: name and size from `OpenableColumns`; length and recording date from `MediaMetadataRetriever` (`METADATA_KEY_DATE`, an MP4's `creation_time`, e.g. `20260810T230014.000Z`); a `MediaExtractor` check that it has an audio track at least 1 s long. Android's MP4 writer stamps that date when the file is closed, so a date within 2 minutes of the document's last-modified time is the **end** and the length is taken off; otherwise it's the start. With no usable date, the start is the last-modified time minus the length, then now (`importStartTime`).
3. A file is skipped as a duplicate when a session starts within one length of it (either reading of the date) and is the same length to within 2 s (`duplicateWindow`), so importing again is harmless. Files are skipped (with a reason) when there isn't room for the copy plus 100 MB.
4. The bytes are **copied** (64 KB at a time, cancellable) into `recordings/imported/` as a `.part` file, then renamed to `import-<startedAt>-<importedAt>.<ext>`, a session is inserted (its start moved on a millisecond if another session has it) with source `Imported`, and analysis is queued. The duplicate check, rename and insert run under `SessionStore`'s lock, which finalizing a recording also holds.
5. Imports run one file at a time in an app-wide coroutine scope, so they survive leaving the screen, and publish their progress as a `StateFlow`; the summary is shown as a toast. If the process dies partway, the rest simply isn't imported; leftover `.part` files, and copies renamed but never inserted, are deleted at the next start.

Imports live in a **separate folder** because crash recovery (`RecordingFiles.interrupted`) treats any `.aac` in the top-level recordings folder as a cut-off recording; it never looks in subfolders. Playback, features files (`import-….features` next to the copy), the CSV export and deleting work the same as for recordings; deleting removes the copy, never the original.

## Sharing a song

The session screen's detail strip has a share key for the selected song or short bit, with its edges at the current fader settings (`ClipExporter`, `ClipCutter` in `export/`):

1. The segment is cut into `cache/shared/clips/Jam <session date> Song <nn>.m4a`. That's under the FileProvider's existing `shared` path, so the share sheet can read it. Clips older than a day are deleted at the next export, and Android may clear the cache at any time.
2. **AAC sources** (the app's own `.m4a`, the raw `.aac` fallback, and AAC imports such as the phone recorder's) are cut **without re-encoding**: `MediaExtractor` seeks to the start, and the frames in `[start, end)` are copied into a `MediaMuxer` with their times moved to start at 0. Every AAC frame is a sync frame, so the cut lands within one frame (about 21 ms).
3. **Anything else** (WAV, FLAC, MP3, Ogg…) is decoded, trimmed to the sample, and re-encoded as AAC-LC at 128 kbps per channel. It keeps the source's rate when the encoder takes it, and otherwise is resampled to 48 kHz with the analysis `Resampler`. Stereo stays stereo; more channels are mixed to mono. PCM at any bit depth is read with `Pcm16Reader`, which `AudioDecoder` uses too.
4. It's written as a `.part` file and renamed when complete. It runs on `Dispatchers.IO` in the screen's coroutine scope, so leaving the screen cancels it and deletes the partial file.

Saving a take (`TakeStore`) reuses `ClipCutter` to cut the slice into `files/takes/take-<createdAt>.m4a`, next to the recordings, and files it under a song (`Song`, names unique ignoring case).

## Slice editor

The editor (`SliceEditor`, opened over the session screen, sharing its player) works on the session's current slices. Each change is a pure function from `SliceEdits`; the screen shows the result at once, keeps the previous slices for undo (50 steps, this visit only), and queues the write with `SliceStore`, which runs writes one at a time in an app-wide scope so they land in order even if the screen closes. The zoom's waveform is decoded on demand for its window only (`WaveformLoader`: seek, then decode about 5 s to 1 min), so nothing extra is stored and it works for every session, imported ones included.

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
Session (id, startedAt, durationMs, audioPath, analysisState, analysisError…)
Slice   (id, sessionId, startMs, endMs, kind)        ← only for sessions edited by hand
Marker  (id, sessionId, atMs)                         ← milestone 5
Take    (id, sessionId?, songId, startMs, endMs, clipPath, createdAt, rating?, notes?)
```

Suggestions aren't stored; they're recomputed from the per-frame numbers and the current settings. A session gets `Slice` rows the first time it's edited in the slice editor (a copy of the suggestions at that moment, then edited); from then on its songs come from those rows and the faders don't move them. Each edit rewrites the session's slices in one transaction. The editing rules (min 1 s, no overlap, split, merge, add, delete) are pure functions in `analysis-core` (`SliceEdits`), tested on the JVM. A take keeps its own copy of its edges and its clip, and its `sessionId` is cleared if the session is deleted, so a take outlives both later edits and the recording. Saving a take cuts a standalone `.m4a` clip **without re-encoding** (`MediaExtractor` → `MediaMuxer`), so takes survive if you delete the hour-long recording to free space.

## Screens

1. **Record:** big start/stop button, timer, level meter, clipping warning. Milestone 5 adds a marker button, an input sensitivity knob, and a scrolling waveform in place of the meter bar.
2. **Sessions:** sessions by date, with analysis status.
3. **Slice editor:** waveform of the whole session with suggested songs as colored regions and fragments shown faintly. Drag edges, tap to play, split, merge, add, delete. The sensitivity sliders are below. Save a slice as a take of a song (autocomplete from your song list; naming is optional).
4. **Songs:** your song list, then one song's takes by date. A/B playback of two takes, durations over time, rating, notes, sharing.

## Roadmap

1. ✅ **Skeleton + CI:** Gradle project, placeholder Compose app, Actions workflow producing an APK.
2. ✅ **Recording:** foreground service, crash-safe AAC file, level meter with clipping warning, sessions list with playback and delete, permissions.
3. ✅ **Finding songs:** YAMNet analysis job, saved per-frame features, `analysis-core` with tests, a session screen with a timeline, suggested songs you can play, and sensitivity sliders.
4. ✅ **Restyle:** an original recorder-panel look ([DESIGN.md](DESIGN.md)): dark by default, one amber signal colour, a colour and pattern per song, dot-matrix readouts (Doto) and IBM Plex Mono, hardware-style keys, hold to stop, an LED meter, faders, song pads and pictograms. Shared components live in `ui/components/`, tokens in `ui/theme/`.
5. **Better recording view:** three changes to the Record screen, built in the new style.
   - **Marker button:** tap it any time between songs: right after one ends, during the talking, or just before the next starts. Each tap saves the time right away, so markers survive a crash just like the audio. The button is also in the recording notification, so it works from the lock screen. The segmenter treats a marker as a hint that there's a boundary nearby. It never merges two sections across a marker. If a marker falls inside one long section (a segue, or talking over noodling), it splits that section at the lowest song-likeness point within ±20 s of the marker. Markers show on the session timeline.
   - **Input sensitivity knob:** turn it down so loud talking doesn't reach the red. It has to be real gain, applied to the samples before they're encoded and metered, not just a meter display setting: the red currently means a sample peak above −1 dBFS in the recorded 16-bit audio, so if talking gets there, the recording itself may be clipping. Digital gain can't repair samples that were already clipped, so first check whether capturing in `ENCODING_PCM_FLOAT` gives headroom above 0 dBFS on the Pixel 8 (the gain would then scale that back down before converting to 16-bit), and compare the `UNPROCESSED` and `MIC` sources. Save the setting per session so analysis can account for it.
   - **Smooth waveform:** replace the twitchy bar with a waveform of the last ~15 s that scrolls smoothly. Draw it from a short-window envelope (peak and RMS per ~20 ms), animate it at the display frame rate instead of jumping per audio buffer, and keep the yellow and red zones as guide lines. Clipped moments stay marked in red on the waveform after they scroll by.
6. ✅ **Slice editor:** a zoomed waveform around the selected edge to drag it on, split, merge, add and delete, undo, saving takes as standalone clips with a song name. Built in the new style ([DESIGN.md](DESIGN.md), Slice editor).
7. **Song library + compare:** takes by song, A/B playback, notes and rating, sharing. Built in the new style.

Later ideas: suggest a slice's song name by comparing key and tempo with earlier takes, tempo trends, backup to Google Drive.
