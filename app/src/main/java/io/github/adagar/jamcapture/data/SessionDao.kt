package io.github.adagar.jamcapture.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<Session>>

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun observe(id: Long): Flow<Session?>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: Long): Session?

    @Query("SELECT audioPath FROM sessions")
    suspend fun audioPaths(): List<String>

    @Query("SELECT COUNT(*) FROM sessions WHERE startedAt = :startedAt")
    suspend fun countStartedAt(startedAt: Long): Int

    @Query("SELECT * FROM sessions WHERE startedAt = :startedAt")
    suspend fun withStartedAt(startedAt: Long): List<Session>

    /** Sessions starting in [from]..[to] whose length is in [minDurationMs]..[maxDurationMs]. */
    @Query(
        "SELECT COUNT(*) FROM sessions WHERE startedAt BETWEEN :from AND :to " +
            "AND durationMs BETWEEN :minDurationMs AND :maxDurationMs",
    )
    suspend fun countSimilar(from: Long, to: Long, minDurationMs: Long, maxDurationMs: Long): Int

    /** Sessions whose [Session.analysisState] is one of [states], oldest first. */
    @Query("SELECT * FROM sessions WHERE analysisState IN (:states) ORDER BY startedAt")
    suspend fun withAnalysisState(states: List<String>): List<Session>

    @Query("UPDATE sessions SET analysisState = :state WHERE id = :id")
    suspend fun setAnalysisState(id: Long, state: String)

    @Insert
    suspend fun insert(session: Session): Long

    @Delete
    suspend fun delete(session: Session)
}
