package io.github.adagar.jamcapture.data

import android.content.Context
import androidx.room.withTransaction
import io.github.adagar.jamcapture.analysis.Segment

/** Saves the slice editor's slices for a session. */
object SliceStore {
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
