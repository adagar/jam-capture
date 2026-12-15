package io.github.adagar.jamcapture.analysis

import io.github.adagar.jamcapture.analysis.SegmentKind.FRAGMENT
import io.github.adagar.jamcapture.analysis.SegmentKind.SONG
import io.github.adagar.jamcapture.analysis.SliceEdits.AddKind
import io.github.adagar.jamcapture.analysis.SliceEdits.Edge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SliceEditsTest {
    private val total = 600_000L

    private fun song(start: Long, end: Long) = Segment(start, end, SONG)
    private fun bit(start: Long, end: Long) = Segment(start, end, FRAGMENT)

    /** Song 0:10–1:00, bit 1:30–1:40, song 2:00–4:00. */
    private val slices = listOf(song(10_000, 60_000), bit(90_000, 100_000), song(120_000, 240_000))

    private fun assertValid(s: List<Segment>) {
        var prevEnd = 0L
        for (slice in s) {
            assertTrue("$slice starts before $prevEnd", slice.startMs >= prevEnd)
            assertTrue("$slice shorter than 1 s", slice.durationMs >= SliceEdits.MIN_SLICE_MS)
            assertTrue("$slice outside the recording", slice.endMs <= total)
            prevEnd = slice.endMs
        }
    }

    @Test
    fun indexAtIsHalfOpen() {
        assertEquals(0, SliceEdits.indexAt(slices, 10_000))
        assertEquals(-1, SliceEdits.indexAt(slices, 60_000))
        assertEquals(1, SliceEdits.indexAt(slices, 99_999))
        assertEquals(-1, SliceEdits.indexAt(slices, 5_000))
    }

    @Test
    fun numbersCountEachKindSeparately() {
        assertEquals(1, SliceEdits.numberOf(slices, 0))
        assertEquals(1, SliceEdits.numberOf(slices, 1))
        assertEquals(2, SliceEdits.numberOf(slices, 2))
    }

    @Test
    fun movingAnEdgeFreely() {
        val move = SliceEdits.moveEdge(slices, 0, Edge.END, 70_000, total)
        assertEquals(song(10_000, 70_000), move.slices[0])
        assertEquals(70_000, move.edgeMs)
        assertFalse(move.limited)
    }

    @Test
    fun anEdgeStopsAtItsNeighbourAndTheRecordingsEnds() {
        val intoNext = SliceEdits.moveEdge(slices, 0, Edge.END, 95_000, total)
        assertEquals(90_000, intoNext.edgeMs)
        assertTrue(intoNext.limited)
        assertEquals(0L, SliceEdits.moveEdge(slices, 0, Edge.START, -5_000, total).edgeMs)
        assertEquals(total, SliceEdits.moveEdge(slices, 2, Edge.END, total + 1, total).edgeMs)
        assertEquals(100_000, SliceEdits.moveEdge(slices, 2, Edge.START, 50_000, total).edgeMs)
    }

    @Test
    fun anEdgeKeepsTheSliceAtLeastASecondLong() {
        assertEquals(59_000, SliceEdits.moveEdge(slices, 0, Edge.START, 59_500, total).edgeMs)
        assertEquals(11_000, SliceEdits.moveEdge(slices, 0, Edge.END, 0, total).edgeMs)
    }

    @Test
    fun splitKeepsTheKindAndNeedsASecondEachSide() {
        val edit = SliceEdits.split(slices, 150_000)!!
        assertEquals(listOf(song(120_000, 150_000), song(150_000, 240_000)), edit.slices.subList(2, 4))
        assertEquals(2, edit.selected)
        assertNull(SliceEdits.split(slices, 120_500))
        assertNull(SliceEdits.split(slices, 239_500))
        assertNull(SliceEdits.split(slices, 70_000)) // in a gap
        assertEquals(FRAGMENT, SliceEdits.split(slices, 95_000)!!.slices[1].kind)
    }

    @Test
    fun mergeJoinsTheGapIntoOneSong() {
        val edit = SliceEdits.merge(slices, 0)!!
        assertEquals(listOf(song(10_000, 100_000), song(120_000, 240_000)), edit.slices)
        assertEquals(0, edit.selected)
        assertNull(SliceEdits.merge(slices, 2))
        assertNull(SliceEdits.merge(slices, -1))
    }

    @Test
    fun addInABitMakesItASong() {
        val added = SliceEdits.add(slices, 95_000, total)!!
        assertEquals(AddKind.PROMOTED, added.kind)
        assertEquals(song(90_000, 100_000), added.edit.slices[1])
        assertEquals(1, added.edit.selected)
    }

    @Test
    fun addInASongDoesNothing() {
        assertNull(SliceEdits.add(slices, 30_000, total))
    }

    @Test
    fun addInAGapMakesAThirtySecondSongCutToFit() {
        val wide = SliceEdits.add(slices, 300_000, total)!!
        assertEquals(AddKind.ADDED, wide.kind)
        assertEquals(song(300_000, 330_000), wide.edit.slices[3])
        assertEquals(3, wide.edit.selected)

        val tight = SliceEdits.add(slices, 70_000, total)!!
        assertEquals(song(70_000, 90_000), tight.edit.slices[1])
        assertEquals(1, tight.edit.selected)

        val atTheStart = SliceEdits.add(slices, 0, total)!!
        assertEquals(song(0, 10_000), atTheStart.edit.slices[0])
    }

    @Test
    fun addRightBeforeTheNextSliceStartsEarlier() {
        val added = SliceEdits.add(slices, 89_700, total)!!
        assertEquals(song(89_000, 90_000), added.edit.slices[1])
    }

    @Test
    fun addInAGapUnderASecondDoesNothing() {
        val touching = listOf(song(0, 10_000), song(10_500, 20_000))
        assertNull(SliceEdits.add(touching, 10_200, total))
        assertNull(SliceEdits.add(slices, total, total))
    }

    @Test
    fun deleteSelectsTheNextSlice() {
        val edit = SliceEdits.delete(slices, 1)!!
        assertEquals(listOf(slices[0], slices[2]), edit.slices)
        assertEquals(1, edit.selected)
        assertEquals(1, SliceEdits.delete(slices, 2)!!.selected)
        assertEquals(-1, SliceEdits.delete(listOf(song(0, 5_000)), 0)!!.selected)
        assertNull(SliceEdits.delete(slices, 3))
    }

    @Test
    fun normalizeSortsClampsAndTrims() {
        val messy = listOf(song(500_000, 700_000), song(50_000, 80_000), bit(10_000, 60_000), song(-100, 500))
        assertEquals(
            listOf(bit(10_000, 60_000), song(60_000, 80_000), song(500_000, total)),
            SliceEdits.normalize(messy, total),
        )
    }

    @Test
    fun randomEditsKeepTheRules() {
        val random = Random(42)
        var s = slices
        repeat(5_000) {
            val at = random.nextLong(-1_000, total + 1_000)
            val index = if (s.isEmpty()) -1 else random.nextInt(s.size)
            s = when (random.nextInt(6)) {
                0 -> if (index >= 0) SliceEdits.moveEdge(s, index, Edge.START, at, total).slices else s
                1 -> if (index >= 0) SliceEdits.moveEdge(s, index, Edge.END, at, total).slices else s
                2 -> SliceEdits.split(s, at)?.slices ?: s
                3 -> SliceEdits.merge(s, index)?.slices ?: s
                4 -> SliceEdits.add(s, at, total)?.edit?.slices ?: s
                else -> if (s.size > 3) SliceEdits.delete(s, index)?.slices ?: s else s
            }
            assertValid(s)
        }
    }
}
