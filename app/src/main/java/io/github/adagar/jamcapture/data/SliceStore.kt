package io.github.adagar.jamcapture.data

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import io.github.adagar.jamcapture.analysis.Segment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Saves the slice editor's slices for a session. The editor shows its own copy at once and queues
 * the writes here: they run one at a time in the order they were queued, in an app-wide scope, so
 * the last edit is saved even if the screen closes straight after it.
 */
object SliceStore {
    private const val TAG = "SliceStore"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (write in writes) {
                try {
                    write()
                } catch (e: Exception) {
                    Log.e(TAG, "Couldn't save slices", e)
                }
            }
        }
    }

    /** Queues [save]. */
    fun saveLater(context: Context, sessionId: Long, slices: List<Segment>) {
        val app = context.applicationContext
        writes.trySend { save(app, sessionId, slices) }
    }

    /** Queues [useSuggestions]. */
    fun useSuggestionsLater(context: Context, sessionId: Long) {
        val app = context.applicationContext
        writes.trySend { useSuggestions(app, sessionId) }
    }

    /** Makes [slices] the session's slices, marking it edited by hand. One transaction. */
    suspend fun save(context: Context, sessionId: Long, slices: List<Segment>) {
        val db = AppDatabase.get(context)
        db.withTransaction {
            db.sliceDao().clear(sessionId)
            db.sliceDao().insertAll(slices.map { SliceRow.of(sessionId, it) })
            db.sessionDao().setEditedByHand(sessionId, true)
        }
    }

    /** Drops the session's edits, so its songs are the suggestions again. Takes are kept. */
    suspend fun useSuggestions(context: Context, sessionId: Long) {
        val db = AppDatabase.get(context)
        db.withTransaction {
            db.sliceDao().clear(sessionId)
            db.sessionDao().setEditedByHand(sessionId, false)
        }
    }
}
