# What to look for in test builds

Each build of `main` is published as a GitHub release, and its notes include the **first section below**. When a change lands that you'd notice on the phone, add it to the top section, written for someone holding the phone, not for someone reading the code. Start a new section at the top when a new milestone begins.

App Info on the phone shows the build as `0.1.<build number>`.

## Milestone 6: editing songs

### Getting to the editor
- A finished session has a new **scissors key** at the top ("Edit songs" on long press). It opens `SESSION 07 · EDIT`.
- **Long-press a song pad** (or a short-bit pad) to open the editor with that song picked.
- Back (the arrow, or the phone's back) returns to the session.

### Picking a song and an edge
- The song you're working on is the one the **playhead** is in: tap or drag the timeline to move to another one. Its name and its start and end, to a tenth of a second, are under the timeline.
- **START** and **END** pick which edge you're moving. The strip under the name zooms in on that edge and shows the **waveform**, so you can see where the playing starts and stops. **ZOOM** switches between 5 seconds, 20 seconds and 1 minute.
- **Drag the orange grip** on the edge to move it; you feel a tick every tenth of a second, and a buzz if it runs into the next song or the end of the recording. **−** and **+** move it a tenth at a time (hold to keep going).
- **PLAY EDGE** plays from 3 seconds before the edge so you hear the cut; **PLAY SONG** plays it from its start; **PAUSE** stops.

### Changing the songs
- **SPLIT** cuts the song the playhead is in, at the playhead: good for two songs played straight into each other.
- **MERGE** joins the picked song with the next one.
- **ADD**: with the playhead in a short bit, makes it a song; in talking or quiet, adds a 30-second song there that you can then stretch.
- **DELETE** removes the picked song.
- The **undo key** at the top steps back, one change at a time.
- Every change is **saved straight away**. Back on the session, the pads show your edits, and the faders are replaced by `EDITED BY HAND` with **EDIT SONGS** and **USE SUGGESTIONS** (which throws the edits away, after asking).

### Saving a take
- Under the edit keys: type the song's **NAME** (names you've used before appear under it as you type; tap one to use it), then **SAVE AS TAKE**. It says `SAVED TAKE 01 OF VELVET MORNING`.
- A song saved with exactly those edges shows a small **T** next to its times.
- The take is its own audio file in the app (about 1 MB a minute), so it stays even if you delete the session. There's nowhere to see takes yet: that's the next milestone (the SONGS tab).

### Worth checking
- Move an edge, leave the session, open it again: the edge is where you left it.
- Edit, then press **USE SUGGESTIONS**: the songs go back to the faders' suggestions, and moving the faders changes them again.
- The waveform appears within a second when you pick an edge, also on an imported session; dragging the grip doesn't scroll the screen.
- Split a song, undo: it's one song again.
- Saving a take of an hour-long session's song is quick (it isn't re-compressed).

## When finding songs fails

- A session that couldn't be analyzed now says **why** under `COULDN'T ANALYZE`, for example `Reading the recording failed at 41:20 of 58:03. The file may be damaged from there on.`, with the error itself in small grey text under it.
- Sessions that failed **before this build** say `No reason was saved for this failure. Try again to find out why.` Press **TRY AGAIN**: if it fails again, this time it says why.

### Saving logs (temporary)
- The app now keeps its own log in a file all the time (a few MB at most), so it's still there when you get home, hours after something went wrong.
- On **Sessions** there's a new key at the top that looks like a **page with lines** ("Save logs" on long press). On a failed session there's also a **SAVE LOGS** key next to TRY AGAIN.
- Either one says `SAVING LOGS`, then `SAVED TO DOWNLOADS / JAM CAPTURE`, and opens the share sheet. The file is `jam-capture-logs-<date>-<time>.zip`, in **Downloads › Jam Capture** in the Files app. Send it to yourself (Drive, email, Quick Share) or attach it to a GitHub issue.
- Inside: a summary of every session and its state, the full report of each failed session, the saved log, and whatever's left in the phone's own log. It has nothing from other apps and no audio.

### Worth checking
- Record a short session, wait for it to finish, then save logs: the zip opens on a computer, and `logs/app.log` has lines from when you recorded it.
- Saving logs while a session is being analyzed doesn't stop the analysis.
- Logs from before you installed this build aren't in it (the app only starts keeping them now).

## Sharing a song

- The strip under the pads (with `SONG 03` and its times) has a new **share key** on the right. Press it to send **that song as an audio file**: it says `CUTTING SONG 03` for a moment, then the share sheet opens, so you can send it by Messages, WhatsApp, email, Drive or anything else that takes audio. Long-press the key to see its name.
- It sends exactly the song shown in the strip, with the edges it has **at the current fader settings**. Between songs it's still the last song shown. Open the short bits and tap one, and the key shares that bit instead.
- The file is called after the session's date and the song's number, like `Jam 2026-08-10 Song 03.m4a`. It's an ordinary `.m4a` that plays on phones and computers.
- For the app's own recordings, and for recordings imported from the phone's recorder app, it's **instant**, and the sound is exactly the same as in the session (it isn't re-compressed).
- For imported **WAV, FLAC or MP3** files it takes a few seconds per song, because it has to be converted to `.m4a`. A stereo import stays stereo.
- Nothing is kept on the phone: the file is only made for sharing, and the app clears it away after a day.

### Worth checking
- Share a song to yourself (or to Drive), play it there, and check it starts and ends where the strip's times say, with its length matching.
- Try one from an imported recorder file, and one from an imported WAV: the WAV one should start right on time, with nothing from before the song.
- Press the share key twice quickly: only one share sheet opens.
- Leave the screen while it's cutting a long song from a WAV import: no share sheet should pop up later.
- If something goes wrong you get `CAN'T CUT THIS SONG` instead of a share sheet.

