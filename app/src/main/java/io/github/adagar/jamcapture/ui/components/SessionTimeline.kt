package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.analysis.AnalysisConstants
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.SongPalette
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import io.github.adagar.jamcapture.ui.theme.drawShortBitHatch
import io.github.adagar.jamcapture.ui.theme.drawSongFill
import io.github.adagar.jamcapture.util.formatDuration
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The sunken bed under the ruler. With the 16dp ruler, the timeline is 120dp tall. */
private val TimelineBedHeight = 104.dp
private val TimelineMinRulerHeight = 16.dp
private val TimelineLaneHeight = 20.dp
private val TimelineScoreColumn = 2.dp
private const val TimelineTickMs = 5 * 60_000L
private const val TimelineLabelMs = 15 * 60_000L

/** TalkBack's adjust gestures move the session playhead about this much. */
private const val TimelineAccessibilityStepMs = 30_000L

/**
 * The session timeline (DESIGN.md §3, Timeline): a time ruler over a sunken bed holding the
 * song-likeness [score], the songs and short bits in [segments], the [threshold] line and the
 * playhead.
 *
 * Songs are numbered and coloured in order (song 01 takes slot 1). Each song tints the score
 * behind it and has a block in the song lane along the bottom; short bits are hatched.
 * [playingSegment] (one of [segments]) gets a signal outline. [playheadMs] should read the
 * player's (snapshot) state itself rather than return a value captured while composing: it's
 * read while drawing, so a moving playhead only redraws, and for TalkBack's state only through
 * a derived state that changes every 10 s while it moves. The playhead is drawn whenever
 * [playheadMs] gives a time: in signal while [playheadActive] (playing or scrubbing), in ink
 * when paused.
 *
 * [onTapTime] gets the time under a tap (play from there). A horizontal drag scrubs:
 * [onScrubStart], then [onScrub] with the time under the finger, then [onScrubEnd] on release
 * ([onScrubCancel] if the drag is cancelled instead); meanwhile a time label rides beside the
 * playhead and each segment edge crossed gives a haptic tick. TalkBack can seek in 30 s steps;
 * it hears the position to the second when paused or right after its own seek, and at most
 * every 10 s while it plays, so a focused timeline isn't re-announced every second.
 *
 * With no segments it's an empty bed (with a ruler if [totalMs] is known), and [overlay] is
 * drawn centred in the bed, for the queued and analyzing states.
 */
