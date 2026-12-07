package io.github.adagar.jamcapture.ui

import io.github.adagar.jamcapture.analysis.Segment
import kotlin.math.abs

// Pure playback decisions for the session screen, kept free of Android so they're unit tested.

/** While scrubbing, seek the audio at most this often. */
internal const val SCRUB_SEEK_INTERVAL_MS = 120L

/** While scrubbing, seek only once the finger has moved more than this much audio since the last seek. */
internal const val SCRUB_MIN_JUMP_MS = 150L

/** A finger held still this long while scrubbing pauses the audio until it moves again. */
internal const val SCRUB_HOLD_MS = 250L

/** "Never" for scrub timestamps: far in the past, but safe to subtract from. */
internal const val SCRUB_NEVER = Long.MIN_VALUE / 4

/** What the audio should do on one scrub step. */
internal enum class ScrubAudio {
    /** Leave it as it is. */
    NONE,

    /** Seek to the finger and play a snippet from there. */
    SEEK,

    /** The finger is holding still: stop the snippet. */
    PAUSE,
}

/**
 * The scrub audio decision, made on every finger move and on every poll while scrubbing.
 *
 * - The finger hasn't moved for [holdMs]: pause the audio if it's running, so holding still
 *   doesn't play on.
 * - Otherwise seek at most every [intervalMs], and only when the target is more than
 *   [minJumpMs] of audio from the last seek, or the audio is stopped (the first move, or moving
 *   again after a hold).
 *
 * Times are a monotonic clock in ms; [lastSeekAtMs] and [lastMoveAtMs] are [SCRUB_NEVER] when
 * there was none.
 */
internal fun scrubAudioAction(
    nowMs: Long,
    targetMs: Long,
    lastSeekAtMs: Long,
    lastSeekTargetMs: Long,
    lastMoveAtMs: Long,
    audioRunning: Boolean,
    intervalMs: Long = SCRUB_SEEK_INTERVAL_MS,
    minJumpMs: Long = SCRUB_MIN_JUMP_MS,
    holdMs: Long = SCRUB_HOLD_MS,
): ScrubAudio {
    if (nowMs - lastMoveAtMs >= holdMs) return if (audioRunning) ScrubAudio.PAUSE else ScrubAudio.NONE
    if (nowMs - lastSeekAtMs < intervalMs) return ScrubAudio.NONE
    val jump = abs(targetMs - lastSeekTargetMs)
    return if (!audioRunning || jump > minJumpMs) ScrubAudio.SEEK else ScrubAudio.NONE
}

/** Whether [ms] is in [segment], counting its end. */
internal fun Segment.holds(ms: Long): Boolean = ms >= startMs && ms <= endMs

/**
 * The segment under the playhead at [ms]: [prefer] (usually the last one the playhead was in)
 * while it's still one of [segments] and holds [ms] (end included, so a playhead parked on a
 * song's end stays with that song), else the one whose `[start, end)` holds [ms], else null
 * (a gap).
 */
internal fun segmentAt(segments: List<Segment>, ms: Long, prefer: Segment? = null): Segment? {
    if (prefer != null && prefer.holds(ms) && prefer in segments) return prefer
    return segments.firstOrNull { ms >= it.startMs && ms < it.endMs }
}

/**
 * The segment under the playhead at [positionMs] (null when there's no playhead), given [last],
 * the last segment it was in.
 *
 * Parked (paused or scrubbing) the last segment is kept while the playhead sits on its end, so
 * a song paused at its end, or scrubbed to the end of its scrubber, stays selected. While
 * [playing] the playhead only moves on, so a playhead on a boundary belongs to the segment that
 * starts there: playing from a tap on the boundary between two songs lights the second at once.
 */
internal fun segmentUnderPlayhead(
    segments: List<Segment>,
    positionMs: Long?,
    playing: Boolean,
    last: Segment?,
): Segment? {
    if (positionMs == null) return null
    val prefer = if (playing) null else matchSegment(segments, last)
    return segmentAt(segments, positionMs, prefer)
}

/**
 * [last] among [segments]: itself if it's still there, else the segment of the same kind that
 * now holds its start (the faders moved its edges), else null.
 */
internal fun matchSegment(segments: List<Segment>, last: Segment?): Segment? {
    if (last == null) return null
    return segments.firstOrNull { it == last }
        ?: segments.firstOrNull { it.kind == last.kind && last.startMs >= it.startMs && last.startMs < it.endMs }
}

/** What a segment's play key does when pressed. */
internal enum class SegmentKeyAction {
    /** Pause, keeping the playhead where it is. */
    PAUSE,

    /** Paused with the playhead inside this segment: play on from the playhead. */
    RESUME,

    /** Play the segment from its start. */
    RESTART,
}

/**
 * What pressing [segment]'s key does. [playing] is whether it's playing (not scrubbing),
 * [underPlayhead] the segment under the playhead (null in a gap) and [positionMs] the (possibly
 * paused) playhead, or null if there's none.
 *
 * - Playing in [segment]: pause.
 * - Pads (`detailKey = false`) otherwise always start their segment from the beginning.
 * - The detail strip's key (`detailKey = true`) shows the selected segment, which stays the
 *   last one played while the playhead is between segments. While it plays there, the key
 *   pauses, so a long stretch of talking can be paused. Paused with the playhead inside
 *   [segment], it carries on from the playhead (a pause, or a scrub, isn't lost); otherwise it
 *   starts [segment] from the beginning.
 */
internal fun segmentKeyAction(
    segment: Segment,
    positionMs: Long?,
    playing: Boolean,
    underPlayhead: Segment?,
    detailKey: Boolean,
): SegmentKeyAction = when {
    playing && underPlayhead == segment -> SegmentKeyAction.PAUSE
    playing && underPlayhead == null && detailKey -> SegmentKeyAction.PAUSE
    playing -> SegmentKeyAction.RESTART
    detailKey && positionMs != null && positionMs >= segment.startMs && positionMs < segment.endMs ->
        SegmentKeyAction.RESUME
    else -> SegmentKeyAction.RESTART
}

