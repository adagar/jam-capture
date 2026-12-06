package io.github.adagar.jamcapture.analysis

/**
 * Shared constants for the analysis pipeline.
 *
 * A session is analyzed in fixed frames of [FRAME_MS]. Frame `i` covers
 * `[i * FRAME_MS, (i + 1) * FRAME_MS)` of the recording.
 */
object AnalysisConstants {
    /** Length of one analysis frame. */
    const val FRAME_MS = 500L

    /** Sample rate the classifier model expects. */
    const val MODEL_SAMPLE_RATE = 16_000

    /** Samples per frame at [MODEL_SAMPLE_RATE] (0.5 s). */
    const val FRAME_SAMPLES = 8_000

    /** Samples in one classifier input window at [MODEL_SAMPLE_RATE] (0.975 s), centered on a frame. */
    const val MODEL_WINDOW_SAMPLES = 15_600

    /** Level reported for digital silence. */
    const val FLOOR_DB = -90f
}

/** What the analysis measured for one frame of a session. */
data class FrameFeatures(
    /** Start of the frame from the start of the recording. Always `index * FRAME_MS`. */
    val timeMs: Long,
    /** RMS level of the frame in dBFS, floored at [AnalysisConstants.FLOOR_DB]. */
    val rmsDb: Float,
    /** 0..1: how much the classifier thinks this is music (any instrument or genre). */
    val music: Float,
    /** 0..1: how much the classifier thinks this is people talking. */
    val speech: Float,
)

/** The sensitivity controls. All the sliders map directly onto these fields. */
data class SegmenterSettings(
    /** 0..1: how song-like (smoothed score) a stretch must be to count as playing. Lower finds more. */
    val threshold: Float = 0.30f,
    /** Breaks shorter than this inside a song don't split it. */
    val minGapSec: Float = 10f,
    /** Playing shorter than this is a fragment (tuning, noodling, practicing a part), not a song. */
    val minSongSec: Float = 75f,
    /** Extra lead-in and tail added to both ends of each segment. */
    val padSec: Float = 2f,
    /** Width of the moving-average window applied to the score before thresholding. Not a slider. */
    val smoothingSec: Float = 3f,
) {
    companion object {
        val DEFAULT = SegmenterSettings()

        /** Slider ranges for the UI. */
        val THRESHOLD_RANGE = 0.05f..0.90f
        val MIN_GAP_RANGE_SEC = 2f..30f
        val MIN_SONG_RANGE_SEC = 20f..300f
        val PAD_RANGE_SEC = 0f..10f
    }
}

enum class SegmentKind {
    /** A suggested song. */
    SONG,

    /** Playing too short to be a song; shown faintly so it can be turned into a slice by hand. */
    FRAGMENT,
}

/** A suggested slice of the session. Times are clamped to `[0, session length]`. */
data class Segment(
    val startMs: Long,
    val endMs: Long,
    val kind: SegmentKind,
) {
    val durationMs: Long get() = endMs - startMs
}

/** Output of [Segmenter.segment]. */
class SegmentationResult(
    /** Songs and fragments in time order, non-overlapping. */
    val segments: List<Segment>,
    /** Smoothed 0..1 song-likeness score, one value per input frame, for drawing the timeline. */
    val score: FloatArray,
) {
    val songs: List<Segment> get() = segments.filter { it.kind == SegmentKind.SONG }
}
