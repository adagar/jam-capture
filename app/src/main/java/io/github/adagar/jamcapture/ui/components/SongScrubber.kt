package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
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
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import io.github.adagar.jamcapture.ui.theme.drawShortBitHatch
import io.github.adagar.jamcapture.ui.theme.drawSongFill
import io.github.adagar.jamcapture.util.formatDuration
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val ScrubberBedHeight = 64.dp
private val ScrubberMinRulerHeight = 16.dp
private val ScrubberMinColumn = 2.dp

/** TalkBack's adjust gestures move the song scrubber about this much. */
private const val ScrubberAccessibilityStepMs = 5_000L

/**
 * The song scrubber (DESIGN.md §3, SongScrubber): one [segment] zoomed to the full width, as
 * the song-likeness [score] bars (one value per [AnalysisConstants.FRAME_MS] frame of the whole
 * session) in the song's [slot] colour and pattern, or short-bit hatching when [slot] is null.
 * A ruler above counts from the segment's start (`0:00 … 4:47`).
 *
 * Tap or drag scrubs within the segment, clamped to its start and end: a tap calls [onPlayFrom],
 * a drag [onScrubStart], [onScrub] and [onScrubEnd] (or [onScrubCancel] if it's cancelled).
 * The playhead shows while it's inside the segment, in signal when [active] (playing or
 * scrubbing), with a time label from the segment's start while dragging. [playheadMs] should
 * read the player's (snapshot) state itself: it's read while drawing, so playback only redraws.
 *
 * TalkBack: "[spokenTitle] position, 1 minute 20 seconds of 4 minutes 47 seconds", adjustable
 * in 5 s steps. The position is spoken to the second when paused or right after its own seek,
 * and at most every 10 s while playing.
 */
@Composable
fun SongScrubber(
    segment: Segment,
    slot: Int?,
    spokenTitle: String,
    score: FloatArray?,
    playheadMs: () -> Long?,
    active: Boolean,
    onPlayFrom: (Long) -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onScrubCancel: (() -> Unit)? = null,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val rulerStyle = type.caption
    val tagStyle = type.label

    val rulerHeight = remember(textMeasurer, rulerStyle, density) {
        val text = textMeasurer.measure("0:00", rulerStyle)
        with(density) { max(ScrubberMinRulerHeight.toPx(), text.size.height.toFloat()).toDp() }
    }
    var dragging by remember { mutableStateOf(false) }
    val currentSegment by rememberUpdatedState(segment)
    val currentPlayhead by rememberUpdatedState(playheadMs)
    val currentActive by rememberUpdatedState(active)

    // Spoken position: to the second when paused, in 10 s steps from the last TalkBack seek
    // while it moves. Derived, so playback doesn't recompose the scrubber (only redraws it).
    val span = segment.durationMs
    var spokenAnchorMs by remember { mutableLongStateOf(0L) }
    val spokenMs by remember {
        derivedStateOf { currentPlayhead()?.let { spokenPositionMs(it, currentActive, spokenAnchorMs) } }
    }
    val elapsedSec = elapsedInSegment(segment, spokenMs) / 1000
    val spokenPosition = remember(elapsedSec, span) {
        "${spokenSpan(elapsedSec * 1000)} of ${spokenSpan(span)}"
    }

    Spacer(
        modifier
            .fillMaxWidth()
            .height(rulerHeight + ScrubberBedHeight)
            .semantics {
                contentDescription = "$spokenTitle position"
                stateDescription = spokenPosition
                if (span > 0) {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = (elapsedSec * 1000).coerceIn(0L, span).toFloat(),
                        range = 0f..span.toFloat(),
                        steps = accessibilitySteps(span, ScrubberAccessibilityStepMs),
                    )
                    setProgress(label = "Seek") { target ->
                        val ms = segment.startMs + target.toLong().coerceIn(0L, span)
                        spokenAnchorMs = ms
                        onPlayFrom(ms)
                        true
                    }
                }
            }
            .scrubGestures(
                enabled = span > 0,
                timeAt = { x, width ->
                    val s = currentSegment
                    timeAtX(x, width.toFloat(), s.startMs, s.endMs)
                },
                onTap = onPlayFrom,
                onScrubStart = onScrubStart,
                onScrub = onScrub,
                onScrubEnd = onScrubEnd,
                onScrubCancel = onScrubCancel,
                onDraggingChange = { dragging = it },
            )
            .drawWithCache {
                val w = size.width
                val h = size.height
                val bedTop = rulerHeight.toPx()
                val bedH = h - bedTop
                val hairline = 1.dp.toPx()

                // Bars: the max score of the frames under each column, at least 2dp wide, with
                // 1dp gaps once they're 4dp wide and none below that (DESIGN.md §3).
                val frameMs = AnalysisConstants.FRAME_MS
                val firstFrame = (segment.startMs / frameMs).toInt()
                val endFrame = ((segment.endMs + frameMs - 1) / frameMs).toInt()
                val frameCount = max(endFrame - firstFrame, 0)
                val columns = min(frameCount, max((w / ScrubberMinColumn.toPx()).toInt(), 1))
                val bars = Path()
                if (score != null && score.isNotEmpty() && columns > 0) {
                    val colW = w / columns
                    val gap = if (colW >= 4.dp.toPx()) 1.dp.toPx() else 0f
                    val barMaxH = bedH - 4.dp.toPx()
                    for (c in 0 until columns) {
                        val from = firstFrame + (c.toLong() * frameCount / columns).toInt()
                        val to = max(firstFrame + ((c + 1).toLong() * frameCount / columns).toInt(), from + 1)
                        var peak = 0f
                        var i = from
                        val end = min(to, score.size)
                        while (i < end) {
                            if (score[i] > peak) peak = score[i]
                            i++
                        }
                        val p = peak.coerceIn(0f, 1f)
                        if (p <= 0f) continue
                        val left = c * colW
                        bars.addRect(Rect(left, h - p * barMaxH, left + max(colW - gap, 1f), h))
                    }
                }

                // Ruler from the segment's start: ticks and labels that never collide, plus the end.
                val tickXs = ArrayList<Float>()
                val majorXs = ArrayList<Float>()
                val labels = ArrayList<Pair<Float, TextLayoutResult>>()
                if (span > 0) {
                    val endLabel = textMeasurer.measure(formatDuration(span), rulerStyle)
                    val endLeft = w - endLabel.size.width
                    val labelGap = 8.dp.toPx()
                    val pad = 3.dp.toPx()
                    val spacing = rulerSpacing(span, w, endLabel.size.width + pad, labelGap)
                    var lastRight = Float.NEGATIVE_INFINITY
                    var t = 0L
                    while (t < span) {
                        val x = t.toFloat() / span * w
                        if (t % spacing.labelMs == 0L) {
                            majorXs += x
                            val label = textMeasurer.measure(formatDuration(t), rulerStyle)
                            val left = x + pad
                            val right = left + label.size.width
                            if (left >= lastRight + labelGap && right + labelGap <= endLeft) {
                                labels += left to label
                                lastRight = right
                            }
                        } else {
                            tickXs += x
                        }
                        t += spacing.tickMs
                    }
                    majorXs += w - hairline / 2
                    labels += endLeft - pad to endLabel
                }
                val playheadPath = Path()

                onDrawBehind {
                    // Bed.
                    drawRect(colors.sunken, Offset(0f, bedTop), Size(w, bedH))

                    // Ruler.
                    for (x in tickXs) {
                        drawLine(
                            colors.inkMuted,
                            Offset(x, bedTop - 4.dp.toPx()),
                            Offset(x, bedTop),
                            strokeWidth = hairline,
                        )
                    }
                    for (x in majorXs) {
                        drawLine(colors.inkMuted, Offset(x, 0f), Offset(x, bedTop), strokeWidth = hairline)
                    }
                    for ((left, label) in labels) {
                        drawText(label, color = colors.inkMuted, topLeft = Offset(left, 0f))
                    }

                    // Bars, filled with the song's colour and pattern (or short-bit hatching).
                    clipPath(bars) {
                        if (slot != null) {
                            drawSongFill(slot, colors, Offset(0f, bedTop), Size(w, bedH))
                        } else {
                            drawRect(colors.rule, Offset(0f, bedTop), Size(w, bedH))
                            drawShortBitHatch(colors, Offset(0f, bedTop), Size(w, bedH))
                        }
                    }

                    // Bed outline.
                    drawRect(
                        colors.edge,
                        Offset(hairline / 2, bedTop + hairline / 2),
                        Size(w - hairline, bedH - hairline),
                        style = Stroke(hairline),
                    )

                    // Playhead, while it's inside this segment.
                    val s = currentSegment
                    val playhead = currentPlayhead()
                    if (playhead != null && s.durationMs > 0 && playhead >= s.startMs && playhead <= s.endMs) {
                        val elapsed = playhead - s.startMs
                        val x = (elapsed.toFloat() / s.durationMs * w).coerceIn(1.dp.toPx(), w - 1.dp.toPx())
                        drawPlayhead(x, bedTop, h, colors, active = currentActive || dragging, path = playheadPath)
                        if (dragging) {
                            val label = textMeasurer.measure(formatDuration(elapsed), tagStyle)
                            drawScrubLabel(label, x, bedTop + 4.dp.toPx(), colors)
                        }
                    }
                }
            },
    )
}

