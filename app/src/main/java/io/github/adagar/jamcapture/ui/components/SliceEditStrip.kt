package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.analysis.AnalysisConstants
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import io.github.adagar.jamcapture.analysis.SliceEdits
import io.github.adagar.jamcapture.analysis.SliceEdits.Edge
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.SongPalette
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import io.github.adagar.jamcapture.ui.theme.drawShortBitHatch
import io.github.adagar.jamcapture.ui.theme.drawSongFill
import io.github.adagar.jamcapture.util.formatDuration
import kotlin.math.max
import kotlin.math.sin

private val EditBedHeight = 88.dp
private val EditMinRulerHeight = 16.dp

/** A drag that starts this near an edge handle (either side) moves the edge: a 48dp target. */
private val HandleReach = 24.dp

/**
 * The edit strip (DESIGN.md §3, Edit strip): `slices[index]` zoomed in with some of the
 * recording either side of it ([SliceEdits.editWindow]), so its edges can be moved both ways.
 * The score bars cover the whole window; inside the slice they're in its colour and pattern
 * (short-bit hatching for a short bit), neighbours are faint, and the rest is plain. A ruler
 * above shows times in the recording.
 *
 * - A horizontal drag that starts on an edge handle moves that edge: [onEdgeStart], then
 *   [onEdgeMove] with the time under the handle, then [onEdgeEnd] (`lifted` false when the drag
 *   was cancelled). The window stays put while an edge is dragged and is recomputed afterwards.
 * - Any other drag scrubs, and a tap plays from there, over the whole window (not clamped to
 *   the slice, so what's just outside it can be heard): [onPlayFrom], [onScrubStart],
 *   [onScrub], [onScrubEnd] and [onScrubCancel], as on the song scrubber.
 * - TalkBack: custom actions move the start or end earlier or later by one [SliceEdits.NUDGE_MS]
 *   step through [onNudge].
 *
 * [playheadMs] should read the player's state itself: it's read while drawing.
 */
