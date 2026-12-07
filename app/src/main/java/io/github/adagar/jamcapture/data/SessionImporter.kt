package io.github.adagar.jamcapture.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import io.github.adagar.jamcapture.analysis.AnalysisScheduler
import io.github.adagar.jamcapture.analysis.featuresFileFor
import io.github.adagar.jamcapture.recording.RecordingFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Imports existing recordings (e.g. from the phone's recorder app) as sessions.
 *
 * Each picked file is checked (has audio, at least a second long), copied into
 * [RecordingFiles.importedDir] (the original is only read, never changed), saved as a session
 * with [SOURCE_LABEL] as its source, and queued for analysis like a new recording. A file matching
 * a session (see [duplicateWindow]) counts as "already here" and is left alone, so importing the
 * same files again is harmless.
 *
 * Imports run one file at a time in a scope of their own, so they carry on when the user leaves
 * the Sessions screen. If the process dies partway, the files not yet imported simply aren't;
 * their half-copied `.part` file is deleted at the next start ([cleanUpLeftovers]).
 *
 * The picker's read access belongs to the Activity that got it, so [start] makes it persistable
 * (the import can outlive the Activity) and each file's grant is released once it's done.
 */
object SessionImporter {
    private const val TAG = "SessionImporter"

    /** [Session.audioSource] of imported sessions. */
    const val SOURCE_LABEL = "Imported"

    private const val BUFFER_BYTES = 64 * 1024
    private const val MIN_DURATION_MS = 1_000L

    /** Free space left over after a copy, so recording and the database still have room. */
    private const val SPACE_MARGIN_BYTES = 100L * 1024 * 1024

    /** For a file of unknown size: assume up to 256 kbps (32 KB per second). */
    private const val ESTIMATED_BYTES_PER_SECOND = 32_000L

    /** Publish copy progress at most this often (in bytes copied). */
    private const val PROGRESS_STEP_BYTES = 512L * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Held for a whole import run and by [cleanUpLeftovers], so cleanup never sees a live `.part`. */
    private val runLock = Mutex()

    private var job: Job? = null

    private val _progress = MutableStateFlow<ImportProgress?>(null)

    /** The import in progress, or null when none is running. */
    val progress: StateFlow<ImportProgress?> = _progress.asStateFlow()

    private val _result = MutableStateFlow<ImportResult?>(null)

    /** The last import's outcome, until [acknowledge]d (shown as a toast). */
    val result: StateFlow<ImportResult?> = _result.asStateFlow()

    /**
     * Starts importing [uris] (content URIs from the document picker). Returns false, doing
     * nothing, if there's nothing to import or an import is already running.
     */
    fun start(context: Context, uris: List<Uri>): Boolean {
        val app = context.applicationContext
        val files = uris.distinct()
        if (files.isEmpty()) return false
        synchronized(this) {
            // Not isActive: a stopped import still finishes saving its current file.
            if (job?.isCompleted == false) return false
            for (uri in files) {
                // Keeps read access after the picking Activity is gone. Not every provider
                // allows it; those files are then read while the access lasts.
                runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            // Published before the job starts, so the UI shows the import (and disables the
            // import key) straight away.
            _progress.value = ImportProgress(1, files.size, "", 0L, 0L, 0, 0, 0)
            val ran = AtomicBoolean(false)
            val started = scope.launch {
                runLock.withLock {
                    ran.set(true)
                    importAll(app, files)
                }
            }
            job = started
            // Runs however the job ends, including stopped before importAll began (e.g. while
            // start-up cleanup held the lock), so the panel never stays up.
            started.invokeOnCompletion {
                for (uri in files) releaseRead(app, uri)
                synchronized(this) {
                    if (job === started) {
                        if (!ran.get()) _result.value = ImportResult(0, 0, 0, null, stopped = true)
                        _progress.value = null
                    }
                }
            }
        }
        return true
    }

    private fun releaseRead(context: Context, uri: Uri) {
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** Stops the running import after the current file's copy is abandoned. Imported files stay. */
    fun stop() {
        synchronized(this) { job }?.cancel()
    }

    /** Clears [result] once the UI has shown it. */
    fun acknowledge(shown: ImportResult) {
        _result.compareAndSet(shown, null)
    }

    /**
     * Deletes what an import cut off by the process dying can leave: half-copied `.part` files,
     * and copies that were named but never saved as a session. Call at app start.
     */
    suspend fun cleanUpLeftovers(context: Context) = withContext(Dispatchers.IO) {
        runLock.withLock {
            for (file in RecordingFiles.leftoverImportParts(context)) {
                if (file.delete()) Log.i(TAG, "Deleted a half-copied import: ${file.name}")
            }
            // No import runs while runLock is held, and a copy is renamed and inserted under the
            // session lock, so a copy with no row now never will have one.
            SessionStore.withSessionLock {
                val known = try {
                    AppDatabase.get(context).sessionDao().audioPaths().mapTo(HashSet()) { File(it).name }
                } catch (e: Exception) {
                    Log.w(TAG, "Couldn't list sessions; leaving imported copies alone", e)
                    return@withSessionLock
                }
                for (file in RecordingFiles.importedCopies(context, AUDIO_EXTENSIONS)) {
                    if (file.name in known) continue
                    if (file.delete()) {
                        featuresFileFor(file.absolutePath).delete()
                        Log.i(TAG, "Deleted an import that was never saved: ${file.name}")
                    }
                }
            }
        }
    }

    private class Tally {
        var imported = 0
        var skipped = 0
        var duplicates = 0
        var firstSkipReason: SkipReason? = null
    }

    private sealed interface Outcome {
        data object Imported : Outcome
        data object Duplicate : Outcome
        data class Skipped(val reason: SkipReason) : Outcome
    }

    private suspend fun importAll(context: Context, uris: List<Uri>) {
        val tally = Tally()
        var stopped = false
        try {
            for ((i, uri) in uris.withIndex()) {
                currentCoroutineContext().ensureActive()
                val outcome = try {
                    importOne(context, uri, i + 1, uris.size, tally)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Couldn't import $uri", e)
                    Outcome.Skipped(SkipReason.UNREADABLE)
                } finally {
                    releaseRead(context, uri)
                }
                when (outcome) {
                    Outcome.Imported -> tally.imported++
                    Outcome.Duplicate -> tally.duplicates++
                    is Outcome.Skipped -> {
                        Log.i(TAG, "Skipped $uri: ${outcome.reason}")
                        tally.skipped++
                        if (tally.firstSkipReason == null) tally.firstSkipReason = outcome.reason
                    }
                }
            }
        } catch (e: CancellationException) {
            stopped = true
            throw e
        } finally {
            _result.value = ImportResult(
                imported = tally.imported,
                duplicates = tally.duplicates,
                skipped = tally.skipped,
                firstSkipReason = tally.firstSkipReason,
                stopped = stopped,
            )
            _progress.value = null
        }
    }

    private suspend fun importOne(context: Context, uri: Uri, index: Int, total: Int, tally: Tally): Outcome {
        val resolver = context.contentResolver
        val (displayName, size) = queryNameAndSize(resolver, uri)
        val name = displayName ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Recording"
        fun publish(copied: Long) {
            _progress.value = ImportProgress(
                index = index,
                total = total,
                fileName = name,
                bytesCopied = copied,
                bytesTotal = size ?: 0L,
                imported = tally.imported,
                skipped = tally.skipped,
                duplicates = tally.duplicates,
            )
        }
        publish(0L)

        val probe = probe(context, uri) ?: return Outcome.Skipped(SkipReason.UNREADABLE)
        if (!probe.hasAudio) return Outcome.Skipped(SkipReason.NOT_AUDIO)
        if (probe.durationMs < MIN_DURATION_MS) return Outcome.Skipped(SkipReason.TOO_SHORT)

        // When it started, from the file's own date and its last change (see importStartTime).
        // Failing both, now, which can't be recognised on a re-import.
        val startedAt: Long? = importStartTime(probe.dateMs, queryLastModified(resolver, uri), probe.durationMs)
        val dao = AppDatabase.get(context).sessionDao()
        suspend fun alreadyHere(): Boolean {
            if (startedAt == null) return false
            val w = duplicateWindow(startedAt, probe.durationMs)
            return dao.countSimilar(w.fromStartedAt, w.toStartedAt, w.minDurationMs, w.maxDurationMs) > 0
        }
        if (alreadyHere()) return Outcome.Duplicate

        val expectedBytes = size ?: (probe.durationMs / 1000 + 1) * ESTIMATED_BYTES_PER_SECOND
        if (RecordingFiles.freeBytes(context) < expectedBytes + SPACE_MARGIN_BYTES) {
            return Outcome.Skipped(SkipReason.NO_SPACE)
        }

        val extension = importExtension(
            displayName,
            resolver.getType(uri)?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) },
        )
        val part = RecordingFiles.newImportPartFile(context)
        var committed = false
        try {
            val copied = try {
                copy(resolver, uri, part) { publish(it) }
            } catch (e: IOException) {
                Log.w(TAG, "Copying $name failed", e)
                val full = RecordingFiles.freeBytes(context) < SPACE_MARGIN_BYTES
                return Outcome.Skipped(if (full) SkipReason.NO_SPACE else SkipReason.COPY_FAILED)
            }
            if (!copied) return Outcome.Skipped(SkipReason.UNREADABLE)

            // Once copied, finish saving it even if the import is stopped now.
            return withContext(NonCancellable) {
                SessionStore.withSessionLock<Outcome> {
                    // Checked again under the lock, against a session saved meanwhile.
                    if (alreadyHere()) return@withSessionLock Outcome.Duplicate
                    // Start times stay unique: moved on a millisecond past any session that has it.
                    var at = startedAt ?: System.currentTimeMillis()
                    while (dao.countStartedAt(at) > 0) at++
                    val target = RecordingFiles.importedFile(context, at, extension)
                    moveReplacing(part, target)
                    committed = true
                    val session = Session(
                        startedAt = at,
                        durationMs = probe.durationMs,
                        audioPath = target.absolutePath,
                        sizeBytes = target.length(),
                        audioSource = SOURCE_LABEL,
                    )
                    val id = try {
                        dao.insert(session)
                    } catch (e: Exception) {
                        target.delete()
                        throw e
                    }
                    try {
                        AnalysisScheduler.enqueue(context, id)
                    } catch (e: Exception) {
                        // The session is saved; the next app start queues its analysis.
                        Log.w(TAG, "Couldn't queue analysis of session $id", e)
                    }
                    Outcome.Imported
                }
            }
        } finally {
            if (!committed) part.delete()
        }
    }

    /** The picker's display name and size of [uri], each null if the provider doesn't say. */
    private fun queryNameAndSize(resolver: ContentResolver, uri: Uri): Pair<String?, Long?> =
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (!c.moveToFirst()) return@use (null to null)
                    val nameIndex = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = c.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIndex >= 0 && !c.isNull(nameIndex)) c.getString(nameIndex) else null
                    val size = if (sizeIndex >= 0 && !c.isNull(sizeIndex)) c.getLong(sizeIndex) else null
                    name to size?.takeIf { it > 0 }
                } ?: (null to null)
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read the name and size of $uri", e)
            null to null
        }

    /** When the document was last changed, in epoch ms, or null if the provider doesn't say. */
    private fun queryLastModified(resolver: ContentResolver, uri: Uri): Long? =
        try {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)
                ?.use { c ->
                    val i = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    if (c.moveToFirst() && i >= 0 && !c.isNull(i)) c.getLong(i).takeIf { it > 0 } else null
                }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read when $uri was last changed", e)
            null
        }

    /** What [probe] found out about a file. [dateMs] is when it was recorded, if the file says. */
    private class Probe(val hasAudio: Boolean, val durationMs: Long, val dateMs: Long?)

    /** Reads a file's length, recording date and whether it has audio. Null if it can't be read. */
    private fun probe(context: Context, uri: Uri): Probe? {
        var metadataDurationMs: Long? = null
        var dateMs: Long? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            metadataDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.trim()?.toLongOrNull()
            dateMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                ?.let { parseMetadataDate(it) }
        } catch (e: Exception) {
            // The extractor below decides whether the file is usable.
            Log.w(TAG, "Couldn't read metadata of $uri", e)
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var audio: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audio = format
                    break
                }
            }
            if (audio == null) {
                Probe(hasAudio = false, durationMs = 0L, dateMs = dateMs)
            } else {
                val trackDurationMs =
                    if (audio.containsKey(MediaFormat.KEY_DURATION)) audio.getLong(MediaFormat.KEY_DURATION) / 1000 else 0L
                val durationMs = metadataDurationMs?.takeIf { it > 0 } ?: trackDurationMs
                Probe(hasAudio = true, durationMs = durationMs, dateMs = dateMs)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open $uri", e)
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    /**
     * Copies [uri] into [target], 64 KB at a time, calling [onProgress] with the bytes copied so
     * far. Stops (throwing CancellationException) if the import is stopped. Returns false if the
     * provider couldn't open the file.
     */
    private suspend fun copy(
        resolver: ContentResolver,
        uri: Uri,
        target: File,
        onProgress: (Long) -> Unit,
    ): Boolean {
        val input = try {
            resolver.openInputStream(uri)
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission to read $uri", e)
            null
        } ?: return false
        input.use { source ->
            FileOutputStream(target).use { out ->
                val buffer = ByteArray(BUFFER_BYTES)
                var copied = 0L
                var lastPublished = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = source.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    copied += n
                    if (copied - lastPublished >= PROGRESS_STEP_BYTES) {
                        lastPublished = copied
                        onProgress(copied)
                    }
                }
                out.fd.sync()
                onProgress(copied)
            }
        }
        return true
    }

    /** Renames [from] to [to] (same folder), atomically where the file system allows. */
    private fun moveReplacing(from: File, to: File) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
