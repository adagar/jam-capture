package io.github.adagar.jamcapture.data

import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs

// Plain-Kotlin parts of importing recordings (no Android types), so they can be unit tested.

/** How an import is getting on, for the Sessions screen. Published by [SessionImporter.progress]. */
data class ImportProgress(
    /** The file being imported, from 1. */
    val index: Int,
    val total: Int,
    /** The current file's name as the picker showed it ("" until it's known). */
    val fileName: String,
    val bytesCopied: Long,
    /** The current file's size, or 0 if the provider didn't say. */
    val bytesTotal: Long,
    val imported: Int,
    val skipped: Int,
    val duplicates: Int,
) {
    /** 0..1 through the current file's copy, or null when its size isn't known. */
    val fileFraction: Float?
        get() = if (bytesTotal > 0) (bytesCopied.toDouble() / bytesTotal).toFloat().coerceIn(0f, 1f) else null
}

/** Why a picked file wasn't imported. [short] goes in the summary toast. */
enum class SkipReason(val short: String) {
    NOT_AUDIO("NOT AUDIO"),
    TOO_SHORT("TOO SHORT"),
    NO_SPACE("NO SPACE"),
    UNREADABLE("CAN'T READ"),
    COPY_FAILED("COPY FAILED"),
}

/** The outcome of one finished (or stopped) import, until the UI has shown it. */
data class ImportResult(
    val imported: Int,
    /** Files whose start time already has a session: imported before, so left alone. */
    val duplicates: Int,
    val skipped: Int,
    /** Why the first skipped file was skipped. */
    val firstSkipReason: SkipReason?,
    /** True if the user stopped the import before it got through every file. */
    val stopped: Boolean,
    /** Tells two otherwise identical results apart. */
    val id: Long = System.nanoTime(),
)

/**
 * The toast for a finished import: `IMPORTED 10 · 2 ALREADY HERE`, `IMPORTED 9 · 1 SKIPPED: TOO SHORT`,
 * `IMPORT STOPPED · IMPORTED 3`.
 */
fun ImportResult.summary(): String {
    val parts = mutableListOf<String>()
    if (stopped) parts += "IMPORT STOPPED"
    parts += "IMPORTED $imported"
    if (duplicates > 0) parts += "$duplicates ALREADY HERE"
    if (skipped > 0) {
        parts += "$skipped SKIPPED" + (firstSkipReason?.let { ": ${it.short}" } ?: "")
    }
    return parts.joinToString(" · ")
}

/**
 * Date and time with optional `-` and `:` separators, `T` or a space between them, optional
 * fractional seconds, and an optional zone (`Z`, `UTC`, `GMT`, `+02:00`, `+0200`, `+02`).
 */
private val METADATA_DATE = Regex(
    """^(\d{4})-?(\d{2})-?(\d{2})[T ](\d{2}):?(\d{2}):?(\d{2})(?:[.,](\d+))?\s*(Z|UTC|GMT|[+-]\d{2}(?::?\d{2})?)?$""",
    RegexOption.IGNORE_CASE,
)

/** Recordings dated before this are treated as undated (MP4's "no date" is 1904, or 1970). */
private const val EARLIEST_PLAUSIBLE_MS = 946_684_800_000L // 2000-01-01T00:00:00Z

/** Recordings dated more than this after now are treated as undated (a wrong clock). */
private const val FUTURE_SLACK_MS = 24L * 3600 * 1000

/**
 * Parses `MediaMetadataRetriever.METADATA_KEY_DATE` (for MP4 files, the creation time as
 * `20260810T230014.000Z`) into epoch milliseconds. Also accepts ISO-style variants
 * (`2026-08-10T23:00:14Z`, `2026-08-10 23:00:14+02:00`). A time without a zone is read as UTC,
 * as MP4 stores it. Returns null for anything else, including date-only values and implausible
 * dates (before 2000, such as MP4's empty 1904 date, or more than a day after [nowMs]).
 */
