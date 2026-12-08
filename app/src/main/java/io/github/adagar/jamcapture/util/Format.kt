package io.github.adagar.jamcapture.util

import java.util.Locale

/** 1:02:13 for an hour or more, otherwise 4:05. */
fun formatDuration(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

/** Like [formatDuration] with tenths of a second: 12:04.2, 1:02:13.0. Rounds down. */
fun formatDurationTenths(ms: Long): String {
    val clamped = ms.coerceAtLeast(0)
    return "${formatDuration(clamped)}.${(clamped % 1000) / 100}"
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.US, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000 -> String.format(Locale.US, "%.0f MB", bytes / 1e6)
    else -> String.format(Locale.US, "%.0f KB", bytes / 1e3)
}

/** How many hours of audio at [bitRate] bits per second fit in [freeBytes]. */
fun hoursOfRecordingSpace(freeBytes: Long, bitRate: Int): Double =
    freeBytes.coerceAtLeast(0) / (bitRate / 8.0) / 3600.0
