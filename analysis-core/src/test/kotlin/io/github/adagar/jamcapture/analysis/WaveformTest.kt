package io.github.adagar.jamcapture.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformTest {
    private val rate = 1_000 // one sample per ms keeps the arithmetic readable

    private fun constant(value: Short, n: Int) = ShortArray(n) { value }

    @Test
    fun columnsTakeThePeakAndRmsOfTheirSamples() {
        val acc = WaveformAccumulator(fromMs = 0, toMs = 4, columns = 2)
        acc.push(shortArrayOf(16384, -16384, 0, -32768), 4, startUs = 0, sampleRate = rate)
        val w = acc.build()
        assertEquals(0.5f, w.peak[0], 1e-6f)
        assertEquals(1f, w.peak[1], 1e-6f)
        assertEquals(0.5f, w.rms[0], 1e-6f)
        assertEquals(Math.sqrt(0.5).toFloat(), w.rms[1], 1e-6f)
    }

    @Test
    fun samplesOutsideTheWindowAreIgnored() {
        val acc = WaveformAccumulator(fromMs = 100, toMs = 200, columns = 10)
        acc.push(constant(32767, 100), 100, startUs = 0, sampleRate = rate) // 0..100 ms, before
        assertFalse(acc.complete)
        acc.push(constant(8192, 50), 50, startUs = 100_000, sampleRate = rate) // 100..150 ms
        acc.push(constant(32767, 100), 100, startUs = 150_000, sampleRate = rate) // runs past 200
        assertTrue(acc.complete)
        val w = acc.build()
        assertEquals(0.25f, w.peak[0], 1e-4f)
        assertEquals(0.25f, w.peak[4], 1e-4f)
        assertEquals(32767 / 32768f, w.peak[5], 1e-4f)
        assertEquals(32767 / 32768f, w.peak[9], 1e-4f)
    }

    @Test
    fun columnsNoAudioReachedAreZero() {
        val acc = WaveformAccumulator(fromMs = 0, toMs = 10, columns = 10)
        acc.push(constant(32767, 3), 3, startUs = 0, sampleRate = rate)
        val w = acc.build()
        assertTrue(w.peak[2] > 0f)
        assertEquals(0f, w.peak[5])
        assertEquals(0f, w.rms[5])
        assertFalse(acc.complete)
    }

    @Test
    fun aChunkEndingExactlyAtTheWindowsEndCompletesIt() {
        val acc = WaveformAccumulator(fromMs = 0, toMs = 10, columns = 5)
        acc.push(constant(100, 10), 10, startUs = 0, sampleRate = rate)
        assertTrue(acc.complete)
    }

    @Test
    fun timeOfColumns() {
        val w = WaveformAccumulator(fromMs = 1_000, toMs = 3_000, columns = 4).build()
        assertEquals(1_000, w.timeOf(0))
        assertEquals(1_500, w.timeOf(1))
        assertEquals(3_000, w.timeOf(4))
    }
}
