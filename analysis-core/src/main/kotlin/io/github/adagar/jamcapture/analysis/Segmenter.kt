package io.github.adagar.jamcapture.analysis

import kotlin.math.roundToInt

/**
 * Finds songs in a session from its per-frame features.
 *
 * Pure and fast (a 1-hour session is 7,200 frames), so the UI re-runs it on
 * every slider change.
 *
 * How it works:
 * 1. **Relative loudness.** The band's playing level is taken as the session's 90th
 *    percentile of `rmsDb` (in a jam, far more than 10% of the time is playing). Each
 *    frame's loudness is how close it is to that level:
 *    `loud = clamp(1 - (p90 - rmsDb) / range, 0, 1)` with `range = clamp(p90 - p10, 12, 24) dB`.
 *    This is independent of how far the phone was from the band, still gives a full-scale
 *    reading when the whole recording is one song (p10 ≈ p90), and a stretch of real
 *    silence (p10 ≈ -70 dB) can't stretch the scale so far that quiet tuning looks loud.
 * 2. **Song-likeness** per frame:
 *    `raw = clamp(music * (0.25 + 0.75 * loud) - 0.5 * speech, 0, 1)`.
 *    Monotonic: more music raises it, more speech lowers it, louder raises it. Talking
 *    scores ~0, tuning (musical but quiet and sparse) ~0.2, a song ~0.7–0.9.
 * 3. **Smoothing**: centered moving average over `smoothingSec` (at the recording's edges,
 *    over the frames that exist). This is [SegmentationResult.score].
 * 4. Frames with `score >= threshold` are playing; runs of them are intervals, and
 *    intervals separated by less than `minGapSec` are merged.
 * 5. Intervals of at least `minSongSec` are songs, shorter ones fragments; fragments
 *    under [MIN_FRAGMENT_MS] are dropped as blips.
 * 6. Each segment is padded by `padSec` at both ends and clamped to the recording. When
 *    padding would make neighbors overlap, they meet at the middle of the gap between them.
 */
object Segmenter {
    /** Playing shorter than this is a blip, not even a fragment. */
    const val MIN_FRAGMENT_MS = 3_000L

    /** Bounds of the loudness range: how far below the band's level a frame reaches `loud = 0`. */
    private const val MIN_LOUDNESS_RANGE_DB = 12f
    private const val MAX_LOUDNESS_RANGE_DB = 24f

    /**
     * @param frames per-frame features in time order, `frames[i].timeMs == i * FRAME_MS`.
     * @param totalDurationMs length of the recording; segment ends are clamped to it.
     *   Defaults to the end of the last frame.
     */
    fun segment(
        frames: List<FrameFeatures>,
        settings: SegmenterSettings = SegmenterSettings.DEFAULT,
        totalDurationMs: Long = frames.size * AnalysisConstants.FRAME_MS,
    ): SegmentationResult {
        val n = frames.size
        if (n == 0) return SegmentationResult(emptyList(), FloatArray(0))
        val score = smooth(rawScores(frames), smoothingFrames(settings.smoothingSec))
        val total = totalDurationMs.coerceAtLeast(0)
        val intervals = playingIntervals(score, settings.threshold, total)
        val merged = merge(intervals, (settings.minGapSec * 1000).toLong())
        val minSongMs = (settings.minSongSec * 1000).toLong()
        val kept = merged.mapNotNull { iv ->
            val duration = iv.endMs - iv.startMs
            when {
                duration >= minSongMs -> Segment(iv.startMs, iv.endMs, SegmentKind.SONG)
                duration >= MIN_FRAGMENT_MS -> Segment(iv.startMs, iv.endMs, SegmentKind.FRAGMENT)
                else -> null
            }
        }
        return SegmentationResult(pad(kept, (settings.padSec * 1000).toLong().coerceAtLeast(0), total), score)
    }

