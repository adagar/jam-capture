package io.github.adagar.jamcapture.recording

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** One reading of the input level, in dB relative to full scale (0 dBFS is the loudest possible). */
data class LevelReading(
    val rmsDbfs: Float,
    val peakDbfs: Float,
    /** True if any sample hit the ceiling in the last [LevelMeter] clip-hold period. */
    val clipping: Boolean,
) {
    companion object {
        val SILENT = LevelReading(LevelMeter.FLOOR_DB, LevelMeter.FLOOR_DB, clipping = false)
    }
}

/**
 * Turns a stream of 16-bit PCM samples into level readings, one per [windowMs].
 * The clipping flag stays on for [clipHoldMs] so a brief overload is still visible.
 */
class LevelMeter(
    sampleRate: Int,
    windowMs: Int = 50,
    clipHoldMs: Int = 2000,
) {
    private val windowSamples = max(1, sampleRate * windowMs / 1000)
    private val clipHoldSamples = sampleRate.toLong() * clipHoldMs / 1000

    private var sumSquares = 0.0
    private var peak = 0
    private var count = 0
    private var samplesSinceClip = Long.MAX_VALUE / 2

    /** Feeds [length] samples. Returns the latest completed reading, or null if no window completed. */
    fun process(samples: ShortArray, length: Int = samples.size): LevelReading? {
        var latest: LevelReading? = null
        for (i in 0 until length) {
            val s = samples[i].toInt()
            val a = abs(s)
            if (a >= CLIP_LEVEL) samplesSinceClip = 0 else samplesSinceClip++
            sumSquares += s.toDouble() * s
            if (a > peak) peak = a
            count++
            if (count >= windowSamples) {
                latest = LevelReading(
                    rmsDbfs = toDbfs(sqrt(sumSquares / count)),
                    peakDbfs = toDbfs(peak.toDouble()),
                    clipping = samplesSinceClip < clipHoldSamples,
                )
                sumSquares = 0.0
                peak = 0
                count = 0
            }
        }
        return latest
    }

    companion object {
        /** Samples at or above this magnitude count as clipped (just under the 16-bit ceiling). */
        const val CLIP_LEVEL = 32_600
        const val FLOOR_DB = -90f

        fun toDbfs(amplitude: Double): Float =
            if (amplitude <= 0.0) FLOOR_DB
            else max(FLOOR_DB, (20.0 * log10(amplitude / 32768.0)).toFloat())

        /** Maps a dBFS value to 0..1 for a meter that shows -60 dB to 0 dB. */
        fun meterFraction(dbfs: Float, rangeDb: Float = 60f): Float =
            ((dbfs + rangeDb) / rangeDb).coerceIn(0f, 1f)
    }
}
