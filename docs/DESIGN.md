# Visual design: the restyle (milestone 4)

The spec for restyling Jam Capture. It covers tokens, components, screens and how to build them in Compose. The restyle changes how the app looks and feels, not what it does: every screen keeps its current content and features.

A visual board with the same tokens, drawn as phone mockups, is published separately for the owner to look at.

## 1. Concept

Jam Capture should feel like a **small, well-made field recorder**: a flat grey or black panel with printed labels, a few square keys, one dot-matrix display and one bright signal colour that only lights up when something matters. You should be able to read it from three metres away in a dim room and use it with one thumb between songs.

The look is inspired by the published design language of small electronic-instrument makers (their manuals and function guides in particular). It is **original**: no logos, product names, typefaces, illustrations or layouts are borrowed, and nothing in the app should suggest it's made by anyone else.

### Principles

| # | Principle | How it applies here |
| --- | --- | --- |
| 1 | **Monochrome panel, one signal, coloured songs.** Neutral ground and ink do the work; one amber marks what is live or selected. | Amber means "this is live, selected or playing". Red is kept for recording, clipping and deleting. The only other colour is **song identity**: each song has its own muted colour and pattern (§2, Song palette). |
| 2 | **Print the labels on the panel.** Every control has a short, capitalised, monospaced name, as if silk-screened next to it. | Keys say `REC`, `STOP`, `PLAY`, `SPLIT`. Sections are headed `SONGS 05`, `SENSITIVITY`. No floating icon-only buttons except in lists, where the row says what they do. |
| 3 | **Numbers are the interface.** Readouts are large, fixed-width and never jump around. | Timer, durations, level, fader values and progress use the dot-matrix face with tabular digits. Times are always `M:SS` or `H:MM:SS`. |
| 4 | **Count everything.** Things get a number before they get a name. | `SESSION 07`, `SONG 03`, `BIT 02`, `TAKE 04`. Numbers are zero-padded to two digits. |
| 5 | **Hardware controls, not form widgets.** Keys travel, faders have caps and scales, lamps are on or off. | Faders replace Material sliders, an LED ladder replaces the level bar, lamps replace coloured status text. |
| 6 | **Flat, ruled, gridded.** No shadows or cards; hairline rules and a 4dp grid hold things in place. | Lists are ruled rows, panels are outlined boxes, the timeline sits on a sunken bed. |
| 7 | **Terse, a little playful.** Instructions are one short line, in plain words, said once. | "Loud parts should reach orange, not red." "No songs yet. Try a lower threshold." |

## 2. Tokens

### Colour

All colours come from `JamColors`. There is no dynamic colour (Material You is turned off for this app). **Dark is the default theme** (the app is used in a dim rehearsal room); light and "follow system" are a choice the owner can make (see `JamTopBar`).

| Token | Light | Dark | Use |
| --- | --- | --- | --- |
| `ground` | `#ECECE8` | `#0C0C0C` | Screen background (the "panel") |
| `surface` | `#FFFFFF` | `#1C1C1B` | Key faces, dialogs, the bottom bar |
| `sunken` | `#DCDCD7` | `#151514` | Beds for the timeline, meter and fader tracks; pressed keys |
| `ink` | `#111111` | `#EFEFEA` | Text, glyphs, lit meter segments, playhead |
| `inkMuted` | `#5C5C58` | `#9E9E98` | Secondary text, captions, scale numbers |
| `rule` | `#C4C4BE` | `#34342F` | Hairline dividers, unlit meter segments (decorative only) |
| `edge` | `#858580` | `#636360` | Key outlines and component boundaries (3:1 against ground) |
| `signal` | `#FF9500` | `#FFA21A` | Active/selected fill, song blocks, focus ring, lit lamps. An amber orange (hue ≈35°), pushed toward yellow so it can't be mistaken for `record` red (hue ≈3°) |
| `signalText` | `#8F4C00` | `#FFA21A` | Signal-coloured **text** on ground or surface |
| `onSignal` | `#111111` | `#0C0C0C` | Text and glyphs on a signal fill |
| `record` | `#CC1F17` | `#FF3B2F` | Record key, REC lamp, clip lamp, top meter segments, destructive actions |
| `onRecord` | `#FFFFFF` | `#0C0C0C` | Text and glyphs on a record fill |

**Timeline palette** (derived; never used for text):

| Token | Value | Notes |
| --- | --- | --- |
| `tlBed` | `sunken` | Timeline background |
| `tlScore` | `inkMuted` at 55% | The song-likeness columns |
| `tlSong` | the song's slot colour + pattern (lane) and the slot colour at 22% (over the score) | Each song is a block in the song lane plus a tint behind its score |
| `tlSongSelected` | slot colour + 2dp `signal` outline outside a 1dp `ground` gap | Song being played or edited |
| `tlFragment` | `inkMuted` 45° hatching, 1dp lines 4dp apart | Short bits; hatching, not just a lighter colour, so they read without colour |
| `tlThreshold` | `ink` at 70%, 1dp, dashed 4dp/4dp | With a `THR 30` tag at the right end |
| `tlPlayhead` | 2dp, with an 8dp downward triangle at the top: `signal` while playing or scrubbing, `ink` when paused | In the light theme a `signal` playhead keeps a 1dp `ink` edge on each side, since `signal` alone is too faint for a thin line there. On the session timeline it stops at the song lane so lane numbers stay readable |
| `tlScrubTag` | the time in `label`, `ink` on a `ground` patch, beside the playhead | Shown only while a finger drags the playhead; like the `THR 30` tag. Flips to the playhead's left near the right edge |

**Song palette.** Each song gets one of six slots: a muted colour plus a pattern, so songs can be told apart by colour *or* by pattern. The slot follows the song everywhere: its timeline block, its pad, its library page. Until songs can be named (milestone 6, the slice editor), a session's suggested songs take slots in order (song 01 → slot 1, song 07 → slot 1 again). Once named, a `Song` stores its slot, picked as the least-used slot when it's created, so "Velvet Morning" looks the same in every session.

