package io.github.adagar.jamcapture.analysis

import io.github.adagar.jamcapture.util.formatDuration
import io.github.adagar.jamcapture.util.formatSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What analysis was doing when it failed. */
enum class AnalysisStage(val label: String) {
    OPEN_AUDIO("opening the audio"),
    LOAD_MODEL("loading the song finder"),
    DECODE("decoding the audio"),
    CLASSIFY("classifying a frame"),
    SAVE("saving the results"),
}

/**
 * Where an analysis had got to, updated as it runs so a failure can say what it was doing and how
 * far into the recording it was.
 */
class AnalysisTrace {
    @Volatile var stage: AnalysisStage = AnalysisStage.OPEN_AUDIO
    /** Presentation time of the last decoded chunk, in µs. */
    @Volatile var decodedUs: Long = 0L
    /** Frames classified so far. */
    @Volatile var frames: Int = 0
    @Volatile var mime: String? = null
    @Volatile var sampleRate: Int = 0
    @Volatile var channels: Int = 0
    /** The container's duration, in µs, or 0 if it gives none. */
    @Volatile var containerDurationUs: Long = 0L

    /** How far into the recording analysis got, in ms: the furthest of decoding and classifying. */
    val reachedMs: Long
        get() = maxOf(decodedUs / 1000, frames.toLong() * AnalysisConstants.FRAME_MS)
}

/** Everything a failure report says. Plain values, so it can be built and tested off the phone. */
class AnalysisFailure(
    val error: Throwable?,
    val stage: AnalysisStage,
    /** How far into the recording it got, in ms. */
    val reachedMs: Long,
    val sessionId: Long,
    val sessionStartedAt: Long,
    val sessionDurationMs: Long,
    val sessionSource: String,
    val audioName: String,
    val audioExists: Boolean,
    val audioBytes: Long,
    /** Size saved with the session, to compare with what's on disk now. */
    val savedAudioBytes: Long,
    val freeBytes: Long?,
    val frames: Int,
    val mime: String?,
    val sampleRate: Int,
    val channels: Int,
    val containerDurationUs: Long,
    val elapsedMs: Long,
    val inForeground: Boolean,
    val attempt: Int,
    val appVersion: String,
    val device: String,
    val failedAt: Long,
    /** Recent lines of the app's own log, or null if they couldn't be read. */
    val log: String? = null,
) {
    /** One or two plain sentences for the session screen: what went wrong, and where. */
    val reason: String get() = failureReason(this)

    /** The error in one line (class and message, then its causes), or null if there was none. */
    val technical: String? get() = error?.let(::technicalSummary)

    /** The whole report, as text to share. */
    val report: String get() = failureReport(this)
}

/** Did [error], or anything that caused it, come from running out of storage? */
fun isOutOfSpace(error: Throwable?): Boolean =
    causes(error).any { e ->
        val message = e.message.orEmpty()
        message.contains("ENOSPC") || message.contains("No space left", ignoreCase = true)
    }

private fun isOutOfMemory(error: Throwable?): Boolean = causes(error).any { it is OutOfMemoryError }

/** [error] and its causes, outermost first (at most 10, in case of a loop). */
private fun causes(error: Throwable?): List<Throwable> =
    generateSequence(error) { e -> e.cause?.takeIf { it !== e } }.take(10).toList()

/** "41:20 of 58:03", or just "41:20" when the length isn't known. */
private fun position(reachedMs: Long, durationMs: Long): String =
    if (durationMs > 0) "${formatDuration(reachedMs)} of ${formatDuration(durationMs)}"
    else formatDuration(reachedMs)

internal fun failureReason(f: AnalysisFailure): String {
    val at = position(f.reachedMs, f.sessionDurationMs)
    val started = f.reachedMs >= 1000
    return when {
        !f.audioExists -> "The recording's audio file is missing from the phone, so there's nothing to analyze."
        f.audioBytes == 0L -> "The recording's audio file is empty, so there's nothing to analyze."
        isOutOfSpace(f.error) -> "The phone ran out of space while ${f.stage.label}. Free some space, then try again."
        isOutOfMemory(f.error) ->
            if (started) "The phone ran out of memory at $at. Close other apps, then try again."
            else "The phone ran out of memory while ${f.stage.label}. Close other apps, then try again."
        else -> when (f.stage) {
            AnalysisStage.OPEN_AUDIO -> "The phone couldn't open the recording to read it."
            AnalysisStage.LOAD_MODEL -> "The song finder couldn't start on this phone."
            AnalysisStage.DECODE ->
                if (started) "Reading the recording failed at $at. The file may be damaged from there on."
                else "Reading the recording failed right at the start. The file may be damaged."
            AnalysisStage.CLASSIFY -> "The song finder hit an error at $at."
            AnalysisStage.SAVE -> "All of it was read, but the results couldn't be saved."
        }
    }
}

/** "IOException: Couldn't decode ← IllegalStateException: codec error", without package names. */
internal fun technicalSummary(error: Throwable): String =
    causes(error).joinToString(" ← ") { e ->
        val name = e.javaClass.simpleName.ifEmpty { e.javaClass.name }
        val message = e.message?.trim()?.replace(Regex("\\s+"), " ")
        if (message.isNullOrEmpty()) name else "$name: $message"
    }

internal fun failureReport(f: AnalysisFailure): String {
    val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
    return buildString {
        appendLine("Jam Capture: couldn't analyze a session")
        appendLine()
        appendLine("Reason: ${f.reason}")
        f.technical?.let { appendLine("Error: $it") }
        appendLine()
        appendLine("App: ${f.appVersion}")
        appendLine("Phone: ${f.device}")
        appendLine("Failed at: ${time.format(Date(f.failedAt))}")
        appendLine()
        appendLine("Session: id ${f.sessionId}, started ${time.format(Date(f.sessionStartedAt))}")
        appendLine("Source: ${f.sessionSource}")
        appendLine("Length: ${formatDuration(f.sessionDurationMs)} (${f.sessionDurationMs} ms)")
        appendLine("Audio: ${f.audioName}")
        appendLine(
            "Audio file: " + when {
                !f.audioExists -> "missing"
                f.audioBytes == f.savedAudioBytes -> "${formatSize(f.audioBytes)} (${f.audioBytes} bytes)"
                else -> "${formatSize(f.audioBytes)} (${f.audioBytes} bytes; ${f.savedAudioBytes} when saved)"
            },
        )
        appendLine("Free space: ${f.freeBytes?.let(::formatSize) ?: "unknown"}")
        appendLine()
        appendLine("Stage: ${f.stage.label}")
        appendLine("Reached: ${position(f.reachedMs, f.sessionDurationMs)} (${f.reachedMs} ms), ${f.frames} frames")
        appendLine(
            "Decoder: ${f.mime ?: "not opened"}" +
                (if (f.sampleRate > 0) ", ${f.sampleRate} Hz" else "") +
                (if (f.channels > 0) ", ${f.channels} ch" else "") +
                (if (f.containerDurationUs > 0) ", container says ${formatDuration(f.containerDurationUs / 1000)}" else ""),
        )
        appendLine(
            "Ran for: ${formatDuration(f.elapsedMs)}, " +
                (if (f.inForeground) "in the foreground" else "in the background (no notification)") +
                ", attempt ${f.attempt}",
        )
        if (f.error != null) {
            appendLine()
            appendLine("Stack trace:")
            append(f.error.stackTraceToString().trimEnd())
            appendLine()
        }
        if (!f.log.isNullOrBlank()) {
            appendLine()
            appendLine("Recent log:")
            append(f.log.trimEnd())
            appendLine()
        }
    }
}
