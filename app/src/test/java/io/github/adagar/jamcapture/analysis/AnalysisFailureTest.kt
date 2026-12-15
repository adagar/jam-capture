package io.github.adagar.jamcapture.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AnalysisFailureTest {

    private fun failure(
        error: Throwable? = IOException("boom"),
        stage: AnalysisStage = AnalysisStage.DECODE,
        reachedMs: Long = 2_480_000L, // 41:20
        durationMs: Long = 3_483_000L, // 58:03
        audioExists: Boolean = true,
        audioBytes: Long = 58_000_000L,
        log: String? = null,
    ) = AnalysisFailure(
        error = error,
        stage = stage,
        reachedMs = reachedMs,
        sessionId = 7,
        sessionStartedAt = 1_765_000_000_000L,
        sessionDurationMs = durationMs,
        sessionSource = "Unprocessed",
        audioName = "session-1.m4a",
        audioExists = audioExists,
        audioBytes = audioBytes,
        savedAudioBytes = 58_000_000L,
        freeBytes = 12_000_000_000L,
        frames = 4960,
        mime = "audio/mp4a-latm",
        sampleRate = 48_000,
        channels = 1,
        containerDurationUs = 3_483_000_000L,
        elapsedMs = 192_000L,
        inForeground = true,
        attempt = 1,
        appVersion = "0.1.99 (build 99)",
        device = "Google Pixel 7 · Android 15 (SDK 35)",
        failedAt = 1_765_010_000_000L,
        log = log,
    )

    @Test
    fun decodeFailureSaysWhereInTheRecording() {
        assertEquals(
            "Reading the recording failed at 41:20 of 58:03. The file may be damaged from there on.",
            failure().reason,
        )
    }

    @Test
    fun decodeFailureAtTheStart() {
        assertEquals(
            "Reading the recording failed right at the start. The file may be damaged.",
            failure(reachedMs = 0).reason,
        )
    }

    @Test
    fun unknownLengthGivesJustThePosition() {
        assertEquals("The song finder hit an error at 41:20.", failure(stage = AnalysisStage.CLASSIFY, durationMs = 0).reason)
    }

    @Test
    fun missingAndEmptyAudioWinOverTheStage() {
        assertTrue(failure(error = null, audioExists = false).reason.contains("missing"))
        assertTrue(failure(audioBytes = 0).reason.contains("empty"))
    }

    @Test
    fun outOfSpaceIsFoundInTheCauses() {
        val error = IOException("Couldn't write", IOException("write failed: ENOSPC (No space left on device)"))
        assertTrue(isOutOfSpace(error))
        assertFalse(isOutOfSpace(IOException("boom")))
        assertEquals(
            "The phone ran out of space while saving the results. Free some space, then try again.",
            failure(error = error, stage = AnalysisStage.SAVE).reason,
        )
    }

    @Test
    fun outOfMemory() {
        assertEquals(
            "The phone ran out of memory at 41:20 of 58:03. Close other apps, then try again.",
            failure(error = OutOfMemoryError("heap")).reason,
        )
    }

    @Test
    fun eachStageHasItsOwnReason() {
        val reasons = AnalysisStage.entries.map { failure(stage = it).reason }
        assertEquals(reasons.size, reasons.toSet().size)
    }

    @Test
    fun technicalSummaryChainsCausesWithoutPackages() {
        val error = IOException("Couldn't decode\n  at the end", IllegalStateException())
        assertEquals("IOException: Couldn't decode at the end ← IllegalStateException", technicalSummary(error))
    }

    @Test
    fun technicalSummarySurvivesACauseLoop() {
        val a = IOException("a")
        val b = IOException("b", a)
        a.initCause(b)
        assertEquals(10, technicalSummary(a).split(" ← ").size)
    }

    @Test
    fun reportHasTheFactsTheStackAndTheLog() {
        val report = failure(log = "12-15 19:32:01.123 E ACodec: signalError").report
        assertTrue(report.contains("Reason: Reading the recording failed at 41:20 of 58:03."))
        assertTrue(report.contains("Error: IOException: boom"))
        assertTrue(report.contains("Phone: Google Pixel 7"))
        assertTrue(report.contains("Stage: decoding the audio"))
        assertTrue(report.contains("Decoder: audio/mp4a-latm, 48000 Hz, 1 ch, container says 58:03"))
        assertTrue(report.contains("Stack trace:\njava.io.IOException: boom"))
        assertTrue(report.contains("Recent log:\n12-15 19:32:01.123 E ACodec: signalError"))
    }

    @Test
    fun reportWithoutAnError() {
        val report = failure(error = null, audioExists = false).report
        assertTrue(report.contains("Audio file: missing"))
        assertFalse(report.contains("Stack trace:"))
        assertFalse(report.contains("Error:"))
    }
}
