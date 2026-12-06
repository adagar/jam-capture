package io.github.adagar.jamcapture.analysis

import android.content.Context
import android.content.SharedPreferences

/**
 * The sensitivity sliders' values, shared by every session. Smoothing isn't a
 * slider, so it always stays at its default.
 */
object SegmenterPrefs {
    private const val NAME = "segmenter"
    private const val KEY_THRESHOLD = "threshold"
    private const val KEY_MIN_GAP_SEC = "min_gap_sec"
    private const val KEY_MIN_SONG_SEC = "min_song_sec"
    private const val KEY_PAD_SEC = "pad_sec"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** The saved settings, with [SegmenterSettings.DEFAULT] for anything never saved. */
    fun load(context: Context): SegmenterSettings {
        val p = prefs(context)
        val d = SegmenterSettings.DEFAULT
        return d.copy(
            threshold = p.getFloat(KEY_THRESHOLD, d.threshold)
                .coerceIn(SegmenterSettings.THRESHOLD_RANGE),
            minGapSec = p.getFloat(KEY_MIN_GAP_SEC, d.minGapSec)
                .coerceIn(SegmenterSettings.MIN_GAP_RANGE_SEC),
            minSongSec = p.getFloat(KEY_MIN_SONG_SEC, d.minSongSec)
                .coerceIn(SegmenterSettings.MIN_SONG_RANGE_SEC),
            padSec = p.getFloat(KEY_PAD_SEC, d.padSec)
                .coerceIn(SegmenterSettings.PAD_RANGE_SEC),
        )
    }

    fun save(context: Context, settings: SegmenterSettings) {
        prefs(context).edit()
            .putFloat(KEY_THRESHOLD, settings.threshold)
            .putFloat(KEY_MIN_GAP_SEC, settings.minGapSec)
            .putFloat(KEY_MIN_SONG_SEC, settings.minSongSec)
            .putFloat(KEY_PAD_SEC, settings.padSec)
            .apply()
    }

    /** Forgets the saved values, so [load] returns the defaults. */
    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
