package io.github.adagar.jamcapture.analysis

/**
 * The slice editor's rules, as pure functions over a session's slices (songs and short bits).
 *
 * Every function takes slices in time order that don't overlap (they may touch), each at least
 * [MIN_SLICE_MS] long and inside `[0, totalMs]`, and returns slices that are the same. Nothing
 * here mutates its input.
 */
object SliceEdits {
    /** The shortest a slice can be. */
    const val MIN_SLICE_MS = 1_000L

    /** How long a song added in a gap is, before it's shortened to fit. */
    const val ADD_LENGTH_MS = 30_000L

    enum class Edge { START, END }

    /** The result of an edit, and which slice to select afterwards. */
    data class Edit(val slices: List<Segment>, val selected: Int)

    /** Where a moved edge ended up; [limited] if it stopped at a neighbour or the recording's end. */
    data class EdgeMove(val slices: List<Segment>, val edgeMs: Long, val limited: Boolean)

    /** What [add] did. */
    enum class AddKind { PROMOTED, ADDED }

    data class Added(val edit: Edit, val kind: AddKind)

    /** Index of the slice containing [atMs] (`start <= atMs < end`), or -1. */
    fun indexAt(slices: List<Segment>, atMs: Long): Int = slices.indexOfFirst { atMs >= it.startMs && atMs < it.endMs }

    /** 1-based number of `slices[index]` among the slices of its kind (`SONG 03`, `BIT 02`). */
    fun numberOf(slices: List<Segment>, index: Int): Int {
        val kind = slices[index].kind
        return (0..index).count { slices[it].kind == kind }
    }

    /** The range [edge] of `slices[index]` can move in. */
    fun edgeLimits(slices: List<Segment>, index: Int, edge: Edge, totalMs: Long): LongRange {
        val slice = slices[index]
        return when (edge) {
            Edge.START -> (slices.getOrNull(index - 1)?.endMs ?: 0L)..(slice.endMs - MIN_SLICE_MS)
            Edge.END -> (slice.startMs + MIN_SLICE_MS)..(slices.getOrNull(index + 1)?.startMs ?: totalMs)
        }
    }

    /** Moves [edge] of `slices[index]` to [targetMs], stopping at its limits ([edgeLimits]). */
    fun moveEdge(slices: List<Segment>, index: Int, edge: Edge, targetMs: Long, totalMs: Long): EdgeMove {
        val limits = edgeLimits(slices, index, edge, totalMs)
        val ms = targetMs.coerceIn(limits)
        val slice = slices[index]
        val moved = when (edge) {
            Edge.START -> slice.copy(startMs = ms)
            Edge.END -> slice.copy(endMs = ms)
        }
        return EdgeMove(slices.replaced(index, moved), ms, limited = ms != targetMs)
    }

    /** Can the slice under [atMs] be split there (at least [MIN_SLICE_MS] each side)? */
    fun canSplit(slices: List<Segment>, atMs: Long): Boolean {
        val slice = slices.getOrNull(indexAt(slices, atMs)) ?: return false
        return atMs - slice.startMs >= MIN_SLICE_MS && slice.endMs - atMs >= MIN_SLICE_MS
    }

    /** Splits the slice under [atMs] in two there; both keep its kind. Selects the first. */
    fun split(slices: List<Segment>, atMs: Long): Edit? {
        if (!canSplit(slices, atMs)) return null
        val index = indexAt(slices, atMs)
        val slice = slices[index]
        val parts = listOf(slice.copy(endMs = atMs), slice.copy(startMs = atMs))
        return Edit(slices.subList(0, index) + parts + slices.subList(index + 1, slices.size), index)
    }

    fun canMerge(slices: List<Segment>, index: Int): Boolean = index >= 0 && index < slices.size - 1

    /** Joins `slices[index]` with the next one, and the gap between them, into one song. */
    fun merge(slices: List<Segment>, index: Int): Edit? {
        if (!canMerge(slices, index)) return null
        val merged = Segment(slices[index].startMs, slices[index + 1].endMs, SegmentKind.SONG)
        return Edit(slices.subList(0, index) + merged + slices.subList(index + 2, slices.size), index)
    }

    /**
     * At [atMs] in a short bit, makes it a song. In a gap, adds a song of [ADD_LENGTH_MS] from
     * [atMs], shortened to fit before the next slice; if less than [MIN_SLICE_MS] is left there,
     * it starts earlier, as long as the gap holds it. Null in a song, or in a gap too short.
     */
    fun add(slices: List<Segment>, atMs: Long, totalMs: Long): Added? {
        if (atMs < 0 || atMs >= totalMs) return null
        val index = indexAt(slices, atMs)
        if (index >= 0) {
            val slice = slices[index]
            if (slice.kind != SegmentKind.FRAGMENT) return null
            return Added(Edit(slices.replaced(index, slice.copy(kind = SegmentKind.SONG)), index), AddKind.PROMOTED)
        }
        val insertAt = slices.indexOfFirst { it.startMs > atMs }.let { if (it < 0) slices.size else it }
        val gapStart = slices.getOrNull(insertAt - 1)?.endMs ?: 0L
        val gapEnd = slices.getOrNull(insertAt)?.startMs ?: totalMs
        if (gapEnd - gapStart < MIN_SLICE_MS) return null
        val end = minOf(atMs + ADD_LENGTH_MS, gapEnd)
        val start = minOf(atMs, end - MIN_SLICE_MS).coerceAtLeast(gapStart)
        val song = Segment(start, end, SegmentKind.SONG)
        val result = slices.subList(0, insertAt) + song + slices.subList(insertAt, slices.size)
        return Added(Edit(result, insertAt), AddKind.ADDED)
    }

    /** Removes `slices[index]`; its time becomes a gap. Selects the slice that was after it, if any. */
    fun delete(slices: List<Segment>, index: Int): Edit? {
        if (index !in slices.indices) return null
        val result = slices.filterIndexed { i, _ -> i != index }
        return Edit(result, if (result.isEmpty()) -1 else index.coerceAtMost(result.size - 1))
    }

    /**
     * Makes stored slices safe to edit: sorted, clamped to `[0, totalMs]`, overlaps cut back to
     * where the previous slice ends, and anything left shorter than [MIN_SLICE_MS] dropped.
     */
    fun normalize(slices: List<Segment>, totalMs: Long): List<Segment> {
        val out = ArrayList<Segment>(slices.size)
        for (slice in slices.sortedWith(compareBy({ it.startMs }, { it.endMs }))) {
            val start = maxOf(slice.startMs, out.lastOrNull()?.endMs ?: 0L, 0L)
            val end = minOf(slice.endMs, totalMs)
            if (end - start >= MIN_SLICE_MS) out += slice.copy(startMs = start, endMs = end)
        }
        return out
    }

    private fun List<Segment>.replaced(index: Int, with: Segment): List<Segment> =
        mapIndexed { i, s -> if (i == index) with else s }
}