| Slot | Name | Light | Dark | Pattern (drawn in `songPattern`) |
| --- | --- | --- | --- | --- |
| 1 | blue | `#2F6E91` | `#5B9CC2` | solid (no pattern) |
| 2 | rust | `#A8441C` | `#D46A3C` | vertical stripes, 1.5dp every 5dp |
| 3 | green | `#1F6B4A` | `#3F9A70` | dot grid, 2dp dots every 6dp |
| 4 | plum | `#86244A` | `#C2567E` | horizontal lines, 1.5dp every 5dp |
| 5 | olive | `#7A7414` | `#B5AC3A` | brick, 8x4dp courses |
| 6 | indigo | `#35408A` | `#7C8AD8` | square grid, 1dp lines every 6dp |

- `songPattern`: black at 28% (light) or 35% (dark) over the fill.
- `onSong` (text and glyphs on a song fill): `#FFFFFF` in light, `#0C0C0C` in dark. Every pair is at least 4.6:1; every fill is at least 4:1 against the ground.
- 45° hatching is **reserved for short bits** (grey), so no song slot uses it.
- Amber is never a song colour; a song that's playing keeps its colour and gets the amber *state* treatment (outline, progress) on top.

**Contrast (WCAG 2.x)** for every text pair:

| Pair | Light | Dark |
| --- | --- | --- |
| ink on ground / surface | 15.9 / 18.9 | 17.0 / 14.8 |
| inkMuted on ground / surface | 5.7 / 6.7 | 7.3 / 6.3 |
| signalText on ground / surface | 5.5 / 6.6 | 9.7 / 8.5 |
| onSignal on signal | 8.6 | 9.7 |
| record on ground (text, e.g. "Delete") | 4.7 | 5.5 |
| onRecord on record | 5.6 | 5.5 |
| edge on ground (boundaries, needs 3:1) | 3.1 | 3.3 |

`signal` itself on the light ground is only 1.9:1, so in light theme it is **never used for text or thin lines**, only for fills that also carry ink (lamps, song blocks, active keys) or alongside a shape change.

### Type

Two families, both free to bundle:

- **Doto** (dot-matrix display face, SIL Open Font License 1.1) for numeric readouts only. Source: Google Fonts, `github.com/google/fonts/tree/main/ofl/doto`. It is a variable font; we use weight 900 so the dots are fat enough to read at a distance.
- **IBM Plex Mono** (SIL Open Font License 1.1) for all text. Source: Google Fonts, `github.com/google/fonts/tree/main/ofl/ibmplexmono`. Regular 400, Medium 500, SemiBold 600.

Why this pairing: Doto looks like an LED display without imitating any one product, has true fixed-width digits so a running timer never wobbles, and is on Google Fonts, so the board shows it exactly. Plex Mono gives the "printed panel" feel for labels while staying readable for body text at 15sp, and its digits line up with Doto's. **Pixel Operator** (Jayvee Enaguas, CC0 1.0) was considered: it's fine to bundle, but its 8-pixel grid gets blocky above 40sp and its numerals are narrow at the sizes we need. It stays a fallback if the owner prefers a pixel look over a dot look.

| Style | Family | Size / line | Weight | Case | Tracking | Use |
| --- | --- | --- | --- | --- | --- | --- |
| `readoutXL` | Doto | 64sp / 64 | 900 | digits | 0 | Record timer |
| `readoutL` | Doto | 36sp / 40 | 900 | digits | 0 | Session duration, song count, progress %, selected song length |
| `readoutM` | Doto | 24sp / 28 | 900 | digits | 0 | Fader values, list durations |
| `title` | Plex Mono | 20sp / 28 | 600 | UPPER | +0.02em | Top bar, screen and section titles |
| `body` | Plex Mono | 15sp / 22 | 400 | Sentence | 0 | Instructions, dialog text |
| `label` | Plex Mono | 13sp / 16 | 500 | UPPER | +0.08em | Key legends, nav labels, lamp text, row names |
| `caption` | Plex Mono | 13sp / 18 | 400 | Sentence | 0 | Help lines, meta (`58 MB · Unprocessed mic`) |

Nothing is smaller than 13sp. Respect the system font scale; readouts may cap at 1.3x so the timer still fits on one line (use `fontScale` to pick `readoutL` instead of shrinking the text).

### Spacing, shape, stroke, elevation

- **Grid:** 4dp base. Steps: `s1 4`, `s2 8`, `s3 12`, `s4 16`, `s6 24`, `s8 32`, `s12 48`. Screen side gutter 16dp. Rows are multiples of 8dp tall (list rows 64dp, nav bar 72dp).
- **Radii:** `rKey 4dp` for keys and chips, `rRecord 12dp` for the big record key, `rNone 0` for panels, rows, timeline and dialogs, circle for lamps and the knob. No pill shapes.
- **Strokes:** `hairline 1dp` (rules, panel outlines), `edge 1.5dp` (key outlines), `icon 2dp`, `focus 2dp` (signal, 2dp outside the element), `playhead 2dp`.
- **Elevation:** none. No shadows, no tonal elevation. Depth is shown by a **2dp key skirt**: a solid `edge`-coloured band under each key's face that disappears when it's pressed. Dialogs sit on a 60% `ground` scrim with a 1.5dp `ink` outline.

## 3. Components

States, unless noted: **default**, **pressed** (face drops 2dp onto its skirt, fill becomes `sunken`), **disabled** (glyph and legend `inkMuted` at 50%, no skirt, not focusable), **active/on** (fill `signal`, legend `onSignal`), **focus** (2dp `signal` ring, 2dp gap; for keyboard and switch access).

### Key (`JamKey`)

Square-ish hardware key. Anatomy: face (`surface`, `rKey`, 1.5dp `edge` outline) + 2dp skirt + glyph (24dp, centred or above legend) + legend (`label`, below the glyph or alone). Sizes: `KeySize.S` 48x48dp (glyph only, in rows), `M` 64x56dp (glyph + legend), `Wide` full width x 56dp (legend only, e.g. `RE-ANALYZE`). Haptic on press. Variants: `Plain`, `Signal` (active fill), `Danger` (legend and glyph in `record`; fill `record` only in confirm dialogs).

### Record key (`RecordKey`)

