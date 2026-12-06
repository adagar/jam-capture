# What to look for in test builds

Each build of `main` is published as a GitHub release, and its notes include the **first section below**. When a change lands that you'd notice on the phone, add it to the top section, written for someone holding the phone, not for someone reading the code. Start a new section at the top when a new milestone begins.

App Info on the phone shows the build as `0.1.<build number>`.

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