@Composable
fun SliceEditStrip(
    slices: List<Segment>,
    index: Int,
    totalMs: Long,
    spokenTitle: String,
    score: FloatArray?,
    playheadMs: () -> Long?,
    active: Boolean,
    onPlayFrom: (Long) -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    onScrubCancel: () -> Unit,
    onEdgeStart: (Edge) -> Unit,
    onEdgeMove: (Edge, Long) -> Unit,
    onEdgeEnd: (Edge, lifted: Boolean) -> Unit,
    onNudge: (Edge, steps: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val rulerStyle = type.caption
    val tagStyle = type.label

    val rulerHeight = remember(textMeasurer, rulerStyle, density) {
        val text = textMeasurer.measure("0:00", rulerStyle)
        with(density) { max(EditMinRulerHeight.toPx(), text.size.height.toFloat()).toDp() }
    }
    val slice = slices[index]
    // Held still while an edge is dragged, so the strip doesn't rescale under the finger.
    var frozenWindow by remember { mutableStateOf<LongRange?>(null) }
    var draggedEdge by remember { mutableStateOf<Edge?>(null) }
    var scrubbing by remember { mutableStateOf(false) }
    val window = frozenWindow ?: SliceEdits.editWindow(slice, totalMs)

    val currentSlice by rememberUpdatedState(slice)
    val currentWindow by rememberUpdatedState(window)
    val currentPlayhead by rememberUpdatedState(playheadMs)
    val currentActive by rememberUpdatedState(active)
    val currentOnPlayFrom by rememberUpdatedState(onPlayFrom)
    val currentOnScrubStart by rememberUpdatedState(onScrubStart)
    val currentOnScrub by rememberUpdatedState(onScrub)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val currentOnScrubCancel by rememberUpdatedState(onScrubCancel)
    val currentOnEdgeStart by rememberUpdatedState(onEdgeStart)
    val currentOnEdgeMove by rememberUpdatedState(onEdgeMove)
    val currentOnEdgeEnd by rememberUpdatedState(onEdgeEnd)

    // Slots follow song order, as on the timeline and the pads.
    val slots = remember(slices) {
        var songs = 0
        slices.map { if (it.kind == SegmentKind.SONG) SongPalette.slotForIndex(songs++) else null }
    }
    val canEdit = window.last > window.first

    Spacer(
        modifier
            .fillMaxWidth()
            .height(rulerHeight + EditBedHeight)
            .semantics {
                contentDescription = "$spokenTitle edges"
                stateDescription = "Starts at ${spokenSpan(slice.startMs)}, ends at ${spokenSpan(slice.endMs)}"
                customActions = listOf(
                    CustomAccessibilityAction("Move start earlier") { onNudge(Edge.START, -1); true },
                    CustomAccessibilityAction("Move start later") { onNudge(Edge.START, 1); true },
                    CustomAccessibilityAction("Move end earlier") { onNudge(Edge.END, -1); true },
                    CustomAccessibilityAction("Move end later") { onNudge(Edge.END, 1); true },
                )
            }
            .pointerInput(canEdit) {
                if (!canEdit) return@pointerInput
                detectTapGestures { offset ->
                    val w = currentWindow
                    if (size.width > 0) currentOnPlayFrom(timeAtX(offset.x, size.width.toFloat(), w.first, w.last))
                }
            }
            .pointerInput(canEdit) {
                if (!canEdit) return@pointerInput
                val reach = HandleReach.toPx()
                var edge: Edge? = null
                var inDrag = false
                var lastMs = 0L
                // Where the finger is relative to the handle it grabbed, so the handle doesn't jump.
                var grabOffset = 0f
                fun timeAt(x: Float): Long {
                    val w = currentWindow
                    return timeAtX(x, size.width.toFloat(), w.first, w.last)
                }
                fun xOf(ms: Long): Float {
                    val w = currentWindow
                    val span = (w.last - w.first).coerceAtLeast(1L)
                    return (ms - w.first).toFloat() / span * size.width
                }
                // Ends the drag under way, once: lifted, or cancelled either way.
                fun finish(lifted: Boolean) {
                    if (!inDrag) return
                    inDrag = false
                    val grabbed = edge
                    edge = null
                    if (grabbed != null) {
                        draggedEdge = null
                        frozenWindow = null
                        currentOnEdgeEnd(grabbed, lifted)
                    } else {
                        scrubbing = false
                        if (lifted) currentOnScrubEnd(lastMs) else currentOnScrubCancel()
                    }
                }
                try {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val s = currentSlice
                            val startX = xOf(s.startMs)
                            val endX = xOf(s.endMs)
                            inDrag = true
                            val grabbed = grabbedEdge(offset.x, startX, endX, reach)
                            edge = grabbed
                            if (grabbed != null) {
                                grabOffset = (if (grabbed == Edge.START) startX else endX) - offset.x
                                frozenWindow = currentWindow
                                draggedEdge = grabbed
                                currentOnEdgeStart(grabbed)
                            } else {
                                lastMs = timeAt(offset.x)
                                scrubbing = true
                                currentOnScrubStart()
                                currentOnScrub(lastMs)
                            }
                        },
                        onDragEnd = { finish(lifted = true) },
                        onDragCancel = { finish(lifted = false) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val grabbed = edge
                            if (grabbed != null) {
                                currentOnEdgeMove(grabbed, timeAt(change.position.x + grabOffset))
                            } else {
                                val ms = timeAt(change.position.x)
                                if (ms != lastMs) {
                                    lastMs = ms
                                    currentOnScrub(ms)
                                }
                            }
                        },
                    )
                } finally {
                    // The handler was cancelled mid-drag (a key changed, or the strip left the
                    // composition): onDragCancel doesn't run then, so end the drag here.
                    finish(lifted = false)
                }
            }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val bedTop = rulerHeight.toPx()
                val bedH = h - bedTop
                val hairline = 1.dp.toPx()
                val from = window.first
                val to = window.last
                val span = (to - from).coerceAtLeast(1L)
                fun xOf(ms: Long): Float = ((ms - from).toFloat() / span * w).coerceIn(0f, w)

                val bars = scoreBarsPath(score, from, to, w, bottom = h, maxHeight = bedH - 4.dp.toPx())
                val ruler = rulerLayout(from, to, w, textMeasurer, rulerStyle, label = ::formatDuration)
                val playheadPath = Path()

                onDrawBehind {
                    drawRect(colors.sunken, Offset(0f, bedTop), Size(w, bedH))
                    drawRuler(ruler, bedTop, colors)

                    // All the bars, plain; then the slices in the window over them.
                    clipPath(bars) {
                        drawRect(colors.inkMuted.copy(alpha = 0.35f), Offset(0f, bedTop), Size(w, bedH))
                        slices.forEachIndexed { i, s ->
                            if (s.endMs <= from || s.startMs >= to) return@forEachIndexed
                            val left = xOf(s.startMs)
                            val area = Size(max(xOf(s.endMs) - left, 1f), bedH)
                            val alpha = if (i == index) 1f else 0.35f
                            clipRect(left, bedTop, left + area.width, h) {
                                drawRect(colors.sunken, Offset(left, bedTop), area)
                                val slot = slots[i]
                                if (slot != null) {
                                    drawSongFill(slot, colors, Offset(left, bedTop), area, alpha = alpha)
                                } else {
                                    drawRect(colors.rule, Offset(left, bedTop), area, alpha = alpha)
                                    drawShortBitHatch(colors, Offset(left, bedTop), area, alpha = alpha)
                                }
                            }
                        }
                    }

                    // The slice's span, lightly tinted so it shows where the bars are low.
                    val s = slices[index]
                    val startX = xOf(s.startMs)
                    val endX = xOf(s.endMs)
                    val tint = slots[index]?.let { SongPalette.color(it, colors) } ?: colors.rule
                    drawRect(tint, Offset(startX, bedTop), Size(max(endX - startX, 1f), bedH), alpha = 0.14f)

                    // Bed outline.
                    drawRect(
                        colors.edge,
                        Offset(hairline / 2, bedTop + hairline / 2),
                        Size(w - hairline, bedH - hairline),
                        style = Stroke(hairline),
                    )

                    // Edge handles: a 2dp ink line with a grip, signal while it's dragged.
                    val gripW = 8.dp.toPx()
                    val gripH = 24.dp.toPx()
                    for (edge in Edge.entries) {
                        val x = (if (edge == Edge.START) startX else endX)
                            .coerceIn(hairline, w - hairline)
                        val grabbed = draggedEdge == edge
                        drawLine(colors.ink, Offset(x, bedTop), Offset(x, h), strokeWidth = 2.dp.toPx())
                        // The grip sits inside the slice, so a start and end that meet stay apart.
                        val gripLeft = if (edge == Edge.START) x else x - gripW
                        val gripTop = bedTop + (bedH - gripH) / 2
                        drawRect(
                            if (grabbed) colors.signal else colors.ink,
                            Offset(gripLeft.coerceIn(0f, w - gripW), gripTop),
                            Size(gripW, gripH),
                        )
                        if (grabbed) {
                            val ms = if (edge == Edge.START) s.startMs else s.endMs
                            val label = textMeasurer.measure(formatDuration(ms), tagStyle)
                            drawScrubLabel(label, x, bedTop + 4.dp.toPx(), colors)
                        }
                    }

                    // Playhead, while it's in the window.
                    val playhead = currentPlayhead()
                    if (playhead != null && playhead in from..to) {
                        val x = xOf(playhead).coerceIn(1.dp.toPx(), w - 1.dp.toPx())
                        drawPlayhead(x, bedTop, h, colors, active = currentActive || scrubbing, path = playheadPath)
                        if (scrubbing) {
                            val label = textMeasurer.measure(formatDuration(playhead), tagStyle)
                            drawScrubLabel(label, x, bedTop + 4.dp.toPx(), colors)
                        }
                    }
                }
            },
    )
}

