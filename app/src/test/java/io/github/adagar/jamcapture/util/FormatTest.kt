package io.github.adagar.jamcapture.util

import io.github.adagar.jamcapture.recording.RecordingFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatTest {
    @Test
    fun durations() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:59", formatDuration(59_999))
        assertEquals("4:05", formatDuration(245_000))
        assertEquals("59:59", formatDuration(3_599_000))
        assertEquals("1:00:00", formatDuration(3_600_000))
        assertEquals("1:02:13", formatDuration(3_733_000))
        assertEquals("0:00", formatDuration(-5))
    }

    @Test
    fun `durations with tenths`() {
        assertEquals("0:00.0", formatDurationTenths(0))
        assertEquals("12:04.2", formatDurationTenths(724_250))
        assertEquals("0:59.9", formatDurationTenths(59_999))
        assertEquals("1:02:13.5", formatDurationTenths(3_733_500))
        assertEquals("0:00.0", formatDurationTenths(-5))
    }

    @Test
    fun sizes() {
        assertEquals("512 KB", formatSize(512_000))
        assertEquals("58 MB", formatSize(57_600_000))
        assertEquals("1.5 GB", formatSize(1_500_000_000))
    }

    @Test
    fun `an hour at 128 kbps is about 58 MB`() {
        assertEquals(1.0, hoursOfRecordingSpace(57_600_000, 128_000), 1e-9)
        assertEquals(0.0, hoursOfRecordingSpace(-1, 128_000), 0.0)
    }

    @Test
    fun `start time is parsed from recording file names`() {
        assertEquals(1_764_700_000_000L, RecordingFiles.startedAtFromName("session-1764700000000.aac"))
        assertEquals(1_764_700_000_000L, RecordingFiles.startedAtFromName("session-1764700000000.m4a"))
        assertNull(RecordingFiles.startedAtFromName("notes.txt"))
        assertNull(RecordingFiles.startedAtFromName("session-abc.aac"))
    }
}
