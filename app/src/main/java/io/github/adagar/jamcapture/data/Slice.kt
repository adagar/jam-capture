package io.github.adagar.jamcapture.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind

/**
 * One slice of a session that was edited by hand: a song or a short bit. A session with any
 * slices shows them instead of the segmenter's suggestions, and the faders no longer change it.
 *
 * There's no foreign key; [SessionStore.delete] removes a session's slices (through [SliceStore]).
 */
@Entity(tableName = "slices", indices = [Index("sessionId")])
data class Slice(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startMs: Long,
    val endMs: Long,
    /** [SliceKind.SONG] or [SliceKind.FRAGMENT]. */
    val kind: String,
) {
    fun toSegment(): Segment = Segment(
        startMs,
        endMs,
        if (kind == SliceKind.FRAGMENT) SegmentKind.FRAGMENT else SegmentKind.SONG,
    )

    companion object {
        fun of(sessionId: Long, segment: Segment): Slice = Slice(
            sessionId = sessionId,
            startMs = segment.startMs,
            endMs = segment.endMs,
            kind = if (segment.kind == SegmentKind.FRAGMENT) SliceKind.FRAGMENT else SliceKind.SONG,
        )
    }
}

object SliceKind {
    const val SONG = "song"
    const val FRAGMENT = "fragment"
}
