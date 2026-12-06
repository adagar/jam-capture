package io.github.adagar.jamcapture.data

import android.content.Context
import android.util.Log
import io.github.adagar.jamcapture.analysis.AnalysisScheduler
import io.github.adagar.jamcapture.analysis.featuresFileFor
import io.github.adagar.jamcapture.recording.RecorderState
import io.github.adagar.jamcapture.recording.RecordingFiles
import io.github.adagar.jamcapture.recording.Remuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Turns finished (or interrupted) recordings into saved sessions. */
object SessionStore {
    private const val TAG = "SessionStore"
    private const val MIN_DURATION_US = 1_000_000L

    /** Serializes finalizing, so a stop and a recovery can't process the same file at once. */
    private val mutex = Mutex()

    /**
     * Repackages [inProgress] as .m4a and records it in the database.
     * Returns the new session, or null if there was nothing worth keeping.
     */
    suspend fun finalizeRecording(
        context: Context,
        inProgress: File,
        startedAt: Long,
        sourceLabel: String,
    ): Session? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val dao = AppDatabase.get(context).sessionDao()
            if (!inProgress.exists()) return@withLock null
            if (dao.countStartedAt(startedAt) > 0) {
                // Already saved; we were interrupted before cleaning up.
                inProgress.delete()
                return@withLock null
            }

            val m4a = RecordingFiles.finalFileFor(inProgress)
            val (audio, durationUs) = try {
                m4a to Remuxer.adtsToM4a(inProgress, m4a)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't repackage ${inProgress.name}; keeping the raw AAC file", e)
                inProgress to Remuxer.estimateAdtsDurationUs(inProgress)
            }

            if (durationUs < MIN_DURATION_US) {
                audio.delete()
                inProgress.delete()
                return@withLock null
            }

            val session = Session(
                startedAt = startedAt,
                durationMs = durationUs / 1000,
                audioPath = audio.absolutePath,
                sizeBytes = audio.length(),
                audioSource = sourceLabel,
            )
            val id = dao.insert(session)
            if (audio != inProgress) inProgress.delete()
            try {
                AnalysisScheduler.enqueue(context, id)
            } catch (e: Exception) {
                // The session is saved; the next app start queues its analysis.
                Log.w(TAG, "Couldn't queue analysis of session $id", e)
            }
            session.copy(id = id)
        }
    }

    /** Saves any recording that was cut off by a crash or the system. Returns how many were recovered. */
    suspend fun recoverInterrupted(context: Context): Int {
        // A session whose repackaging failed keeps its raw .aac as its audio. That file is
        // saved, not interrupted, and must never be touched by recovery.
        val savedAudio = withContext(Dispatchers.IO) {
            AppDatabase.get(context).sessionDao().audioPaths().map { File(it).absoluteFile }.toSet()
        }
        var recovered = 0
        for (file in RecordingFiles.interrupted(context)) {
            if (file == RecorderState.activeFile || file.absoluteFile in savedAudio) continue
            val startedAt = RecordingFiles.startedAtFromName(file.name) ?: file.lastModified()
            val result = runCatching { finalizeRecording(context, file, startedAt, "Recovered") }
            result.exceptionOrNull()?.let { Log.w(TAG, "Recovery failed for ${file.name}", it) }
            if (result.getOrNull() != null) recovered++
        }
        return recovered
    }

    suspend fun delete(context: Context, session: Session) = withContext(Dispatchers.IO) {
        runCatching { AnalysisScheduler.cancel(context, session.id) }
            .onFailure { Log.w(TAG, "Couldn't cancel analysis of session ${session.id}", it) }
        File(session.audioPath).delete()
        featuresFileFor(session.audioPath).delete()
        AppDatabase.get(context).sessionDao().delete(session)
    }
}
