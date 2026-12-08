package io.github.adagar.jamcapture.export

import io.github.adagar.jamcapture.analysis.SegmentKind
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

// Pure decisions for cutting a song out of a session, kept free of Android so they're unit tested.

/** The only codec that's copied into a clip as it is; anything else is re-encoded to it. */
const val AAC_MIME = "audio/mp4a-latm"

/** Rates the AAC encoder takes; audio at any other rate is resampled to [CLIP_FALLBACK_RATE]. */
private val AAC_RATES = setOf(8_000, 11_025, 12_000, 16_000, 22_050, 24_000, 32_000, 44_100, 48_000)

/** The rate re-encoded clips use when the source's rate isn't one the AAC encoder takes. */
const val CLIP_FALLBACK_RATE = 48_000

/** Bit rate of re-encoded clips: per channel, so a stereo import keeps the quality of a mono recording. */
const val CLIP_BIT_RATE_PER_CHANNEL = 128_000

/**
 * Whether a track of type [mime] can be copied into an `.m4a` clip without re-encoding. Only AAC:
 * the app's own recordings and AAC imports such as the phone recorder app's.
 */
fun canRemux(mime: String?): Boolean = mime == AAC_MIME

/** The sample rate to encode a clip at, for audio decoded at [decodedRate] Hz. */
fun encoderRateFor(decodedRate: Int): Int = if (decodedRate in AAC_RATES) decodedRate else CLIP_FALLBACK_RATE

/** Channels in a re-encoded clip: stereo stays stereo; mono, and anything with more than two channels, is mono. */
fun clipChannelsFor(decodedChannels: Int): Int = if (decodedChannels == 2) 2 else 1

/**
 * The name a shared clip goes by, which is what the person receiving it sees, e.g.
 * `Jam 2026-08-10 Song 03.m4a` or `Jam 2026-08-10 Bit 02.m4a`. The date is the session's, in [zone].
 */
fun clipFileName(
    sessionStartedAt: Long,
    kind: SegmentKind,
    number: Int,
    zone: TimeZone = TimeZone.getDefault(),
): String {
    val calendar = Calendar.getInstance(zone, Locale.US).apply { timeInMillis = sessionStartedAt }
    val date = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1,
        calendar.get(Calendar.DAY_OF_MONTH),
    )
    val what = when (kind) {
        SegmentKind.SONG -> "Song"
        SegmentKind.FRAGMENT -> "Bit"
    }
    return String.format(Locale.US, "Jam %s %s %02d.m4a", date, what, number)
}

/** The toast shown while a clip is cut, e.g. `CUTTING SONG 03`. */
fun cuttingLabel(kind: SegmentKind, number: Int): String = when (kind) {
    SegmentKind.SONG -> String.format(Locale.US, "CUTTING SONG %02d", number)
    SegmentKind.FRAGMENT -> String.format(Locale.US, "CUTTING BIT %02d", number)
}

/**
 * Whether a compressed sample at [sampleUs] belongs in a clip of `[startUs, endUs)`. The extractor
 * seeks to the sync sample at or before the start, so samples before [startUs] are skipped.
 */
fun inClip(sampleUs: Long, startUs: Long, endUs: Long): Boolean = sampleUs >= startUs && sampleUs < endUs

/** A source timestamp as a time in the clip, which starts at 0. Never negative. */
fun rebase(sampleUs: Long, startUs: Long): Long = (sampleUs - startUs).coerceAtLeast(0L)

/**
 * The part of a decoded buffer that belongs in a clip of `[startUs, endUs)`: the buffer starts at
 * [bufferStartUs] and holds [frames] frames (one sample per channel) at [rate] Hz. Returns the
 * first frame to keep and the frame to stop before; they're equal when none of it belongs.
 */
fun keptFrames(bufferStartUs: Long, frames: Int, rate: Int, startUs: Long, endUs: Long): IntRange {
    require(rate > 0) { "rate must be positive" }
    // The first frame at or after a time: ceil((t - bufferStart) * rate / 1e6), within [0, frames].
    fun frameAt(us: Long): Int {
        val offset = us - bufferStartUs
        if (offset <= 0) return 0
        val frame = (offset * rate + 999_999) / 1_000_000
        return frame.coerceAtMost(frames.toLong()).toInt()
    }
    val first = frameAt(startUs)
    val end = frameAt(endUs).coerceAtLeast(first)
    return first until end
}

/** Free space needed to cut a clip of [durationMs]: generously 2 MB a started minute, plus 5 MB. */
fun clipSpaceNeeded(durationMs: Long): Long = (durationMs.coerceAtLeast(0L) + 59_999) / 60_000 * 2_000_000 + 5_000_000
