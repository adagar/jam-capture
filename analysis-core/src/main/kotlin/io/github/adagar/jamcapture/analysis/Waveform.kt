package io.github.adagar.jamcapture.analysis

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * A waveform of `[fromMs, toMs)` in [columns] columns: each column's [peak] (largest absolute
 * sample) and [rms], both 0..1 of full scale. A column no audio reached is 0.
 */
class Waveform(
    val fromMs: Long,
    val toMs: Long,
    val peak: FloatArray,
    val rms: FloatArray,
) {
    val columns: Int get() = peak.size

    /** The time at the start of [column]. */
    fun timeOf(column: Int): Long = fromMs + (toMs - fromMs) * column / columns.coerceAtLeast(1)
}

/**
 * Builds a [Waveform] from 16-bit mono PCM pushed in time order, a chunk at a time, as a decoder
 * produces it after seeking near [fromMs]. Samples outside `[fromMs, toMs)` are ignored, so
 * chunks may start before the window and run past it.
 */
class WaveformAccumulator(
    private val fromMs: Long,
    private val toMs: Long,
    private val columns: Int,
) {
    init {
        require(toMs > fromMs) { "Empty window $fromMs..$toMs" }
        require(columns > 0) { "No columns" }
    }

    private val peak = FloatArray(columns)
    private val sumSquares = DoubleArray(columns)
    private val counts = IntArray(columns)
    private val spanUs = (toMs - fromMs) * 1000.0

    /** True once a chunk has reached [toMs]: there's no need to decode further. */
    var complete = false
        private set

    /**
     * Adds [length] samples starting at [startUs] (the chunk's presentation time) at [sampleRate].
     */
    fun push(samples: ShortArray, length: Int, startUs: Long, sampleRate: Int) {
        require(sampleRate > 0) { "Sample rate $sampleRate" }
        val usPerSample = 1_000_000.0 / sampleRate
        val fromUs = fromMs * 1000.0
        for (i in 0 until length) {
            val us = startUs + i * usPerSample
            val offset = us - fromUs
            if (offset < 0) continue
            if (offset >= spanUs) {
                complete = true
                return
            }
            val column = (offset / spanUs * columns).toInt().coerceAtMost(columns - 1)
            val v = abs(samples[i].toInt()) / 32768f
            if (v > peak[column]) peak[column] = v
            sumSquares[column] += (v * v).toDouble()
            counts[column]++
        }
        if (length > 0 && startUs + length * usPerSample - fromUs >= spanUs) complete = true
    }

    fun build(): Waveform = Waveform(
        fromMs,
        toMs,
        peak.copyOf(),
        FloatArray(columns) { c -> if (counts[c] == 0) 0f else sqrt(sumSquares[c] / counts[c]).toFloat() },
    )
}
