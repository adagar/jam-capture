package io.github.adagar.jamcapture.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class LevelMeterTest {
    private val rate = 48_000
    private val window = rate * 50 / 1000 // 2400 samples

    private fun sine(amplitude: Int, samples: Int, freq: Double = 440.0) =
        ShortArray(samples) { i -> (amplitude * sin(2 * PI * freq * i / rate)).roundToInt().toShort() }

    @Test
    fun `silence reads as the floor and not clipping`() {
        val r = LevelMeter(rate).process(ShortArray(window))
        assertNotNull(r)
        assertEquals(LevelMeter.FLOOR_DB, r!!.rmsDbfs, 0f)
        assertEquals(LevelMeter.FLOOR_DB, r.peakDbfs, 0f)
        assertFalse(r.clipping)
    }

    @Test
    fun `partial window returns null`() {
        assertNull(LevelMeter(rate).process(ShortArray(window - 1)))
    }

    @Test
    fun `half-scale sine is about -9 dB rms and -6 dB peak`() {
        val r = LevelMeter(rate).process(sine(16_384, window))!!
        assertEquals(-9.03f, r.rmsDbfs, 0.1f)
        assertEquals(-6.02f, r.peakDbfs, 0.1f)
        assertFalse(r.clipping)
    }

    @Test
    fun `full-scale square wave clips`() {
        val square = ShortArray(window) { i -> if ((i / 50) % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        val r = LevelMeter(rate).process(square)!!
        assertEquals(0f, r.rmsDbfs, 0.05f)
        assertTrue(r.clipping)
    }

    @Test
    fun `clip warning holds for two seconds then clears`() {
        val meter = LevelMeter(rate, clipHoldMs = 2000)
        val clipped = ShortArray(window).also { it[0] = Short.MAX_VALUE }
        assertTrue(meter.process(clipped)!!.clipping)

        val quiet = ShortArray(rate * 19 / 10 - window) // up to 1.9 s after the clip
        assertTrue(meter.process(quiet)!!.clipping)

        val more = ShortArray(rate * 3 / 10) // now 2.2 s after the clip
        assertFalse(meter.process(more)!!.clipping)
    }

    @Test
    fun `meter fraction maps -60 to 0 dB onto 0 to 1`() {
        assertEquals(0f, LevelMeter.meterFraction(-90f), 0f)
        assertEquals(0f, LevelMeter.meterFraction(-60f), 0f)
        assertEquals(0.5f, LevelMeter.meterFraction(-30f), 1e-6f)
        assertEquals(1f, LevelMeter.meterFraction(0f), 0f)
        assertEquals(1f, LevelMeter.meterFraction(3f), 0f)
    }
}