    private fun smoothingFrames(smoothingSec: Float): Int {
        val frames = smoothingSec * 1000f / AnalysisConstants.FRAME_MS
        return if (frames.isNaN()) 1 else frames.roundToInt().coerceAtLeast(1)
    }

    /** Unsmoothed per-frame song-likeness, 0..1. */
    internal fun rawScores(frames: List<FrameFeatures>): FloatArray {
        val n = frames.size
        val db = FloatArray(n) { sanitizeDb(frames[it].rmsDb) }
        val sorted = db.copyOf().also { it.sort() }
        val p10 = percentile(sorted, 0.10)
        val p90 = percentile(sorted, 0.90)
        val range = (p90 - p10).coerceIn(MIN_LOUDNESS_RANGE_DB, MAX_LOUDNESS_RANGE_DB)
        return FloatArray(n) { i ->
            val f = frames[i]
            val loud = (1f - (p90 - db[i]) / range).coerceIn(0f, 1f)
            val music = sanitize01(f.music)
            val speech = sanitize01(f.speech)
            (music * (0.25f + 0.75f * loud) - 0.5f * speech).coerceIn(0f, 1f)
        }
    }

    private fun sanitizeDb(v: Float): Float = if (v.isNaN()) AnalysisConstants.FLOOR_DB else v.coerceIn(AnalysisConstants.FLOOR_DB, 0f)

    private fun sanitize01(v: Float): Float = if (v.isNaN()) 0f else v.coerceIn(0f, 1f)

    private fun percentile(sorted: FloatArray, p: Double): Float = sorted[((sorted.size - 1) * p).roundToInt()]

    /** Centered moving average of [width] frames; at the edges, the mean of the frames that exist. */
    private fun smooth(raw: FloatArray, width: Int): FloatArray {
        val n = raw.size
        val prefix = DoubleArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + raw[i]
        val before = width / 2
        val after = width - 1 - before
        return FloatArray(n) { i ->
            val lo = maxOf(0, i - before)
            val hi = minOf(n, i + after + 1)
            ((prefix[hi] - prefix[lo]) / (hi - lo)).toFloat().coerceIn(0f, 1f)
        }
    }

    private class Interval(val startMs: Long, var endMs: Long)

    /** Runs of frames with score >= threshold, in ms, clamped to [totalMs]. */
    private fun playingIntervals(score: FloatArray, threshold: Float, totalMs: Long): List<Interval> {
        val frameMs = AnalysisConstants.FRAME_MS
        val out = ArrayList<Interval>()
        var runStart = -1
        for (i in 0..score.size) {
            val playing = i < score.size && score[i] >= threshold
            if (playing && runStart < 0) {
                runStart = i
            } else if (!playing && runStart >= 0) {
                val start = runStart * frameMs
                val end = minOf(i * frameMs, totalMs)
                if (end > start) out += Interval(start, end)
                runStart = -1
            }
        }
        return out
    }

    private fun merge(intervals: List<Interval>, minGapMs: Long): List<Interval> {
        val out = ArrayList<Interval>(intervals.size)
        for (iv in intervals) {
            val last = out.lastOrNull()
            if (last != null && iv.startMs - last.endMs < minGapMs) last.endMs = iv.endMs else out += iv
        }
        return out
    }

    /** Pads both ends by [padMs], clamps to `[0, totalMs]`, and splits overlaps at the middle of the gap. */
    private fun pad(segments: List<Segment>, padMs: Long, totalMs: Long): List<Segment> =
        segments.mapIndexedNotNull { i, s ->
            var start = maxOf(0L, s.startMs - padMs)
            var end = minOf(totalMs, s.endMs + padMs)
            if (i > 0) {
                val prevEnd = segments[i - 1].endMs
                start = maxOf(start, (prevEnd + s.startMs) / 2)
            }
            if (i < segments.size - 1) {
                val nextStart = segments[i + 1].startMs
                end = minOf(end, (s.endMs + nextStart) / 2)
            }
            if (end > start) Segment(start, end, s.kind) else null
        }
}
