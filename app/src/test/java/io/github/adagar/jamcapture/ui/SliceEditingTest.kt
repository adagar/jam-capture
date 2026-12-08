package io.github.adagar.jamcapture.ui

import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SliceEditingTest {
    private val a = Segment(0, 100_000, SegmentKind.SONG)
    private val b = Segment(150_000, 300_000, SegmentKind.SONG)
    private val bit = Segment(320_000, 330_000, SegmentKind.FRAGMENT)
    private val suggested = listOf(a, b, bit)

    @Test
    fun `the first edit freezes, and undoing it hands back to the faders`() {
        val start = EditHistory(null)
        assertFalse(start.edited)
        assertFalse(start.canUndo)
        val trimmed = listOf(a.copy(endMs = 90_000), b, bit)
        val one = start.commit(trimmed)
        assertTrue(one.edited)
        assertEquals(trimmed, one.current)
        val back = one.undone()
        assertNull(back.current)
        assertFalse(back.canUndo)
    }

    @Test
    fun `undo steps back one edit at a time`() {
        val first = listOf(a.copy(endMs = 90_000), b, bit)
        val second = listOf(a.copy(endMs = 80_000), b, bit)
        val h = EditHistory(null).commit(first).commit(second)
        assertEquals(first, h.undone().current)
        assertNull(h.undone().undone().current)
    }

    @Test
    fun `stored edits can be undone back to the faders too`() {
        val h = EditHistory(suggested).commit(null)
        assertNull(h.current)
        assertEquals(suggested, h.undone().current)
        assertFalse(h.undone().canUndo)
    }

    @Test
    fun `committing the same state changes nothing`() {
        val h = EditHistory(suggested)
        assertSame(h, h.commit(suggested))
        val none = EditHistory(null)
        assertSame(none, none.commit(null))
    }

    @Test
    fun `undo keeps at most the last hundred edits`() {
        var h = EditHistory(null)
        for (i in 1..150) h = h.commit(listOf(a.copy(endMs = 10_000L + i)))
        assertEquals(MAX_UNDO, h.undo.size)
    }

    @Test
    fun `while editing, the detail is the edited slice whatever plays`() {
        val songs = listOf(a, b)
        assertEquals(b, detailSegment(suggested, songs, editIndex = 1, playingNow = a, last = a))
        assertEquals(bit, detailSegment(suggested, songs, editIndex = 2, playingNow = null, last = null))
    }

    @Test
    fun `otherwise the detail follows the playhead, then the last played, then song 1`() {
        val songs = listOf(a, b)
        assertEquals(b, detailSegment(suggested, songs, editIndex = null, playingNow = b, last = a))
        assertEquals(a, detailSegment(suggested, songs, editIndex = null, playingNow = null, last = a))
        assertEquals(a, detailSegment(suggested, songs, editIndex = null, playingNow = null, last = null))
        assertEquals(a, detailSegment(suggested, songs, editIndex = 9, playingNow = null, last = null))
        assertNull(detailSegment(emptyList(), emptyList(), editIndex = null, playingNow = null, last = null))
    }

    @Test
    fun `the edit index stays in range`() {
        assertEquals(2, clampEditIndex(5, suggested))
        assertEquals(1, clampEditIndex(1, suggested))
        assertNull(clampEditIndex(null, suggested))
        assertNull(clampEditIndex(0, emptyList()))
    }
}
