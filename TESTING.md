# What to look for in test builds

Each build of `main` is published as a GitHub release, and its notes include the **first section below**. When a change lands that you'd notice on the phone, add it to the top section, written for someone holding the phone, not for someone reading the code. Start a new section at the top when a new milestone begins.

App Info on the phone shows the build as `0.1.<build number>`.

## Scrubbing

### Moving the threshold on the timeline
- **Touch and hold the dashed threshold line** in the timeline (the one with the `THR 30` tag). After a moment you feel a buzz and the line turns solid orange, with an orange `THR` tag.
- Keeping your finger down, **slide up or down** to move it: up finds fewer, louder songs; down finds quieter ones. The songs on the timeline, the pads and the `01 THRESHOLD` fader change as you move, so you can see what each value finds before you let go. You feel a tick for each 1%, and a firmer click at the default (30).
- Let go and it stays there, for every session, just like moving the fader.

### Worth checking (threshold)
- A quick tap or a sideways drag on the line still plays or scrubs as before; only holding still picks it up.
- While you hold the line, the screen doesn't scroll and the playhead doesn't move.
- The line doesn't jump when you pick it up, and it stops at 5 and 90.
- With your finger near the right end, the `THR` tag moves to the left end so you can read it.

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
