package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.analysis.AnalysisConstants
import io.github.adagar.jamcapture.ui.theme.JamColors
import kotlin.math.max
import kotlin.math.min

// Gesture and drawing code shared by SessionTimeline, SongScrubber and SliceEditStrip.

/**
 * Tap and horizontal-drag scrubbing on a strip. [timeAt] turns an x position on a strip of the
 * given width into a time. A tap calls [onTap]; a horizontal drag calls [onScrubStart], then
 * [onScrub] with the time under the finger (absolute: the playhead jumps to the finger), then
 * [onScrubEnd] with the last time when the finger lifts.
 *
 * A drag that doesn't end with the finger lifting (the gesture is cancelled, or the gesture
 * handler itself is: a key changes, or the strip leaves the composition mid-drag) calls
 * [onScrubCancel] instead, so the caller always leaves scrub mode; with no [onScrubCancel] it
 * gets [onScrubEnd]. [onDraggingChange] reports whether a drag is under way, for the time label.
 *
 * Only horizontal drags are taken, so a list around the strip still scrolls vertically.
 */
@Composable
internal fun Modifier.scrubGestures(
    enabled: Boolean,
    timeAt: (x: Float, width: Int) -> Long,
    onTap: ((Long) -> Unit)?,
    onScrubStart: (() -> Unit)?,
    onScrub: ((Long) -> Unit)?,
    onScrubEnd: ((Long) -> Unit)?,
    onScrubCancel: (() -> Unit)? = null,
    onDraggingChange: (Boolean) -> Unit = {},
): Modifier {
    val currentTimeAt by rememberUpdatedState(timeAt)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnStart by rememberUpdatedState(onScrubStart)
    val currentOnScrub by rememberUpdatedState(onScrub)
    val currentOnEnd by rememberUpdatedState(onScrubEnd)
    val currentOnCancel by rememberUpdatedState(onScrubCancel)
    val currentOnDragging by rememberUpdatedState(onDraggingChange)
    val canTap = enabled && onTap != null
    val canDrag = enabled && onScrub != null
    return this
        .pointerInput(canTap) {
            if (!canTap) return@pointerInput
            detectTapGestures { offset ->
                if (size.width > 0) currentOnTap?.invoke(currentTimeAt(offset.x, size.width))
            }
        }
        .pointerInput(canDrag) {
            if (!canDrag) return@pointerInput
            var lastMs = 0L
            var inDrag = false
            // Ends the drag under way, once: lifted, or cancelled either way.
            fun finish(lifted: Boolean) {
                if (!inDrag) return
                inDrag = false
                currentOnDragging(false)
                val cancel = currentOnCancel
                if (lifted || cancel == null) currentOnEnd?.invoke(lastMs) else cancel()
            }
            try {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        lastMs = currentTimeAt(offset.x, size.width)
                        inDrag = true
                        currentOnDragging(true)
                        currentOnStart?.invoke()
                        currentOnScrub?.invoke(lastMs)
                    },
                    onDragEnd = { finish(lifted = true) },
                    onDragCancel = { finish(lifted = false) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val ms = currentTimeAt(change.position.x, size.width)
                        if (ms != lastMs) {
                            lastMs = ms
                            currentOnScrub?.invoke(ms)
                        }
                    },
                )
            } finally {
                // The handler was cancelled mid-drag (a key changed, or the strip left the
                // composition): onDragCancel doesn't run then, so end the scrub here.
                finish(lifted = false)
            }
        }
}

/**
 * The playhead (DESIGN.md §2, `tlPlayhead`): a 2dp line from [top] to [bottom] at [x] with a
 * small downward triangle at the top, drawn into the reusable [path].
 *
 * [active] (playing or scrubbing) draws it in `signal`; paused it's `ink`. In the light theme an
 * active playhead keeps a 1dp ink edge on each side, since signal alone is too faint for a
 * thin line on the light bed (DESIGN.md §2, contrast).
 */
internal fun DrawScope.drawPlayhead(
    x: Float,
    top: Float,
    bottom: Float,
    colors: JamColors,
    active: Boolean,
    path: Path,
) {
    val line = 2.dp.toPx()
    val half = 4.dp.toPx()
    val headH = 6.dp.toPx()
    val edged = active && !colors.isDark
    val color = if (active) colors.signal else colors.ink
    path.reset()
    path.moveTo(x - half, top)
    path.lineTo(x + half, top)
    path.lineTo(x, top + headH)
    path.close()
    if (edged) {
        val edge = 1.dp.toPx()
        drawLine(colors.ink, Offset(x, top), Offset(x, bottom), strokeWidth = line + 2 * edge)
        // An ink triangle 1dp bigger all round, under the signal one.
        drawPath(path, colors.ink)
        drawLine(colors.ink, Offset(x - half - edge, top), Offset(x + half + edge, top), strokeWidth = 2 * edge)
    }
    drawLine(color, Offset(x, top), Offset(x, bottom), strokeWidth = line)
    if (edged) {
        val inset = 1.dp.toPx()
        path.reset()
        path.moveTo(x - half + inset, top)
        path.lineTo(x + half - inset, top)
        path.lineTo(x, top + headH - 1.5f * inset)
        path.close()
    }
    drawPath(path, color)
}

