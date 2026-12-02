package io.github.adagar.jamcapture.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.adagar.jamcapture.MainActivity
import io.github.adagar.jamcapture.R
import io.github.adagar.jamcapture.data.SessionStore
import io.github.adagar.jamcapture.util.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Keeps recording while the screen is off or another app is open. Started and
 * stopped from the Record screen or the notification's Stop button.
 */
class RecordingService : Service() {

    companion object {
        private const val TAG = "RecordingService"
        private const val ACTION_START = "io.github.adagar.jamcapture.action.START"
        private const val ACTION_STOP = "io.github.adagar.jamcapture.action.STOP"
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 1
        private const val MAX_WAKE_LOCK_MS = 6L * 60 * 60 * 1000

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecordingService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    // Touched only on the main thread.
    private var recorder: AacRecorder? = null
    private var currentFile: File? = null
    private var startedAt = 0L
    private var sourceLabel = ""
    private var wakeLock: PowerManager.WakeLock? = null
    private var saving = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRecording()
            ACTION_STOP -> stopRecording(errorMessage = null)
            else -> if (recorder == null && !saving) stopSelf()
        }
        // If the system kills us, don't restart with no intent; the next app launch recovers the file.
        return START_NOT_STICKY
    }

    private fun startRecording() {
        if (recorder != null || saving) return

        startedAt = System.currentTimeMillis()
        ensureChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )

        val file = RecordingFiles.inProgressFile(this, startedAt)
        val rec = AacRecorder(
            output = file,
            onLevel = { level, elapsedMs ->
                val current = RecorderState.status.value
                if (current is RecorderStatus.Recording) {
                    RecorderState.set(current.copy(elapsedMs = elapsedMs, level = level))
                }
            },
            onError = { error ->
                Log.e(TAG, "Recording failed part-way", error)
                mainHandler.post { stopRecording(errorMessage = "Recording stopped early: ${error.message}") }
            },
        )
        try {
            RecorderState.activeFile = file
            sourceLabel = rec.start(AudioSources.preferred(this)).label
        } catch (e: Exception) {
            Log.e(TAG, "Couldn't start recording", e)
            RecorderState.activeFile = null
            file.delete()
            RecorderState.set(RecorderStatus.Idle("Couldn't start recording: ${e.message}", isError = true))
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        recorder = rec
        currentFile = file
        RecorderState.set(RecorderStatus.Recording(startedAt, 0, LevelReading.SILENT, sourceLabel))
        acquireWakeLock()
    }

    private fun stopRecording(errorMessage: String?) {
        val rec = recorder
        val file = currentFile
        if (rec == null || file == null) {
            if (!saving) stopSelf()
            return
        }
        recorder = null
        currentFile = null
        saving = true
        RecorderState.set(RecorderStatus.Saving)

        val started = startedAt
        val label = sourceLabel
        scope.launch {
            rec.stop()
            RecorderState.set(RecorderStatus.Saving) // in case a last level update slipped in
            RecorderState.activeFile = null
            val result = runCatching { SessionStore.finalizeRecording(applicationContext, file, started, label) }
            val status = result.fold(
                onSuccess = { session ->
                    when {
                        errorMessage != null -> RecorderStatus.Idle(errorMessage, isError = true)
                        session == null -> RecorderStatus.Idle("Recording was too short to keep.")
                        else -> RecorderStatus.Idle("Saved a ${formatDuration(session.durationMs)} session. Find it under Sessions.")
                    }
                },
                onFailure = { e ->
                    Log.e(TAG, "Couldn't save recording", e)
                    RecorderStatus.Idle("Couldn't save the recording: ${e.message}", isError = true)
                },
            )
            withContext(Dispatchers.Main) {
                releaseWakeLock()
                saving = false
                RecorderState.set(status)
                ServiceCompat.stopForeground(this@RecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        // Normally we're already stopped. If not, stop the mic so the file is flushed;
        // the next launch's recovery step turns it into a session.
        recorder?.stop()
        recorder = null
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JamCapture:recording").apply {
            setReferenceCounted(false)
            acquire(MAX_WAKE_LOCK_MS)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Recording", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while a jam session is being recorded"
                setShowBadge(false)
            },
        )
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle("Recording jam session")
            .setContentText("Tap to open Jam Capture.")
            .setContentIntent(openApp)
            .addAction(R.drawable.ic_stat_record, "Stop & save", stop)
            .setOngoing(true)
            .setSilent(true)
            .setWhen(startedAt)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}