@Composable
fun SessionTimeline(
    totalMs: Long,
    modifier: Modifier = Modifier,
    segments: List<Segment> = emptyList(),
    score: FloatArray? = null,
    threshold: Float? = null,
    playingSegment: Segment? = null,
    playheadMs: () -> Long? = { null },
    playheadActive: Boolean = false,
    onTapTime: ((Long) -> Unit)? = null,
    onScrubStart: (() -> Unit)? = null,
    onScrub: ((Long) -> Unit)? = null,
    onScrubEnd: ((Long) -> Unit)? = null,
    onScrubCancel: (() -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val rulerStyle = type.caption
    val laneStyle = type.label

    // The ruler is at least 16dp, taller if the caption is (large font sizes).
    val rulerHeight = remember(textMeasurer, rulerStyle, density) {
        val text = textMeasurer.measure("0:00", rulerStyle)
        with(density) { max(TimelineMinRulerHeight.toPx(), text.size.height.toFloat()).toDp() }
    }
    val canSeek = onTapTime != null && totalMs > 0
    val description = remember(segments, totalMs, canSeek) { timelineDescription(segments, totalMs, canSeek) }
    val songs = remember(segments) { segments.filter { it.kind == SegmentKind.SONG } }
    val haptics = rememberHaptics()
    val currentTotalMs by rememberUpdatedState(totalMs)
    val currentSegments by rememberUpdatedState(segments)
    // Read while drawing, so a moving playhead redraws without rebuilding the drawing cache.
    val currentPlayhead by rememberUpdatedState(playheadMs)
    val currentActive by rememberUpdatedState(playheadActive)
    var dragging by remember { mutableStateOf(false) }
    // The last scrub time, to tick when a drag crosses a segment edge; -1 at the start of a drag.
    val lastScrubMs = remember { longArrayOf(-1L) }

    // Spoken position: to the second when paused, in 10 s steps from the last TalkBack seek
    // while it moves. Derived, so playback doesn't recompose the timeline (only redraws it).
    var spokenAnchorMs by remember { mutableLongStateOf(0L) }
    val spokenMs by remember {
        derivedStateOf { currentPlayhead()?.let { spokenPositionMs(it, currentActive, spokenAnchorMs) } }
    }
    val positionSec = spokenMs?.let { it.coerceIn(0L, totalMs.coerceAtLeast(0L)) / 1000 }
    val spokenPosition = remember(positionSec, totalMs) {
        if (positionSec == null || totalMs <= 0) {
            null
        } else {
            "Playhead at ${spokenSpan(positionSec * 1000)} of ${spokenSpan(totalMs, coarse = true)}"
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(rulerHeight + TimelineBedHeight),
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = description
                    if (spokenPosition != null) stateDescription = spokenPosition
                    val tap = onTapTime
                    if (tap != null && totalMs > 0) {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = ((positionSec ?: 0L) * 1000).toFloat(),
                            range = 0f..totalMs.toFloat(),
                            steps = accessibilitySteps(totalMs, TimelineAccessibilityStepMs),
                        )
                        setProgress(label = "Seek") { target ->
                            val ms = target.toLong().coerceIn(0L, totalMs)
                            spokenAnchorMs = ms
                            tap(ms)
                            true
                        }
                    }
                    if (tap != null && songs.isNotEmpty()) {
                        customActions = songs.mapIndexed { i, song ->
                            CustomAccessibilityAction("Play song ${i + 1}") {
                                spokenAnchorMs = song.startMs
                                tap(song.startMs)
                                true
                            }
                        }
                    }
                }
                .scrubGestures(
                    enabled = canSeek,
                    timeAt = { x, width -> timeAtX(x, width.toFloat(), 0L, currentTotalMs) },
                    onTap = onTapTime,
                    onScrubStart = onScrubStart?.let { start ->
                        {
                            lastScrubMs[0] = -1L
                            start()
                        }
                    },
                    onScrub = onScrub?.let { scrub ->
                        { ms: Long ->
                            val last = lastScrubMs[0]
                            if (last >= 0 && crossesSegmentEdge(last, ms, currentSegments)) haptics.tick()
                            lastScrubMs[0] = ms
                            scrub(ms)
                        }
                    },
                    onScrubEnd = onScrubEnd,
                    onScrubCancel = onScrubCancel,
                    onDraggingChange = { dragging = it },
                )
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val bedTop = rulerHeight.toPx()
                    val laneH = TimelineLaneHeight.toPx()
                    val laneTop = h - laneH
                    val scoreH = laneTop - bedTop
                    val hairline = 1.dp.toPx()

                    // Score as 2dp columns, the max of the frames under each.
                    val colW = TimelineScoreColumn.toPx()
                    val columns = max((w / colW).toInt(), 1)
                    val peaks = FloatArray(columns)
                    if (score != null && score.isNotEmpty() && totalMs > 0) {
                        val framesPerColumn = (totalMs.toFloat() / AnalysisConstants.FRAME_MS) / columns
                        for (c in 0 until columns) {
                            val from = (c * framesPerColumn).toInt()
                            val to = max(((c + 1) * framesPerColumn).toInt(), from + 1)
                            var peak = 0f
                            var i = from
                            val end = min(to, score.size)
                            while (i < end) {
                                if (score[i] > peak) peak = score[i]
                                i++
                            }
                            peaks[c] = peak.coerceIn(0f, 1f)
                        }
                    }

                    // Ruler: ticks every 5 min, labels every 15 min plus the end, never overlapping.
                    val tickXs = ArrayList<Float>()
                    val majorXs = ArrayList<Float>()
                    val labels = ArrayList<Pair<Float, TextLayoutResult>>()
                    if (totalMs > 0) {
                        val endLabel = textMeasurer.measure(rulerLabel(totalMs, totalMs), rulerStyle)
                        val endLeft = w - endLabel.size.width
                        val labelGap = 8.dp.toPx()
                        val pad = 3.dp.toPx()
                        var lastRight = Float.NEGATIVE_INFINITY
                        var t = 0L
                        while (t < totalMs) {
                            val x = t.toFloat() / totalMs * w
                            if (t % TimelineLabelMs == 0L) {
                                majorXs += x
                                val label = textMeasurer.measure(rulerLabel(t, totalMs), rulerStyle)
                                val left = x + pad
                                val right = left + label.size.width
                                if (left >= lastRight + labelGap && right + labelGap <= endLeft) {
                                    labels += left to label
                                    lastRight = right
                                }
                            } else {
                                tickXs += x
                            }
                            t += TimelineTickMs
                        }
                        majorXs += w - hairline / 2
                        labels += endLeft - pad to endLabel
                    }

                    // Lane numbers, `01`, `02`…
                    val numbers = List(songs.size) { i ->
                        textMeasurer.measure(String.format(Locale.US, "%02d", i + 1), laneStyle)
                    }
                    val thresholdTag = threshold?.let {
                        textMeasurer.measure("THR ${(it * 100).roundToInt()}", laneStyle)
                    }
                    val playheadPath = Path()
                    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f)

                    fun xOf(ms: Long): Float = if (totalMs > 0) ms.toFloat() / totalMs * w else 0f

                    onDrawBehind {
                        // Bed.
                        drawRect(colors.sunken, Offset(0f, bedTop), Size(w, h - bedTop))

                        // Ruler.
                        val rulerBottom = bedTop
                        for (x in tickXs) {
                            drawLine(
                                colors.inkMuted,
                                Offset(x, rulerBottom - 4.dp.toPx()),
                                Offset(x, rulerBottom),
                                strokeWidth = hairline,
                            )
                        }
                        for (x in majorXs) {
                            drawLine(colors.inkMuted, Offset(x, 0f), Offset(x, rulerBottom), strokeWidth = hairline)
                        }
                        for ((left, label) in labels) {
                            drawText(label, color = colors.inkMuted, topLeft = Offset(left, 0f))
                        }

                        // Score.
                        val scoreColor = colors.inkMuted.copy(alpha = 0.55f)
                        val barW = max(colW - 0.5.dp.toPx(), 1f)
                        for (c in 0 until columns) {
                            val p = peaks[c]
                            if (p <= 0f) continue
                            val top = laneTop - p * scoreH
                            drawRect(scoreColor, Offset(c * colW, top), Size(barW, laneTop - top))
                        }

                        // Song tints and short-bit hatching over the score, and their lane blocks.
                        drawLine(colors.rule, Offset(0f, laneTop), Offset(w, laneTop), strokeWidth = hairline)
                        var songIndex = 0
                        for (segment in segments) {
                            val left = xOf(segment.startMs)
                            val blockW = max(xOf(segment.endMs) - left, 1f)
                            if (segment.kind == SegmentKind.SONG) {
                                val slot = SongPalette.slotForIndex(songIndex)
                                drawRect(
                                    SongPalette.color(slot, colors),
                                    Offset(left, bedTop),
                                    Size(blockW, scoreH),
                                    alpha = 0.22f,
                                )
                                drawSongFill(slot, colors, Offset(left, laneTop), Size(blockW, laneH))
                                val number = numbers.getOrNull(songIndex)
                                val patch = 2.dp.toPx()
                                if (number != null &&
                                    blockW >= 24.dp.toPx() &&
                                    blockW >= number.size.width + 2 * patch
                                ) {
                                    val cx = left + blockW / 2
                                    val tw = number.size.width
                                    // A plain patch so the pattern never crosses the digits.
                                    drawRect(
                                        SongPalette.color(slot, colors),
                                        Offset(cx - tw / 2 - patch, laneTop),
                                        Size(tw + 2 * patch, laneH),
                                    )
                                    clipRect(left, laneTop, left + blockW, h) {
                                        drawText(
                                            number,
                                            color = colors.onSong,
                                            topLeft = Offset(cx - tw / 2, laneTop + (laneH - number.size.height) / 2),
                                        )
                                    }
                                }
                                songIndex++
                            } else {
                                drawShortBitHatch(colors, Offset(left, bedTop), Size(blockW, scoreH), alpha = 0.6f)
                                drawShortBitHatch(colors, Offset(left, laneTop), Size(blockW, laneH))
                            }
                        }

                        // Threshold, with its tag at the right end on a ground patch.
                        if (threshold != null) {
                            val y = laneTop - threshold.coerceIn(0f, 1f) * scoreH
                            drawLine(
                                colors.ink.copy(alpha = 0.7f),
                                Offset(0f, y),
                                Offset(w, y),
                                strokeWidth = hairline,
                                pathEffect = dash,
                            )
                            if (thresholdTag != null) {
                                val padX = 3.dp.toPx()
                                val tw = thresholdTag.size.width
                                val th = thresholdTag.size.height
                                val tagLeft = w - 4.dp.toPx() - tw - padX
                                val tagTop = (y - th / 2).coerceIn(bedTop + hairline, max(bedTop + hairline, laneTop - th))
                                drawRect(colors.ground, Offset(tagLeft - padX, tagTop), Size(tw + 2 * padX, th.toFloat()))
                                drawText(thresholdTag, color = colors.ink, topLeft = Offset(tagLeft, tagTop))
                            }
                        }

                        // The song being played: 2dp signal outline outside a 1dp ground gap.
                        if (playingSegment != null && totalMs > 0) {
                            val left = xOf(playingSegment.startMs)
                            val right = left + max(xOf(playingSegment.endMs) - left, 1f)
                            val gap = 1.dp.toPx()
                            val ring = 2.dp.toPx()
                            val o1 = gap / 2
                            drawRect(
                                colors.ground,
                                Offset(left - o1, laneTop - o1),
                                Size(right - left + 2 * o1, laneH + 2 * o1 - gap),
                                style = Stroke(gap),
                            )
                            val o2 = gap + ring / 2
                            val outerLeft = (left - o2).coerceAtLeast(ring / 2)
                            val outerRight = (right + o2).coerceAtMost(w - ring / 2)
                            val outerBottom = h - ring / 2
                            drawRect(
                                colors.signal,
                                Offset(outerLeft, laneTop - o2),
                                Size(outerRight - outerLeft, outerBottom - (laneTop - o2)),
                                style = Stroke(ring),
                            )
                        }

                        // Bed outline.
                        drawRect(
                            colors.edge,
                            Offset(hairline / 2, bedTop + hairline / 2),
                            Size(w - hairline, h - bedTop - hairline),
                            style = Stroke(hairline),
                        )

                        // Playhead: 2dp with a small triangle head, signal while playing or
                        // scrubbing, ink when paused; it stops above the lane. While dragging,
                        // the time rides beside it.
                        val playhead = currentPlayhead()
                        if (playhead != null && totalMs > 0) {
                            val x = xOf(playhead.coerceIn(0L, totalMs)).coerceIn(1.dp.toPx(), w - 1.dp.toPx())
                            drawPlayhead(x, bedTop, laneTop, colors, active = currentActive || dragging, path = playheadPath)
                            if (dragging) {
                                val label = textMeasurer.measure(formatDuration(playhead), laneStyle)
                                drawScrubLabel(label, x, bedTop + 4.dp.toPx(), colors)
                            }
                        }
                    }
                },
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(TimelineBedHeight)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
            content = overlay,
        )
    }
}

