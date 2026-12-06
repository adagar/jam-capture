package io.github.adagar.jamcapture.analysis

import java.io.File

/**
 * Stores a session's per-frame features next to its audio (`session-<startedAt>.features`),
 * so changing the sliders never needs the audio to be analyzed again.
 *
 * Binary, versioned and little-endian. Writes are atomic (temp file + rename), so a
 * crash never leaves a half-written file that looks complete.
 */
object FeatureFile {
    /** Writes [frames] to [file], replacing it. */
    fun write(file: File, frames: List<FrameFeatures>): Unit = TODO("Agent A")

    /** Reads frames written by [write]. Throws [java.io.IOException] if the file is missing, truncated or not a feature file. */
    fun read(file: File): List<FrameFeatures> = TODO("Agent A")

    /** CSV with a header row: `time_s,rms_db,music,speech`, one row per frame. */
    fun writeCsv(frames: List<FrameFeatures>, out: Appendable): Unit = TODO("Agent A")
}
