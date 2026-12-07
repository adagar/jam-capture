package io.github.adagar.jamcapture.analysis

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Decodes a session's audio (the app's own .m4a or raw ADTS .aac, or an imported file in any
 * format the phone can decode) to 16-bit mono PCM with the platform decoder, a chunk at a time,
 * at whatever sample rate the audio has: [sampleRate] says which.
 *
 * Drive it with [step] (one decoder iteration per call, so the caller can do
 * suspending work such as publishing progress between iterations) or with
 * [decode]. Always [close] it.
 */
class AudioDecoder private constructor(
    private val extractor: MediaExtractor,
    private val codec: MediaCodec,
    trackFormat: MediaFormat,
) : Closeable {

    companion object {
        private const val TIMEOUT_US = 10_000L

        /**
         * Once all input is queued, this many empty polls in a row (~2 s) count as the end of
         * the stream, in case a codec never returns its end-of-stream buffer.
         */
        private const val MAX_IDLE_POLLS_AFTER_INPUT = 200

        /** Opens [file] and starts a decoder for its first audio track. */
        @Throws(IOException::class)
        fun open(file: File): AudioDecoder {
            if (!file.isFile) throw IOException("Audio file not found: ${file.name}")
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(file.absolutePath)
                var track = -1
                for (i in 0 until extractor.trackCount) {
                    val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
                    if (mime != null && mime.startsWith("audio/")) {
                        track = i
                        break
                    }
                }
                if (track < 0) throw IOException("No audio track in ${file.name}")
                extractor.selectTrack(track)
                val format = extractor.getTrackFormat(track)
                val mime = format.getString(MediaFormat.KEY_MIME)
                    ?: throw IOException("Audio track in ${file.name} has no type")
                val decoder = MediaCodec.createDecoderByType(mime)
                codec = decoder
                decoder.configure(format, null, null, 0)
                decoder.start()
                return AudioDecoder(extractor, decoder, format)
            } catch (e: Exception) {
                codec?.let { c -> runCatching { c.release() } }
                runCatching { extractor.release() }
                if (e is IOException) throw e
                throw IOException("Couldn't open ${file.name} for decoding: ${e.message}", e)
            }
        }
    }

    /**
     * Sample rate of the decoded audio in Hz. Starts as the container's rate (0 if it has none) and
     * follows the decoder's output format, which can differ (HE-AAC decodes at twice the rate the
     * container states). It's settled, and positive, whenever [step] calls its callback: read it
     * there, on the first chunk, to set up sample-rate conversion.
     */
    var sampleRate: Int = trackFormat.getIntegerOr(MediaFormat.KEY_SAMPLE_RATE, 0)
        private set

    /** Channels in the decoded audio (downmixed to mono before reaching the callback). */
    var channelCount: Int = trackFormat.getIntegerOr(MediaFormat.KEY_CHANNEL_COUNT, 1)
        private set

    /** Track duration from the container, or 0 if unknown. */
    val durationUs: Long =
        if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) trackFormat.getLong(MediaFormat.KEY_DURATION) else 0L

    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var idlePollsAfterInput = 0
    private var formatChecked = false
    private var released = false

    /** Reused between chunks: interleaved samples as decoded, and the mono mix handed to the callback. */
    private var interleaved = ShortArray(8192)
    private var mono = ShortArray(8192)

    /**
     * Runs one decoder iteration: feeds at most one compressed sample and drains at most one
     * output buffer. Calls [onChunk] with mono PCM when a buffer is drained; the array is
     * reused by the next call, so consume it before returning.
     *
     * Returns false once the whole stream has been decoded.
     */
    @Throws(IOException::class)
    fun step(onChunk: (samples: ShortArray, length: Int, positionUs: Long) -> Unit): Boolean {
        check(!released) { "Decoder is closed" }
        if (outputDone) return false

        if (!inputDone) {
            val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
            if (inIndex >= 0) {
                val buffer = codec.getInputBuffer(inIndex)
                    ?: throw IOException("Decoder returned no input buffer")
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
        }

        val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
        if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
            if (inputDone && ++idlePollsAfterInput >= MAX_IDLE_POLLS_AFTER_INPUT) outputDone = true
        } else {
            idlePollsAfterInput = 0
        }
        if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            applyOutputFormat(codec.outputFormat)
        } else if (outIndex >= 0) {
            try {
                if (info.size > 0) {
                    if (!formatChecked) checkFormat()
                    val buffer = codec.getOutputBuffer(outIndex)
                        ?: throw IOException("Decoder returned no output buffer")
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val count = readSamples(buffer.order(ByteOrder.nativeOrder()))
                    val length = downmix(count)
                    if (length > 0) {
                        val out = if (channelCount > 1) mono else interleaved
                        onChunk(out, length, info.presentationTimeUs)
                    }
                }
            } finally {
                codec.releaseOutputBuffer(outIndex, false)
            }
            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
        }
        // Other negative values (try again later, the deprecated buffers-changed) need no action.
        return !outputDone
    }

    /**
     * Decodes the whole stream, calling [onChunk] for each chunk of mono PCM (see [step]).
     * Stops early, without error, when [isCancelled] returns true; it's checked every iteration.
     */
    @Throws(IOException::class)
    fun decode(
        isCancelled: () -> Boolean,
        onChunk: (samples: ShortArray, length: Int, positionUs: Long) -> Unit,
    ) {
        while (!isCancelled() && step(onChunk)) {
            // step does the work
        }
    }

    /** The decoder's PCM encoding: 16-bit unless its output format says otherwise. */
    private var pcmEncoding: Int =
        trackFormat.getIntegerOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)

    /**
     * Copies the samples in [buffer] (position to limit) into [interleaved] as 16-bit, converting
     * float, 8-, 24- and 32-bit PCM (from WAV or FLAC imports). Returns the sample count.
     */
    private fun readSamples(buffer: ByteBuffer): Int {
        when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_16BIT -> {
                val shorts = buffer.asShortBuffer()
                val count = shorts.remaining()
                ensureInterleaved(count)
                shorts.get(interleaved, 0, count)
                return count
            }
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val floats = buffer.asFloatBuffer()
                val count = floats.remaining()
                ensureInterleaved(count)
                for (i in 0 until count) {
                    interleaved[i] = (floats.get() * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
                }
                return count
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                val count = buffer.remaining()
                ensureInterleaved(count)
                for (i in 0 until count) interleaved[i] = (((buffer.get().toInt() and 0xFF) - 128) shl 8).toShort()
                return count
            }
            PCM_24BIT_PACKED -> {
                val count = buffer.remaining() / 3
                ensureInterleaved(count)
                for (i in 0 until count) {
                    // Little-endian; keep the top 16 of the 24 bits.
                    buffer.get()
                    val mid = buffer.get().toInt() and 0xFF
                    val high = buffer.get().toInt()
                    interleaved[i] = ((high shl 8) or mid).toShort()
                }
                return count
            }
            PCM_32BIT -> {
                val ints = buffer.asIntBuffer()
                val count = ints.remaining()
                ensureInterleaved(count)
                for (i in 0 until count) interleaved[i] = (ints.get() shr 16).toShort()
                return count
            }
            else -> throw IOException("Decoder produced PCM encoding $pcmEncoding, which isn't supported")
        }
    }

    private fun ensureInterleaved(count: Int) {
        if (interleaved.size < count) interleaved = ShortArray(count)
    }

    /** Averages interleaved channels into [mono] when needed. Returns the mono sample count. */
    private fun downmix(count: Int): Int {
        val channels = channelCount
        if (channels <= 1) return count
        val frames = count / channels
        if (mono.size < frames) mono = ShortArray(frames)
        var src = 0
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) sum += interleaved[src + c]
            mono[f] = (sum / channels).toShort()
            src += channels
        }
        return frames
    }

    private fun applyOutputFormat(format: MediaFormat) {
        sampleRate = format.getIntegerOr(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
        channelCount = format.getIntegerOr(MediaFormat.KEY_CHANNEL_COUNT, channelCount)
        pcmEncoding = format.getIntegerOr(MediaFormat.KEY_PCM_ENCODING, pcmEncoding)
        checkFormat()
    }

    private fun checkFormat() {
        if (sampleRate <= 0) throw IOException("Decoder reported a sample rate of $sampleRate Hz")
        if (channelCount < 1) throw IOException("Decoder reported $channelCount channels")
        formatChecked = true
    }

    override fun close() {
        if (released) return
        released = true
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { extractor.release() }
    }
}

// AudioFormat.ENCODING_PCM_24BIT_PACKED and ENCODING_PCM_32BIT, named from API 31 (minSdk is 29).
private const val PCM_24BIT_PACKED = 21
private const val PCM_32BIT = 22

private fun MediaFormat.getIntegerOr(key: String, default: Int): Int =
    if (containsKey(key)) getInteger(key) else default