/**
 * A ruler label: H:MM (`0:15`, `1:02`) for sessions of an hour or more, M:SS (`15:00`, `0:42`)
 * for shorter ones, so a short session's end isn't labelled `0:00`.
 */
private fun rulerLabel(ms: Long, totalMs: Long): String {
    val clamped = ms.coerceAtLeast(0)
    return if (totalMs >= 3_600_000L) {
        val minutes = clamped / 60_000
        String.format(Locale.US, "%d:%02d", minutes / 60, minutes % 60)
    } else {
        val seconds = clamped / 1000
        String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
    }
}

/** "Timeline, 1 hour 2 minutes, 5 songs. Song 1, 3:12 to 7:40. …" */
private fun timelineDescription(segments: List<Segment>, totalMs: Long, canSeek: Boolean): String {
    val songs = segments.filter { it.kind == SegmentKind.SONG }
    val bits = segments.size - songs.size
    return buildString {
        append("Timeline")
        if (totalMs > 0) append(", ${spokenSpan(totalMs, coarse = true)}")
        append(
            when (songs.size) {
                0 -> ", no songs."
                1 -> ", 1 song."
                else -> ", ${songs.size} songs."
            },
        )
        songs.forEachIndexed { i, song ->
            append(" Song ${i + 1}, ${formatDuration(song.startMs)} to ${formatDuration(song.endMs)}.")
        }
        if (bits == 1) append(" 1 short bit.") else if (bits > 1) append(" $bits short bits.")
        if (canSeek) append(" Tap to play from there, drag to scrub.")
    }
}

