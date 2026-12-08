package io.github.adagar.jamcapture.data

import android.content.Context
import android.util.Log
import io.github.adagar.jamcapture.analysis.Segment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Reads and writes the slices of sessions edited by hand.
 *
 * Every read and write runs in order on one app-wide queue, so a save made just before leaving
 * the session screen finishes even though the screen is gone, and reopening the session (or
 * deleting it) waits for the saves queued before it.
 */
object SliceStore {
    private const val TAG = "SliceStore"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (task in queue) {
                try {
                    task()
                } catch (e: Exception) {
                    Log.w(TAG, "A slice task failed", e)
                }
            }
        }
    }

    private suspend fun <T> run(block: suspend () -> T): T {
        val result = CompletableDeferred<T>()
        queue.send {
            try {
                result.complete(block())
            } catch (e: Exception) {
                result.completeExceptionally(e)
            }
        }
        return result.await()
    }

    /** The session's edited slices in time order, or null if it wasn't edited. */
    suspend fun load(context: Context, sessionId: Long): List<Segment>? {
        val dao = AppDatabase.get(context).sliceDao()
        return run { dao.forSession(sessionId).map { it.toSegment() }.ifEmpty { null } }
    }

    /**
     * Saves [slices] as the session's edited slices, or with null (or none) forgets the edits so
     * it follows the faders again. Returns at once; the save runs in the background, in order.
     */
    fun save(context: Context, sessionId: Long, slices: List<Segment>?) {
        val dao = AppDatabase.get(context.applicationContext).sliceDao()
        val rows = slices.orEmpty().map { Slice.of(sessionId, it) }
        queue.trySend {
            if (rows.isEmpty()) dao.deleteForSession(sessionId) else dao.replace(sessionId, rows)
        }
    }

    /** Deletes the session's slices, after any saves already queued. */
    suspend fun delete(context: Context, sessionId: Long) {
        val dao = AppDatabase.get(context).sliceDao()
        run { dao.deleteForSession(sessionId) }
    }
}