160x160dp, `rRecord`, `surface` face with a 3dp skirt. Glyph: 72dp `record` disc. Legend `REC` under the disc.
- **Idle:** as above.
- **Pressed:** drops 3dp; disc grows to 76dp for 80ms.
- **Recording:** face becomes `record`, glyph becomes a 56dp `onRecord` square, legend `HOLD TO STOP`. A small REC lamp in the top bar blinks at 1Hz (steady if reduced motion is on).
- **Hold to stop** (no confirm dialog): pressing and holding fills a 4dp `ink` ring around the key's edge, clockwise, over **1 s**, with a `CLOCK_TICK` haptic every 250ms. Reaching the end stops and saves (`CONFIRM` haptic). Letting go early drains the ring back in 150ms and nothing happens; a plain tap shows the toast `HOLD TO STOP`. TalkBack: a custom action "Stop recording" (and the double-tap-and-hold gesture), since a timed hold is hard with a screen reader. The notification's Stop action is unchanged.
- **Saving:** disabled, glyph replaced by a 3-dot dot-matrix spinner, legend `SAVING`.
- **Disabled** (no mic permission): normal face, disc in `inkMuted`.

### Readout (`Readout`)

Dot-matrix numbers on the panel, no box. Anatomy: optional `label` above (`ELAPSED`, `LENGTH`), digits in `readoutXL/L/M`, optional unit in `label` after the digits (`DB`, `%`, `S`). Unused leading positions are drawn as **ghost digits** (`8` in `rule`), like an unlit display, so `0:47:12` never shifts when it reaches `1:00:00`. TalkBack reads the value in words ("47 minutes 12 seconds").

### Level meter (`LedMeter`)

Horizontal ladder of **30 segments** (2dB each, −60 to 0dBFS), 28dp tall with 2dp gaps, sharing the width left of the clip lamp (about 8dp each on a 360dp phone), on a `sunken` bed with 3dp padding. Segment colours when lit: segments up to −10dB `ink`, the four from −10 to −2dB `signal`, the last (−2 to 0dB) `record`. This keeps today's thresholds (amber above −9, red above −1) to the nearest segment. Unlit segments are `rule`. **Peak hold:** one segment drawn as a 2dp outline in `ink` at the peak, held 1.5s, then falls 1 segment per 50ms. Scale under it in `caption`: `-60 -48 -36 -24 -12 -6 0`. **Clip lamp** at the right end: a 16dp circle plus `CLIP` label. It lights `record` when clipping and stays lit for 2s; the meter bed also gets a 2dp `record` outline while lit, so it's visible without colour. RMS is the lit run; the peak is the outlined segment (same data as today).

### Fader (`Fader`), replaces `Slider`

Horizontal fader. Anatomy: row 1 has a number and name (`01 THRESHOLD`, `label`) on the left and the value on the right (`readoutM` + unit). Row 2 has `[−]` key (48dp), a track and a `[+]` key (48dp). The track is a 4dp `sunken` groove with a tick scale under it (minor ticks every step that fits ≥ 4dp, major ticks at round values, all `inkMuted`) and a mark at the default value (small ▲ in `inkMuted`). The **cap** is a 20x40dp `surface` rectangle with a 1.5dp `ink` outline and an `ink` centre line; touch target is 48x48dp. The groove from 0 to the cap is filled `ink`. Row 3 is the help line in `caption`.
- **Dragging:** cap fill `signal`, value readout in `signalText`, a light haptic tick on each step (throttled to one per 30ms) and a stronger one at the default.
- **−/+ keys:** one step per tap, repeat on hold after 400ms.
- **Double-tap cap:** back to default.
- **Disabled:** cap and fill `inkMuted` 50%.
Semantics: `progressBarRangeInfo` with steps, plus custom actions "Increase"/"Decrease"/"Reset".

### Knob (`Knob`), milestone 5

56dp circle, `surface`, 1.5dp `edge`, `ink` pointer line from the centre, 270° sweep with a dotted arc in `rule` and the swept part in `ink`. Used for the Record screen's **input sensitivity knob**: vertical drag or rotation, with a haptic tick each detent. Label under it, value in a readout beside it. Never the only way to set a value: it also has −/+ keys. (The slice editor nudges edges with −/+ keys instead of a jog knob.)

### Timeline (`SessionTimeline`)

Full width, 120dp tall on the session screen (168dp in the slice editor), `tlBed`, no rounded corners, 1dp `edge` outline. Layers from back to front:
1. Time ruler on top (16dp): ticks every 5 min, labels every 15 min in `caption` (`0:00 0:15 0:30 0:45 1:00`).
2. Score as 2dp-wide columns (`tlScore`), max per column, as today.
3. Song tints over the score (`tlSong` 18%) and fragment hatching.
4. **Song lane** (20dp strip at the bottom): a block per song in its slot colour and pattern, with its number (`01`, `02`… in `label`, `onSong`, on a 2dp patch of plain fill so the pattern never crosses the digits) when the block is at least 24dp wide. Fragments in the lane are grey-hatched.
5. Threshold dashed line with a `THR 30` tag (`label`, on a `ground` patch) at the right end.
6. Playhead (`tlPlayhead`), drawn whenever there is a position: `signal` while playing or scrubbing, `ink` when paused, so a paused playhead stays where it stopped.

Interaction (on the session screen, once songs are found):
- **Tap** plays from the time under the finger, whatever is there (song, talking or a short bit). Song pads are the way to start a song from its beginning.
- **Horizontal drag scrubs.** The playhead jumps to the finger (not relative to where it was) and follows it, with the time beside it (`tlScrubTag`: `19:41`, `M:SS` under an hour, `H:MM:SS` over). You hear short bursts of audio as it moves (§4, Session); holding still goes quiet. Letting go plays on from there. Only horizontal drags are taken, so the screen still scrolls vertically over the timeline.
- **Haptic:** a `CLOCK_TICK` each time the drag crosses a song or short-bit edge.
- Before songs are found (queued, finding, failed) the timeline doesn't scrub.

