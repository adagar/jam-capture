package io.github.adagar.jamcapture.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import kotlinx.coroutines.flow.Flow

/**
 * One slice (a song or short bit) of a session edited by hand ([Session.editedByHand]). Sessions
 * that aren't edited have none: their slices are the suggestions, recomputed from the analysis.
 */
@Entity(tableName = "slices", indices = [Index("sessionId")])
data class SliceRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startMs: Long,
    val endMs: Long,
    /** A [SegmentKind] name. */
    val kind: String,
) {
    fun toSegment(): Segment = Segment(
        startMs,
        endMs,
        SegmentKind.entries.firstOrNull { it.name == kind } ?: SegmentKind.SONG,
    )

    companion object {
        fun of(sessionId: Long, segment: Segment) =
            SliceRow(sessionId = sessionId, startMs = segment.startMs, endMs = segment.endMs, kind = segment.kind.name)
    }
}

@Dao
interface SliceDao {
    @Query("SELECT * FROM slices WHERE sessionId = :sessionId ORDER BY startMs")
    fun observe(sessionId: Long): Flow<List<SliceRow>>

    @Query("SELECT * FROM slices WHERE sessionId = :sessionId ORDER BY startMs")
    suspend fun forSession(sessionId: Long): List<SliceRow>

    @Query("DELETE FROM slices WHERE sessionId = :sessionId")
    suspend fun clear(sessionId: Long)

    @Insert
    suspend fun insertAll(rows: List<SliceRow>)
}
