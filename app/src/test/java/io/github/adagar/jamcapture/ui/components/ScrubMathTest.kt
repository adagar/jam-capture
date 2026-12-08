package io.github.adagar.jamcapture.ui.components

import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubMathTest {
    @Test
    fun `ruler picks the finest step whose labels don't collide`() {
        // A 4:47 song: wide enough for 15 s labels on a big screen, 1 min on a phone.
        assertEquals(15_000L, rulerSpacing(287_000, 1_000f, 40f, 8f).labelMs)
        assertEquals(60_000L, rulerSpacing(287_000, 360f, 40f, 8f).labelMs)
        assertEquals(15_000L, rulerSpacing(287_000, 360f, 40f, 8f).tickMs)
        // 30 s labels need 48 px each: 30 / 287 * 460 = 48.08.
        assertEquals(30_000L, rulerSpacing(287_000, 460f, 40f, 8f).labelMs)
        // A long song on a phone: 2 min.
        assertEquals(120_000L, rulerSpacing(600_000, 360f, 40f, 8f).labelMs)
        // A 40 s short bit: 15 s.
        assertEquals(15_000L, rulerSpacing(40_000, 360f, 40f, 8f).labelMs)
    }

    @Test
    fun `ruler falls back to the coarsest step`() {
        assertEquals(ScrubberRulerSteps.last(), rulerSpacing(36_000_000, 100f, 40f, 8f))
        assertEquals(ScrubberRulerSteps.last(), rulerSpacing(0, 360f, 40f, 8f))
        assertEquals(ScrubberRulerSteps.last(), rulerSpacing(287_000, 0f, 40f, 8f))
    }

    @Test
    fun `every ruler step's ticks divide its labels`() {
        for (step in ScrubberRulerSteps) assertEquals(0L, step.labelMs % step.tickMs)
    }

    @Test
    fun `x maps to a time clamped to the strip`() {
        assertEquals(1_000L, timeAtX(0f, 100f, 1_000, 2_000))
        assertEquals(1_500L, timeAtX(50f, 100f, 1_000, 2_000))
        assertEquals(2_000L, timeAtX(100f, 100f, 1_000, 2_000))
        assertEquals(1_000L, timeAtX(-20f, 100f, 1_000, 2_000))
        assertEquals(2_000L, timeAtX(500f, 100f, 1_000, 2_000))
        assertEquals(1_000L, timeAtX(50f, 0f, 1_000, 2_000))
        // An hour across 1,000 px.
        assertEquals(1_800_000L, timeAtX(500f, 1_000f, 0, 3_600_000))
    }

    @Test
    fun `scrubbing across a segment edge ticks once`() {
        val segments = listOf(Segment(10_000, 20_000, SegmentKind.SONG), Segment(30_000, 31_000, SegmentKind.FRAGMENT))
        assertFalse(crossesSegmentEdge(0, 9_999, segments))
        assertTrue(crossesSegmentEdge(0, 10_000, segments))
        assertFalse(crossesSegmentEdge(10_000, 15_000, segments))
        assertTrue(crossesSegmentEdge(15_000, 25_000, segments))
        assertTrue(crossesSegmentEdge(25_000, 5_000, segments))
        // Back onto an edge ticks; moving on from it doesn't tick again.
        assertTrue(crossesSegmentEdge(25_000, 20_000, segments))
        assertFalse(crossesSegmentEdge(20_000, 19_000, segments))
        assertFalse(crossesSegmentEdge(12_000, 12_000, segments))
        assertFalse(crossesSegmentEdge(0, 5_000, emptyList()))
    }

    @Test
    fun `elapsed counts only inside the segment`() {
        val song = Segment(60_000, 347_000, SegmentKind.SONG)
        assertEquals(80_000L, elapsedInSegment(song, 140_000))
        assertEquals(0L, elapsedInSegment(song, 60_000))
        assertEquals(287_000L, elapsedInSegment(song, 347_000))
        assertEquals(0L, elapsedInSegment(song, 30_000))
        assertEquals(0L, elapsedInSegment(song, 400_000))
        assertEquals(0L, elapsedInSegment(song, null))
    }

    @Test
    fun `accessibility steps move about the step size, never less`() {
        // 4:47 in 5 s steps: 57 moves of about 5.04 s.
        val steps = accessibilitySteps(287_000, 5_000)
        assertEquals(56, steps)
        assertTrue(287_000.0 / (steps + 1) >= 5_000)
        // An hour in 30 s steps.
        assertEquals(119, accessibilitySteps(3_600_000, 30_000))
        assertEquals(0, accessibilitySteps(4_000, 5_000))
        assertEquals(0, accessibilitySteps(0, 5_000))
    }

    @Test
    fun `scrub label sits right of the playhead and flips near the edge`() {
        assertEquals(106f, scrubLabelLeft(100f, 40f, 6f, 360f), 0.001f)
        assertEquals(314f, scrubLabelLeft(314f - 6f, 40f, 6f, 360f), 0.001f)
        // Too close to the right edge: to the left of the playhead.
        assertEquals(294f, scrubLabelLeft(340f, 40f, 6f, 360f), 0.001f)
        // Never off the strip.
        assertEquals(0f, scrubLabelLeft(10f, 400f, 6f, 360f), 0.001f)
    }

    @Test
    fun `a parked playhead is spoken to the second`() {
        assertEquals(81_000L, spokenPositionMs(81_740, moving = false))
        assertEquals(81_000L, spokenPositionMs(81_740, moving = false, anchorMs = 75_500))
        assertEquals(0L, spokenPositionMs(-20, moving = false))
    }

    @Test
    fun `a moving playhead is spoken every 10 s from the last seek`() {
        // From the start: 0, 10, 20 s…
        assertEquals(0L, spokenPositionMs(9_999, moving = true))
        assertEquals(10_000L, spokenPositionMs(10_000, moving = true))
        assertEquals(80_000L, spokenPositionMs(81_740, moving = true))
        // Right after a seek to 75.5 s the target is spoken, then it holds for 10 s.
        assertEquals(75_500L, spokenPositionMs(75_500, moving = true, anchorMs = 75_500))
        assertEquals(75_500L, spokenPositionMs(85_499, moving = true, anchorMs = 75_500))
        assertEquals(85_500L, spokenPositionMs(85_500, moving = true, anchorMs = 75_500))
        // Before the anchor (moved back by something else) it stays on the same grid.
        assertEquals(65_500L, spokenPositionMs(70_000, moving = true, anchorMs = 75_500))
        assertEquals(0L, spokenPositionMs(1_000, moving = true, anchorMs = 75_500))
    }

    @Test
    fun `the threshold line sits its share of the way up the score area`() {
        // Score area from y = 16 (100 %) down to y = 100 (0 %).
        assertEquals(100f, thresholdLineY(0f, 16f, 100f), 0.001f)
        assertEquals(16f, thresholdLineY(1f, 16f, 100f), 0.001f)
        assertEquals(74.8f, thresholdLineY(0.30f, 16f, 100f), 0.001f)
        // Out-of-range values stay on the area.
        assertEquals(16f, thresholdLineY(1.4f, 16f, 100f), 0.001f)
    }

    @Test
    fun `a touch near the threshold line picks it up`() {
        // 30 % on 16..100 is at y = 74.8.
        assertTrue(isOnThresholdLine(74.8f, 0.30f, 16f, 100f, 20f))
        assertTrue(isOnThresholdLine(94.5f, 0.30f, 16f, 100f, 20f))
        assertTrue(isOnThresholdLine(55f, 0.30f, 16f, 100f, 20f))
        assertFalse(isOnThresholdLine(95f, 0.30f, 16f, 100f, 20f))
        assertFalse(isOnThresholdLine(30f, 0.30f, 16f, 100f, 20f))
        // No score area, nothing to pick up.
        assertFalse(isOnThresholdLine(50f, 0.30f, 100f, 100f, 20f))
    }

    @Test
    fun `dragging the threshold line moves it relative to where it was picked up`() {
        val range = 0.05f..0.90f
        // Not moving keeps it.
        assertEquals(0.30f, draggedThreshold(0.30f, 0f, 100f, range, 0.01f), 0.0001f)
        // Up (negative dy) raises it, down lowers it, by the share of the area moved.
        assertEquals(0.40f, draggedThreshold(0.30f, -10f, 100f, range, 0.01f), 0.0001f)
        assertEquals(0.25f, draggedThreshold(0.30f, 5f, 100f, range, 0.01f), 0.0001f)
        // Snapped to 1 % steps.
        assertEquals(0.33f, draggedThreshold(0.30f, -3.4f, 100f, range, 0.01f), 0.0001f)
        assertEquals(0.34f, draggedThreshold(0.30f, -3.6f, 100f, range, 0.01f), 0.0001f)
        // Kept in range.
        assertEquals(0.90f, draggedThreshold(0.30f, -500f, 100f, range, 0.01f), 0.0001f)
        assertEquals(0.05f, draggedThreshold(0.30f, 500f, 100f, range, 0.01f), 0.0001f)
        // No area to drag on: it stays where it was.
        assertEquals(0.30f, draggedThreshold(0.30f, -40f, 0f, range, 0.01f), 0.0001f)
    }
}