TalkBack: the content description lists the songs: "Timeline, 1 hour 2 minutes, 5 songs. Song 1, 3:12 to 7:40… Tap to play from there, drag to scrub.", the state says where the playhead is ("Playhead at 19 minutes 41 seconds of 1 hour 2 minutes": to the second when paused or right after a TalkBack seek, but at most every 10 s while it plays or scrubs, so a focused timeline isn't re-read every second), it's adjustable in 30 s steps (range info plus set progress, which plays from there) and has a "Play song N" action per song.

### Song scrubber (`SongScrubber`)

A zoomed strip for the selected song (or short bit), under the detail strip. Full width, 16dp ruler + 64dp `sunken` bed, 1dp `edge` outline, square corners.
- **Bars:** the song-likeness score for just that song's span, stretched to the full width (the max of the frames under each column, columns at least 2dp, 1dp gaps once they're 4dp wide). Bars are filled with the song's slot colour and pattern, continuous across bars; a short bit's bars are `rule` with the grey hatching.
- **Ruler:** times from the song's start (`0:00 0:30 1:00 … 4:47`), the end label at the right edge as on the timeline. The label step is the finest of 15 s / 30 s / 1 min / 2 min (then 5, 10, 15, 30 min) whose labels don't collide, with minor ticks between (5 s / 10 s / 15 s / 30 s…).
- **Playhead:** as on the timeline (`tlPlayhead`), full bed height, shown while the playhead is inside the song; while dragging, the time from the song's start beside it (`1:20`).
- **Tap or drag** scrubs within the song, clamped to its start and end, with the same audio snippets as the timeline. Letting go plays on, past the song's end if it gets there.
- TalkBack: "Song 3 position, 1 minute 20 seconds of 4 minutes 47 seconds", adjustable in 5 s steps. Like the timeline, the position is updated at most every 10 s while it plays.

### List row (`JamRow`)

64dp min height, full width, a 1dp `rule` under it, no card. Left: a `KeySize.S` play key (glyph only, toggles to stop). Middle: name in `label` (`SONG 03`) and range in `caption` (`12:04 – 16:51`). Right: duration in `readoutM`. When playing: name in `signalText`, a 2dp `signal` progress line runs along the bottom rule. Pressed row: `sunken` fill.

### Song pad (`SongPad`, `PadGrid`)

