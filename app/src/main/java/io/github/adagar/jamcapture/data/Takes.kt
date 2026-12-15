package io.github.adagar.jamcapture.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A song the band plays. Names are unique, ignoring case. */
@Entity(tableName = "songs", indices = [Index(value = ["name"], unique = true)])
data class Song(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

/**
 * One saved performance of a [Song]: its own audio file ([clipPath]), cut from a session. It keeps
 * its own copy of its edges, so editing the session's slices later doesn't change it, and it
 * outlives the session ([sessionId] is cleared when the session is deleted).
 */
@Entity(tableName = "takes", indices = [Index("songId"), Index("sessionId")])
data class Take(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val sessionId: Long?,
    /** When the session it came from started, so it can be dated after that session is gone. */
    val sessionStartedAt: Long,
    val startMs: Long,
    val endMs: Long,
    val clipPath: String,
    val createdAt: Long,
)

@Dao
interface SongDao {
    @Query("SELECT * FROM songs ORDER BY name")
    fun observeAll(): Flow<List<Song>>

    @Query("SELECT * FROM songs WHERE name = :name")
    suspend fun byName(name: String): Song?

    @Insert
    suspend fun insert(song: Song): Long
}

@Dao
interface TakeDao {
    @Query("SELECT * FROM takes WHERE sessionId = :sessionId ORDER BY startMs")
    fun observeForSession(sessionId: Long): Flow<List<Take>>

    @Query("SELECT COUNT(*) FROM takes WHERE songId = :songId")
    suspend fun countForSong(songId: Long): Int

    @Query("UPDATE takes SET sessionId = NULL WHERE sessionId = :sessionId")
    suspend fun detachSession(sessionId: Long)

    @Insert
    suspend fun insert(take: Take): Long
}