fun parseMetadataDate(text: String, nowMs: Long = System.currentTimeMillis()): Long? {
    val m = METADATA_DATE.matchEntire(text.trim()) ?: return null
    val g = m.groupValues
    val millis = g[7].take(3).padEnd(3, '0').toInt()
    val epochMs = try {
        val local = LocalDateTime.of(
            g[1].toInt(), g[2].toInt(), g[3].toInt(),
            g[4].toInt(), g[5].toInt(), g[6].toInt(),
            millis * 1_000_000,
        )
        local.toInstant(zoneOffset(g[8]) ?: return null).toEpochMilli()
    } catch (e: DateTimeException) {
        return null
    }
    if (epochMs < EARLIEST_PLAUSIBLE_MS || epochMs > nowMs + FUTURE_SLACK_MS) return null
    return epochMs
}

/** The offset for a zone suffix of [METADATA_DATE]; empty means UTC. Null if it's out of range. */
private fun zoneOffset(zone: String): ZoneOffset? {
    val z = zone.uppercase(Locale.ROOT)
    if (z.isEmpty() || z == "Z" || z == "UTC" || z == "GMT") return ZoneOffset.UTC
    val sign = if (z[0] == '-') -1 else 1
    val digits = z.substring(1).replace(":", "")
    val hours = digits.take(2).toInt()
    val minutes = digits.drop(2).ifEmpty { "0" }.toInt()
    return try {
        ZoneOffset.ofHoursMinutes(sign * hours, sign * minutes)
    } catch (e: DateTimeException) {
        null
    }
}

/**
 * How close (ms) a file's embedded date must be to its last-modified time to count as stamped
 * when the recording stopped.
 */
private const val STAMPED_AT_STOP_SLACK_MS = 2L * 60 * 1000

/**
 * When an imported recording started, in epoch ms, or null if nothing says.
 *
 * Android's MP4 writer (used by recorder apps) stamps the creation date when the file is closed,
 * i.e. when recording stopped, and the file's last change is then too. So an embedded [dateMs]
 * within a couple of minutes of [lastModifiedMs] is an end time and the length is taken off;
 * otherwise (a file copied since, or a writer that stamps the start) it's used as the start. With
 * no embedded date, the last change minus the length.
 */
fun importStartTime(dateMs: Long?, lastModifiedMs: Long?, durationMs: Long): Long? {
    if (dateMs != null) {
        val stampedAtStop = lastModifiedMs != null && abs(lastModifiedMs - dateMs) <= STAMPED_AT_STOP_SLACK_MS
        return if (stampedAtStop) dateMs - durationMs else dateMs
    }
    return lastModifiedMs?.let { it - durationMs }?.takeIf { it > 0 }
}

/** Lengths within this (ms) can be the same recording. */
private const val SAME_LENGTH_SLACK_MS = 2_000L

/**
 * Where to look for a session that is this same recording imported before: a start time within
 * one length (plus slack) either way, since [importStartTime] can read the date as the start or
 * the end, and a length within [SAME_LENGTH_SLACK_MS]. Two real recordings can't overlap in time
 * and also have the same length, so a match is a duplicate.
 */
data class DuplicateWindow(val fromStartedAt: Long, val toStartedAt: Long, val minDurationMs: Long, val maxDurationMs: Long)

fun duplicateWindow(startedAt: Long, durationMs: Long): DuplicateWindow {
    val reach = durationMs + SAME_LENGTH_SLACK_MS
    return DuplicateWindow(
        fromStartedAt = startedAt - reach,
        toStartedAt = startedAt + reach,
        minDurationMs = durationMs - SAME_LENGTH_SLACK_MS,
        maxDurationMs = durationMs + SAME_LENGTH_SLACK_MS,
    )
}

/** Extensions an imported copy may keep; anything else is saved as `.m4a`. */
val AUDIO_EXTENSIONS = setOf(
    "m4a", "mp4", "aac", "mp3", "ogg", "oga", "opus", "flac", "wav", "3gp", "amr", "webm", "mka",
)

/**
 * The extension for an imported copy: the original file's, if it's a known audio extension, else
 * the one [mimeExtension] suggests (from the file's MIME type), else `m4a`.
 */
fun importExtension(displayName: String?, mimeExtension: String?): String {
    val fromName = displayName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)
    val fromMime = mimeExtension?.lowercase(Locale.ROOT)
    return listOf(fromName, fromMime).firstOrNull { it != null && it in AUDIO_EXTENSIONS } ?: "m4a"
}