## Scrubbing

### Playing through the session
- Playing no longer stops at the end of a song. Tap a song pad: it plays the song from its start and **carries on** through the talking, short bits and the next song, to the end of the recording.
- As it plays, the song (or short bit) it's in **lights up**: its pad gets the orange outline, its block on the timeline is outlined, and the strip under the pads switches to it. Between songs, the last song stays shown.
- Tap the lit pad to **pause**. The playhead stays on the timeline where it stopped (white or black instead of orange). Tapping another pad starts that song from its beginning.
- The play key in the strip under the pads (next to `SONG 03`) pauses too, and after a pause it **carries on from where you paused** rather than starting the song again. The number on the right of that strip shows how far into the song you are, paused or playing.
- **Between songs** (while it plays through talking), that strip says `BETWEEN SONGS`, with the last song's name and times under it and the time in the recording on the right (like `19:41`). Its key is a stop key there: press it to **pause in the talking**. Pressed again once paused, it plays that last song from its start.
- **Switching to another app or turning the screen off pauses it.** Come back and the playhead is where it stopped; press play to carry on.
- If the recording can't be played, at the start or partway through, you get a buzz and `CAN'T PLAY THIS RECORDING` instead of silence.

### The timeline at the top
- **Tap anywhere** on it to play from that point, even in the middle of talking.
- **Drag sideways** along it: the playhead jumps to your finger and follows it, with the time shown next to it (like `19:41`), and you hear short bursts of the recording as you move. Hold your finger still and it goes quiet; move again and it plays again. Let go and it plays on from there, even if it was paused before.
- You feel a small tick each time your finger passes the start or end of a song or short bit.
- Dragging up and down over the timeline still scrolls the screen.

### The song scrubber
- Under the strip with `SONG 03` there's a new **strip for just that song**, in its colour and pattern, with times from `0:00` to the song's length along the top.
- Tap or drag on it to move around inside the song, the same way as on the timeline. The time shown next to your finger counts from the song's start (`1:20`). You can't drag past the song's start or end, but after you let go it plays on into whatever comes next.
- Dragging the top timeline into another song switches this strip to that song.

### Worth checking
- Moving the sensitivity faders while something plays doesn't stop it, and the lit pad follows the song that's playing.
- The bursts of sound while dragging are short and keep up with your finger, and a slow drag through a quiet part doesn't stutter too much.
- It pauses by itself at the very end of the recording, and pressing play again works.
- With TalkBack on, the timeline and the song strip say where the playhead is, and swiping up or down on them moves it (30 seconds on the timeline, 5 seconds on the song strip). While it plays, they don't repeat the position every second: at most every 10 seconds.
- Tapping the timeline exactly where one song ends and the next begins lights up the next song straight away.
- Switching apps (or the screen turning off) in the middle of a drag leaves it paused where your finger was, not stuck making bursts of sound when you come back.
- Playback stays smooth while scrolling the screen as it plays.

## Importing recordings

### Sessions list
- There's a new **import key** (an arrow going down into a tray) at the top of Sessions, next to the theme key. With no sessions, the empty screen also has an **IMPORT RECORDINGS** key.
- It opens the phone's file picker showing audio files. Go to **Recordings** and pick several practices at once (long-press one, then tap the others).
- While importing, a strip at the top of the list shows `IMPORTING 03 / 12`, the file being copied and a row of dots filling up. Each imported practice appears in the list as soon as it's copied, in date order, with `Imported` under its date, and starts `QUEUED` then `FINDING`.
- When it's done, a bar at the bottom says how it went, like `IMPORTED 10 · 2 ALREADY HERE` or `IMPORTED 9 · 1 SKIPPED: TOO SHORT`.

### Worth checking
- Each imported session is dated **when that practice started**, not today and not when it ended: compare its time with the file's time in the recorder app (which is usually the end), minus its length. The session numbers still go by date.
- Songs are found in imported sessions about as well as in sessions recorded in the app, and tapping a song pad plays the right part.
- Importing the same files again adds nothing (`IMPORTED 0 · 12 ALREADY HERE`).
- The originals are still in the recorder app afterwards, and deleting an imported session in Jam Capture leaves them alone.
- You can leave Sessions (or press Back out of the app) while it imports and it carries on through every file, not just the current one; the stop key in the strip stops it, keeping the ones already imported.
- Imported copies use storage: the space shown on the REC screen goes down by about the size of the files.

## Milestone 4: the new look

### Everywhere
- The app is **dark by default**, with grey keys, dot-matrix numbers and one amber colour for whatever is live or playing. The **half-filled circle key** at the top of Sessions switches between dark, light and auto (follows the phone); the choice is kept.
- The bottom bar shows **REC · SESSIONS · SONGS**, with an amber bar over the current tab. While recording, a red lamp blinks on REC from any tab.
- Short messages appear as a bar above the bottom tabs instead of Android's grey pop-ups.

### Record
- Idle shows a **microphone picture**, `0:00:00` and the big **REC** key.
- While recording: a large timer, a **30-segment level meter** (orange near the top, red at the very top) with a **CLIP** lamp, and the key turns red.
- **To stop, hold the key for a second**: a ring fills around it. Letting go early does nothing; a quick tap shows "HOLD TO STOP". There's no confirmation dialog any more. The notification's Stop still works.

### Sessions list
- Sessions are numbered by date (`SESSION 01` is the oldest), with a status lamp: `QUEUED`, `FINDING 40%`, `05 SONGS`, `NO SONGS` or `FAILED`.
- Deleting asks first, in a square dialog.
- With no sessions, it shows a tape reel.

### Session screen
- **Each song has its own colour and pattern** (blue, rust stripes, green dots, plum lines, olive brick, indigo grid), the same on the timeline and its pad.
- Songs are **pads** in a grid: tap one to play it, tap again to stop. The playing pad has an amber outline and a progress bar; the strip under the grid shows its start and end times.
- Short bits are grey striped pads under **SHORT BITS**.
- The sliders are now **faders** with − and + keys (hold to repeat). Double-tap a fader's cap to reset it to the default.
- **Re-analyze** and **Share CSV** are keys at the top right instead of a menu.

### Worth checking
- Holding to stop never stops a recording by accident, and stopping still saves.
- Everything is readable in a dim room, and in light mode too.
- Text fits on your phone's screen at your font size.

## Milestone 3: finding songs

### After recording
- When you stop a recording, a notification shows **analysis progress**. Analysis runs in the background, one session at a time.
- Sessions recorded before this build are queued when the app starts, so your older sessions get analyzed too.

### Sessions list
- Each session shows its **analysis status** (pending, running, failed) or its **number of songs found**.
- **Tap a session** to open the new session screen. The back button returns to the list.

### Session screen
- While analysis runs, the screen shows its progress. If analysis failed, it shows a **Retry** button.
- When analysis is done:
  - A **timeline** of the whole recording shows a song-likeness curve, with the suggested songs and short bits marked. You can tap the timeline.
  - A **list of suggested songs** shows each song's time range, with a **play** button that plays just that song.
  - Four **sensitivity sliders** change the suggestions live. Their settings are saved and apply to every session.
  - The **⋮ menu** has **Re-analyze** and **Share CSV**, which exports the analysis data for tuning.

### Smaller changes
- The Stop button icon is now drawn by the app. It should look the same as before.
- The APK is smaller.

### Worth checking
- Deleting a session while it's being analyzed works cleanly.
- An hour-long session finishes analyzing without being cut off.
- The suggested songs line up with where you actually played, and not with talking or tuning.

## Milestone 2: recording

- Record a full session with the screen off.
- A level meter and a clipping warning help you place the phone.
- The sessions list has playback and delete.
