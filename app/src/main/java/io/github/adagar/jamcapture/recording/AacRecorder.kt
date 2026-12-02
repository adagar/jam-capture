package io.github.adagar.jamcapture.recording

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Process
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteOrder

data class AudioSourceOption(val source: Int, val label: String)

object AudioSources {
    /**
     * Microphone modes to try, best first. "Unprocessed" skips the phone's automatic
     * gain control and noise suppression, which would otherwise pump the volume
     * around a loud band and blur the gaps between songs.
     */
    fun preferred(context: Context): List<AudioSourceOption> {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val unprocessed = audioManager
            ?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        return buildList {
            if (unprocessed) add(AudioSourceOption(MediaRecorder.AudioSource.UNPROCESSED, "Unprocessed"))
            add(AudioSourceOption(MediaRecorder.AudioSource.MIC, "Standard"))
        }
    }
}

/**
 * Records mono 48 kHz audio from the microphone and encodes it to AAC-LC on a
 * background thread, writing ADTS frames to [output] as they are produced.
 */
class AacRecorder(
    private val output: File,
    /** Called about 20 times a second on the recording thread, with the elapsed time in ms. */
    private val onLevel: (LevelReading, Long) -> Unit,
    /** Called on the recording thread if recording fails part-way. What was written so far is kept. */
    private val onError: (Throwable) -> Unit,
) {
    companion object {
        const val SAMPLE_RATE = 48_000
        const val BIT_RATE = 128_000
        private const val CHUNK_SAMPLES = 1024
        private const val CODEC_TIMEOUT_US = 10_000L
    }

    @Volatile private var running = false
    private var thread: Thread? = null

    /** Opens the mic with the first working source in [sources] and starts recording. Returns the source used. */
    @SuppressLint("MissingPermission") // The caller checks RECORD_AUDIO before starting.
    fun start(sources: List<AudioSourceOption>): AudioSourceOption {
        check(thread == null) { "Already started" }
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        require(minBuffer > 0) { "This phone can't record 48 kHz audio" }
        val bufferBytes = maxOf(minBuffer * 4, SAMPLE_RATE) // at least half a second

        var record: AudioRecord? = null
        var chosen: AudioSourceOption? = null
        for (option in sources) {
            val candidate = try {
                AudioRecord(
                    option.source, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, bufferBytes,
                )
            } catch (e: Exception) {
                null
            }
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                record = candidate
                chosen = option
                break
            }
            candidate?.release()
        }
        if (record == null || chosen == null) throw IOException("Couldn't open the microphone")

        var codec: MediaCodec? = null
        var out: OutputStream? = null
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK_SAMPLES * 2)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            // A small buffer, so at most about a second of audio sits in memory unwritten.
            out = BufferedOutputStream(FileOutputStream(output), 16 * 1024)
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IOException("The microphone is in use by another app")
            }
        } catch (e: Exception) {
            runCatching { out?.close() }
            runCatching { codec?.release() }
            record.release()
            throw e
        }

        running = true
        val mic: AudioRecord = record
        val encoder: MediaCodec = codec!!
        val stream: OutputStream = out!!
        thread = Thread({ loop(mic, encoder, stream) }, "AacRecorder").apply { start() }
        return chosen
    }

    /** Stops recording and blocks until everything is flushed to disk. Safe to call more than once. */
    fun stop() {
        running = false
        thread?.join()
    }

    private fun loop(record: AudioRecord, codec: MediaCodec, out: OutputStream) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val pcm = ShortArray(CHUNK_SAMPLES)
        val info = MediaCodec.BufferInfo()
        val meter = LevelMeter(SAMPLE_RATE)
        var samples = 0L
        var eosQueued = false
        var done = false
        var failure: Throwable? = null

        try {
            while (!done) {
                if (!eosQueued) {
                    val stopping = !running
                    val n = if (stopping) 0 else record.read(pcm, 0, pcm.size)
                    if (n < 0) throw IOException("Microphone read failed ($n)")
                    if (n > 0) meter.process(pcm, n)?.let { onLevel(it, samples * 1000 / SAMPLE_RATE) }

                    var offset = 0
                    while (offset < n || (stopping && !eosQueued)) {
                        val index = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                        if (index < 0) {
                            done = drain(codec, info, out, 0)
                            continue
                        }
                        val buffer = codec.getInputBuffer(index)!!
                        buffer.clear()
                        val count = minOf(n - offset, buffer.capacity() / 2)
                        buffer.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, offset, count)
                        val flags = if (stopping) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                        codec.queueInputBuffer(index, 0, count * 2, samples * 1_000_000 / SAMPLE_RATE, flags)
                        samples += count
                        offset += count
                        if (stopping) eosQueued = true
                    }
                }
                if (!done) done = drain(codec, info, out, if (eosQueued) CODEC_TIMEOUT_US else 0)
            }
        } catch (t: Throwable) {
            failure = t
        } finally {
            runCatching { out.flush() }
            runCatching { out.close() }
            runCatching { record.stop() }
            record.release()
            runCatching { codec.stop() }
            codec.release()
        }
        failure?.let(onError)
    }

    /** Writes every encoded frame that's ready. Returns true once the end of the stream has been written. */
    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo, out: OutputStream, timeoutUs: Long): Boolean {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, timeoutUs)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return false
            if (index < 0) continue // format or buffer changes; nothing to write

            val buffer = codec.getOutputBuffer(index)!!
            val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
            if (info.size > 0 && !isConfig) {
                val packet = ByteArray(info.size + AdtsHeader.SIZE)
                AdtsHeader.write(packet, packet.size, SAMPLE_RATE, 1)
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                buffer.get(packet, AdtsHeader.SIZE, info.size)
                out.write(packet)
            }
            codec.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
        }
    }
}
