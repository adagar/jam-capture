package io.github.adagar.jamcapture.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

@Dao
abstract class SliceDao {
    /** A session's slices in time order; empty if it wasn't edited. */
    @Query("SELECT * FROM slices WHERE sessionId = :sessionId ORDER BY startMs")
    abstract suspend fun forSession(sessionId: Long): List<Slice>

    @Query("DELETE FROM slices WHERE sessionId = :sessionId")
    abstract suspend fun deleteForSession(sessionId: Long)

    @Insert
    abstract suspend fun insertAll(slices: List<Slice>)

    /** Replaces all of a session's slices with [slices] at once. */
    @Transaction
    open suspend fun replace(sessionId: Long, slices: List<Slice>) {
        deleteForSession(sessionId)
        insertAll(slices)
    }
}
