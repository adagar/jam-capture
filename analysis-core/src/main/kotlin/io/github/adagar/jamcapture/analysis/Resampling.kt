package io.github.adagar.jamcapture.analysis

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
 * Rational-ratio polyphase resampler from [inputRate] to [outputRate] with an anti-aliasing
 * low-pass below the output Nyquist frequency (TODO: implemented by the resampler agent).
 */
class Resampler(val inputRate: Int, val outputRate: Int) : SampleRateConverter {
    init {
        require(inputRate > 0 && outputRate > 0) { "rates must be positive" }
    }

    override fun process(input: ShortArray, length: Int): FloatArray {
        throw UnsupportedOperationException("Resampler $inputRate -> $outputRate not implemented yet")
    }
}
