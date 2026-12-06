package io.github.adagar.jamcapture.analysis

/**
 * Finds songs in a session from its per-frame features.
 *
 * Pure and fast (a 1-hour session is 7,200 frames), so the UI re-runs it on
 * every slider change.
 */
object Segmenter {
    /**
     * @param frames per-frame features in time order, `frames[i].timeMs == i * FRAME_MS`.
     * @param totalDurationMs length of the recording; segment ends are clamped to it.
     *   Defaults to the end of the last frame.
     */
    fun segment(
        frames: List<FrameFeatures>,
        settings: SegmenterSettings = SegmenterSettings.DEFAULT,
        totalDurationMs: Long = frames.size * AnalysisConstants.FRAME_MS,
    ): SegmentationResult = TODO("Agent A")
}
