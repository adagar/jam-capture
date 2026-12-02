package io.github.adagar.jamcapture.recording

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

object Remuxer {
    /**
     * Copies the AAC frames of an ADTS file into an .m4a container without
     * re-encoding, so players can seek precisely. Returns the duration in microseconds.
     */
    fun adtsToM4a(input: File, output: File): Long {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(input.absolutePath)
            if (extractor.trackCount < 1) throw IOException("No audio in ${input.name}")
            extractor.selectTrack(0)
            val format = extractor.getTrackFormat(0)
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)

            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val track = muxer.addTrack(format)
            muxer.start()

            val buffer = ByteBuffer.allocate(64 * 1024)
            val info = MediaCodec.BufferInfo()
            var frames = 0L
            var lastUs = 0L
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                lastUs = extractor.sampleTime
                info.set(0, size, lastUs, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                muxer.writeSampleData(track, buffer, info)
                frames++
                extractor.advance()
            }
            if (frames == 0L) throw IOException("${input.name} has no audio frames")
            muxer.stop()
            return lastUs + 1024L * 1_000_000 / sampleRate // each AAC frame is 1024 samples
        } catch (e: Exception) {
            runCatching { muxer?.release() }
            muxer = null
            output.delete()
            throw e
        } finally {
            muxer?.release()
            extractor.release()
        }
    }

    /** Rough duration of an ADTS file from its size, for when repackaging fails. */
    fun estimateAdtsDurationUs(file: File, bitRate: Int = AacRecorder.BIT_RATE): Long =
        file.length() * 8 * 1_000_000 / bitRate
}