// region Previews

private val PreviewSegment = Segment(724_000, 1_011_000, SegmentKind.SONG)

private fun previewScore(): FloatArray = FloatArray((1_200_000 / AnalysisConstants.FRAME_MS).toInt()) { i ->
    val t = i * AnalysisConstants.FRAME_MS
    val inSong = t in PreviewSegment.startMs until PreviewSegment.endMs
    val wobble = 0.12f * sin(i / 5f)
    if (inSong) (0.72f + wobble).coerceIn(0f, 1f) else (0.1f + wobble).coerceIn(0f, 1f)
}

@Composable
private fun SongScrubberPreviewContent() {
    val score = remember { previewScore() }
    Column(
        Modifier
            .background(JamTheme.colors.ground)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SongScrubber(
            segment = PreviewSegment,
            slot = 1,
            spokenTitle = "Song 2",
            score = score,
            playheadMs = { PreviewSegment.startMs + 80_000L },
            active = true,
            onPlayFrom = {},
            onScrubStart = {},
            onScrub = {},
            onScrubEnd = {},
        )
        SongScrubber(
            segment = Segment(560_000, 600_000, SegmentKind.FRAGMENT),
            slot = null,
            spokenTitle = "Short bit 1",
            score = score,
            playheadMs = { 575_000L },
            active = false,
            onPlayFrom = {},
            onScrubStart = {},
            onScrub = {},
            onScrubEnd = {},
        )
    }
}

@Preview(name = "Song scrubber, dark", widthDp = 360)
@Composable
private fun SongScrubberPreviewDark() {
    JamTheme(ThemeMode.DARK) { SongScrubberPreviewContent() }
}

@Preview(name = "Song scrubber, light", widthDp = 360)
@Composable
private fun SongScrubberPreviewLight() {
    JamTheme(ThemeMode.LIGHT) { SongScrubberPreviewContent() }
}

// endregion
