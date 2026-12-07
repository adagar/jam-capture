package io.github.adagar.jamcapture.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Streaming conversion of 16-bit mono PCM at some input rate to the analysis rate,
 * [AnalysisConstants.MODEL_SAMPLE_RATE] (16 kHz), as floats in -1..1. State carries over between
 * [process] calls, so chunk boundaries are seamless; over a whole stream of N input samples
 * the output totals about `N * 16000 / inputRate` samples.
 */
interface SampleRateConverter {
    fun process(input: ShortArray, length: Int = input.size): FloatArray
}

/**
 * The converter for audio decoded at [inputRate] Hz: the [Decimator] for the app's own 48 kHz
 * recordings, a pass-through at 16 kHz, and a [Resampler] for anything else (44.1 kHz imports,
 * 22.05 kHz, 32 kHz, 96 kHz, ...).
 */
fun converterFor(inputRate: Int): SampleRateConverter {
    require(inputRate > 0) { "inputRate must be positive" }
    return when (inputRate) {
        48_000 -> Decimator(inputRate = 48_000, factor = 3)
        AnalysisConstants.MODEL_SAMPLE_RATE -> PassThrough
        else -> Resampler(inputRate, AnalysisConstants.MODEL_SAMPLE_RATE)
    }
}

private object PassThrough : SampleRateConverter {
    override fun process(input: ShortArray, length: Int): FloatArray {
        require(length in 0..input.size) { "length $length out of range 0..${input.size}" }
        return FloatArray(length) { input[it] / 32768f }
    }
}

/**
 * Streaming rational-ratio polyphase resampler from [inputRate] to [outputRate]. State carries
 * over between [process] calls, so chunk boundaries are seamless: the output is bit-for-bit the
 * same however the input is split.
 *
 * With `g = gcd(inputRate, outputRate)` the ratio is `L / M = (outputRate / g) / (inputRate / g)`
 * (44.1 kHz → 16 kHz: L = 160, M = 441). Conceptually the input is upsampled by L (zero-stuffed),
 * low-pass filtered and every M-th sample kept; only the kept outputs are computed, each as a
 * short dot product with one of the L phases of the prototype filter.
 *
 * The prototype is a linear-phase, Blackman-windowed sinc designed at the upsampled rate with its
 * -6 dB point at `0.45 * min(inputRate, outputRate)` (7.2 kHz for 16 kHz output, like the
 * [Decimator]); each phase is normalized to unity DC gain. Its length is `2 * M * D + 1`, so that
 * its centre falls exactly on an output sample, giving `ceil((2 * M * D + 1) / L)` taps per phase
 * (78 at 44.1 kHz → 16 kHz). Flat within ±0.01 dB to about 5 kHz, more than 70 dB down from about
 * 8.8 kHz (for 16 kHz output; both scale with `min(inputRate, outputRate)`).
 *
 * Delay: the filter is causal, so output `n` is the band-limited input at time
 * `(n - D) / outputRate`, where `D = ceil(14 * outputRate / min(inputRate, outputRate))` output
 * samples: D = 14 (0.875 ms) for any input rate above 16 kHz, 21 at 11.025 kHz and 28 at 8 kHz
 * (1.75 ms). That is negligible next to a 500 ms frame, and close to the [Decimator]'s 13.
 *
 * Output `n` uses input samples up to `floor(n * M / L)`, so a stream of N input samples gives
 * `ceil(N * L / M)` outputs in total.
 */
class Resampler(val inputRate: Int, val outputRate: Int) : SampleRateConverter {
    init {
        require(inputRate > 0 && outputRate > 0) { "rates must be positive" }
    }

    private val up: Int
    private val down: Int

    /** Taps per phase. */
    private val taps: Int

    /**
     * The phases, [taps] coefficients each, phase `p` at `[p * taps, (p + 1) * taps)`, stored oldest
     * input first: coefficient `m` of phase `p` multiplies input `i - (taps - 1) + m`, where `i` is
     * the newest input the output uses.
     */
    private val coefs: FloatArray

    private val history: Int

    /** `history` past input samples followed by the current chunk, as floats. Grows, never shrinks. */
    private var buf: FloatArray

    /** Newest input sample (index into the next chunk, may be past its end) of the next output. */
    private var nextIn = 0

