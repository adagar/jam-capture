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

    @Query("SELECT COUNT(*) FROM sessions WHERE startedAt = :startedAt")
    suspend fun countStartedAt(startedAt: Long): Int

    @Insert
    suspend fun insert(session: Session): Long

    @Delete
    suspend fun delete(session: Session)
}
