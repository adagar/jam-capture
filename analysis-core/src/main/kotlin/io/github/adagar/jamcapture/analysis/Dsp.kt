package io.github.adagar.jamcapture.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Streaming 48 kHz → 16 kHz converter: an anti-aliasing low-pass filter, then
 * every third sample. Filter state carries over between [process] calls, so
 * chunk boundaries are seamless.
 *
 * The filter is a linear-phase, Blackman-windowed sinc ([TAPS] taps, -6 dB at
 * [CUTOFF_HZ]): flat to about 5 kHz, more than 70 dB down from about 9 kHz. It is
 * causal, so the output lags the input by `(TAPS - 1) / 2` input samples (0.8 ms at
 * 48 kHz), which is negligible next to a 500 ms frame. Only the kept outputs are
 * computed, and the symmetric taps are folded to halve the multiplies.
 *
 * Output `n` is the filtered value at input sample `n * factor`, so a stream of N input
 * samples gives `ceil(N / factor)` outputs in total.
 */
class Decimator(
    val inputRate: Int = 48_000,
    val factor: Int = 3,
) : SampleRateConverter {
    init {
        require(inputRate > 0) { "inputRate must be positive" }
        require(factor >= 1) { "factor must be at least 1" }
    }

    private val taps: FloatArray = designLowPass(TAPS, CUTOFF_HZ.coerceAtMost(0.45 * inputRate / factor) / inputRate)
    private val history = TAPS - 1

    /** `history` past input samples followed by the current chunk, as floats. Grows, never shrinks. */
    private var buf = FloatArray(history + 4096)

    /** Offset into the next chunk of the next input sample whose filtered value is kept (0 until factor). */
    private var phase = 0

    /**
     * Converts [length] 16-bit samples and returns the decimated output as floats in -1..1.
     * Over many calls the output length totals `floor(total input / factor)`, give or take one sample.
     */
    override fun process(input: ShortArray, length: Int): FloatArray {
        require(length in 0..input.size) { "length $length out of range 0..${input.size}" }
        if (buf.size < history + length) buf = buf.copyOf(history + length)
        val b = buf
        for (i in 0 until length) b[history + i] = input[i] / 32768f

        val first = phase
        val count = if (first >= length) 0 else (length - first + factor - 1) / factor
        val out = FloatArray(count)
        val h = taps
        val half = TAPS / 2 // TAPS is odd: h[half] is the center tap
        var j = history + first
        for (n in 0 until count) {
            // y = sum_k h[k] * x[j - k], folded on the symmetry h[k] == h[TAPS - 1 - k].
            val oldest = j - (TAPS - 1)
            var acc = h[half] * b[j - half]
            for (k in 0 until half) {
                acc += h[k] * (b[j - k] + b[oldest + k])
            }
            out[n] = acc
            j += factor
        }
        phase = j - (history + length)

        // Keep the last `history` samples for the next call (overlapping copy is safe).
        System.arraycopy(b, length, b, 0, history)
        return out
    }

    companion object {
        /** Filter length. Odd, so the filter has an integer group delay. */
        const val TAPS = 79

        /** Low-pass -6 dB point, below the 8 kHz output Nyquist frequency. */
        const val CUTOFF_HZ = 7_200.0

        /** Blackman-windowed sinc low-pass, normalized to unity DC gain. [cutoff] is in cycles per sample. */
        private fun designLowPass(n: Int, cutoff: Double): FloatArray {
            val m = (n - 1) / 2.0
            val h = DoubleArray(n) { i ->
                val x = i - m
                val sinc = if (x == 0.0) 2 * cutoff else sin(2 * PI * cutoff * x) / (PI * x)
                val w = 0.42 - 0.5 * cos(2 * PI * i / (n - 1)) + 0.08 * cos(4 * PI * i / (n - 1))
                sinc * w
            }
            val sum = h.sum()
            return FloatArray(n) { (h[it] / sum).toFloat() }
        }
    }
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
 *
 * Details: frame `i`'s center is sample `i * 8000 + 4000`, so its window is samples
 * `[i * 8000 - 3800, i * 8000 + 11800)`. A frame is emitted as soon as its window is
 * complete. The RMS of a final partial frame is over the samples it actually has (a
 * trailing 0.1 s of loud music is not diluted by imaginary silence). Memory is bounded
 * (about 32k floats) however long the stream and however large the chunks.
 */
class FrameWindower(
    private val onFrame: (index: Int, window: FloatArray, rmsDb: Float) -> Unit,
) {
    /** Samples from global index [bufStart] up to [total]. */
    private val buf = FloatArray(BUFFER_SIZE)
    private var bufStart = 0L
    private var bufCount = 0
    private var total = 0L
    private var nextFrame = 0
    private var finished = false

    /** Adds [length] samples in -1..1. Calls [onFrame] for every frame whose window is now complete. */
    fun push(samples: FloatArray, length: Int = samples.size) {
        check(!finished) { "push after finish" }
        require(length in 0..samples.size) { "length $length out of range 0..${samples.size}" }
        var offset = 0
        while (offset < length) {
            val n = minOf(length - offset, BUFFER_SIZE - bufCount)
            System.arraycopy(samples, offset, buf, bufCount, n)
            bufCount += n
            total += n
            offset += n
            while (total >= windowStart(nextFrame) + WINDOW) emit()
            compact()
        }
    }

    /** Ends the stream, emitting any remaining frames with zero padding. Call exactly once. */
    fun finish() {
        check(!finished) { "finish called twice" }
        finished = true
        val frames = (total + FRAME - 1) / FRAME
        while (nextFrame < frames) emit()
    }

    private fun windowStart(frame: Int): Long = frame.toLong() * FRAME + FRAME / 2 - WINDOW / 2

    private fun emit() {
        val index = nextFrame
        val ws = windowStart(index)
        val window = FloatArray(WINDOW)
        // Copy the part of the window the stream actually has; the rest stays zero.
        val from = maxOf(ws, bufStart)
        val to = minOf(ws + WINDOW, total)
        if (to > from) {
            System.arraycopy(buf, (from - bufStart).toInt(), window, (from - ws).toInt(), (to - from).toInt())
        }
        // RMS over the frame's own samples (a final partial frame: only those it has).
        val frameStart = index.toLong() * FRAME
        val frameEnd = minOf(frameStart + FRAME, total)
        var sum = 0.0
        for (g in frameStart until frameEnd) {
            val v = window[(g - ws).toInt()].toDouble()
            sum += v * v
        }
        val n = frameEnd - frameStart
        val rms = if (n > 0) sqrt(sum / n) else 0.0
        nextFrame++
        onFrame(index, window, toDb(rms))
    }

    /** Drops samples no future window needs. */
    private fun compact() {
        val keepFrom = maxOf(windowStart(nextFrame), bufStart)
        val drop = (keepFrom - bufStart).toInt().coerceAtMost(bufCount)
        if (drop <= 0) return
        System.arraycopy(buf, drop, buf, 0, bufCount - drop)
        bufCount -= drop
        bufStart += drop
    }

    private companion object {
        const val FRAME = AnalysisConstants.FRAME_SAMPLES
        const val WINDOW = AnalysisConstants.MODEL_WINDOW_SAMPLES

        /** Holds one window plus room for incoming samples; frames are emitted before it fills. */
        const val BUFFER_SIZE = 32_768
    }
}

/** RMS (of samples in -1..1) to dBFS, floored at [AnalysisConstants.FLOOR_DB]. */
internal fun toDb(rms: Double): Float {
    if (!(rms > 0.0)) return AnalysisConstants.FLOOR_DB
    return (20 * log10(rms)).toFloat().coerceAtLeast(AnalysisConstants.FLOOR_DB)
}