// region Previews

private val PreviewTotalMs = 62 * 60_000L

private fun previewScore(): FloatArray = FloatArray((PreviewTotalMs / AnalysisConstants.FRAME_MS).toInt()) { i ->
    val t = i * AnalysisConstants.FRAME_MS
    val inSong = PreviewSegments.any { it.kind == SegmentKind.SONG && t in it.startMs until it.endMs }
    val wobble = 0.08f * sin(i / 7f)
    if (inSong) (0.75f + wobble).coerceIn(0f, 1f) else (0.12f + wobble).coerceIn(0f, 1f)
}

private val PreviewSegments = listOf(
    Segment(192_000, 640_000, SegmentKind.SONG),
    Segment(800_000, 860_000, SegmentKind.FRAGMENT),
    Segment(1_000_000, 1_400_000, SegmentKind.SONG),
    Segment(1_600_000, 2_050_000, SegmentKind.SONG),
    Segment(2_300_000, 2_700_000, SegmentKind.SONG),
    Segment(2_900_000, 3_120_000, SegmentKind.SONG),
    Segment(3_300_000, 3_340_000, SegmentKind.FRAGMENT),
    Segment(3_400_000, 3_700_000, SegmentKind.SONG),
)

@Composable
private fun SessionTimelinePreviewContent() {
    val score = remember { previewScore() }
    Column(
        Modifier
            .background(JamTheme.colors.ground)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SessionTimeline(
            totalMs = PreviewTotalMs,
            segments = PreviewSegments,
            score = score,
            threshold = 0.30f,
            playingSegment = PreviewSegments[2],
            playheadMs = { 1_150_000L },
            playheadActive = true,
            onTapTime = {},
            onScrubStart = {},
            onScrub = {},
            onScrubEnd = {},
        )
        SessionTimeline(totalMs = PreviewTotalMs) {
            DotProgress(progress = 0.4f)
        }
    }
}

@Preview(name = "Timeline, dark", widthDp = 360)
@Composable
private fun SessionTimelinePreviewDark() {
    JamTheme(ThemeMode.DARK) { SessionTimelinePreviewContent() }
}

@Preview(name = "Timeline, light", widthDp = 360)
@Composable
private fun SessionTimelinePreviewLight() {
    JamTheme(ThemeMode.LIGHT) { SessionTimelinePreviewContent() }
}

// endregion
