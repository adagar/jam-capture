package io.github.adagar.jamcapture.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.data.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** There isn't room in the app's cache for the clip. */
class NotEnoughSpaceException : IOException("Not enough space for the clip")

/**
 * Cuts songs out of sessions into the share cache (`cache/shared/clips/`, under the FileProvider's
 * `shared` path) for the share sheet. Nothing is kept: clips older than a day are deleted at the
 * next export, and Android may clear the cache whenever it needs room.
 */
object ClipExporter {
    private const val DIR = "shared/clips"

    /** Clips are kept this long, so an app the clip was shared to can still read it a while later. */
    private const val KEEP_MS = 24 * 60 * 60 * 1000L

    /**
     * Cuts [segment] of [session] (song or short bit [number], counting from 1) into the share
     * cache and returns a content URI the share sheet can hand on. Cancelling the coroutine stops
     * the cut and leaves no file behind.
     */
    suspend fun export(context: Context, session: Session, segment: Segment, number: Int): Uri =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, DIR).apply { mkdirs() }
            deleteOld(dir, System.currentTimeMillis())
            if (dir.usableSpace < clipSpaceNeeded(segment.durationMs)) throw NotEnoughSpaceException()
            val file = File(dir, clipFileName(session.startedAt, segment.kind, number))
            val scope = this
            ClipCutter.cut(File(session.audioPath), segment.startMs, segment.endMs, file) { scope.isActive }
            ensureActive()
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }

    /** Deletes clips older than [KEEP_MS], and any half-written ones (only one cut runs at a time). */
    private fun deleteOld(dir: File, nowMs: Long) {
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part") || nowMs - file.lastModified() > KEEP_MS) file.delete()
        }
    }
}
