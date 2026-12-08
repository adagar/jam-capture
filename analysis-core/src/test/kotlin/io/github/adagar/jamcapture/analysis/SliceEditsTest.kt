package io.github.adagar.jamcapture.analysis

import io.github.adagar.jamcapture.analysis.SegmentKind.FRAGMENT
import io.github.adagar.jamcapture.analysis.SegmentKind.SONG
import io.github.adagar.jamcapture.analysis.SliceEdits.Edge.END
import io.github.adagar.jamcapture.analysis.SliceEdits.Edge.START
import io.github.adagar.jamcapture.analysis.SliceEdits.MIN_SLICE_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SliceEditsTest {
    private val total = 600_000L
    private val songA = Segment(60_000, 180_000, SONG)
    private val bit = Segment(200_000, 210_000, FRAGMENT)
    private val songB = Segment(240_000, 400_000, SONG)
    private val slices = listOf(songA, bit, songB)

    private fun assertValid(list: List<Segment>, totalMs: Long = total) {
        var prevEnd = 0L
        for (s in list) {
            assertTrue("$s starts before the previous end $prevEnd", s.startMs >= prevEnd)
            assertTrue("$s shorter than the minimum", s.durationMs >= MIN_SLICE_MS)
            assertTrue("$s outside the recording", s.startMs >= 0 && s.endMs <= totalMs)
            prevEnd = s.endMs
        }
    }

    // region moveEdge

    @Test
    fun `moving a start into the gap before it only moves that start`() {
        val out = SliceEdits.moveEdge(slices, 2, START, 220_000, total)
        assertEquals(listOf(songA, bit, Segment(220_000, 400_000, SONG)), out)
        assertValid(out)
    }

    @Test
    fun `moving a start later trims the slice and leaves the neighbour alone`() {
        val out = SliceEdits.moveEdge(slices, 2, START, 250_000, total)
        assertEquals(listOf(songA, bit, Segment(250_000, 400_000, SONG)), out)
    }

    @Test
    fun `moving an end into the gap after it only moves that end`() {
        val out = SliceEdits.moveEdge(slices, 0, END, 195_000, total)
        assertEquals(listOf(Segment(60_000, 195_000, SONG), bit, songB), out)
    }

    @Test
    fun `the first start stops at the start of the recording`() {
        val out = SliceEdits.moveEdge(slices, 0, START, -5_000, total)
        assertEquals(Segment(0, 180_000, SONG), out[0])
    }

    @Test
    fun `the last end stops at the end of the recording`() {
        val out = SliceEdits.moveEdge(slices, 2, END, 700_000, total)
        assertEquals(Segment(240_000, total, SONG), out[2])
    }

    @Test
    fun `a slice never gets shorter than the minimum`() {
        val shortStart = SliceEdits.moveEdge(slices, 0, START, 179_000, total)
        assertEquals(Segment(180_000 - MIN_SLICE_MS, 180_000, SONG), shortStart[0])
        val shortEnd = SliceEdits.moveEdge(slices, 0, END, 0, total)
        assertEquals(Segment(60_000, 60_000 + MIN_SLICE_MS, SONG), shortEnd[0])
    }

    @Test
    fun `moving into a neighbour pushes its facing edge`() {
        val out = SliceEdits.moveEdge(slices, 2, START, 205_000, total)
        assertEquals(listOf(songA, Segment(200_000, 205_000, FRAGMENT), Segment(205_000, 400_000, SONG)), out)
        assertValid(out)

        val back = SliceEdits.moveEdge(slices, 0, END, 202_000, total)
        assertEquals(listOf(Segment(60_000, 202_000, SONG), Segment(202_000, 210_000, FRAGMENT), songB), back)
        assertValid(back)
    }

    @Test
    fun `a pushed neighbour stops at its own minimum`() {
        val out = SliceEdits.moveEdge(slices, 2, START, 100_000, total)
        assertEquals(Segment(200_000, 200_000 + MIN_SLICE_MS, FRAGMENT), out[1])
        assertEquals(Segment(200_000 + MIN_SLICE_MS, 400_000, SONG), out[2])
        assertEquals(songA, out[0])
        assertValid(out)

        val forward = SliceEdits.moveEdge(slices, 0, END, 500_000, total)
        assertEquals(Segment(60_000, 210_000 - MIN_SLICE_MS, SONG), forward[0])
        assertEquals(Segment(210_000 - MIN_SLICE_MS, 210_000, FRAGMENT), forward[1])
        assertValid(forward)
    }

    @Test
    fun `the cut point between touching halves moves both ways`() {
        val halves = SliceEdits.cut(listOf(songB), 0, 300_000)
        val later = SliceEdits.moveEdge(halves, 0, END, 320_000, total)
        assertEquals(listOf(Segment(240_000, 320_000, SONG), Segment(320_000, 400_000, SONG)), later)
        val earlier = SliceEdits.moveEdge(halves, 1, START, 280_000, total)
        assertEquals(listOf(Segment(240_000, 280_000, SONG), Segment(280_000, 400_000, SONG)), earlier)
    }

    @Test
    fun `moving away from a touching neighbour leaves a gap`() {
        val halves = SliceEdits.cut(listOf(songB), 0, 300_000)
        val out = SliceEdits.moveEdge(halves, 0, END, 290_000, total)
        assertEquals(listOf(Segment(240_000, 290_000, SONG), Segment(300_000, 400_000, SONG)), out)
    }

    @Test
    fun `no change returns the same list`() {
        assertSame(slices, SliceEdits.moveEdge(slices, 0, START, 60_000, total))
        val atZero = listOf(Segment(0, 10_000, SONG))
        assertSame(atZero, SliceEdits.moveEdge(atZero, 0, START, -1, 10_000))
    }

    @Test
    fun `a slice already shorter than the minimum can't shrink, but can grow`() {
        val tiny = listOf(Segment(10_000, 11_000, FRAGMENT))
        assertSame(tiny, SliceEdits.moveEdge(tiny, 0, START, 10_500, total))
        assertSame(tiny, SliceEdits.moveEdge(tiny, 0, END, 10_500, total))
        assertEquals(Segment(9_000, 11_000, FRAGMENT), SliceEdits.moveEdge(tiny, 0, START, 9_000, total)[0])
    }

    @Test
    fun `an end already past the recording can't grow further`() {
        val over = listOf(Segment(0, 12_000, SONG))
        assertSame(over, SliceEdits.moveEdge(over, 0, END, 20_000, 10_000))
        assertEquals(Segment(0, 9_000, SONG), SliceEdits.moveEdge(over, 0, END, 9_000, 10_000)[0])
    }

    @Test
    fun `kinds never change`() {
        val out = SliceEdits.moveEdge(slices, 1, END, 230_000, total)
        assertEquals(listOf(SONG, FRAGMENT, SONG), out.map { it.kind })
    }

    // endregion

    // region nudge

    @Test
    fun `nudges move an edge half a second per step`() {
        assertEquals(59_500L, SliceEdits.nudge(slices, 0, START, -1, total)[0].startMs)
        assertEquals(181_500L, SliceEdits.nudge(slices, 0, END, 3, total)[0].endMs)
    }

    @Test
    fun `nudges follow the same limits`() {
        val first = listOf(Segment(200, 10_000, SONG))
        assertEquals(0L, SliceEdits.nudge(first, 0, START, -1, total)[0].startMs)
    }

    // endregion

    // region cut

    @Test
    fun `cut gives two touching slices of the same kind`() {
        val out = SliceEdits.cut(slices, 2, 300_000)
        assertEquals(
            listOf(songA, bit, Segment(240_000, 300_000, SONG), Segment(300_000, 400_000, SONG)),
            out,
        )
        val bits = SliceEdits.cut(slices, 1, 205_000)
        assertEquals(listOf(FRAGMENT, FRAGMENT), bits.subList(1, 3).map { it.kind })
        assertValid(out)
    }

    @Test
    fun `cut needs the minimum on both sides`() {
        assertTrue(SliceEdits.canCut(songB, 240_000 + MIN_SLICE_MS))
        assertTrue(SliceEdits.canCut(songB, 400_000 - MIN_SLICE_MS))
        assertFalse(SliceEdits.canCut(songB, 240_000 + MIN_SLICE_MS - 1))
        assertFalse(SliceEdits.canCut(songB, 400_000 - MIN_SLICE_MS + 1))
        assertFalse(SliceEdits.canCut(songB, 100_000))
        assertSame(slices, SliceEdits.cut(slices, 2, 241_000))
    }

    @Test
    fun `the halves of a cut can be cut and moved again`() {
        var out = SliceEdits.cut(slices, 2, 300_000)
        out = SliceEdits.cut(out, 3, 350_000)
        out = SliceEdits.moveEdge(out, 3, START, 310_000, total)
        assertEquals(
            listOf(Segment(240_000, 300_000, SONG), Segment(310_000, 350_000, SONG), Segment(350_000, 400_000, SONG)),
            out.subList(2, 5),
        )
        assertValid(out)
    }

    // endregion

    // region editWindow

    @Test
    fun `the window has at least 15 s either side`() {
        assertEquals(45_000L..135_000L, SliceEdits.editWindow(Segment(60_000, 120_000, SONG), total))
    }

    @Test
    fun `a long slice gets 15 percent either side`() {
        val long = Segment(1_000_000, 1_400_000, SONG)
        assertEquals(940_000L..1_460_000L, SliceEdits.editWindow(long, 3_000_000))
    }

    @Test
    fun `the window stays inside the recording`() {
        assertEquals(0L..25_000L, SliceEdits.editWindow(Segment(5_000, 10_000, SONG), 25_000))
        assertEquals(0L..12_000L, SliceEdits.editWindow(Segment(5_000, 12_000, SONG), 10_000))
    }

    // endregion
}
