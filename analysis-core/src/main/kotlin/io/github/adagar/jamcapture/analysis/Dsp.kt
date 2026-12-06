package io.github.adagar.jamcapture.analysis

/**
 * Streaming 48 kHz → 16 kHz converter: an anti-aliasing low-pass filter, then
 * every third sample. Filter state carries over between [process] calls, so
 * chunk boundaries are seamless.
 */
class Decimator(
    val inputRate: Int = 48_000,
    val factor: Int = 3,
) {
    /**
     * Converts [length] 16-bit samples and returns the decimated output as floats in -1..1.
     * Over many calls the output length totals `floor(total input / factor)`, give or take one sample.
     */
    fun process(input: ShortArray, length: Int = input.size): FloatArray = TODO("Agent A")
}

/**
 * Cuts a 16 kHz stream into analysis frames.
 *
 * For each frame `i` it calls [onFrame] once, in order, with:
 * - the classifier window: [AnalysisConstants.MODEL_WINDOW_SAMPLES] samples centered on
 *   the frame's center, zero-padded before the start and after the end of the stream
 *   (a fresh array each call, so callers may keep it), and
 * - the RMS level in dBFS of the frame's own [AnalysisConstants.FRAME_SAMPLES] samples.
 *
 * A stream of N samples produces `ceil(N / FRAME_SAMPLES)` frames once [finish] is called.
 */
class FrameWindower(
    private val onFrame: (index: Int, window: FloatArray, rmsDb: Float) -> Unit,
) {
    /** Adds [length] samples in -1..1. Calls [onFrame] for every frame whose window is now complete. */
    fun push(samples: FloatArray, length: Int = samples.size): Unit = TODO("Agent A")

    /** Ends the stream, emitting any remaining frames with zero padding. Call exactly once. */
    fun finish(): Unit = TODO("Agent A")
}
