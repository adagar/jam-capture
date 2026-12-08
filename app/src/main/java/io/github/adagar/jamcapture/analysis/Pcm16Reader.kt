package io.github.adagar.jamcapture.analysis

import android.media.AudioFormat
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Reads a decoder's output buffer as interleaved 16-bit samples, converting float, 8-, 24- and
 * 32-bit PCM (from WAV or FLAC imports). The array is reused between calls, so use it before the
 * next [read].
 */
class Pcm16Reader {
    /** The samples from the last [read], interleaved by channel. */
    var samples = ShortArray(8192)
        private set

    /**
     * Copies the samples in [buffer] (position to limit, in native byte order) into [samples] as
     * 16-bit. [encoding] is an `AudioFormat.ENCODING_PCM_*` value. Returns the sample count.
     */
    @Throws(IOException::class)
    fun read(buffer: ByteBuffer, encoding: Int): Int {
        when (encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> {
                val shorts = buffer.asShortBuffer()
                val count = shorts.remaining()
                ensure(count)
                shorts.get(samples, 0, count)
                return count
            }
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val floats = buffer.asFloatBuffer()
                val count = floats.remaining()
                ensure(count)
                for (i in 0 until count) {
                    samples[i] = (floats.get() * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
                }
                return count
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                val count = buffer.remaining()
                ensure(count)
                for (i in 0 until count) samples[i] = (((buffer.get().toInt() and 0xFF) - 128) shl 8).toShort()
                return count
            }
            PCM_24BIT_PACKED -> {
                val count = buffer.remaining() / 3
                ensure(count)
                for (i in 0 until count) {
                    // Little-endian; keep the top 16 of the 24 bits.
                    buffer.get()
                    val mid = buffer.get().toInt() and 0xFF
                    val high = buffer.get().toInt()
                    samples[i] = ((high shl 8) or mid).toShort()
                }
                return count
            }
            PCM_32BIT -> {
                val ints = buffer.asIntBuffer()
                val count = ints.remaining()
                ensure(count)
                for (i in 0 until count) samples[i] = (ints.get() shr 16).toShort()
                return count
            }
            else -> throw IOException("Decoder produced PCM encoding $encoding, which isn't supported")
        }
    }

    private fun ensure(count: Int) {
        if (samples.size < count) samples = ShortArray(count)
    }

    private companion object {
        // AudioFormat.ENCODING_PCM_24BIT_PACKED and ENCODING_PCM_32BIT, named from API 31 (minSdk is 29).
        const val PCM_24BIT_PACKED = 21
        const val PCM_32BIT = 22
    }
}