// region Previews

private val PreviewSlices = listOf(
    Segment(560_000, 600_000, SegmentKind.FRAGMENT),
    Segment(610_000, 724_000, SegmentKind.SONG),
    Segment(724_000, 1_011_000, SegmentKind.SONG),
    Segment(1_030_000, 1_300_000, SegmentKind.SONG),
)

private fun previewScore(): FloatArray = FloatArray((1_400_000 / AnalysisConstants.FRAME_MS).toInt()) { i ->
    val t = i * AnalysisConstants.FRAME_MS
    val wobble = 0.12f * sin(i / 5f)
    val base = when (PreviewSlices.firstOrNull { t in it.startMs until it.endMs }?.kind) {
        SegmentKind.SONG -> 0.72f
        SegmentKind.FRAGMENT -> 0.45f
        null -> 0.1f
    }
    (base + wobble).coerceIn(0f, 1f)
}

@Composable
private fun SliceEditStripPreviewContent() {
    val score = remember { previewScore() }
    Column(
        Modifier
            .background(JamTheme.colors.ground)
            .padding(16.dp),
    ) {
        SliceEditStrip(
            slices = PreviewSlices,
            index = 2,
            totalMs = 1_400_000,
            spokenTitle = "Song 2",
            score = score,
            playheadMs = { 800_000L },
            active = false,
            onPlayFrom = {},
            onScrubStart = {},
            onScrub = {},
            onScrubEnd = {},
            onScrubCancel = {},
            onEdgeStart = {},
            onEdgeMove = { _, _ -> },
            onEdgeEnd = { _, _ -> },
            onNudge = { _, _ -> },
        )
    }
}

@Preview(name = "Edit strip, dark", widthDp = 360)
@Composable
private fun SliceEditStripPreviewDark() {
    JamTheme(ThemeMode.DARK) { SliceEditStripPreviewContent() }
}

@Preview(name = "Edit strip, light", widthDp = 360)
@Composable
private fun SliceEditStripPreviewLight() {
    JamTheme(ThemeMode.LIGHT) { SliceEditStripPreviewContent() }
}

// endregion
