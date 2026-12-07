package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import io.github.adagar.jamcapture.ui.AppIcons
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.SongPalette
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import io.github.adagar.jamcapture.ui.theme.drawShortBitHatch
import io.github.adagar.jamcapture.ui.theme.drawSongFill
import io.github.adagar.jamcapture.util.formatDuration
import java.util.Locale

/** Share of a pad's height taken by the colour zone; the strip gets the rest. */
private const val SongPadZoneWeight = 0.68f

/**
 * One song as a square pad (DESIGN.md §3, Song pad): a colour zone in song [slot]'s colour and
 * pattern over a surface strip with the duration on the left and the [number] on the right.
 * Pass `slot = null` for a short bit: grey hatching instead of a song colour.
 *
 * Tap plays from the start or pauses ([onClick]). [playing] adds a signal ring outside a ground gap, a stop
 * glyph and a progress bar along the top of the strip, filled to [progress] (0..1, read while
 * drawing). [selected] (long-press, [onLongClick]) gives a 2dp ink outline. [compact] is for
 * the smaller 5-column short-bit grid.
 *
 * TalkBack reads it as one node: "Song 2, 12:04 to 16:51, 4 minutes 47 seconds", action Play/Pause.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongPad(
    number: Int,
    segment: Segment,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    slot: Int? = SongPalette.slotForIndex(number - 1),
    playing: Boolean = false,
    progress: () -> Float = { 0f },
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    compact: Boolean = false,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(JamSpacing.radiusKey)
    val fontScale = LocalDensity.current.fontScale

    // The pad doesn't grow with the font, so its text is held at the size that fits.
    val durationStyle = type.label
        .copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp, fontFeatureSettings = "tnum")
        .heldAtScale(1f, fontScale)
    val numberStyle = (if (compact) type.readoutM.copy(fontSize = 16.sp, lineHeight = 16.sp) else type.readoutM.copy(lineHeight = 24.sp))
        .heldAtScale(1f, fontScale)

    val kind = if (slot == null) "Short bit" else "Song"
    val numberText = String.format(Locale.US, "%02d", number)
    val description = buildString {
        append("$kind $number, ")
        append("${formatDuration(segment.startMs)} to ${formatDuration(segment.endMs)}, ")
        append(spokenSpan(segment.durationMs))
        if (playing) append(", playing")
    }
    val longClick = onLongClick
    val click: () -> Unit = {
        haptics.tap()
        onClick()
    }

    Column(
        modifier = modifier
            .aspectRatio(1f)
            .drawBehind {
                if (playing) {
                    // A 3dp signal ring outside a 1dp ground gap, drawn outside the pad's bounds.
                    val radius = JamSpacing.radiusKey.toPx()
                    val gap = 1.dp.toPx()
                    val ring = 3.dp.toPx()
                    drawRoundRect(
                        color = colors.ground,
                        topLeft = Offset(-gap / 2, -gap / 2),
                        size = Size(size.width + gap, size.height + gap),
                        cornerRadius = CornerRadius(radius + gap / 2),
                        style = Stroke(gap),
                    )
                    val o = gap + ring / 2
                    drawRoundRect(
                        color = colors.signal,
                        topLeft = Offset(-o, -o),
                        size = Size(size.width + 2 * o, size.height + 2 * o),
                        cornerRadius = CornerRadius(radius + o),
                        style = Stroke(ring),
                    )
                }
            }
            // One node for TalkBack, with Play/Stop (and Select) as its actions.
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                if (selected) this.selected = true
                // `this.` picks the semantics actions over the parameters of the same names.
                this.onClick(label = if (playing) "Pause" else "Play") {
                    click()
                    true
                }
                if (longClick != null) {
                    this.onLongClick(label = "Select") {
                        longClick()
                        true
                    }
                }
            }
            .clip(shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onLongClick = onLongClick,
                onClick = click,
            )
            .border(
                width = if (selected) 2.dp else JamSpacing.edgeStroke,
                color = if (selected) colors.ink else colors.edge,
                shape = shape,
            ),
    ) {
        // Colour zone.
        Box(
            Modifier
                .fillMaxWidth()
                .weight(SongPadZoneWeight)
                .drawBehind {
                    if (slot != null) {
                        drawSongFill(slot, colors)
                    } else {
                        drawRect(colors.sunken)
                        drawShortBitHatch(colors)
                    }
                    if (pressed) drawRect(colors.songPattern)
                    if (playing) {
                        val r = 14.dp.toPx()
                        val c = Offset(size.width / 2, size.height / 2)
                        drawCircle(colors.ground, radius = r, center = c)
                        val s = 10.dp.toPx()
                        drawRect(colors.ink, Offset(c.x - s / 2, c.y - s / 2), Size(s, s))
                    }
                },
        )
        // Strip: duration on the left, number bottom-right.
        Row(
            Modifier
                .fillMaxWidth()
                .weight(1f - SongPadZoneWeight)
                .background(colors.surface)
                .drawWithContent {
                    drawContent()
                    if (playing) {
                        val p = progress().coerceIn(0f, 1f)
                        drawRect(colors.signal, Offset.Zero, Size(size.width * p, 3.dp.toPx()))
                    }
                }
                .padding(horizontal = if (compact) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                formatDuration(segment.durationMs),
                style = durationStyle,
                color = colors.ink,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(2.dp))
            Text(
                numberText,
                style = numberStyle,
                color = colors.ink,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Lays out pads in rows of [columns] with a [gap] between them (DESIGN.md §3: 4 columns and 8dp
 * for songs, 5 for short bits). Not lazy: it sits inside the screen's LazyColumn. [pad] gets
 * the item's index and a modifier that sizes it to its column.
 */
