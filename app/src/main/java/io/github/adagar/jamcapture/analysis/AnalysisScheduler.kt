package io.github.adagar.jamcapture.analysis

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.adagar.jamcapture.data.AnalysisState
import io.github.adagar.jamcapture.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Starts and tracks song analysis of sessions (a WorkManager job per session).
 * The session's [io.github.adagar.jamcapture.data.Session.analysisState] in the
 * database is the source of truth for whether analysis is pending, running,
 * done or failed; this object adds queueing and live progress.
 */
object AnalysisScheduler {
    private const val TAG = "AnalysisScheduler"
    private const val WORK_TAG = "analysis"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** WorkManager's unique work name for a session's analysis. */
    fun workName(sessionId: Long): String = "analyze-$sessionId"

    /**
     * Queues analysis of one session. Does nothing if it's already queued or running,
     * unless [force] is true, which replaces any queued or running job (used by "Re-analyze").
     */
    fun enqueue(context: Context, sessionId: Long, force: Boolean = false) {
        val app = context.applicationContext
        if (!force) {
            enqueueWork(app, sessionId, ExistingWorkPolicy.KEEP)
            return
        }
        // Show it as pending straight away, then replace the job. In that order, so the
        // new job's RUNNING always lands after this PENDING.
        scope.launch {
            try {
                AppDatabase.get(app).sessionDao().setAnalysisState(sessionId, AnalysisState.PENDING)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't mark session $sessionId pending", e)
            }
            try {
                enqueueWork(app, sessionId, ExistingWorkPolicy.REPLACE)
            } catch (e: Exception) {
                Log.e(TAG, "Couldn't queue analysis of session $sessionId", e)
            }
        }
    }

    /**
     * Queues every session that still needs analysis: state PENDING, or RUNNING left over
     * from a process that died mid-analysis. Called at every process start (including ones
     * WorkManager starts), so FAILED sessions are deliberately left out: a failure that
     * repeats would otherwise re-run a full hour of analysis each time. The user retries
     * those from the session screen.
     */
    suspend fun enqueuePending(context: Context) {
        val app = context.applicationContext
        val sessions = withContext(Dispatchers.IO) {
            AppDatabase.get(app).sessionDao().withAnalysisState(
                listOf(AnalysisState.PENDING, AnalysisState.RUNNING),
            )
        }
        // KEEP leaves jobs that are still queued or running alone, so nothing runs twice.
        for (session in sessions) enqueueWork(app, session.id, ExistingWorkPolicy.KEEP)
    }

    /** Live progress of a session's analysis, 0..100, or null when it isn't running. */
    fun progress(context: Context, sessionId: Long): Flow<Int?> =
        WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(workName(sessionId))
            .map { infos ->
                val running = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
                running?.let { it.progress.getInt(AnalysisWorker.KEY_PROGRESS, 0).coerceIn(0, 100) }
            }
            .distinctUntilChanged()

    /** Stops any queued or running analysis of a session (e.g. when it's deleted). */
    fun cancel(context: Context, sessionId: Long) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(workName(sessionId))
    }

    private fun enqueueWork(context: Context, sessionId: Long, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<AnalysisWorker>()
            .setInputData(workDataOf(AnalysisWorker.KEY_SESSION_ID to sessionId))
            .addTag(WORK_TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(workName(sessionId), policy, request)
    }
}
