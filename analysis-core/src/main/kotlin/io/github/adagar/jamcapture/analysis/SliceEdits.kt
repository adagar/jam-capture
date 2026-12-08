package io.github.adagar.jamcapture.analysis

/**
 * Hand edits to a session's slices (songs and short bits): moving an edge and cutting one in two.
 *
 * Every function takes the slices in time order, non-overlapping (as [Segmenter.segment] gives
 * them), and returns a new list that keeps both properties. A slice keeps its [SegmentKind]: a
 * trimmed song is still a song, and cutting a song gives two songs.
 */
object SliceEdits {
    /** No edit makes a slice shorter than this (the same as the shortest short bit). */
    const val MIN_SLICE_MS = Segmenter.MIN_FRAGMENT_MS

    /** One nudge of an edge: one analysis frame. */
    const val NUDGE_MS = AnalysisConstants.FRAME_MS

    /** The edit strip shows at least this much of the recording on each side of the slice. */
    const val MIN_WINDOW_MARGIN_MS = 15_000L

    /** ...or this share of the slice's length, if that's more. */
    const val WINDOW_MARGIN_PERCENT = 15

    enum class Edge { START, END }

    /**
     * Moves [edge] of `slices[index]` to [toMs], as near as the rules allow:
     * - the slice keeps at least [MIN_SLICE_MS] (a slice already shorter can't shrink further);
     * - edges stay within `[0, totalMs]` (an end already past [totalMs] can't grow further);
     * - moving into a neighbour pushes the neighbour's facing edge along, down to that
     *   neighbour's own [MIN_SLICE_MS], and stops there. Moving away from a neighbour leaves
     *   it where it is.
     *
     * Returns [slices] itself when nothing changes.
     */
    fun moveEdge(slices: List<Segment>, index: Int, edge: Edge, toMs: Long, totalMs: Long): List<Segment> {
        require(index in slices.indices) { "No slice $index of ${slices.size}" }
        val slice = slices[index]
        val out = slices.toMutableList()
        when (edge) {
            Edge.START -> {
                val prev = slices.getOrNull(index - 1)
                // How far back: to 0, or as far as the previous slice can be pushed.
                val lower = if (prev == null) 0L else minOf(prev.endMs, prev.startMs + MIN_SLICE_MS)
                val upper = maxOf(slice.endMs - MIN_SLICE_MS, slice.startMs)
                val start = toMs.coerceIn(minOf(lower, slice.startMs), upper)
                if (start == slice.startMs) return slices
                out[index] = slice.copy(startMs = start)
                if (prev != null && start < prev.endMs) out[index - 1] = prev.copy(endMs = start)
            }
            Edge.END -> {
                val next = slices.getOrNull(index + 1)
                // How far on: to the end of the recording, or as far as the next slice can be pushed.
                val limit = if (next == null) totalMs else maxOf(next.startMs, next.endMs - MIN_SLICE_MS)
                val upper = maxOf(minOf(limit, totalMs), slice.endMs)
                val lower = minOf(slice.startMs + MIN_SLICE_MS, slice.endMs)
                val end = toMs.coerceIn(lower, upper)
                if (end == slice.endMs) return slices
                out[index] = slice.copy(endMs = end)
                if (next != null && end > next.startMs) out[index + 1] = next.copy(startMs = end)
            }
        }
        return out
    }

    /** Moves [edge] of `slices[index]` by [steps] nudges of [NUDGE_MS] (negative is earlier). */
    fun nudge(slices: List<Segment>, index: Int, edge: Edge, steps: Int, totalMs: Long): List<Segment> {
        val slice = slices[index]
        val from = if (edge == Edge.START) slice.startMs else slice.endMs
        return moveEdge(slices, index, edge, from + steps * NUDGE_MS, totalMs)
    }

    /** Whether [slice] can be cut at [atMs]: both halves at least [MIN_SLICE_MS]. */
    fun canCut(slice: Segment, atMs: Long): Boolean =
        atMs - slice.startMs >= MIN_SLICE_MS && slice.endMs - atMs >= MIN_SLICE_MS

    /**
     * Cuts `slices[index]` at [atMs] into two touching slices of its kind, `[start, at)` then
     * `[at, end)`. Returns [slices] itself when [canCut] says no.
     */
    fun cut(slices: List<Segment>, index: Int, atMs: Long): List<Segment> {
        require(index in slices.indices) { "No slice $index of ${slices.size}" }
        val slice = slices[index]
        if (!canCut(slice, atMs)) return slices
        val out = slices.toMutableList()
        out[index] = slice.copy(endMs = atMs)
        out.add(index + 1, slice.copy(startMs = atMs))
        return out
    }

    /**
     * The stretch of the recording the edit strip shows for [slice]: the slice plus a margin on
     * each side of [MIN_WINDOW_MARGIN_MS] or [WINDOW_MARGIN_PERCENT] of its length, whichever is
     * more, clamped to `[0, totalMs]` (but always holding the whole slice).
     */
    fun editWindow(slice: Segment, totalMs: Long): LongRange {
        val margin = maxOf(MIN_WINDOW_MARGIN_MS, slice.durationMs * WINDOW_MARGIN_PERCENT / 100)
        val start = minOf((slice.startMs - margin).coerceAtLeast(0L), slice.startMs)
        val end = maxOf(minOf(slice.endMs + margin, totalMs), slice.endMs)
        return start..end
    }
}