@Composable
fun <T> PadGrid(
    items: List<T>,
    modifier: Modifier = Modifier,
    columns: Int = 4,
    gap: Dp = JamSpacing.s2,
    pad: @Composable (index: Int, item: T, modifier: Modifier) -> Unit,
) {
    val perRow = columns.coerceAtLeast(1)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        items.chunked(perRow).forEachIndexed { row, chunk ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                chunk.forEachIndexed { column, item ->
                    pad(row * perRow + column, item, Modifier.weight(1f))
                }
                repeat(perRow - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * The detail strip under the pad grid (DESIGN.md §3, Song pad), for the selected song (the one
 * under the playhead, else the last one played): a play/stop key, [title] (`SONG 02`), the
 * start–end range and how far into the song the playhead ([positionMs], in the recording) is,
 * playing or paused; `0:00` when the playhead is elsewhere. [playing] is true while it plays
 * inside this song.
 */
@Composable
fun PadDetailStrip(
    title: String,
    spokenTitle: String,
    segment: Segment,
    playing: Boolean,
    positionMs: Long?,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val elapsed = elapsedInSegment(segment, positionMs)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = JamSpacing.s1),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(JamSpacing.s3),
    ) {
        JamKey(
            onClick = onToggle,
            icon = if (playing) AppIcons.Stop else AppIcons.Play,
            contentDescription = if (playing) "Pause $spokenTitle" else "Play $spokenTitle",
            size = KeySize.S,
            active = playing,
        )
        Column(Modifier.weight(1f)) {
            Text(
                title.uppercase(Locale.US),
                style = type.label,
                color = if (playing) colors.signalText else colors.ink,
                maxLines = 1,
            )
            Text(
                "${formatDuration(segment.startMs)} – ${formatDuration(segment.endMs)}",
                style = type.caption,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
        Readout(
            value = formatDuration(elapsed),
            style = type.readoutM,
            color = if (playing) colors.ink else colors.inkMuted,
            spoken = "Played ${spokenSpan(elapsed)}",
        )
    }
}

/**
 * Words for a length, for TalkBack: "4 minutes 47 seconds", "1 hour 2 minutes". Seconds are
 * left out of lengths of an hour or more when [coarse] is true.
 */
internal fun spokenSpan(ms: Long, coarse: Boolean = false): String {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val parts = mutableListOf<String>()
    if (h > 0) parts += if (h == 1L) "1 hour" else "$h hours"
    if (m > 0) parts += if (m == 1L) "1 minute" else "$m minutes"
    if ((s > 0 && !(coarse && h > 0)) || parts.isEmpty()) parts += if (s == 1L) "1 second" else "$s seconds"
    return parts.joinToString(" ")
}

/** This style with its size held at [maxScale] times its sp size when the font scale is larger. */
private fun TextStyle.heldAtScale(maxScale: Float, fontScale: Float): TextStyle {
    if (fontScale <= maxScale) return this
    val k = maxScale / fontScale
    return copy(
        fontSize = if (fontSize.isSpecified) fontSize * k else fontSize,
        lineHeight = if (lineHeight.isSpecified) lineHeight * k else lineHeight,
    )
}

// region Previews

private val PreviewSongs = listOf(
    Segment(192_000, 460_000, SegmentKind.SONG),
    Segment(724_000, 1_011_000, SegmentKind.SONG),
    Segment(1_100_000, 1_432_000, SegmentKind.SONG),
    Segment(1_500_000, 1_794_000, SegmentKind.SONG),
    Segment(1_900_000, 2_278_000, SegmentKind.SONG),
    Segment(2_400_000, 2_640_000, SegmentKind.SONG),
)

@Composable
private fun SongPadPreviewContent() {
    Column(
        Modifier
            .background(JamTheme.colors.ground)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PadGrid(PreviewSongs) { index, song, padModifier ->
            SongPad(
                number = index + 1,
                segment = song,
                onClick = {},
                playing = index == 1,
                progress = { 0.4f },
                selected = index == 3,
                modifier = padModifier,
            )
        }
        PadDetailStrip(
            title = "Song 02",
            spokenTitle = "song 2",
            segment = PreviewSongs[1],
            playing = true,
            positionMs = PreviewSongs[1].startMs + 83_000,
            onToggle = {},
        )
        PadGrid(PreviewSongs.take(3), columns = 5) { index, bit, padModifier ->
            SongPad(number = index + 1, segment = bit, onClick = {}, slot = null, compact = true, modifier = padModifier)
        }
    }
}

@Preview(name = "Song pads, dark", widthDp = 360)
@Composable
private fun SongPadPreviewDark() {
    JamTheme(ThemeMode.DARK) { SongPadPreviewContent() }
}

@Preview(name = "Song pads, light", widthDp = 360)
@Composable
private fun SongPadPreviewLight() {
    JamTheme(ThemeMode.LIGHT) { SongPadPreviewContent() }
}

// endregion
