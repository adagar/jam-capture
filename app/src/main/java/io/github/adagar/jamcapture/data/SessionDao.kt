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

    @Query("SELECT * FROM sessions ORDER BY startedAt")
    suspend fun all(): List<Session>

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

    /** Sets the state and clears any failure reason (use [setFailed] to record a failure). */
    @Query(
        "UPDATE sessions SET analysisState = :state, analysisError = NULL, analysisErrorDetail = NULL " +
            "WHERE id = :id",
    )
    suspend fun setAnalysisState(id: Long, state: String)

    /** Marks analysis FAILED, with a short [reason] to show and a [detail] report to share. */
    @Query(
        "UPDATE sessions SET analysisState = '${AnalysisState.FAILED}', analysisError = :reason, " +
            "analysisErrorDetail = :detail WHERE id = :id",
    )
    suspend fun setFailed(id: Long, reason: String, detail: String?)

    @Query("UPDATE sessions SET editedByHand = :edited WHERE id = :id")
    suspend fun setEditedByHand(id: Long, edited: Boolean)

    @Insert
    suspend fun insert(session: Session): Long

    @Delete
    suspend fun delete(session: Session)
}
