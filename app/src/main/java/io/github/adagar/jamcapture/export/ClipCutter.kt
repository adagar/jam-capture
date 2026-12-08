package io.github.adagar.jamcapture.export

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import io.github.adagar.jamcapture.analysis.Pcm16Reader
import io.github.adagar.jamcapture.analysis.Resampler
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.cancellation.CancellationException

/**
 * Cuts a stretch of a session's audio into a standalone `.m4a` clip.
 *
 * - **AAC** (the app's own recordings, `.m4a` or the raw `.aac` fallback, and AAC imports such as
 *   the phone recorder app's): the compressed frames are copied without re-encoding, like
 *   [io.github.adagar.jamcapture.recording.Remuxer]. Every AAC frame is a sync frame, so the cut
 *   lands within one frame (about 21 ms) of the times asked for.
 * - **Anything else** (WAV, FLAC, MP3, Ogg… imports): decoded and re-encoded as AAC-LC at the
 *   source's rate (resampled to 48 kHz if the encoder doesn't take it), keeping stereo as stereo.
 *
 * Blocking: run it on a background thread.
 */
object ClipCutter {
    private const val PART_EXT = "part"

    /**
     * Writes the audio of [source] from [startMs] to [endMs] to [output], replacing it. The clip is
     * written to a `.part` file first and renamed when it's complete, so [output] only ever holds
     * a whole clip; on any failure the `.part` file is deleted.
     *
     * [isActive] is checked as it goes: once it returns false the cut stops with a
     * [CancellationException]. Throws [IOException] if the audio can't be read or encoded, or
     * there's none in that stretch.
     */
    @Throws(IOException::class)
    fun cut(source: File, startMs: Long, endMs: Long, output: File, isActive: () -> Boolean = { true }) {
        if (endMs <= startMs) throw IOException("The clip is empty")
        if (!source.isFile) throw IOException("Audio file not found: ${source.name}")
        val part = File(output.parentFile, "${output.name}.$PART_EXT")
        part.delete()
        try {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(source.absolutePath)
                val track = audioTrack(extractor) ?: throw IOException("No audio track in ${source.name}")
                extractor.selectTrack(track)
                val format = extractor.getTrackFormat(track)
                val startUs = startMs * 1000
                val endUs = endMs * 1000
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                if (canRemux(format.getString(MediaFormat.KEY_MIME))) {
                    remux(extractor, format, startUs, endUs, part, isActive)
                } else {
                    Transcoder(extractor, format, startUs, endUs, part, isActive).run()
                }
            } finally {
                runCatching { extractor.release() }
            }
            output.delete()
            if (!part.renameTo(output)) throw IOException("Couldn't save ${output.name}")
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
    }

    /** The first audio track, like [io.github.adagar.jamcapture.analysis.AudioDecoder.open] picks. */
    private fun audioTrack(extractor: MediaExtractor): Int? =
        (0 until extractor.trackCount).firstOrNull { i ->
            extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }

    /** Copies the AAC frames in `[startUs, endUs)` into [out] as they are. */
    private fun remux(
        extractor: MediaExtractor,
        format: MediaFormat,
        startUs: Long,
        endUs: Long,
        out: File,
        isActive: () -> Boolean,
    ) {
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val track = muxer.addTrack(format)
            muxer.start()
            val buffer = ByteBuffer.allocate(maxOf(64 * 1024, format.getIntegerOr(MediaFormat.KEY_MAX_INPUT_SIZE, 0)))
            val info = MediaCodec.BufferInfo()
            var frames = 0L
            while (true) {
                if (!isActive()) throw CancellationException("Cut cancelled")
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val sampleUs = extractor.sampleTime
                if (sampleUs >= endUs) break
                if (inClip(sampleUs, startUs, endUs)) {
                    info.set(0, size, rebase(sampleUs, startUs), MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    muxer.writeSampleData(track, buffer, info)
                    frames++
                }
                extractor.advance()
            }
            if (frames == 0L) throw IOException("No audio in that stretch")
            muxer.stop()
        } finally {
            runCatching { muxer.release() }
        }
    }
}

/**
 * Decodes `[startUs, endUs)` of the selected track of [extractor] (already seeked to the start)
 * and encodes it as AAC into [out]. One thread drives both codecs: the decoder's output is held
 * in [pending] until the encoder has taken all of it, and only then is the decoder drained again.
 */
