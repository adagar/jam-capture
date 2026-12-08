package io.github.adagar.jamcapture.export

import io.github.adagar.jamcapture.analysis.SegmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ClipSupportTest {
    /** 2026-08-10T23:00:14Z. */
    private val recorded = 1_786_402_814_000L
    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun `names clips by session date, kind and number`() {
        assertEquals("Jam 2026-08-10 Song 03.m4a", clipFileName(recorded, SegmentKind.SONG, 3, utc))
        assertEquals("Jam 2026-08-10 Bit 02.m4a", clipFileName(recorded, SegmentKind.FRAGMENT, 2, utc))
        assertEquals("Jam 2026-08-10 Song 12.m4a", clipFileName(recorded, SegmentKind.SONG, 12, utc))
    }

    @Test
    fun `uses the session's date in the given time zone`() {
        // 23:00 UTC is already the next day two hours east.
        val east = TimeZone.getTimeZone("GMT+02:00")
        assertEquals("Jam 2026-08-11 Song 01.m4a", clipFileName(recorded, SegmentKind.SONG, 1, east))
    }

    @Test
    fun `labels the cut in progress`() {
        assertEquals("CUTTING SONG 03", cuttingLabel(SegmentKind.SONG, 3))
        assertEquals("CUTTING BIT 01", cuttingLabel(SegmentKind.FRAGMENT, 1))
    }

    @Test
    fun `copies only AAC as it is`() {
        assertTrue(canRemux("audio/mp4a-latm"))
        assertFalse(canRemux("audio/mpeg"))
        assertFalse(canRemux("audio/flac"))
        assertFalse(canRemux("audio/raw"))
        assertFalse(canRemux("audio/opus"))
        assertFalse(canRemux(null))
    }

    @Test
    fun `encodes at the source rate when AAC takes it, else 48 kHz`() {
        assertEquals(48_000, encoderRateFor(48_000))
        assertEquals(44_100, encoderRateFor(44_100))
        assertEquals(22_050, encoderRateFor(22_050))
        assertEquals(48_000, encoderRateFor(96_000))
        assertEquals(48_000, encoderRateFor(88_200))
        assertEquals(48_000, encoderRateFor(37_800))
    }

    @Test
    fun `keeps stereo and mixes everything else to mono`() {
        assertEquals(1, clipChannelsFor(1))
        assertEquals(2, clipChannelsFor(2))
        assertEquals(1, clipChannelsFor(6))
    }

    @Test
    fun `a clip holds samples from its start up to but not including its end`() {
        assertTrue(inClip(1_000_000, 1_000_000, 2_000_000))
        assertTrue(inClip(1_999_999, 1_000_000, 2_000_000))
        assertFalse(inClip(2_000_000, 1_000_000, 2_000_000))
        assertFalse(inClip(999_999, 1_000_000, 2_000_000))
    }

    @Test
    fun `clip times start at zero and are never negative`() {
        assertEquals(0L, rebase(1_000_000, 1_000_000))
        assertEquals(21_333L, rebase(1_021_333, 1_000_000))
        assertEquals(0L, rebase(990_000, 1_000_000))
    }

    @Test
    fun `keeps a whole buffer inside the clip`() {
        assertEquals(0 until 1024, keptFrames(5_000_000, 1024, 48_000, 1_000_000, 10_000_000))
    }

    @Test
    fun `trims a buffer that crosses the clip's start`() {
        // 48 kHz: 10 ms in is frame 480.
        assertEquals(480 until 1024, keptFrames(990_000, 1024, 48_000, 1_000_000, 10_000_000))
        // Partway into a frame rounds up to the next one, so nothing before the start is kept.
        assertEquals(1 until 1024, keptFrames(1_000_000 - 10, 1024, 48_000, 1_000_000, 10_000_000))
    }

    @Test
    fun `trims a buffer that crosses the clip's end`() {
        assertEquals(0 until 480, keptFrames(9_990_000, 1024, 48_000, 1_000_000, 10_000_000))
    }

    @Test
    fun `keeps nothing of a buffer outside the clip`() {
        assertTrue(keptFrames(0, 1024, 48_000, 1_000_000, 10_000_000).isEmpty())
        assertTrue(keptFrames(10_000_000, 1024, 48_000, 1_000_000, 10_000_000).isEmpty())
        assertTrue(keptFrames(11_000_000, 1024, 48_000, 1_000_000, 10_000_000).isEmpty())
    }

    @Test
    fun `trims both ends of a buffer longer than the clip`() {
        // 44.1 kHz buffer from 0; clip from 10 ms (frame 441) to 20 ms (frame 882).
        assertEquals(441 until 882, keptFrames(0, 4096, 44_100, 10_000, 20_000))
    }

    @Test
    fun `asks for about 2 MB a minute plus 5 MB`() {
        assertEquals(5_000_000L, clipSpaceNeeded(0))
        assertEquals(7_000_000L, clipSpaceNeeded(1))
        assertEquals(7_000_000L, clipSpaceNeeded(60_000))
        assertEquals(15_000_000L, clipSpaceNeeded(4 * 60_000 + 1))
    }
}
