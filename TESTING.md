# What to look for in test builds

Each build of `main` is published as a GitHub release, and its notes include the **first section below**. When a change lands that you'd notice on the phone, add it to the top section, written for someone holding the phone, not for someone reading the code. Start a new section at the top when a new milestone begins.

App Info on the phone shows the build as `0.1.<build number>`.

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
