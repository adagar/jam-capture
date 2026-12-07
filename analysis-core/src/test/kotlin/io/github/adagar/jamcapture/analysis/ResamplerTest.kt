package io.github.adagar.jamcapture.analysis

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class ResamplerTest {
    private fun sine(hz: Double, amplitude: Double, samples: Int, rate: Int = 44_100) =
        ShortArray(samples) { (amplitude * 32767 * sin(2 * PI * hz * it / rate)).roundToInt().toShort() }

    private fun noise(samples: Int, seed: Long = 7): ShortArray {
        val rnd = Random(seed)
        return ShortArray(samples) { (rnd.nextGaussian() * 8000).toInt().coerceIn(-32768, 32767).toShort() }
    }

    private fun rms(x: FloatArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += x[i].toDouble() * x[i]
        return sqrt(sum / (to - from))
    }

    /** Gain in dB of a sine at [hz] through 44.1 kHz → 16 kHz, measured after the filter has settled. */
    private fun gainDb(hz: Double, inputRate: Int = 44_100): Double {
        val out = Resampler(inputRate, 16_000).process(sine(hz, 0.5, inputRate, inputRate))
        val measured = rms(out, 100, out.size - 100)
        val expected = 0.5 * 32767 / 32768 / sqrt(2.0)
        return 20 * log10(measured / expected)
    }

    private fun concat(parts: List<FloatArray>) = FloatArray(parts.sumOf { it.size }).also { out ->
        var o = 0
        for (p in parts) { p.copyInto(out, o); o += p.size }
    }

    @Test
    fun `DC passes with unity gain`() {
        val out = Resampler(44_100, 16_000).process(ShortArray(4410) { 16384 })
        for (i in 30 until out.size) assertEquals("sample $i", 0.5f, out[i], 1e-4f)
    }

    @Test
    fun `1 kHz keeps its amplitude within half a dB`() {
        val g = gainDb(1_000.0)
        assertTrue("1 kHz gain $g dB", g > -0.5 && g < 0.5)
    }

    @Test
    fun `5 kHz passes within half a dB`() {
        val g = gainDb(5_000.0)
        assertTrue("5 kHz gain $g dB", g > -0.5 && g < 0.5)
    }

    @Test
    fun `1 kHz keeps its frequency`() {
        val out = Resampler(44_100, 16_000).process(sine(1_000.0, 0.5, 2 * 44_100))
        // One second of output from after the filter has settled: 2000 zero crossings at 1 kHz.
        var crossings = 0
        for (i in 101 until 16_101) if ((out[i - 1] < 0) != (out[i] < 0)) crossings++
        assertTrue("$crossings crossings", abs(crossings - 2000) <= 1)
    }

    @Test
    fun `10 kHz is attenuated by at least 55 dB`() {
        val g = gainDb(10_000.0)
        assertTrue("10 kHz gain $g dB", g < -55)
    }

    @Test
    fun `8_8 kHz and up are attenuated by at least 60 dB`() {
        for (hz in listOf(8_800.0, 9_500.0, 12_000.0, 16_000.0, 20_000.0)) {
            val g = gainDb(hz)
            assertTrue("$hz Hz gain $g dB", g < -60)
        }
    }

    @Test
    fun `other input rates pass 1 kHz and stop just above the output Nyquist`() {
        for (rate in listOf(22_050, 24_000, 32_000, 88_200, 96_000)) {
            val pass = gainDb(1_000.0, rate)
            assertTrue("$rate: 1 kHz gain $pass dB", abs(pass) < 0.5)
            val stop = gainDb(9_000.0, rate)
            assertTrue("$rate: 9 kHz gain $stop dB", stop < -60)
        }
    }

    @Test
    fun `upsampling keeps a 1 kHz sine and DC`() {
        for (rate in listOf(8_000, 11_025)) {
            val g = gainDb(1_000.0, rate)
            assertTrue("$rate: 1 kHz gain $g dB", abs(g) < 0.5)
            val dc = Resampler(rate, 16_000).process(ShortArray(rate) { -16384 })
            for (i in 60 until dc.size) assertEquals("$rate: sample $i", -0.5f, dc[i], 1e-4f)
        }
    }

    @Test
    fun `output length is the input length times L over M`() {
        val rates = listOf(8_000, 11_025, 22_050, 24_000, 32_000, 44_100, 88_200, 96_000)
        for (rate in rates) {
            for (n in listOf(0, 1, 2, 3, 100, 441, 1_000, 44_100, 44_101, 100_003)) {
                val out = Resampler(rate, 16_000).process(ShortArray(n))
                val exact = n.toLong() * 16_000 / rate
                assertTrue("$rate Hz, n=$n gave ${out.size}", out.size >= exact && out.size <= exact + 1)
            }
            // Over many calls too, including empty and one-sample chunks.
            val r = Resampler(rate, 16_000)
            var total = 0L
            var outputs = 0L
            for (len in listOf(1, 1, 0, 5, 7, 2, 1000, 1, 16_384, 3, 441)) {
                outputs += r.process(ShortArray(len)).size
                total += len
            }
            val exact = total * 16_000 / rate
            assertTrue("$rate Hz: $total in, $outputs out", outputs >= exact && outputs <= exact + 1)
        }
    }

    @Test
    fun `chunked processing equals one call exactly`() {
        for (rate in listOf(44_100, 22_050, 96_000, 8_000)) {
            val rnd = Random(11)
            val input = noise(100_000)
            val whole = Resampler(rate, 16_000).process(input)

            val r = Resampler(rate, 16_000)
            val parts = ArrayList<FloatArray>()
            var pos = 0
            while (pos < input.size) {
                // Includes 0, 1 and lengths below the taps per phase, plus the odd large chunk.
                val len = when (rnd.nextInt(4)) {
                    0 -> rnd.nextInt(3)
                    1 -> rnd.nextInt(100)
                    2 -> rnd.nextInt(5000)
                    else -> rnd.nextInt(17_000)
                }.coerceAtMost(input.size - pos)
                parts += r.process(input.copyOfRange(pos, pos + len))
                pos += len
            }
            assertArrayEquals("$rate Hz", whole, concat(parts), 0f)
        }
    }

    @Test
    fun `a step lands at the documented delay`() {
        // Output n is the input at time (n - D) / 16000, D = 14 for 44.1 kHz input.
        val delay = 14
        val stepAt = 10_007 // input sample index: 3630.66... output samples
        val out = Resampler(44_100, 16_000).process(ShortArray(20_000) { if (it < stepAt) 0 else 16384 })
        // Find where the output crosses half the step (0.25), interpolating between samples.
        var crossing = Double.NaN
        for (n in 1 until out.size) {
            if (out[n - 1] < 0.25f && out[n] >= 0.25f) {
                crossing = n - 1 + (0.25 - out[n - 1]) / (out[n] - out[n - 1])
                break
            }
        }
        // The step's midpoint is halfway between input samples stepAt - 1 and stepAt.
        val expected = (stepAt - 0.5) * 16_000 / 44_100 + delay
        assertEquals(expected, crossing, 0.5)
    }

    @Test
    fun `an impulse peaks at the documented delay`() {
        for ((rate, delay) in listOf(44_100 to 14, 96_000 to 14, 22_050 to 14, 8_000 to 28)) {
            val at = rate / 10 * 3 // 0.3 s, a whole number of output samples: 4800
            val out = Resampler(rate, 16_000).process(ShortArray(rate) { if (it == at) 32000 else 0 })
            val peak = out.indices.maxByOrNull { out[it] }!!
            assertEquals("$rate Hz", 4_800 + delay, peak)
        }
    }

    @Test
    fun `converterFor picks the right converter`() {
        assertTrue(converterFor(48_000) is Decimator)
        assertTrue(converterFor(44_100) is Resampler)

        val input = noise(1000)
        val through = converterFor(16_000).process(input)
        assertArrayEquals(FloatArray(1000) { input[it] / 32768f }, through, 0f)

        for (rate in listOf(44_100, 22_050, 96_000)) {
            val c = converterFor(rate)
            assertTrue("$rate", c is Resampler)
            val out = c.process(noise(rate))
            assertTrue("$rate Hz gave ${out.size} per second", abs(out.size - 16_000) <= 1)
        }
    }

    @Test
    fun `only the first length samples are used`() {
        val input = ShortArray(3000) { if (it < 1000) 1000 else 30000 }
        val a = Resampler(44_100, 16_000).process(input, 1000)
        val b = Resampler(44_100, 16_000).process(input.copyOf(1000))
        assertArrayEquals(b, a, 0f)
    }

    @Test
    fun `empty input gives empty output`() {
        val r = Resampler(44_100, 16_000)
        assertEquals(0, r.process(ShortArray(0)).size)
        assertEquals(0, r.process(ShortArray(10), 0).size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `length beyond the input throws`() {
        Resampler(44_100, 16_000).process(ShortArray(10), 11)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative length throws`() {
        Resampler(44_100, 16_000).process(ShortArray(10), -1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non-positive rates throw`() {
        Resampler(0, 16_000)
    }

    @Test
    fun `full scale stays within -1 to 1 roughly`() {
        val out = Resampler(44_100, 16_000).process(sine(1_000.0, 1.0, 44_100))
        out.forEach { assertTrue(it in -1.01f..1.01f) }
    }
}
