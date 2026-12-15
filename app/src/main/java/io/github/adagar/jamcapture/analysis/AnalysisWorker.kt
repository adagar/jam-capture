package io.github.adagar.jamcapture.analysis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.adagar.jamcapture.MainActivity
import io.github.adagar.jamcapture.R
import io.github.adagar.jamcapture.data.AnalysisState
import io.github.adagar.jamcapture.data.AppDatabase
import io.github.adagar.jamcapture.data.Session
import io.github.adagar.jamcapture.data.SessionDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Analyzes one session: decodes its audio, runs YAMNet on every 0.5 s frame and
 * saves the per-frame features next to the audio. Runs as a foreground job so an
 * hour-long session can finish with the app in the background.
 *
 * Input: [KEY_SESSION_ID]. Progress: [KEY_PROGRESS], 0..100.
 */
class AnalysisWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_SESSION_ID = "sessionId"
        const val KEY_PROGRESS = "progress"

        private const val TAG = "AnalysisWorker"
        private const val CHANNEL_ID = "analysis"
        private const val NOTIFICATION_ID_BASE = 1000
        private const val NOTIFY_EVERY_PERCENT = 5

        /** How much of the app's recent log a failure report keeps. */
        private const val LOG_LINES = 300
        private const val MAX_LOG_CHARS = 24_000

        /** One analysis at a time in this process; each already uses two inference threads. */
        private val analysisLock = Mutex()
    }

    private val sessionId: Long get() = inputData.getLong(KEY_SESSION_ID, -1L)

    override suspend fun doWork(): Result {
        val id = sessionId
        if (id < 0) {
            Log.e(TAG, "No session id given")
            return Result.failure()
        }
        val dao = AppDatabase.get(applicationContext).sessionDao()
        // Go foreground right away, before waiting for another session's analysis to finish.
        // Jobs usually start while the app is in the foreground, when that's allowed; asking
        // only after the wait would often be refused on Android 12+ and leave the job subject
        // to the 10-minute limit for background work.
        val inForeground = tryShowForeground(id, 0, waiting = analysisLock.isLocked)
        return analysisLock.withLock { analyzeSession(dao, id, inForeground) }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = createForegroundInfo(sessionId, 0, waiting = false)

    private suspend fun analyzeSession(dao: SessionDao, id: Long, inForeground: Boolean): Result {
        val session = dao.get(id) ?: return Result.success() // deleted; nothing to do
        val trace = AnalysisTrace()
        val started = System.currentTimeMillis()
        if (!File(session.audioPath).isFile) {
            Log.w(TAG, "Audio for session $id is missing: ${session.audioPath}")
            recordFailure(dao, session, null, trace, started, inForeground)
            return Result.failure()
        }

        return try {
            dao.setAnalysisState(id, AnalysisState.RUNNING)
            setProgress(workDataOf(KEY_PROGRESS to 0))
            if (inForeground) tryShowForeground(id, 0, waiting = false)
            val frameCount = withContext(Dispatchers.Default) { analyze(dao, session, inForeground, trace) }
            Log.i(TAG, "Analyzed session $id: $frameCount frames in ${System.currentTimeMillis() - started} ms")
            if (dao.get(id) == null) {
                // Deleted while we were working: don't leave the features file behind.
                featuresFileFor(session.audioPath).delete()
            } else {
                dao.setAnalysisState(id, AnalysisState.DONE)
            }
            Result.success()
        } catch (e: CancellationException) {
            // Stopped by the system or replaced/cancelled by the app. Leave it pending so it's
            // picked up again (WorkManager retries stopped work; app start re-queues it too).
            // If it was cancelled because the session was deleted, a features file written
            // just before the cancel arrived must not be left behind.
            withContext(NonCancellable) {
                val stillExists = runCatching { dao.get(id) != null }.getOrDefault(true)
                if (stillExists) setStateQuietly(dao, id, AnalysisState.PENDING)
                else featuresFileFor(session.audioPath).delete()
            }
            throw e
        } catch (e: Throwable) {
            // Throwable, not Exception: errors such as running out of memory or a native library
            // that won't load should be explained too, not crash the job and leave it "running".
            if (isStopped) {
                withContext(NonCancellable) { setStateQuietly(dao, id, AnalysisState.PENDING) }
            } else {
                Log.e(TAG, "Analysis of session $id failed while ${trace.stage.label}", e)
                withContext(NonCancellable) { recordFailure(dao, session, e, trace, started, inForeground) }
            }
            Result.failure()
        }
    }

    /**
     * Marks the session FAILED with why: a short reason for the session screen and a full report
     * (what it was doing, how far it got, the phone, the stack trace and recent log) to share.
     */
    private suspend fun recordFailure(
        dao: SessionDao,
        session: Session,
        error: Throwable?,
        trace: AnalysisTrace,
        startedMs: Long,
        inForeground: Boolean,
    ) {
        try {
            val failure = withContext(Dispatchers.IO) {
                val audio = File(session.audioPath)
                AnalysisFailure(
                    error = error,
                    stage = trace.stage,
                    reachedMs = trace.reachedMs,
                    sessionId = session.id,
                    sessionStartedAt = session.startedAt,
                    sessionDurationMs = session.durationMs,
                    sessionSource = session.audioSource,
                    audioName = audio.name,
                    audioExists = audio.isFile,
                    audioBytes = if (audio.isFile) audio.length() else 0L,
                    savedAudioBytes = session.sizeBytes,
                    freeBytes = audio.parentFile?.usableSpace,
                    frames = trace.frames,
                    mime = trace.mime,
                    sampleRate = trace.sampleRate,
                    channels = trace.channels,
                    containerDurationUs = trace.containerDurationUs,
                    elapsedMs = System.currentTimeMillis() - startedMs,
                    inForeground = inForeground,
                    attempt = runAttemptCount + 1,
                    appVersion = appVersion(),
                    device = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} " +
                        "(SDK ${Build.VERSION.SDK_INT})",
                    failedAt = System.currentTimeMillis(),
                    log = recentLog(),
                )
            }
            dao.setFailed(session.id, failure.reason, failure.report)
        } catch (e: Throwable) {
            Log.w(TAG, "Couldn't record why session ${session.id} failed", e)
            setStateQuietly(dao, session.id, AnalysisState.FAILED)
        }
    }

    private fun appVersion(): String =
        try {
            val info = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
            "${info.versionName} (build ${info.longVersionCode})"
        } catch (e: Exception) {
            "unknown"
        }

    /** The last lines this process logged (ours and the media framework's), or null. */
    private fun recentLog(): String? =
        try {
            val process = ProcessBuilder(
                "logcat", "-d", "-v", "time", "-t", LOG_LINES.toString(), "--pid=${Process.myPid()}",
            ).redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroy()
            text.takeLast(MAX_LOG_CHARS).ifBlank { null }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read the log", e)
            null
        }

    /** Decodes, classifies and saves features. Returns the number of frames written. */
    private suspend fun analyze(
        dao: SessionDao,
        session: Session,
        inForeground: Boolean,
        trace: AnalysisTrace,
    ): Int {
        val frames = ArrayList<FrameFeatures>((session.durationMs / AnalysisConstants.FRAME_MS).toInt() + 2)

        trace.stage = AnalysisStage.LOAD_MODEL
        YamnetClassifier(applicationContext).use { classifier ->
            trace.stage = AnalysisStage.OPEN_AUDIO
            AudioDecoder.open(File(session.audioPath)).use { decoder ->
                trace.mime = decoder.mime
                trace.containerDurationUs = decoder.durationUs
                trace.stage = AnalysisStage.DECODE
                // Made on the first chunk, from the rate the decoder actually produces (which can
                // differ from the container's): 48 kHz for the app's own recordings, often
                // 44.1 kHz for imports.
                var converter: SampleRateConverter? = null
                var converterRate = 0
                val windower = FrameWindower { index, window, rmsDb ->
                    trace.stage = AnalysisStage.CLASSIFY
                    val scores = classifier.classify(window)
                    trace.stage = AnalysisStage.DECODE
                    frames += FrameFeatures(
                        timeMs = index * AnalysisConstants.FRAME_MS,
                        rmsDb = rmsDb,
                        music = YamnetClasses.music(scores),
                        speech = YamnetClasses.speech(scores),
                    )
                    trace.frames = frames.size
                }

                // The decoder callback can't suspend, so it only records where it got to;
                // progress is published from this loop between decoder iterations.
                var positionUs = 0L
                val onChunk: (ShortArray, Int, Long) -> Unit = { samples, length, chunkUs ->
                    val rate = decoder.sampleRate
                    trace.sampleRate = rate
                    trace.channels = decoder.channelCount
                    val convert = converter ?: converterFor(rate).also {
                        converter = it
                        converterRate = rate
                    }
                    if (rate != converterRate) {
                        throw IOException(
                            "Sample rate changed from $converterRate Hz to $rate Hz partway through the audio",
                        )
                    }
                    windower.push(convert.process(samples, length))
                    positionUs = chunkUs
                    trace.decodedUs = chunkUs
                }

                val totalUs = if (session.durationMs > 0) session.durationMs * 1000 else decoder.durationUs
                var publishedPercent = 0
                var notifiedPercent = 0
                var reassertedRunning = false

                while (decoder.step(onChunk)) {
                    currentCoroutineContext().ensureActive()
                    if (isStopped) throw CancellationException("Analysis was stopped")

                    val percent = if (totalUs > 0) (positionUs * 100 / totalUs).toInt().coerceIn(0, 99) else 0
                    if (percent != publishedPercent) {
                        publishedPercent = percent
                        setProgress(workDataOf(KEY_PROGRESS to percent))
                        if (!reassertedRunning) {
                            // A job this one replaced may have reset the state as it stopped.
                            reassertedRunning = true
                            dao.setAnalysisState(session.id, AnalysisState.RUNNING)
                        }
                        if (inForeground && percent - notifiedPercent >= NOTIFY_EVERY_PERCENT) {
                            notifiedPercent = percent
                            tryShowForeground(session.id, percent, waiting = false)
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                windower.finish()
            }
        }

        trace.stage = AnalysisStage.SAVE
        FeatureFile.write(featuresFileFor(session.audioPath), frames)
        setProgress(workDataOf(KEY_PROGRESS to 100))
        return frames.size
    }

    /** Shows or updates the foreground notification. Returns false if the system refused. */
    private suspend fun tryShowForeground(id: Long, percent: Int, waiting: Boolean): Boolean =
        try {
            setForeground(createForegroundInfo(id, percent, waiting))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // e.g. background start restrictions; keep going without the notification.
            Log.w(TAG, "Couldn't run analysis in the foreground", e)
            false
        }

    private suspend fun setStateQuietly(dao: SessionDao, id: Long, state: String) {
        try {
            dao.setAnalysisState(id, state)
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't set session $id to $state", e)
        }
    }

    private fun createForegroundInfo(id: Long, percent: Int, waiting: Boolean): ForegroundInfo {
        val notificationId = NOTIFICATION_ID_BASE + (id.coerceAtLeast(0L) % 100_000L).toInt()
        return ForegroundInfo(
            notificationId,
            buildNotification(percent, waiting),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    private fun buildNotification(percent: Int, waiting: Boolean): Notification {
        val context = applicationContext
        ensureChannel(context)
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle("Finding songs")
            .setContentText(
                when {
                    waiting -> "Waiting for another session to finish"
                    percent > 0 -> "Analyzing a jam session: $percent%"
                    else -> "Analyzing a jam session"
                },
            )
            .setProgress(100, percent, percent <= 0)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Song analysis", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while a session is being analyzed to find its songs"
                setShowBadge(false)
            },
        )
    }
}
