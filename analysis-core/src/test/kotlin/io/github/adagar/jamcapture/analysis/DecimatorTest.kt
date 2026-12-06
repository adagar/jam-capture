package io.github.adagar.jamcapture.analysis

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class DecimatorTest {
    private fun sine(hz: Double, amplitude: Double, samples: Int, rate: Int = 48_000) =
        ShortArray(samples) { (amplitude * 32767 * sin(2 * PI * hz * it / rate)).roundToInt().toShort() }

    private fun rms(x: FloatArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += x[i].toDouble() * x[i]
        return sqrt(sum / (to - from))
    }

    /** Gain in dB of a sine at [hz], measured after the filter has settled. */
    private fun gainDb(hz: Double): Double {
        val out = Decimator().process(sine(hz, 0.5, 48_000))
        val measured = rms(out, 100, out.size - 100)
        val expected = 0.5 * 32767 / 32768 / sqrt(2.0)
        return 20 * log10(measured / expected)
    }

    @Test
    fun `DC passes with unity gain`() {
        val out = Decimator().process(ShortArray(4800) { 16384 })
        for (i in 30 until out.size) assertEquals("sample $i", 0.5f, out[i], 1e-3f)
    }

    @Test
    fun `1 kHz passes within half a dB`() {
        val g = gainDb(1_000.0)
        assertTrue("1 kHz gain $g dB", g > -0.5 && g < 0.5)
    }

    @Test
    fun `5 kHz passes within one dB`() {
        val g = gainDb(5_000.0)
        assertTrue("5 kHz gain $g dB", g > -1.0 && g < 1.0)
    }

    @Test
    fun `12 kHz is attenuated by more than 40 dB`() {
        val g = gainDb(12_000.0)
        assertTrue("12 kHz gain $g dB", g < -40)
    }

    @Test
    fun `20 kHz is attenuated by more than 40 dB`() {
        val g = gainDb(20_000.0)
        assertTrue("20 kHz gain $g dB", g < -40)
    }

    @Test
    fun `output length is a third of the input`() {
        for (n in listOf(0, 1, 2, 3, 4, 5, 6, 100, 48_000, 48_001)) {
            val out = Decimator().process(ShortArray(n))
            assertTrue("n=$n gave ${out.size}", out.size >= n / 3 && out.size <= n / 3 + 1)
        }
        // Over many calls too, including empty and one-sample chunks.
        val d = Decimator()
        var total = 0
        var outputs = 0
        for (len in listOf(1, 1, 0, 5, 7, 2, 1000, 1)) {
            outputs += d.process(ShortArray(len)).size
            total += len
        }
        assertTrue("$total in, $outputs out", outputs >= total / 3 && outputs <= total / 3 + 1)
    }

    @Test
    fun `chunked processing equals one call exactly`() {
        val rnd = Random(7)
        val input = ShortArray(100_000) { (rnd.nextGaussian() * 8000).toInt().coerceIn(-32768, 32767).toShort() }
        val whole = Decimator().process(input)

        val d = Decimator()
        val parts = ArrayList<FloatArray>()
        var pos = 0
        while (pos < input.size) {
            val len = minOf(rnd.nextInt(5000), input.size - pos) // includes 0 and lengths below the filter size
            parts += d.process(input.copyOfRange(pos, pos + len))
            pos += len
        }
        val chunked = FloatArray(parts.sumOf { it.size }).also { out ->
            var o = 0
            for (p in parts) { p.copyInto(out, o); o += p.size }
        }
        assertArrayEquals(whole, chunked, 0f)
    }

    @Test
    fun `only the first length samples are used`() {
        val input = ShortArray(3000) { if (it < 1000) 1000 else 30000 }
        val a = Decimator().process(input, 1000)
        val b = Decimator().process(input.copyOf(1000))
        assertArrayEquals(b, a, 0f)
    }

    @Test
    fun `full scale stays within -1 to 1 roughly`() {
        val out = Decimator().process(sine(1_000.0, 1.0, 48_000))
        out.forEach { assertTrue(it in -1.01f..1.01f) }
    }
}