/**
 * The time label shown beside the playhead while scrubbing, in the style of the timeline's
 * `THR 30` tag: [label] (`label` style) in ink on a ground patch, [top] down, to the right of
 * the playhead at [x], flipped to its left near the right edge.
 */
internal fun DrawScope.drawScrubLabel(label: TextLayoutResult, x: Float, top: Float, colors: JamColors) {
    val padX = 3.dp.toPx()
    val tw = label.size.width.toFloat()
    val th = label.size.height.toFloat()
    val boxLeft = scrubLabelLeft(x, tw + 2 * padX, 6.dp.toPx(), size.width)
    drawRect(colors.ground, Offset(boxLeft, top), Size(tw + 2 * padX, th))
    drawText(label, color = colors.ink, topLeft = Offset(boxLeft + padX, top))
}

/** Where a zoomed strip's ruler goes: minor ticks, major ticks (full ruler height) and labels by their left edge. */
internal class RulerLayout(
    val tickXs: List<Float>,
    val majorXs: List<Float>,
    val labels: List<Pair<Float, TextLayoutResult>>,
)

/**
 * The ruler of a strip [width] wide showing [fromMs]..[toMs] (DESIGN.md §3, SongScrubber): a
 * label and major tick at each multiple of the finest [rulerSpacing] step whose labels don't
 * collide, minor ticks between, labels text from [label]. With an [endLabel] (the song
 * scrubber's length) the right edge gets a major tick and that label, and no other label runs
 * into it.
 */
internal fun Density.rulerLayout(
    fromMs: Long,
    toMs: Long,
    width: Float,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    label: (Long) -> String,
    endLabel: String? = null,
): RulerLayout {
    val tickXs = ArrayList<Float>()
    val majorXs = ArrayList<Float>()
    val labels = ArrayList<Pair<Float, TextLayoutResult>>()
    val span = toMs - fromMs
    if (span <= 0 || width <= 0f) return RulerLayout(tickXs, majorXs, labels)
    val hairline = 1.dp.toPx()
    val labelGap = 8.dp.toPx()
    val pad = 3.dp.toPx()
    val end = endLabel?.let { textMeasurer.measure(it, style) }
    val sampleWidth = end?.size?.width ?: textMeasurer.measure(label(toMs), style).size.width
    val rightLimit = if (end != null) width - end.size.width - labelGap else width
    val spacing = rulerSpacing(span, width, sampleWidth + pad, labelGap)
    var lastRight = Float.NEGATIVE_INFINITY
    var t = Math.floorDiv(fromMs + spacing.tickMs - 1, spacing.tickMs) * spacing.tickMs
    while (t < toMs) {
        val x = (t - fromMs).toFloat() / span * width
        if (t % spacing.labelMs == 0L) {
            majorXs += x
            val text = textMeasurer.measure(label(t), style)
            val left = x + pad
            val right = left + text.size.width
            if (left >= lastRight + labelGap && right <= rightLimit) {
                labels += left to text
                lastRight = right
            }
        } else {
            tickXs += x
        }
        t += spacing.tickMs
    }
    if (end != null) {
        majorXs += width - hairline / 2
        labels += width - end.size.width - pad to end
    }
    return RulerLayout(tickXs, majorXs, labels)
}

/** Draws [ruler] above [bottom] (the top of the bed) in `inkMuted`. */
internal fun DrawScope.drawRuler(ruler: RulerLayout, bottom: Float, colors: JamColors) {
    val hairline = 1.dp.toPx()
    for (x in ruler.tickXs) {
        drawLine(colors.inkMuted, Offset(x, bottom - 4.dp.toPx()), Offset(x, bottom), strokeWidth = hairline)
    }
    for (x in ruler.majorXs) {
        drawLine(colors.inkMuted, Offset(x, 0f), Offset(x, bottom), strokeWidth = hairline)
    }
    for ((left, text) in ruler.labels) {
        drawText(text, color = colors.inkMuted, topLeft = Offset(left, 0f))
    }
}

/**
 * The song-likeness [score] (one value per [AnalysisConstants.FRAME_MS] frame of the session)
 * over [fromMs]..[toMs] as bars on a strip [width] wide, standing on [bottom] and up to
 * [maxHeight] tall: the max of the frames under each column, columns at least [minColumn]
 * wide, with 1dp gaps once they're 4dp wide and none below that (DESIGN.md §3).
 */
internal fun Density.scoreBarsPath(
    score: FloatArray?,
    fromMs: Long,
    toMs: Long,
    width: Float,
    bottom: Float,
    maxHeight: Float,
    minColumn: Dp = 2.dp,
): Path {
    val bars = Path()
    val frameMs = AnalysisConstants.FRAME_MS
    val firstFrame = (fromMs / frameMs).toInt()
    val endFrame = ((toMs + frameMs - 1) / frameMs).toInt()
    val frameCount = max(endFrame - firstFrame, 0)
    val columns = min(frameCount, max((width / minColumn.toPx()).toInt(), 1))
    if (score == null || score.isEmpty() || columns <= 0) return bars
    val colW = width / columns
    val gap = if (colW >= 4.dp.toPx()) 1.dp.toPx() else 0f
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
        bars.addRect(Rect(left, bottom - p * maxHeight, left + max(colW - gap, 1f), bottom))
    }
    return bars
}
