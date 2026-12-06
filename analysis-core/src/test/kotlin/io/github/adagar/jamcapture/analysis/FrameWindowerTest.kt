package io.github.adagar.jamcapture.analysis

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class FrameWindowerTest {
    private class Frame(val index: Int, val window: FloatArray, val rmsDb: Float)

    /** Runs [samples] through a windower in the given chunk sizes (one push by default) and collects every frame. */
    private fun frames(samples: FloatArray, chunks: List<Int> = listOf(samples.size)): List<Frame> {
        val out = ArrayList<Frame>()
        val w = FrameWindower { i, window, db -> out += Frame(i, window, db) }
        var pos = 0
        for (len in chunks) {
            w.push(samples.copyOfRange(pos, pos + len))
            pos += len
        }
        check(pos == samples.size)
        w.finish()
        return out
    }

    @Test
    fun `frame count is ceil of samples over frame size`() {
        for (n in listOf(0, 1, 7_999, 8_000, 8_001, 16_000, 40_003)) {
            val f = frames(FloatArray(n))
            assertEquals("n=$n", (n + 7_999) / 8_000, f.size)
            assertEquals((0 until f.size).toList(), f.map { it.index })
            f.forEach { assertEquals(AnalysisConstants.MODEL_WINDOW_SAMPLES, it.window.size) }
        }
    }

    @Test
    fun `a frame is emitted as soon as its window is complete`() {
        val seen = ArrayList<Int>()
        val w = FrameWindower { i, _, _ -> seen += i }
        w.push(FloatArray(11_799)) // frame 0's window is [-3800, 11800)
        assertEquals(emptyList<Int>(), seen)
        w.push(FloatArray(1))
        assertEquals(listOf(0), seen)
        w.push(FloatArray(8_000))
        assertEquals(listOf(0, 1), seen)
        w.finish() // 20800 samples: 3 frames
        assertEquals(listOf(0, 1, 2), seen)
    }

    @Test
    fun `an impulse lands at the expected place in each window that covers it`() {
        val samples = FloatArray(30_000).also { it[10_000] = 1f }
        val f = frames(samples)
        // Frame i's window starts at i * 8000 - 3800.
        assertEquals(1f, f[0].window[13_800])
        assertEquals(1f, f[1].window[5_800])
        assertEquals(1, f[0].window.count { it != 0f })
        assertEquals(1, f[1].window.count { it != 0f })
        assertEquals(0, f[2].window.count { it != 0f })
    }

    @Test
    fun `windows are zero padded before the start and after the end`() {
        val f = frames(FloatArray(40_000) { 1f })
        val first = f.first().window
        for (i in 0 until 3_800) assertEquals(0f, first[i])
        for (i in 3_800 until 15_600) assertEquals(1f, first[i])
        val last = f.last().window // frame 4: [28200, 43800)
        assertEquals(4, f.last().index)
        for (i in 0 until 11_800) assertEquals(1f, last[i])
        for (i in 11_800 until 15_600) assertEquals(0f, last[i])
    }

    @Test
    fun `a stream shorter than one window is padded on both sides`() {
        val f = frames(FloatArray(100) { 0.25f }).single()
        for (i in 0 until 15_600) assertEquals(if (i in 3_800 until 3_900) 0.25f else 0f, f.window[i])
    }

    @Test
    fun `rms of a constant half is about -6 dB and silence is the floor`() {
        frames(FloatArray(24_000) { 0.5f }).forEach { assertEquals(-6.02f, it.rmsDb, 0.01f) }
        frames(FloatArray(24_000)).forEach { assertEquals(-90f, it.rmsDb, 0f) }
        frames(FloatArray(8_000) { 1e-6f }).forEach { assertEquals(-90f, it.rmsDb, 0f) }
    }

    @Test
    fun `rms is over the frame's own samples only`() {
        // Frame 1 is loud, its neighbors silent: their windows overlap it but their RMS doesn't.
        val samples = FloatArray(24_000) { if (it in 8_000 until 16_000) 0.5f else 0f }
        val f = frames(samples)
        assertEquals(-90f, f[0].rmsDb, 0f)
        assertEquals(-6.02f, f[1].rmsDb, 0.01f)
        assertEquals(-90f, f[2].rmsDb, 0f)
    }

    @Test
    fun `rms of a final partial frame is over the samples it has`() {
        val f = frames(FloatArray(8_100) { 0.5f })
        assertEquals(2, f.size)
        assertEquals(-6.02f, f[1].rmsDb, 0.01f)
    }

    @Test
    fun `chunking does not change the frames`() {
        val rnd = Random(3)
        val samples = FloatArray(123_457) { rnd.nextFloat() * 2 - 1 }
        val whole = frames(samples)
        val chunks = ArrayList<Int>()
        var left = samples.size
        while (left > 0) {
            val len = minOf(left, rnd.nextInt(20_000)) // includes 0 and chunks bigger than a window
            chunks += len
            left -= len
        }
        val chunked = frames(samples, chunks)
        assertEquals(whole.size, chunked.size)
        whole.zip(chunked).forEach { (a, b) ->
            assertEquals(a.index, b.index)
            assertEquals(a.rmsDb, b.rmsDb, 0f)
            assertArrayEquals(a.window, b.window, 0f)
        }
    }

    @Test
    fun `windows are distinct arrays the caller may keep`() {
        val f = frames(FloatArray(80_000) { (it % 100) / 100f })
        val identities = f.map { System.identityHashCode(it.window) to it.window }
        for (i in f.indices) for (j in i + 1 until f.size) assertTrue(f[i].window !== f[j].window)
        // Kept windows still hold their own content after later frames were produced.
        assertEquals(10, identities.size)
        assertEquals(0f, f[0].window[0])
        assertEquals(0.5f, f[5].window[50]) // sample 36250
    }

    @Test
    fun `a long stream in small chunks works`() {
        var count = 0
        var lastIndex = -1
        val w = FrameWindower { i, _, _ -> assertEquals(lastIndex + 1, i); lastIndex = i; count++ }
        val chunk = FloatArray(1_024) { 0.1f }
        repeat(10_000) { w.push(chunk) } // ~10 minutes at 16 kHz
        w.finish()
        assertEquals((10_000 * 1_024 + 7_999) / 8_000, count)
    }
}
