package io.github.adagar.jamcapture

import android.app.Application
import android.util.Log
import io.github.adagar.jamcapture.analysis.AnalysisScheduler
import io.github.adagar.jamcapture.data.SessionImporter
import io.github.adagar.jamcapture.diagnostics.LogRecorder
import io.github.adagar.jamcapture.data.SessionStore
import io.github.adagar.jamcapture.recording.RecorderState
import io.github.adagar.jamcapture.recording.RecorderStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class JamCaptureApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // A new process means no recording is running in it, so any leftover
        // in-progress file came from a recording that was cut off. Save it.
        appScope.launch {
            // Temporary diagnostics: keep the log in a file so it's still there when a failure
            // is reviewed hours later.
            LogRecorder.start(this@JamCaptureApplication)
            val version = runCatching {
                packageManager.getPackageInfo(packageName, 0).longVersionCode
            }.getOrDefault(0L)
            Log.i("JamCapture", "Process started (build $version)")
            // An import cut off by the process dying leaves a half-copied file; the rest of
            // that import just didn't happen (importing again skips what made it).
            runCatching { SessionImporter.cleanUpLeftovers(this@JamCaptureApplication) }
                .onFailure { Log.w("JamCapture", "Couldn't clean up after an import", it) }
            val recovered = runCatching { SessionStore.recoverInterrupted(this@JamCaptureApplication) }
                .onFailure { Log.w("JamCapture", "Recovery failed", it) }
                .getOrDefault(0)
            if (recovered > 0 && RecorderState.status.value is RecorderStatus.Idle) {
                val what = if (recovered == 1) "an interrupted recording" else "$recovered interrupted recordings"
                RecorderState.set(RecorderStatus.Idle("Recovered $what. Find it under Sessions."))
            }
            // Queue analysis of any session that hasn't been analyzed yet (or failed, or was cut off).
            runCatching { AnalysisScheduler.enqueuePending(this@JamCaptureApplication) }
                .onFailure { Log.w("JamCapture", "Couldn't queue pending analysis", it) }
        }
    }
}
