package io.github.adagar.jamcapture.ui.components

import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SliceEdits
import kotlin.math.abs

// Pure geometry for the timeline, the song scrubber and the edit strip, kept free of Android so it's unit tested.

/** Ruler spacing: a label (and a major tick) every [labelMs], a minor tick every [tickMs]. */
internal data class RulerSpacing(val labelMs: Long, val tickMs: Long)

/** Label steps the song scrubber's ruler can use, finest first, each with its minor tick. */
internal val ScrubberRulerSteps = listOf(
    RulerSpacing(15_000L, 5_000L),
    RulerSpacing(30_000L, 10_000L),
    RulerSpacing(60_000L, 15_000L),
    RulerSpacing(120_000L, 30_000L),
    RulerSpacing(300_000L, 60_000L),
    RulerSpacing(600_000L, 120_000L),
    RulerSpacing(900_000L, 300_000L),
    RulerSpacing(1_800_000L, 600_000L),
)

/**
 * The finest ruler step for a span of [spanMs] drawn [widthPx] wide whose labels, each up to
 * [labelWidthPx] wide, stay at least [gapPx] apart. Falls back to the coarsest step.
 */
internal fun rulerSpacing(
    spanMs: Long,
    widthPx: Float,
    labelWidthPx: Float,
    gapPx: Float,
    steps: List<RulerSpacing> = ScrubberRulerSteps,
): RulerSpacing {
    if (spanMs <= 0 || widthPx <= 0f) return steps.last()
    return steps.firstOrNull { it.labelMs.toFloat() / spanMs * widthPx >= labelWidthPx + gapPx } ?: steps.last()
}

/** The time at [x] on a strip [widthPx] wide that shows `[startMs, endMs]`, clamped to it. */
internal fun timeAtX(x: Float, widthPx: Float, startMs: Long, endMs: Long): Long {
    if (widthPx <= 0f || endMs <= startMs) return startMs
    val fraction = (x / widthPx).coerceIn(0f, 1f)
    return (startMs + fraction.toDouble() * (endMs - startMs)).toLong().coerceIn(startMs, endMs)
}

/** Whether moving from [fromMs] to [toMs] crosses (or lands on) a start or end of one of [segments]. */
internal fun crossesSegmentEdge(fromMs: Long, toMs: Long, segments: List<Segment>): Boolean {
    if (fromMs == toMs) return false
    val lo = minOf(fromMs, toMs)
    val hi = maxOf(fromMs, toMs)
    // Half-open, so sliding back and forth across an edge ticks once per crossing.
    fun crossed(edge: Long) = if (toMs > fromMs) edge in (lo + 1)..hi else edge in lo until hi
    return segments.any { crossed(it.startMs) || crossed(it.endMs) }
}

/** Time played into [segment] at [positionMs]: 0 unless the playhead is inside it (end included). */
internal fun elapsedInSegment(segment: Segment, positionMs: Long?): Long =
    if (positionMs != null && positionMs >= segment.startMs && positionMs <= segment.endMs) {
        positionMs - segment.startMs
    } else {
        0L
    }

/**
 * Intermediate steps for a seek bar over [spanMs], so TalkBack's adjust gestures (which move
 * by `span / (steps + 1)`) move about [stepMs] at a time, never less.
 */
internal fun accessibilitySteps(spanMs: Long, stepMs: Long): Int {
    if (spanMs <= 0 || stepMs <= 0) return 0
    return ((spanMs / stepMs) - 1).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}

/**
 * Left edge of a label [labelWidthPx] wide beside a playhead at [x] on a strip [widthPx] wide:
 * [gapPx] to its right, or flipped to its left when it wouldn't fit, and kept on the strip.
 */
internal fun scrubLabelLeft(x: Float, labelWidthPx: Float, gapPx: Float, widthPx: Float): Float {
    val right = x + gapPx
    val left = if (right + labelWidthPx <= widthPx) right else x - gapPx - labelWidthPx
    return left.coerceIn(0f, (widthPx - labelWidthPx).coerceAtLeast(0f))
}

/** While the playhead moves (playing or scrubbing), TalkBack hears where it is at most this often. */
internal const val SPOKEN_POSITION_STEP_MS = 10_000L

/**
 * The playhead position TalkBack is told about (as a state description and range info) for a
 * playhead at [positionMs]. Parked (paused) it's the position to the second. While [moving]
 * (playing or scrubbing) it only changes every [stepMs], so a focused timeline isn't
 * re-announced every second: it's [positionMs] rounded down to a grid of [stepMs] steps from
 * [anchorMs], the target of the last seek made from that control, so right after a seek the
 * exact target is spoken.
 */
internal fun spokenPositionMs(
    positionMs: Long,
    moving: Boolean,
    anchorMs: Long = 0L,
    stepMs: Long = SPOKEN_POSITION_STEP_MS,
): Long {
    if (!moving) return positionMs.coerceAtLeast(0L) / 1000 * 1000
    val step = stepMs.coerceAtLeast(1_000L)
    return (anchorMs + Math.floorDiv(positionMs - anchorMs, step) * step).coerceAtLeast(0L)
}

/**
 * Which slice edge a drag that starts at [x] grabs, given the edges at [startX] and [endX]: the
 * nearer one within [reachPx], or null to scrub instead. When both are as near (they overlap on
 * a short slice), a drag from their left takes the start and one from their right the end, so
 * the slice can always be made longer.
 */
internal fun grabbedEdge(x: Float, startX: Float, endX: Float, reachPx: Float): SliceEdits.Edge? {
    val toStart = abs(x - startX)
    val toEnd = abs(x - endX)
    if (minOf(toStart, toEnd) > reachPx) return null
    return when {
        toStart < toEnd -> SliceEdits.Edge.START
        toEnd < toStart -> SliceEdits.Edge.END
        x <= (startX + endX) / 2 -> SliceEdits.Edge.START
        else -> SliceEdits.Edge.END
    }
}
