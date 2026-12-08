package io.github.adagar.jamcapture.ui

import androidx.compose.runtime.Immutable
import io.github.adagar.jamcapture.analysis.Segment

// Pure state for editing a session's slices by hand, kept free of Android so it's unit tested.

/** How many edits UNDO can step back through. */
internal const val MAX_UNDO = 100

/**
 * A session's hand edits for one visit to its screen: [current] is the edited slices, or null
 * while the session follows the faders, and [undo] the earlier states, oldest first. The first
 * state on the stack is usually null, so undoing every edit hands the session back to the faders.
 */
@Immutable
internal class EditHistory(
    val current: List<Segment>?,
    val undo: List<List<Segment>?> = emptyList(),
) {
    val edited: Boolean get() = current != null
    val canUndo: Boolean get() = undo.isNotEmpty()

    /** [next] becomes current (null: back to the faders); the current state goes on the stack. */
    fun commit(next: List<Segment>?): EditHistory =
        if (next == current) this else EditHistory(next, (undo + listOf(current)).takeLast(MAX_UNDO))

    /** Back one edit; unchanged when there's nothing to undo. */
    fun undone(): EditHistory = if (undo.isEmpty()) this else EditHistory(undo.last(), undo.dropLast(1))
}

/**
 * The slice the detail strip and the song scrubber (or edit strip) show. While editing
 * ([editIndex] not null) it's the slice being edited, whatever plays. Otherwise it's [playingNow]
 * (the one under the playhead while playing), else [last] as it is now ([matchSegment]), else
 * the first of [songs].
 */
internal fun detailSegment(
    segments: List<Segment>,
    songs: List<Segment>,
    editIndex: Int?,
    playingNow: Segment?,
    last: Segment?,
): Segment? {
    if (editIndex != null) segments.getOrNull(editIndex)?.let { return it }
    return playingNow ?: matchSegment(segments, last) ?: songs.firstOrNull()
}

/** The index to keep editing at once [segments] changed (an undo, the faders): kept in range, null if none. */
internal fun clampEditIndex(editIndex: Int?, segments: List<Segment>): Int? =
    if (editIndex == null || segments.isEmpty()) null else editIndex.coerceIn(0, segments.lastIndex)