    /** Phase (0 until [up]) of the next output. */
    private var nextPhase = 0

    init {
        val g = gcd(inputRate, outputRate)
        up = outputRate / g
        down = inputRate / g
        val minRate = minOf(inputRate, outputRate)
        // The delay D in output samples (see the class KDoc); the filter centre is D * M upsampled samples back.
        val delay = ceilDiv(HALF_SPAN.toLong() * outputRate, minRate.toLong())
        val length = 2L * down * delay + 1
        val tapsLong = (length + up - 1) / up
        require(tapsLong * up <= MAX_TABLE) {
            "rate ratio $inputRate -> $outputRate needs too large a filter (${tapsLong * up} taps)"
        }
        taps = tapsLong.toInt()
        coefs = designPhases(up, taps, length, CUTOFF_FRACTION * minRate / (up.toDouble() * inputRate))
        history = taps - 1
        buf = FloatArray(history + 4096)
    }

    /**
     * Converts [length] 16-bit samples and returns the resampled output as floats in -1..1.
     * Over many calls the output length totals `ceil(total input * L / M)`.
     */
    override fun process(input: ShortArray, length: Int): FloatArray {
        require(length in 0..input.size) { "length $length out of range 0..${input.size}" }
        if (buf.size < history + length) buf = buf.copyOf(history + length)
        val b = buf
        for (i in 0 until length) b[history + i] = input[i] / 32768f

        // Outputs sit at upsampled positions nextIn * L + nextPhase + k * M; keep those before length * L.
        val first = nextIn.toLong() * up + nextPhase
        val end = length.toLong() * up
        val count = if (first >= end) 0 else ((end - first + down - 1) / down).toInt()
        val out = FloatArray(count)

        val c = coefs
        val t = taps
        val l = up
        val stepIn = down / up
        val stepPhase = down % up
        var i = nextIn
        var p = nextPhase
        for (n in 0 until count) {
            // b[i + m] is input i - (taps - 1) + m, because b starts with taps - 1 samples of history.
            val base = p * t
            var acc = 0f
            for (m in 0 until t) acc += c[base + m] * b[i + m]
            out[n] = acc
            i += stepIn
            p += stepPhase
            if (p >= l) { p -= l; i++ }
        }
        nextIn = i - length
        nextPhase = p

        // Keep the last `history` samples for the next call (overlapping copy is safe).
        System.arraycopy(b, length, b, 0, history)
        return out
    }

    private companion object {
        /** Half the filter length in samples at the lower of the two rates. Sets the delay. */
        const val HALF_SPAN = 14

        /** Low-pass -6 dB point as a fraction of the lower rate (7.2 kHz at 16 kHz). */
        const val CUTOFF_FRACTION = 0.45

        /** Upper bound on L * taps, against pathological rate pairs (44.1k → 16k needs 12 480). */
        const val MAX_TABLE = 1L shl 23

        tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

        fun ceilDiv(a: Long, b: Long): Long = (a + b - 1) / b

        /**
         * Blackman-windowed sinc of [length] taps at the upsampled rate, [cutoff] in cycles per
         * upsampled sample, zero-padded to `phases * taps` and split into phases in the layout of
         * [coefs], each normalized to unity DC gain.
         */
        fun designPhases(phases: Int, taps: Int, length: Long, cutoff: Double): FloatArray {
            val out = FloatArray(phases * taps)
            val center = (length - 1) / 2.0
            val span = (length - 1).toDouble()
            val phase = DoubleArray(taps)
            for (p in 0 until phases) {
                var sum = 0.0
                for (j in 0 until taps) {
                    val k = p + phases.toLong() * j
                    val v = if (k >= length) 0.0 else {
                        val x = k - center
                        val sinc = if (x == 0.0) 2 * cutoff else sin(2 * PI * cutoff * x) / (PI * x)
                        val w = 0.42 - 0.5 * cos(2 * PI * k / span) + 0.08 * cos(4 * PI * k / span)
                        sinc * w
                    }
                    phase[j] = v
                    sum += v
                }
                // Tap j multiplies input i - j; store reversed so the inner loop walks forward.
                for (j in 0 until taps) out[p * taps + (taps - 1 - j)] = (phase[j] / sum).toFloat()
            }
            return out
        }
    }
}
