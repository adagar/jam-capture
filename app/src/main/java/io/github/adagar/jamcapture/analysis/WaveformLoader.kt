package io.github.adagar.jamcapture.analysis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** Decodes a stretch of a session's audio into a [Waveform], for the slice editor's zoom. */
object WaveformLoader {
    /**
     * Decodes `[fromMs, toMs)` of [audioPath] into [columns] columns. Seeks there rather than
     * decoding from the start, so a minute of an hour-long recording takes a fraction of a second.
     * Cancellable between decoder steps. Throws [IOException] if the audio can't be read.
     */
    suspend fun load(audioPath: String, fromMs: Long, toMs: Long, columns: Int): Waveform =
        withContext(Dispatchers.IO) {
            val acc = WaveformAccumulator(fromMs, toMs, columns)
            AudioDecoder.open(File(audioPath)).use { decoder ->
                if (fromMs > 0) decoder.seekTo(fromMs * 1000)
                val onChunk: (ShortArray, Int, Long) -> Unit = { samples, length, startUs ->
                    acc.push(samples, length, startUs, decoder.sampleRate)
                }
                while (!acc.complete && decoder.step(onChunk)) {
                    coroutineContext.ensureActive()
                }
            }
            acc.build()
        }
}