private class Transcoder(
    private val extractor: MediaExtractor,
    private val format: MediaFormat,
    private val startUs: Long,
    private val endUs: Long,
    private val out: File,
    private val isActive: () -> Boolean,
) {
    private companion object {
        const val TIMEOUT_US = 5_000L

        /** Once a codec's input has ended, this many empty polls in a row (~1 s) count as its end, as in AudioDecoder. */
        const val MAX_IDLE_POLLS = 200
    }

    private val decoded = MediaCodec.BufferInfo()
    private val encoded = MediaCodec.BufferInfo()
    private val pcm = Pcm16Reader()

    private var decoder: MediaCodec? = null
    private var encoder: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var muxerTrack = -1

    // The decoder's output format, which settles once it starts producing audio.
    private var rate = format.getIntegerOr(MediaFormat.KEY_SAMPLE_RATE, 0)
    private var channels = format.getIntegerOr(MediaFormat.KEY_CHANNEL_COUNT, 1)
    private var encoding = format.getIntegerOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)

    // The clip's format, set when the encoder starts on the first audio in the stretch.
    private var clipRate = 0
    private var clipChannels = 0
    private var resamplers: List<Resampler>? = null

    /** Decoded audio for the encoder, interleaved at the clip's rate and channels. */
    private var pending = ShortArray(8192)
    private var pendingPos = 0
    private var pendingLen = 0
    private var mapped = ShortArray(8192)
    private var framesQueued = 0L

    private var decoderInputDone = false
    private var decoderDone = false
    private var encoderInputDone = false
    private var encoderDone = false
    private var decoderIdle = 0
    private var encoderIdle = 0
    private var packetsWritten = 0L

    private val hasPending get() = pendingPos < pendingLen

    fun run() {
        try {
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw IOException("The audio track has no type")
            decoder = MediaCodec.createDecoderByType(mime).also {
                it.configure(format, null, null, 0)
                it.start()
            }
            while (!encoderDone) {
                if (!isActive()) throw CancellationException("Cut cancelled")
                if (!decoderInputDone && !decoderDone) feedDecoder()
                if (!decoderDone && !hasPending) drainDecoder()
                feedEncoder()
                drainEncoder()
            }
            if (packetsWritten == 0L) throw IOException("No audio in that stretch")
            muxer!!.stop()
        } finally {
            decoder?.let { runCatching { it.stop() }; runCatching { it.release() } }
            encoder?.let { runCatching { it.stop() }; runCatching { it.release() } }
            muxer?.let { runCatching { it.release() } }
        }
    }

    private fun feedDecoder() {
        val dec = decoder!!
        val index = dec.dequeueInputBuffer(0)
        if (index < 0) return
        val buffer = dec.getInputBuffer(index) ?: throw IOException("Decoder returned no input buffer")
        val size = extractor.readSampleData(buffer, 0)
        val sampleUs = extractor.sampleTime
        if (size < 0 || sampleUs >= endUs) {
            dec.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            decoderInputDone = true
        } else {
            dec.queueInputBuffer(index, 0, size, sampleUs, 0)
            extractor.advance()
        }
    }

    private fun drainDecoder() {
        val dec = decoder!!
        val index = dec.dequeueOutputBuffer(decoded, TIMEOUT_US)
        if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
            if (decoderInputDone && ++decoderIdle >= MAX_IDLE_POLLS) decoderDone = true
            return
        }
        decoderIdle = 0
        if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            applyDecoderFormat(dec.outputFormat)
            return
        }
        if (index < 0) return // the deprecated buffers-changed: nothing to do
        try {
            if (decoded.size > 0) {
                val buffer = dec.getOutputBuffer(index) ?: throw IOException("Decoder returned no output buffer")
                buffer.position(decoded.offset)
                buffer.limit(decoded.offset + decoded.size)
                val count = pcm.read(buffer.order(ByteOrder.nativeOrder()), encoding)
                accept(pcm.samples, count, decoded.presentationTimeUs)
            }
        } finally {
            dec.releaseOutputBuffer(index, false)
        }
        // Past the end of the stretch: nothing more to keep.
        if ((decoded.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || decoded.presentationTimeUs >= endUs) {
            decoderDone = true
        }
    }

    private fun applyDecoderFormat(output: MediaFormat) {
        val newRate = output.getIntegerOr(MediaFormat.KEY_SAMPLE_RATE, rate)
        val newChannels = output.getIntegerOr(MediaFormat.KEY_CHANNEL_COUNT, channels)
        if (encoder != null && (newRate != rate || newChannels != channels)) {
            throw IOException("The audio changes format partway through")
        }
        rate = newRate
        channels = newChannels
        encoding = output.getIntegerOr(MediaFormat.KEY_PCM_ENCODING, encoding)
    }

    /** Keeps the part of a decoded buffer (interleaved, starting at [ptsUs]) that's in the stretch. */
    private fun accept(samples: ShortArray, count: Int, ptsUs: Long) {
        if (rate <= 0) throw IOException("Decoder reported a sample rate of $rate Hz")
        if (channels < 1) throw IOException("Decoder reported $channels channels")
        val frames = count / channels
        val keep = keptFrames(ptsUs, frames, rate, startUs, endUs)
        if (keep.isEmpty()) return
        if (encoder == null) startEncoder()

        // Map to the clip's channels: as they are, or mixed to mono.
        val outChannels = clipChannels
        val keptFrames = keep.last - keep.first + 1
        if (mapped.size < keptFrames * outChannels) mapped = ShortArray(keptFrames * outChannels)
        var dst = 0
        for (f in keep) {
            val src = f * channels
            if (outChannels == channels) {
                for (c in 0 until channels) mapped[dst++] = samples[src + c]
            } else {
                var sum = 0
                for (c in 0 until channels) sum += samples[src + c]
                mapped[dst++] = (sum / channels).toShort()
            }
        }

        val converters = resamplers
        if (converters == null) {
            setPending(mapped, dst)
            return
        }
        // Resample each channel on its own, then interleave them again.
        val channel = ShortArray(keptFrames)
        val resampled = converters.mapIndexed { c, converter ->
            for (f in 0 until keptFrames) channel[f] = mapped[f * outChannels + c]
            converter.process(channel, keptFrames)
        }
        val outFrames = resampled.minOf { it.size }
        val interleaved = ShortArray(outFrames * outChannels)
        for (f in 0 until outFrames) {
            for (c in 0 until outChannels) {
                interleaved[f * outChannels + c] =
                    (resampled[c][f] * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
            }
        }
        setPending(interleaved, interleaved.size)
    }

    private fun setPending(samples: ShortArray, length: Int) {
        if (pending.size < length) pending = ShortArray(length)
        samples.copyInto(pending, 0, 0, length)
        pendingPos = 0
        pendingLen = length
    }

    private fun startEncoder() {
        clipRate = encoderRateFor(rate)
        clipChannels = clipChannelsFor(channels)
        if (clipRate != rate) resamplers = List(clipChannels) { Resampler(rate, clipRate) }
        val encoderFormat = MediaFormat.createAudioFormat(AAC_MIME, clipRate, clipChannels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, CLIP_BIT_RATE_PER_CHANNEL * clipChannels)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        encoder = MediaCodec.createEncoderByType(AAC_MIME).also {
            it.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            it.start()
        }
        muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    private fun feedEncoder() {
        val enc = encoder
        if (enc == null) {
            // The decoder finished without a single sample in the stretch.
            if (decoderDone) throw IOException("No audio in that stretch")
            return
        }
        while (!encoderInputDone) {
            if (!hasPending && !decoderDone) return
            val index = enc.dequeueInputBuffer(0)
            if (index < 0) return
            val buffer = enc.getInputBuffer(index) ?: throw IOException("Encoder returned no input buffer")
            val ptsUs = framesQueued * 1_000_000 / clipRate
            if (!hasPending) {
                enc.queueInputBuffer(index, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                encoderInputDone = true
                return
            }
            buffer.clear()
            val shorts = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
            val n = minOf(pendingLen - pendingPos, shorts.remaining()) / clipChannels * clipChannels
            if (n <= 0) throw IOException("Encoder input buffer is too small")
            shorts.put(pending, pendingPos, n)
            enc.queueInputBuffer(index, 0, n * 2, ptsUs, 0)
            pendingPos += n
            framesQueued += n / clipChannels
        }
    }

    private fun drainEncoder() {
        val enc = encoder ?: return
        while (true) {
            // Wait a little only when there's nothing else to do meanwhile; otherwise the decoder's
            // own wait paces the loop.
            val timeout = if (encoderInputDone || decoderDone || hasPending) TIMEOUT_US else 0L
            val index = enc.dequeueOutputBuffer(encoded, timeout)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (encoderInputDone && ++encoderIdle >= MAX_IDLE_POLLS) encoderDone = true
                return
            }
            encoderIdle = 0
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (muxerTrack >= 0) throw IOException("Encoder changed format twice")
                val mux = muxer!!
                muxerTrack = mux.addTrack(enc.outputFormat)
                mux.start()
                continue
            }
            if (index < 0) continue
            try {
                // The codec config also arrives in the output format, which the muxer already has.
                val isConfig = (encoded.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (!isConfig && encoded.size > 0) {
                    if (muxerTrack < 0) throw IOException("Encoder produced audio before its format")
                    val buffer = enc.getOutputBuffer(index) ?: throw IOException("Encoder returned no output buffer")
                    buffer.position(encoded.offset)
                    buffer.limit(encoded.offset + encoded.size)
                    muxer!!.writeSampleData(muxerTrack, buffer, encoded)
                    packetsWritten++
                }
            } finally {
                enc.releaseOutputBuffer(index, false)
            }
            if ((encoded.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                encoderDone = true
                return
            }
        }
    }
}

private fun MediaFormat.getIntegerOr(key: String, default: Int): Int =
    if (containsKey(key)) getInteger(key) else default
