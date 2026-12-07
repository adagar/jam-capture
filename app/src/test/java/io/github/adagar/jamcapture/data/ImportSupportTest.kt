package io.github.adagar.jamcapture.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportSupportTest {
    /** 2026-08-10T23:00:14Z. */
    private val recorded = 1_786_402_814_000L
    private val now = 1_796_601_600_000L // 2026-12-07

    @Test
    fun `parses the date format Android reports for MP4 files`() {
        assertEquals(recorded, parseMetadataDate("20260810T230014.000Z", now))
        assertEquals(recorded + 250, parseMetadataDate("20260810T230014.250Z", now))
        assertEquals(recorded, parseMetadataDate("20260810T230014", now))
    }

    @Test
    fun `parses ISO-style dates and offsets`() {
        assertEquals(recorded, parseMetadataDate("2026-08-10T23:00:14Z", now))
        assertEquals(recorded, parseMetadataDate("2026-08-10 23:00:14", now))
        assertEquals(recorded, parseMetadataDate("2026-08-11T01:00:14+02:00", now))
        assertEquals(recorded, parseMetadataDate("2026-08-11T01:00:14+0200", now))
        assertEquals(recorded, parseMetadataDate("2026-08-10T22:00:14-01", now))
        assertEquals(recorded + 123, parseMetadataDate(" 2026-08-10T23:00:14.123456Z ", now))
    }

    @Test
    fun `rejects missing, partial and implausible dates`() {
        assertNull(parseMetadataDate("", now))
        assertNull(parseMetadataDate("2026", now))
        assertNull(parseMetadataDate("2026-08-10", now))
        assertNull(parseMetadataDate("19040101T000000.000Z", now)) // MP4 with no date set
        assertNull(parseMetadataDate("19700101T000000.000Z", now))
        assertNull(parseMetadataDate("20270810T230014.000Z", now)) // in the future
        assertNull(parseMetadataDate("20261340T230014.000Z", now)) // no such day
        assertNull(parseMetadataDate("2026-08-10T23:00:14+25:00", now))
        assertNull(parseMetadataDate("yesterday", now))
    }

    @Test
    fun `keeps known audio extensions, else m4a`() {
        assertEquals("m4a", importExtension("Band practice.m4a", "m4a"))
        assertEquals("mp3", importExtension("Jam.MP3", null))
        assertEquals("ogg", importExtension("no extension", "ogg"))
        assertEquals("m4a", importExtension("Recording.part", null))
        assertEquals("m4a", importExtension("Recording.features", "bin"))
        assertEquals("m4a", importExtension(null, null))
    }

    @Test
    fun `summarises an import`() {
        fun result(imported: Int, duplicates: Int = 0, skipped: Int = 0, reason: SkipReason? = null, stopped: Boolean = false) =
            ImportResult(imported, duplicates, skipped, reason, stopped).summary()

        assertEquals("IMPORTED 12", result(12))
        assertEquals("IMPORTED 10 · 2 ALREADY HERE", result(10, duplicates = 2))
        assertEquals("IMPORTED 9 · 1 SKIPPED: TOO SHORT", result(9, skipped = 1, reason = SkipReason.TOO_SHORT))
        assertEquals(
            "IMPORTED 8 · 2 ALREADY HERE · 2 SKIPPED: NOT AUDIO",
            result(8, duplicates = 2, skipped = 2, reason = SkipReason.NOT_AUDIO),
        )
        assertEquals("IMPORT STOPPED · IMPORTED 3", result(3, stopped = true))
    }

    @Test
    fun `copy progress is a fraction of the file, or unknown`() {
        val p = ImportProgress(1, 2, "a.m4a", 25, 100, 0, 0, 0)
        assertEquals(0.25f, p.fileFraction!!, 1e-6f)
        assertNull(p.copy(bytesTotal = 0).fileFraction)
    }

    @Test
    fun `a date stamped when the recording stopped is its end`() {
        val length = 1_927_000L // the example recording: 32 minutes
        // Android's writer: dated at stop, and the file last changed at the same moment.
        assertEquals(recorded - length, importStartTime(recorded, recorded + 900, length))
        // Copied since (last change much later): the date is taken as the start.
        assertEquals(recorded, importStartTime(recorded, recorded + 86_400_000, length))
        assertEquals(recorded, importStartTime(recorded, null, length))
        // No date: the last change is the end.
        assertEquals(recorded - length, importStartTime(null, recorded, length))
        assertNull(importStartTime(null, null, length))
        assertNull(importStartTime(null, 1_000L, length))
    }

    @Test
    fun `the same recording is found whether its date was read as start or end`() {
        val length = 1_927_000L
        val asStart = duplicateWindow(recorded, length)
        val asEnd = recorded - length
        assertTrue(asEnd in asStart.fromStartedAt..asStart.toStartedAt)
        assertTrue(length in asStart.minDurationMs..asStart.maxDurationMs)
        // A different recording of another length isn't a duplicate.
        assertTrue(length + 60_000 !in asStart.minDurationMs..asStart.maxDurationMs)
    }
}