Songs on the session screen (and later takes in the library) are a **grid of pads**, 4 columns, gutter 8dp, as many rows as needed. A pad is square (about 80dp on a 360dp phone), `rKey`, 1.5dp `edge` outline, no skirt (pads are hit, not pressed down). Anatomy:
- **Colour zone** (top 68%): the song's slot colour and pattern.
- **Strip** (bottom 32%, `surface`): duration on the left in Plex Mono 600 13sp (`4:47`), number on the right in `readoutM` (`02`). The number sits bottom-right, where the eye looks for it.
States:
- **Idle:** as above. Tap plays the song from its start.
- **Playing** (the playhead is inside this song and playing; a pad lights up as playback runs into it): a 3dp `signal` outline outside a 1dp `ground` gap; a 28dp `ground` disc centred in the colour zone holds a stop glyph in `ink`; the strip shows playback progress as a 3dp `signal` bar along its top edge. Tap pauses (the playhead stays put).
- **Selected** (long-press, used by the slice editor in milestone 6): 2dp `ink` outline, no glyph.
- **Pressed:** colour zone darkens by the `songPattern` overlay at full opacity for 50ms.
Under the grid, a **detail strip** for the selected song: the one under the playhead while playing, else the last one played or scrubbed into (also while the playhead is between songs), else song 01. It shows `SONG 02` (`label`), `12:04 – 16:51` (`caption`), a play/stop `KeySize.S` key and, on the right, how far into the song the playhead is (`readoutM`, playing or paused; `0:00` when the playhead is elsewhere). Its key pauses while the song plays; when paused with the playhead inside the song it **resumes from the playhead** (so a pause, or a scrub, isn't lost); otherwise it plays the song from its start. The pads themselves always start from the beginning. **While it plays between songs** (talking, or a gap), the strip reads `BETWEEN SONGS` (`label`, `signalText`) over `SONG 02 · 12:04 – 16:51` (the song still selected), the key shows stop and **pauses** (so a long stretch of talking can be paused), and the readout shows where the playhead is in the recording (`19:41`). Paused there, it's the plain strip again and its key plays the song from its start. Under the strip sits the **song scrubber** (`SongScrubber`).
Short bits get the same pad, smaller (5 columns), with a grey-hatched colour zone, inside the collapsible `SHORT BITS` section. They behave the same way.
TalkBack: each pad is one node, "Song 2, 12:04 to 16:51, 4 minutes 47 seconds", with the action "Play" or "Pause".

### Pictogram (`Pictogram`)

One large flat picture per idle or empty state, built only from circles, rectangles, triangles and straight bars, filled with song-palette colours plus `ink`, no outlines, no gradients. About 200dp, drawn as an `ImageVector` in `ui/Pictograms.kt`, marked decorative for TalkBack (the text next to it says what it means).
- **Microphone on a stand** (idle Record screen): a slot-1 blue circle for the grille with three horizontal `ground` bars across it, a slot-5 olive rectangle body, a thin `ink` stand bar and a flat `ink` base.
- **Tape reel** (no sessions): a slot-2 rust disc with six `ground` circular holes around a `ground` hub, and an `ink` strip of tape leaving it.
- **Three pads** (no songs yet): three overlapping squares in slots 3, 4 and 6 with their patterns.
These are the only illustrations in the app; they never appear on a screen that has content.

### Status lamp and chip (`Lamp`, `StatusChip`)

A lamp is a 12dp circle with a 1.5dp `edge` ring, plus a `label`. States: **off** (hollow), **on** (`signal` fill), **alert** (`record` fill), **busy** (blinks at 1Hz, or steady and a `…` legend under reduced motion). The chip is lamp + text in a 28dp-tall outlined box (`rKey`), used for analysis status:

| State | Lamp | Text |
| --- | --- | --- |
| pending | off | `QUEUED` |
| running | busy | `FINDING 40%` |
| done | on | `05 SONGS` |
| done, none | off | `NO SONGS` |
| failed | alert | `FAILED · RETRY` |

### Bottom navigation (`JamNavBar`)

72dp, `surface`, 1dp `rule` on top. Three equal keys: glyph (24dp) above legend (`REC`, `SESSIONS`, `SONGS`). Selected: a 4dp `signal` bar across the top of the key and the legend in `ink` SemiBold; unselected legend `inkMuted`. While recording, the `REC` tab shows a small blinking `record` lamp, so it's visible from any tab.

### Top bar (`JamTopBar`)

56dp, `ground`, 1dp `rule` underneath. Left: back key (48dp, glyph only). Middle: `title` (`SESSION 07`) with a `caption` line under it (`Sat 14 Nov · 19:32`). Right: up to two 48dp keys (`↻` re-analyze, `share`), no overflow menu: both actions are now visible keys with legends in their content descriptions.

The Sessions top bar carries a **theme key** (half-filled circle glyph) that cycles `DARK → LIGHT → AUTO`, showing the new mode as a toast (`THEME: LIGHT`). Saved in SharedPreferences; default `DARK`.

### Dialog (`JamDialog`)

Full-width minus 16dp gutters, `surface`, 1.5dp `ink` outline, square corners, 24dp padding. Title in `title`, body in `body`. Two **wide keys side by side**, 56dp tall: cancel on the left (`Plain`), confirm on the right (`Danger` with `record` fill for delete, `Signal` otherwise). Example: `DELETE SESSION 07?` / "The 1:02:13 recording will be deleted for good." / `[CANCEL] [DELETE]`. Stopping a recording has no dialog: it's hold-to-stop.

### Toast / snackbar (`JamToast`)

Replace Android `Toast` with an in-app bar above the nav: 48dp, `ink` fill, `ground` text in `label`, square corners, 3s, optional action key on the right (`RETRY`). Slides up 8dp in 120ms (fades only under reduced motion). Examples: `FINDING SONGS AGAIN`, `CAN'T PLAY THIS RECORDING`.

### Icons

24dp grid with 2dp padding (live area 20dp), **2dp strokes**, square caps, mitred joins, only straight lines, circles and 90°/45° angles. Solid fills only for record, stop and play (the "transport" glyphs). Drawn as `ImageVector`s in `AppIcons` (no extended icon library).

| Glyph | Drawing |
| --- | --- |
| record | filled 14dp circle |
| stop | filled 12dp square |
| play | filled right triangle, 14dp tall |
| sessions | three horizontal 2dp bars of 16/10/13dp (a session's songs) |
| songs | 6dp circle outline with a stem and a square flag |
| share | square outline open at the top-right, with a 45° arrow leaving it |
| re-analyze | 270° circle arc with an arrowhead |
| back | arrow left: horizontal line plus 45° chevron |
| delete | 14dp square outline with an X inside |
| split | vertical line with two small outward-pointing triangles |
| merge | two blocks with inward-pointing triangles meeting at the centre |
| add | plus, 14dp |
| more/expand | chevron down (for `SHORT BITS`) |
| theme | 16dp circle outline, left half filled |
| import | arrow pointing down into a tray open at the top (45° chevron) |

The notification icon (`ic_stat_record.xml`) keeps the ring-and-dot shape, redrawn on the same grid: 2dp ring, 10dp dot.

## 4. Screens

Wireframes are 40 characters wide (one character ≈ 9dp). `[ ]` = key, `( )` = lamp, `▮` = lit segment, `▯` = unlit, `▒` = song block, `░` = fragment.

### Record

```
 RECORD                         (●) MIC OK   <- recording only
 ────────────────────────────────────────
                ELAPSED
          8 0:47:12                         <- readoutXL, ghost "8"
 ▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▮▯▯▯▯▯▯▯  ( ) CLIP
 -60  -48  -36  -24  -12   -6   0
 Loud parts should reach orange, not red.
                                            
            ┌──────────────┐
            │      ■       │                <- RecordKey, recording
            │ HOLD TO STOP │
            └──────────────┘
 ────────────────────────────────────────
 MIC        UNPROCESSED     SPACE  ~31 H
 ────────────────────────────────────────
 [ ● REC ]   [ ≡ SESSIONS ]   [ ♪ SONGS ]
```

- **Idle:** title `READY`; readout shows `0:00:00` in `inkMuted`; the meter's space shows the microphone pictogram; body line: "Put the phone central, away from the loudest amp. You can lock the screen." Record key shows the red disc and `REC`. Footer shows `SPACE ~31 H` (in `record` with an alert lamp below 1.5h). Mic-denied and status messages appear as a single line above the key.
- **Recording:** as drawn. The readout is `ink`. A REC lamp blinks in the top-right and on the nav tab. Holding the key for 1 s stops and saves; the ring around it shows progress.
- **Clipping:** clip lamp on, meter bed outlined in `record`, help line becomes `TOO LOUD. MOVE AWAY FROM THE AMPS.` in `record`.
- **Saving:** readout freezes, record key disabled with dot spinner and `SAVING`, title `SAVING…`.

### Sessions list

```
 SESSIONS                       12   [◐]
 ────────────────────────────────────────
 [▶]  SESSION 07                1:02:13
      Sat 14 Nov · 19:32
      58 MB · Unprocessed      (●) 05 SONGS  [⊠]
 ────────────────────────────────────────
 [▶]  SESSION 06                  58:40
      Sat 07 Nov · 19:45
      54 MB · Mic           (◌) FINDING 40%  [⊠]
 ────────────────────────────────────────
 [■]  SESSION 05  (playing)     1:10:02
      ▬▬▬▬▬▬▬▬▬▬────────────────────────
```

- Session number = chronological rank (oldest is 01), shown zero-padded. The date moves to the caption.
- Each row is 88dp tall; the whole row opens the session; the play key and delete key are separate 48dp targets.
- Header count (`12`) in `readoutM`.
- Empty state: the tape-reel pictogram, a ghost readout `00`, "No sessions yet. Record one from REC, or import recordings you already have." and a wide `IMPORT RECORDINGS` key.
- The top bar has an **import key** (S, import glyph, "Import recordings") before the theme key; it opens the document picker for audio files. While an import runs, a ruled panel above the list shows `IMPORTING` (`label`) with `03 / 12` (`readoutM`), the current file name (`caption`), a `DotProgress` for that file's copy and a stop key. When it's done, a toast sums it up: `IMPORTED 10 · 2 ALREADY HERE`, `IMPORTED 9 · 1 SKIPPED: TOO SHORT`. Imported sessions show `Imported` as their source.
- Delete opens a `JamDialog`: `DELETE SESSION 07?` / "The 1:02:13 recording will be deleted for good." / `[CANCEL] [DELETE]`.

### Session

```
 [←] SESSION 07                  [↻] [⇪]
     Sat 14 Nov · 19:32
 ────────────────────────────────────────
 0:00     0:15     0:30     0:45   1:02
 ┌──────────────────────────────────────┐
 │  ▁▃▇▇▇▆▇▁  ▂  ▅▇▇▇▇▁ ▁▇▇▆▇▇▇▁   ▃▇▇▇ │
 │- - - - - - - - - - - - - - - - THR 30│
 │ ▒▒01▒▒▒  ░   ▒▒02▒▒  ▒▒▒03▒▒▒  ▒04▒ │
 └──────────────────────────────────────┘
 SONGS                    05   BITS 02
 ┌───────┐ ┏━━━━━━━┓ ┌───────┐ ┌───────┐
 │███████│ ┃|||(■)|┃ │· · · ·│ │═══════│   <- slot colour + pattern
 │4:28 01│ ┃4:47 02┃ │5:32 03│ │4:54 04│   <- playing pad: amber outline
 └───────┘ ┗━━━━━━━┛ └───────┘ └───────┘
 ┌───────┐
 │▦▦▦▦▦▦▦│
 │6:18 05│
 └───────┘
 [■] SONG 02   12:04 – 16:51        1:20   <- detail strip
 0:00    1:00    2:00    3:00         4:47
 ┌──────────────────────────────────────┐
 │▅▇▇▆▇▇▇▇▅▇▇▇▇▇┃▇▆▇▇▇▇▃▇▇▇▇▇▆▇▇▇▇▇▅▃▁  │  <- song scrubber, song 02's
 └──────────────────────────────────────┘     colour and pattern
 SHORT BITS 02                        [⌄]
 ────────────────────────────────────────
 SENSITIVITY                     [RESET]
 Applies to every session.
 01 THRESHOLD                      30 %
 [−] ═════▮══════════════════════ [+]
     Lower finds quieter songs.
 02 MIN GAP                        10 S
 03 MIN SONG                       1:15
 04 EDGE PAD                       2.0 S
```

- **Pending:** timeline area shows an empty bed with `QUEUED` lamp chip centred; body "Waiting to find songs. It runs in the background."
- **Analyzing:** a 30-cell dot progress bar in the bed (cells light left to right) and `FINDING` + `40 %` in `readoutL`; caption "You can leave this screen."
- **Done:** as drawn. No songs: the three-pads pictogram, `00` in the header and "Try a lower threshold or a shorter MIN SONG."
- **Playback runs through the whole session.** Whatever starts it (a pad, the detail key, a tap on the timeline or the song scrubber, letting go after a scrub), it plays on through talking, short bits and the next song to the end of the recording, and pauses there. The song or bit under the playhead lights up as it plays (its pad, its lane block, the detail strip and the song scrubber follow it); in a gap the last one stays selected. If the faders or a re-analysis move the songs while it plays, playback carries on and the highlights follow the new songs under the playhead. Leaving the screen stops it and forgets the playhead; analysis starting again pauses it, and so does the app going to the background (another app, the screen turning off), keeping the playhead. If the recording can't be played, at once or partway through, a `CAN'T PLAY THIS RECORDING` toast and a `REJECT` haptic say so.
- **Scrubbing** (top timeline or song scrubber): the playhead and its time follow the finger at once. The audio follows in short bursts: at most every 120 ms, and only when the finger has moved more than 150 ms of audio since the last burst, it jumps there and plays; holding still for 250 ms goes quiet until the finger moves again. Letting go plays on from there, whether or not it was playing before. A drag that's cancelled rather than let go (the strip scrolls away mid-drag, the app goes to the background) leaves it paused where the finger was. Tapping or letting go exactly where one song ends and the next starts selects the next one at once; a playhead *paused* on a song's end stays with that song.
- **Failed / unreadable:** alert lamp, `COULDN'T ANALYZE`, then why in `body` ("Reading the recording failed at 41:20 of 58:03. The file may be damaged from there on.") and the error in one line in muted `caption`, then `[TRY AGAIN]` and `[SAVE LOGS]` side by side. SAVE LOGS (also an S key with the logs glyph on Sessions) is temporary diagnostics: it saves a zip of the logs to Downloads and opens the share sheet.
- Re-analyze and share CSV move out of the overflow menu into the top bar (their labels are in the content descriptions and shown on long press).
- Fader steps and ranges stay as in `SegmenterSettings` (threshold 5–90% step 1, gap 2–30s step 1, min song 0:20–5:00 step 5s, pad 0–10s step 0.5).

### Slice editor (milestone 6)

```
 [←] SESSION 07 · EDIT                [↶]   <- undo
 ────────────────────────────────────────
 [timeline, 168dp: whole session, lanes]    <- tap/drag moves the playhead
 SONG 02 · 12:04.2 – 16:51.0     [T]        <- selected slice, take tag
 ┌ 12:00 ──── 12:04 ──── 12:08 ──── 12:12 ┐
 │▁▃▅▇▇▇▇▆▇▇┃▇▇▇▇▇▅▇▇▇▇▇▆▇▇▇▇▃▁           │  <- zoom: waveform around the edge
 │          ┃◀ grip                        │
 └────────────────────────────────────────┘
 [START] [END]                    12:04.2
 [−] [+]                       [ZOOM 20 S]
 [PLAY EDGE] [PLAY SONG] [PAUSE]             <- hear the cut / play the slice
 [SPLIT] [MERGE] [ADD] [DELETE]
 ────────────────────────────────────────
 NAME   [ Velvet Morning              ]
        Velvet Morning · Vapour Trail        <- matching song names
 [SAVE AS TAKE]
 ────────────────────────────────────────
 [USE SUGGESTIONS]                           <- drop the edits
```

**Getting there.** A finished session's top bar gets an **edit key** (scissors glyph, "Edit songs"). Long-pressing a song pad (or short-bit pad) also opens the editor with that slice selected.

**What's edited.** The editor works on the session's **slices**: songs and short bits, as on the session screen. The first change copies the current suggestions (at the current fader settings) into the session; from then on the session is **edited by hand** and keeps those slices, whatever the faders say. Every change is saved at once (no save key); the undo key steps back through this visit's changes (up to 50). `USE SUGGESTIONS` (with a dialog: "SESSION 07 goes back to the suggested songs. Saved takes are kept.") drops the edits.

**Selection.** The selected slice is the one under the playhead, else the last one the playhead was in, as on the session screen. The timeline outlines it. The strip under the timeline names it (`SONG 02` or `BIT 03`) with its start and end to a tenth of a second, and a `T` tag (2dp `ink` outline, `label`) if a take was saved with exactly those edges.

**Timeline.** As on the session screen (§3), 168dp tall, without the threshold line: tap plays from there, drag scrubs, and the playhead selects the slice it's in.

**Zoom.** A 120dp `sunken` strip with a 16dp ruler (times in the recording, `M:SS`), showing a **waveform** (peak per column in `inkMuted`, RMS in `ink` over it, mirrored about the middle) of a window centred on the **selected edge** (the start or end of the selected slice). Window: 20 s by default; the `ZOOM` key cycles 5 s, 20 s, 1 min. Slices in the window are tinted in their colour (18%) with their edges as 2dp `ink` lines; the selected edge has a 12x32dp `signal` grip at the bottom, and a 48dp-wide touch target around it.
- **Drag the selected edge** sideways to move it; it follows the finger at the zoom's scale and the readout follows. A `CLOCK_TICK` per 0.1 s. Letting go saves.
- **Tap** elsewhere plays from there. **Drag** elsewhere scrubs, as on the timeline.
- Loading the waveform shows the empty bed with `DotProgress`; if the audio can't be read there, the bed says `NO WAVEFORM` and the edge can still be moved with the keys.

**Edge keys.** `START` and `END` pick the edge (`Signal` style when picked; the zoom recentres on it). The readout shows its time (`readoutM`, `12:04.2`). `[−]` and `[+]` nudge it by 0.1 s, repeating on hold after 400 ms like the fader keys.

**Rules for edges.** A slice is at least 1 s long; slices never overlap, but may touch. An edge can't pass its neighbour's edge or the ends of the recording; it stops there (with a `REJECT` haptic once).

**Play keys.** `PLAY EDGE` plays from 3 s before the selected edge, so you hear the cut. `PLAY SONG` (or `PLAY BIT`) plays the slice from its start. Both play on through the recording, as everywhere; `PAUSE` stops it.

**Operations.** Each is one undo step and says what it did as a toast.
- `SPLIT` splits the slice under the playhead at the playhead (`SPLIT SONG 02`). Both parts keep the slice's kind; needs 1 s each side.
- `MERGE` joins the selected slice with the next one, including the gap between them, into a song (`MERGED SONGS 02 + 03`).
- `ADD`: with the playhead in a short bit, makes it a song (`BIT 03 IS NOW A SONG`). With it in a gap, adds a song of 30 s from the playhead, shortened to fit the gap (`ADDED SONG 04`).
- `DELETE` removes the selected slice; its time becomes a gap (`DELETED SONG 02`).
Keys that can't apply are disabled (e.g. `SPLIT` with the playhead in a gap, `MERGE` on the last slice).

**Saving a take.** `NAME` is a text field (Plex Mono, `body`, 1.5dp `edge` outline, placeholder `Untitled`) with up to four song names containing what's typed under it (those starting with it first), as outlined `caption` chips; tapping one fills the field. The field starts empty for each slice. `SAVE AS TAKE` cuts the selected song to its own audio file (as sharing does, §4), saves it as a take of that song (a new song if the name is new; "Untitled" if empty) and shows `SAVED TAKE 03 OF VELVET MORNING`. Short bits can be saved as takes too.

**Edited sessions on the session screen.** Pads and timeline show the edited slices. In place of the faders: `EDITED BY HAND` (`label`), "The faders only change suggested songs.", and `[EDIT SONGS]` `[USE SUGGESTIONS]`.

TalkBack: the zoom strip is one node, "Start of song 2 at 12 minutes 4.2 seconds", adjustable in 0.1 s steps (the same as `[−]`/`[+]`).

### Song library (milestone 7, sketch)

```
 SONGS                               14
 ────────────────────────────────────────
 VELVET MORNING        06 TAKES   4:41 ▸
 ────────────────────────────────────────
 [←] VELVET MORNING
 ┌ LENGTH OVER TIME ────────────────────┐
 │ 5:00 ·                               │
 │      ·  ●     ●                       │  <- dot plot, latest in signal
 │ 4:00 ·     ●     ●  ●  ◉             │
 └──────────────────────────────────────┘
 [A] TAKE 06  14 Nov  4:28  ★★★★☆
 [B] TAKE 05  07 Nov  4:47  ★★★☆☆
 [▶ A]   [A⇄B]   [▶ B]                       <- A/B keys, active one lit
 NOTES  Ending still loose. Count 4 before.
```

- The song's page uses its slot colour and pattern as a header band, and its takes can also be shown as a pad grid (one pad per take, numbered by take).
- A and B are selectable keys on each take row; the compare bar switches playback between them at the same position.
- Rating is 5 square pips (filled `ink`), not stars, with a numeric readout for TalkBack ("4 of 5").

## 5. Motion, voice, accessibility

**Motion.** Mechanical and short: keys drop in 50ms and spring back in 80ms; lamps snap on/off (no fades); meter segments update at the meter's rate with no smoothing beyond the peak fall-off; screen changes are an instant cut or a 120ms horizontal slide. With "Remove animations" on (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`), blinking lamps go steady and slides become cuts.

**Haptics.** `KEYBOARD_TAP` on every key press; `CLOCK_TICK` per fader step and per 0.1 s an edge moves in the slice editor, and each time a scrub on the timeline crosses a song or short-bit edge; `CONFIRM` when recording starts and when a take is saved; `REJECT` when an action fails. Use `View.performHapticFeedback` so the system haptics setting is respected.

**Voice.**
- Legends: one or two words, uppercase, verbs for actions (`STOP`, `SPLIT`, `SAVE AS TAKE`), nouns for places (`SESSIONS`).
- Help and body: sentence case, one sentence, no "please", no exclamation marks.
- Numbers: two-digit indexes (`SONG 03`), times as `M:SS` or `H:MM:SS`, units in caps after a space (`30 %`, `2.0 S`, `58 MB`).
- Errors say what happened and the next step: "Couldn't analyze. Try again."

**Accessibility.**
- Every text pair meets 4.5:1, component boundaries meet 3:1 (see table). `signal` is never the only cue: active keys also change fill and weight, songs and fragments differ by hatching, clip also outlines the meter and shows `CLIP`.
- Targets are at least 48x48dp; the record key is 160dp; list rows are at least 64dp.
- TalkBack: keys use their legend or a full phrase ("Play song 3"); readouts expose spoken values; the meter exposes "Level −14 dB, peak −6 dB" and announces clipping politely, at most every 5s; faders expose range info and actions; lamps are merged into their row's description.
- Support font scale up to 200% for text; readouts switch down a size instead of truncating.

## 6. Compose implementation notes

**Theme structure.** Add `ui/theme/JamTheme.kt`:

```kotlin
@Immutable data class JamColors(/* tokens from §2 */)
@Immutable data class JamType(val readoutXL: TextStyle, /* … */ val caption: TextStyle)
object JamSpacing { val s1 = 4.dp; /* … */ val gutter = 16.dp }

val LocalJamColors = staticCompositionLocalOf { LightJamColors }
val LocalJamType = staticCompositionLocalOf { JamTypeDefault }

object JamTheme {
    val colors @Composable get() = LocalJamColors.current
    val type @Composable get() = LocalJamType.current
}

enum class ThemeMode { DARK, LIGHT, SYSTEM }   // saved in SharedPreferences, default DARK
@Composable fun JamTheme(mode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit)
```

`JamTheme` provides the locals and **also** wraps `MaterialTheme` with a `colorScheme` mapped from the tokens (`background = ground`, `surface = surface`, `primary = signal`, `onPrimary = onSignal`, `error = record`, `outline = edge`) and `Typography` mapped to Plex Mono, so anything still from Material (text field cursors, text selection, ripples) matches. Remove `dynamicColor`. Replace `JamCaptureTheme` with `JamTheme`. Set the window background and status/navigation bar icon colours from `ground`.

**Fonts.** Put files in `app/src/main/res/font/`: `doto.ttf` (variable; use `Font(R.font.doto, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(900)))`, fine at minSdk 29), `plex_mono_regular.ttf`, `plex_mono_medium.ttf`, `plex_mono_semibold.ttf`. Copy each family's `OFL.txt` into `app/src/main/assets/licenses/` and list them in an "About" line later. Bundle the files rather than using downloadable fonts, so the app works offline. Turn on `fontFeatureSettings = "tnum"` for Plex Mono digits in captions.

**Keep from Material3:** `Scaffold` (for insets), `Text`/`BasicText`, `LazyColumn`, `BasicTextField` (styled) for naming takes, `Dialog`/`BasicAlertDialog` as containers.

**Replace:** `NavigationBar` → `JamNavBar`; `Button`/`OutlinedButton`/`TextButton`/`IconButton`/`FilledTonalIconButton` → `JamKey`; `Card` → ruled rows and outlined panels; `Slider` → `Fader`; `LinearProgressIndicator`/`CircularProgressIndicator` → `DotProgress` (cells) and `DotSpinner`; `TopAppBar` + `DropdownMenu` → `JamTopBar` with visible keys; `AlertDialog` → `JamDialog`; `Toast` → `JamToast` host in the root composable.

**Canvas components.** `LedMeter`, `Fader` track and ticks, `Knob`, `SessionTimeline` and `DotProgress` are each one `Canvas` with `Modifier.semantics`, reading colours from `JamTheme.colors` (the existing `TimelineColors` becomes a thin mapping from tokens). Keep drawing allocation-free (reuse `Path`s, remember the ladder geometry by size).

**Files.** `ui/theme/` (tokens, type, fonts, `JamTheme`), `ui/components/` (`JamKey.kt`, `RecordKey.kt`, `Readout.kt`, `LedMeter.kt`, `Fader.kt`, `Knob.kt`, `Lamp.kt`, `JamRow.kt`, `JamNavBar.kt`, `JamTopBar.kt`, `JamDialog.kt`, `JamToast.kt`, `DotProgress.kt`), `ui/AppIcons.kt` (all glyphs from §3), `ui/Pictograms.kt`, `ui/theme/SongPalette.kt` (slots, patterns as `ShaderBrush`/`DrawScope` helpers shared by the timeline and pads).

**Build order for this milestone.**
1. Tokens, fonts, `JamTheme` (with the Material mapping) and `AppIcons`; switch `MainActivity` to it. The app should already look closer with no screen changes.
2. `JamKey`, `Lamp`/`StatusChip`, `Readout`, `JamNavBar`, `JamTopBar`, `JamDialog`, `JamToast`, plus `@Preview`s for each state in light and dark.
3. Record screen: `RecordKey` (hold to stop), `LedMeter`, readout, footer and the microphone pictogram.
4. Sessions list: `JamRow` variant, status chip, theme key and the tape-reel pictogram.
5. Session screen: `SessionTimeline` restyle with song slots, `PadGrid`/`SongPad` and the detail strip, `DotProgress`, then `Fader` replacing the sliders.
6. Notification icon, launcher icon check, haptics pass, TalkBack pass, font-scale and reduced-motion checks, screenshots for the README.
The slice editor (milestone 6) is built on top of these. Milestone 5 (a better recording view, see ARCHITECTURE.md) reuses them: the input sensitivity knob is a `Knob`, and the marker button is a `JamKey`.

## 7. Decisions and the second reference

**Owner's decisions (Dec 2026):**
- **Dark by default**, with light and follow-system available from the theme key.
- **Hold to stop**, replacing the stop confirmation dialog.
- **Orange stays**, shifted toward yellow (`#FF9500` / `#FFA21A`) so it's clearly not the record red.
- Session naming stays as designed (`SESSION 07`, by date order) until the owner says otherwise.

**Second reference: Pocket Operator for Pixel.** The owner's "Pixel Operator" meant this app (Teenage Engineering with Google, 2022), not the font. Notes from four screenshots the owner shared (home, project list, pads, XY pad):
- Warm paper ground (about `#E8E4DE`) with a faint print texture; deep navy rather than black for text and selected keys.
- A muted mid-century palette, one colour per thing rather than one signal: burgundy, rust, steel blue, ochre, forest green, navy. Each toolbar function has its own colour.
- Patterns as identity: diagonal hatching, vertical stripes, brick, dot grid and ruled lines fill the XY regions; hatched bars mark a project as `LOADED`.
- Large panels and pads with big rounded corners (about 24dp); a 4x4 pad grid ruled with thin black lines, each pad numbered in its bottom-right corner.
- Big flat pictograms built from circles, triangles and bars (movie camera, film reel, transistor symbols, target rings) instead of line icons.
- A thin geometric caps sans, not monospace, with distinctive geometric numerals; few words, lots of space.
- Inactive things fade to translucent; a numbered segmented selector (`1 2 3 4`) with the chosen one filled navy; the selected tab is underlined with a thick colour bar (like our nav bar).

**Adopted (owner's pick):** song colours and patterns (§2 Song palette), pads for songs (§3 `SongPad`), and pictograms for idle and empty states (§3 `Pictogram`). **Not adopted:** the warm paper light theme and rounder panels (may revisit), their geometric sans, the print texture and unlabelled keys.
