package io.github.adagar.jamcapture.analysis

import android.content.Context
import kotlinx.coroutines.flow.Flow

/**
 * Starts and tracks song analysis of sessions (a WorkManager job per session).
 * The session's [io.github.adagar.jamcapture.data.Session.analysisState] in the
 * database is the source of truth for whether analysis is pending, running,
 * done or failed; this object adds queueing and live progress.
 */
object AnalysisScheduler {
    /**
     * Queues analysis of one session. Does nothing if it's already queued or running,
     * unless [force] is true, which replaces any queued or running job (used by "Re-analyze").
     */
    fun enqueue(context: Context, sessionId: Long, force: Boolean = false): Unit = TODO("Agent B")

    /**
     * Queues every session that still needs analysis: state PENDING or FAILED, or RUNNING
     * left over from a process that died mid-analysis. Called at app start.
     */
    suspend fun enqueuePending(context: Context): Unit = TODO("Agent B")

    /** Live progress of a session's analysis, 0..100, or null when it isn't running. */
    fun progress(context: Context, sessionId: Long): Flow<Int?> = TODO("Agent B")
}
