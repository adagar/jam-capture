package io.github.adagar.jamcapture.analysis

import io.github.adagar.jamcapture.analysis.SegmentKind.FRAGMENT
import io.github.adagar.jamcapture.analysis.SegmentKind.SONG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SegmenterTest {
    private val defaults = SegmenterSettings.DEFAULT

    /** How far a suggested edge may sit from the true edge: the padding plus the smoothing blur. */
    private fun tolerance(s: SegmenterSettings = defaults) = ((s.padSec + s.smoothingSec) * 1000).toLong()

    /** Scenario tests run on several random draws so they don't hinge on one lucky seed. */
    private fun forSeeds(block: (seed: Long) -> Unit) {
        for (seed in 1L..10L) {
            try {
                block(seed)
            } catch (e: AssertionError) {
                throw AssertionError("seed $seed: ${e.message}", e)
            }
        }
    }

    private fun run(j: Jam, settings: SegmenterSettings = defaults, totalMs: Long = j.totalMs): SegmentationResult =
        Segmenter.segment(j.frames, settings, totalMs).also { assertValid(it, j.frames.size, totalMs) }

    /** Invariants every result must satisfy. */
    private fun assertValid(r: SegmentationResult, frameCount: Int, totalMs: Long) {
        assertEquals("one score per frame", frameCount, r.score.size)
        r.score.forEach { assertTrue("score $it outside 0..1", it in 0f..1f) }
        var prevEnd = 0L
        for (s in r.segments) {
            assertTrue("segment $s starts before the previous one ends ($prevEnd)", s.startMs >= prevEnd)
            assertTrue("segment $s is empty", s.endMs > s.startMs)
            assertTrue("segment $s outside the recording (0..$totalMs)", s.startMs >= 0 && s.endMs <= totalMs)
            prevEnd = s.endMs
        }
    }

    private fun assertNear(message: String, expectedMs: Long, actualMs: Long, toleranceMs: Long) {
        assertTrue("$message: expected ${expectedMs}ms ± $toleranceMs, was ${actualMs}ms", abs(expectedMs - actualMs) <= toleranceMs)
    }

    /** The segment covers the whole true range and its edges are within [tolerance] of it. */
    private fun assertMatches(truth: LongRange, seg: Segment, settings: SegmenterSettings = defaults) {
        assertTrue("$seg cuts off the start of $truth", seg.startMs <= truth.startMs)
        assertTrue("$seg cuts off the end of $truth", seg.endMs >= truth.endMs)
        assertNear("start of $truth", truth.startMs, seg.startMs, tolerance(settings))
        assertNear("end of $truth", truth.endMs, seg.endMs, tolerance(settings))
    }

    // --- Realistic sessions ---

    @Test
    fun `three songs separated by talking are three songs`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(20); song(180); talk(45); song(240); talk(30); song(150); talk(60) }
            val r = run(j)
            assertEquals(3, r.segments.size)
            assertEquals(listOf(SONG, SONG, SONG), r.segments.map { it.kind })
            j.played.zip(r.segments).forEach { (truth, seg) -> assertMatches(truth, seg) }
        }
    }

    @Test
    fun `a short pause inside a song does not split it`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(90); silence(4); song(90); talk(30) }
            val r = run(j)
            assertEquals(1, r.segments.size)
            val seg = r.segments.single()
            assertEquals(SONG, seg.kind)
            assertNear("start", j.played.first().startMs, seg.startMs, tolerance())
            assertNear("end", j.played.last().endMs, seg.endMs, tolerance())
        }
    }

    @Test
    fun `a long silent gap splits two songs`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(90); silence(40); song(90); talk(30) }
            val r = run(j)
            assertEquals(listOf(SONG, SONG), r.segments.map { it.kind })
            j.played.zip(r.segments).forEach { (truth, seg) -> assertMatches(truth, seg) }
        }
    }

    @Test
    fun `a long talking gap splits two songs`() {
        forSeeds { seed ->
            val j = jam(seed) { song(90); talk(40); song(90) }
            val r = run(j)
            assertEquals(listOf(SONG, SONG), r.segments.map { it.kind })
            j.played.zip(r.segments).forEach { (truth, seg) -> assertMatches(truth, seg) }
        }
    }

    @Test
    fun `rehearsing a part between songs gives fragments, not songs`() {
        forSeeds { seed ->
            val j = jam(seed) {
                song(150); talk(30)
                rehearse(25); talk(20)
                rehearse(35); talk(25)
                rehearse(40); talk(30)
                song(180)
            }
            val r = run(j)
            assertEquals(listOf(SONG, FRAGMENT, FRAGMENT, FRAGMENT, SONG), r.segments.map { it.kind })
            j.played.zip(r.segments).forEach { (truth, seg) -> assertMatches(truth, seg) }
        }
    }

    @Test
    fun `tuning between songs does not become a song`() {
        forSeeds { seed ->
            val j = jam(seed) { song(150); tuning(40); talk(20); tuning(30); song(150); tuning(25) }
            val r = run(j)
            assertEquals(listOf(SONG, SONG), r.segments.map { it.kind })
            // The songs don't swallow the tuning next to them either.
            j.played.zip(r.segments).forEach { (truth, seg) -> assertMatches(truth, seg) }
        }
    }

    @Test
    fun `tuning in a session with real silence still does not become a song`() {
        // A long silent break pulls the 10th loudness percentile down to -70 dB;
        // that must not make medium-quiet tuning look loud.
        val j = jam { silence(300); song(150); tuning(60); talk(20); song(150); silence(300) }
        val r = run(j)
        assertEquals(listOf(SONG, SONG), r.segments.map { it.kind })
        j.played.zip(r.segments).forEach { (truth, seg) -> assertMatches(truth, seg) }
    }

    @Test
    fun `a segue from one song straight into the next is one long song`() {
        // Expected behavior: with no gap there's nothing to split on; the user splits it by hand.
        val j = jam { talk(30); song(200); song(180); talk(30) }
        val r = run(j)
        val seg = r.segments.single()
        assertEquals(SONG, seg.kind)
        assertNear("start", j.played.first().startMs, seg.startMs, tolerance())
        assertNear("end", j.played.last().endMs, seg.endMs, tolerance())
    }

    @Test
    fun `a soft passage inside a song keeps the song whole`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(60); weakPlaying(30); song(60); talk(30) }
            val seg = run(j).segments.single()
            assertEquals(SONG, seg.kind)
            assertNear("end", j.played.last().endMs, seg.endMs, tolerance())
        }
    }

    @Test
    fun `whole recording is one song`() {
        forSeeds { seed ->
            val j = jam(seed) { song(600) }
            val r = run(j)
            assertEquals(listOf(Segment(0, j.totalMs, SONG)), r.segments)
        }
    }

    @Test
    fun `all silence finds nothing`() {
        forSeeds { seed ->
            val j = jam(seed) { silence(600) }
            val r = run(j)
            assertTrue(r.segments.isEmpty())
            r.score.forEach { assertTrue(it < 0.05f) }
        }
    }

    @Test
    fun `all talking finds nothing`() {
        assertTrue(run(jam { talk(600) }).segments.isEmpty())
    }

    @Test
    fun `empty input gives no segments and no score`() {
        val r = Segmenter.segment(emptyList())
        assertTrue(r.segments.isEmpty())
        assertEquals(0, r.score.size)
    }

    // --- Edges of the recording ---

    @Test
    fun `song at the very start begins at zero`() {
        forSeeds { seed ->
            val j = jam(seed) { song(120); talk(60) }
            val seg = run(j).segments.single()
            assertEquals(0L, seg.startMs)
            assertMatches(j.played.single(), seg)
        }
    }

    @Test
    fun `song at the very end ends at the end of the recording`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(60); song(120) }
            val seg = run(j).segments.single()
            assertEquals(j.totalMs, seg.endMs)
            assertMatches(j.played.single(), seg)
        }
    }

    @Test
    fun `recording shorter than the frames clamps segment ends`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(120) }
            val total = j.totalMs - 300 // the last frame is partial
            val seg = run(j, totalMs = total).segments.single()
            assertEquals(total, seg.endMs)
        }
    }

    @Test
    fun `segments wholly past the recording's end are dropped`() {
        forSeeds { seed ->
            val j = jam(seed) { song(100); talk(60); song(100) }
            val total = j.played[1].startMs - 20_000 // the second song's frames are beyond the recording
            val r = run(j, totalMs = total)
            assertEquals(1, r.segments.size)
        }
    }

    // --- Sliders ---

    @Test
    fun `raising min song length turns a short song into a fragment`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(90); talk(30) }
            assertEquals(SONG, run(j).segments.single().kind)
            assertEquals(FRAGMENT, run(j, defaults.copy(minSongSec = 120f)).segments.single().kind)
        }
    }

    @Test
    fun `blips are dropped entirely`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); rehearse(1.5); talk(30) }
            assertTrue(run(j).segments.isEmpty())
        }
    }

    @Test
    fun `raising min gap merges two songs`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(100); talk(15); song(100); talk(30) }
            assertEquals(listOf(SONG, SONG), run(j).segments.map { it.kind })
            val merged = run(j, defaults.copy(minGapSec = 25f)).segments.single()
            assertEquals(SONG, merged.kind)
            assertNear("start", j.played[0].startMs, merged.startMs, tolerance())
            assertNear("end", j.played[1].endMs, merged.endMs, tolerance())
        }
    }

    @Test
    fun `raising the threshold removes a weak section and keeps strong songs`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(100); talk(30); weakPlaying(100); talk(30); song(100); talk(30) }
            val low = run(j, defaults.copy(threshold = 0.2f))
            assertEquals(3, low.songs.size)
            val high = run(j, defaults.copy(threshold = 0.6f))
            assertEquals(2, high.songs.size)
            assertTrue(high.segments.none { it.startMs < j.played[1].endMs && it.endMs > j.played[1].startMs })
        }
    }

    @Test
    fun `raising the threshold never grows a segment`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(100); talk(30) }
            val low = run(j, defaults.copy(threshold = 0.1f)).segments.single()
            val high = run(j, defaults.copy(threshold = 0.6f)).segments.single()
            assertTrue(high.startMs >= low.startMs && high.endMs <= low.endMs)
            assertTrue(high.durationMs < low.durationMs)
        }
    }

    @Test
    fun `padding widens both edges`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(100); talk(30) }
            val none = run(j, defaults.copy(padSec = 0f)).segments.single()
            val five = run(j, defaults.copy(padSec = 5f)).segments.single()
            assertEquals(none.startMs - 5000, five.startMs)
            assertEquals(none.endMs + 5000, five.endMs)
        }
    }

    @Test
    fun `padding clamps at zero and at the end of the recording`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(3); song(100); talk(20); song(100); talk(3) }
            val r = run(j, defaults.copy(padSec = 10f))
            assertEquals(0L, r.segments.first().startMs)
            assertEquals(j.totalMs, r.segments.last().endMs)
        }
    }

    @Test
    fun `padding never makes neighbors overlap - they meet in the middle of the gap`() {
        forSeeds { seed ->
            val j = jam(seed) { talk(30); song(100); talk(12); song(100); talk(30) }
            val unpadded = run(j, defaults.copy(padSec = 0f)).segments
            assertEquals(2, unpadded.size)
            val r = run(j, defaults.copy(padSec = 10f)).segments
            assertEquals(2, r.size)
            val middle = (unpadded[0].endMs + unpadded[1].startMs) / 2
            assertEquals(middle, r[0].endMs)
            assertEquals(middle, r[1].startMs)
            assertEquals(unpadded[0].startMs - 10_000, r[0].startMs)
            assertEquals(unpadded[1].endMs + 10_000, r[1].endMs)
        }
    }

    @Test
    fun `every slider combination gives a valid result`() {
        val j = jam {
            talk(20); song(180); tuning(30); talk(40); rehearse(25); talk(15); song(90)
            silence(10); song(60); talk(5); weakPlaying(40); talk(30); song(240); tuning(10)
        }
        for (threshold in listOf(0.05f, 0.3f, 0.9f)) {
            for (gap in listOf(2f, 10f, 30f)) {
                for (minSong in listOf(20f, 75f, 300f)) {
                    for (pad in listOf(0f, 2f, 10f)) {
                        run(j, SegmenterSettings(threshold, gap, minSong, pad))
                        run(j, SegmenterSettings(threshold, gap, minSong, pad), totalMs = j.totalMs - 250)
                    }
                }
            }
        }
    }

    // --- The score ---

    @Test
    fun `score separates songs from everything else`() {
        forSeeds { seed ->
            val j = jam(seed) { song(60); talk(60); tuning(60); silence(60); song(60) }
            val score = run(j).score
            fun mean(fromSec: Int, toSec: Int) = score.slice(fromSec * 2 + 6 until toSec * 2 - 6).average()
            assertTrue("song", mean(0, 60) > 0.6)
            assertTrue("talk", mean(60, 120) < 0.1)
            assertTrue("tuning", mean(120, 180) < 0.3)
            assertTrue("silence", mean(180, 240) < 0.05)
        }
    }

    @Test
    fun `raw score is monotonic in music, speech and loudness`() {
        // A background of songs and talk sets the loudness scale; frame 0 is the one under test.
        fun rawFor(db: Float, music: Float, speech: Float): Float {
            val probe = FrameFeatures(0, db, music, speech)
            val background = jam { song(60); talk(60) }.frames.drop(1)
            return Segmenter.rawScores(listOf(probe) + background)[0]
        }
        val base = rawFor(-25f, 0.6f, 0.2f)
        assertTrue(rawFor(-25f, 0.8f, 0.2f) > base)
        assertTrue(rawFor(-25f, 0.6f, 0.4f) < base)
        assertTrue(rawFor(-18f, 0.6f, 0.2f) > base)
    }

    @Test
    fun `score is a centered moving average`() {
        // One loud musical frame in a sea of silence spreads symmetrically (± one frame) over the window.
        val frames = List(60) { FrameFeatures(it * 500L, -70f, 0f, 0f) }.toMutableList()
        frames[30] = FrameFeatures(15_000, -10f, 1f, 0f)
        val score = Segmenter.segment(frames, defaults.copy(smoothingSec = 1.5f)).score // 3 frames
        assertEquals(1f / 3, score[29], 1e-6f)
        assertEquals(1f / 3, score[30], 1e-6f)
        assertEquals(1f / 3, score[31], 1e-6f)
        assertEquals(0f, score[28], 0f)
        assertEquals(0f, score[32], 0f)
    }

    @Test
    fun `odd inputs do not break it`() {
        val frames = listOf(
            FrameFeatures(0, Float.NaN, Float.NaN, Float.NaN),
            FrameFeatures(500, Float.NEGATIVE_INFINITY, 2f, -1f),
            FrameFeatures(1000, 10f, 0.9f, 0f),
        )
        val r = Segmenter.segment(frames)
        assertEquals(3, r.score.size)
        r.score.forEach { assertTrue(it in 0f..1f) }
    }

    // --- Speed ---

    @Test
    fun `one hour segments fast enough for slider dragging`() {
        val j = jam {
            repeat(12) { talk(60); song(200); tuning(25); rehearse(15) } // 12 x 5 min
        }
        assertTrue(j.frames.size >= 7200)
        repeat(20) { Segmenter.segment(j.frames) } // warm up the JIT
        val runs = 20
        val start = System.nanoTime()
        repeat(runs) { i -> Segmenter.segment(j.frames, defaults.copy(threshold = 0.2f + i * 0.02f)) }
        val perRunMs = (System.nanoTime() - start) / 1e6 / runs
        println("Segmenter: ${j.frames.size} frames in %.2f ms per run".format(perRunMs))
        assertTrue("took $perRunMs ms per run", perRunMs < 500)
    }
}
