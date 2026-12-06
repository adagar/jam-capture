package io.github.adagar.jamcapture.analysis

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Stores a session's per-frame features next to its audio (`session-<startedAt>.features`),
 * so changing the sliders never needs the audio to be analyzed again.
 *
 * Binary, versioned and little-endian. Writes are atomic (temp file + rename), so a
 * crash never leaves a half-written file that looks complete.
 *
 * Layout (all little-endian):
 * - magic: the 4 bytes `JCFT`
 * - version: int32, currently [VERSION]
 * - frame length in ms: int32, [AnalysisConstants.FRAME_MS]
 * - frame count: int32
 * - per frame: rmsDb, music, speech as float32
 *
 * `timeMs` is not stored: frame `i` is always at `i * FRAME_MS` and is reconstructed on read.
 */
object FeatureFile {
    private val MAGIC = byteArrayOf('J'.code.toByte(), 'C'.code.toByte(), 'F'.code.toByte(), 'T'.code.toByte())
    private const val VERSION = 1
    private const val HEADER_BYTES = 16
    private const val FRAME_BYTES = 12

    /** Writes [frames] to [file], replacing it. */
    fun write(file: File, frames: List<FrameFeatures>) {
        val bytes = ByteBuffer.allocate(HEADER_BYTES + frames.size * FRAME_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put(MAGIC)
        bytes.putInt(VERSION)
        bytes.putInt(AnalysisConstants.FRAME_MS.toInt())
        bytes.putInt(frames.size)
        for (f in frames) {
            bytes.putFloat(f.rmsDb)
            bytes.putFloat(f.music)
            bytes.putFloat(f.speech)
        }

        val target = file.absoluteFile
        val dir = target.parentFile ?: throw IOException("No parent directory for $file")
        val temp = File.createTempFile(".${target.name}.", ".tmp", dir)
        try {
            FileOutputStream(temp).use { out ->
                out.write(bytes.array())
                out.fd.sync()
            }
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temp.delete() // No-op once moved.
        }
    }

    /** Reads frames written by [write]. Throws [java.io.IOException] if the file is missing, truncated or not a feature file. */
    fun read(file: File): List<FrameFeatures> {
        val data = try {
            file.readBytes()
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Can't read $file", e)
        }
        if (data.size < HEADER_BYTES) throw IOException("Not a feature file (too short): $file")
        val bytes = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { bytes.get(it) }
        if (!magic.contentEquals(MAGIC)) throw IOException("Not a feature file (bad magic): $file")
        val version = bytes.getInt()
        if (version != VERSION) throw IOException("Unsupported feature file version $version: $file")
        val frameMs = bytes.getInt()
        if (frameMs.toLong() != AnalysisConstants.FRAME_MS) throw IOException("Unsupported frame length $frameMs ms: $file")
        val count = bytes.getInt()
        if (count < 0) throw IOException("Corrupt feature file (frame count $count): $file")
        val expected = HEADER_BYTES + count.toLong() * FRAME_BYTES
        if (data.size.toLong() != expected) {
            throw IOException("Corrupt feature file (${data.size} bytes, expected $expected for $count frames): $file")
        }
        return List(count) { i ->
            FrameFeatures(
                timeMs = i * AnalysisConstants.FRAME_MS,
                rmsDb = bytes.getFloat(),
                music = bytes.getFloat(),
                speech = bytes.getFloat(),
            )
        }
    }

    /**
     * CSV with a header row: `time_s,rms_db,music,speech`, one row per frame.
     * Numbers use a dot decimal regardless of locale, e.g. `12.5,-23.41,0.873,0.012`.
     */
    fun writeCsv(frames: List<FrameFeatures>, out: Appendable) {
        out.append("time_s,rms_db,music,speech\n")
        for (f in frames) {
            out.append(
                String.format(Locale.ROOT, "%.1f,%.2f,%.3f,%.3f\n", f.timeMs / 1000.0, f.rmsDb, f.music, f.speech),
            )
        }
    }
}
