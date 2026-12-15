package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import io.github.adagar.jamcapture.analysis.Waveform
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.SongPalette
import io.github.adagar.jamcapture.ui.theme.drawShortBitHatch
import io.github.adagar.jamcapture.util.formatDuration
import kotlin.math.abs

private val ZoomRulerHeight = 16.dp
private val ZoomBedHeight = 120.dp
private val HandleTouchWidth = 48.dp
private val GripWidth = 12.dp
private val GripHeight = 32.dp

/** What the zoom strip has to show for its window. */
sealed interface ZoomWave {
    data object Loading : ZoomWave
    data object Failed : ZoomWave
    class Loaded(val waveform: Waveform) : ZoomWave
}

/**
 * The slice editor's zoom (DESIGN.md, Slice editor): a waveform of `[fromMs, toMs)` with the
 * slices in it tinted and their edges drawn, and a grip on the selected edge at [edgeMs].
 *
 * Dragging the grip calls [onEdgeDragStart], [onEdgeDrag] with the time under the finger (at the
 * zoom's scale, relative to where the drag started) and [onEdgeDragEnd]. Elsewhere, a tap calls
 * [onTapTime] and a horizontal drag scrubs, as on the timeline. [spokenEdge] describes the edge
 * for TalkBack ("Start of song 2"); [onNudge] moves it by a step (−1 or +1) from TalkBack.
 */
@Composable
fun EdgeZoom(
    fromMs: Long,
    toMs: Long,
    wave: ZoomWave,
    slices: List<Segment>,
    edgeMs: Long?,
    spokenEdge: String,
    playheadMs: () -> Long?,
    playheadActive: Boolean,
    onEdgeDragStart: () -> Unit,
    onEdgeDrag: (Long) -> Unit,
    onEdgeDragEnd: () -> Unit,
    onNudge: (Int) -> Unit,
    onTapTime: (Long) -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    onScrubCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val textMeasurer = rememberTextMeasurer()
    val playheadPath = remember { Path() }
    val spanMs = (toMs - fromMs).coerceAtLeast(1L)
    val currentFrom by rememberUpdatedState(fromMs)
    val currentSpan by rememberUpdatedState(spanMs)
    val currentEdge by rememberUpdatedState(edgeMs)
    val currentDragStart by rememberUpdatedState(onEdgeDragStart)
    val currentDrag by rememberUpdatedState(onEdgeDrag)
    val currentDragEnd by rememberUpdatedState(onEdgeDragEnd)
    val currentNudge by rememberUpdatedState(onNudge)
    val songIndex = remember(slices) {
        var n = 0
        slices.map { if (it.kind == SegmentKind.SONG) n++ else -1 }
    }
    val step = rulerStepMs(spanMs)

    Column(modifier.fillMaxWidth()) {
        // Ruler: times in the recording.
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(ZoomRulerHeight),
        ) {
            val w = size.width
            var t = ((fromMs + step - 1) / step) * step
            while (t < toMs) {
                val x = ((t - fromMs).toFloat() / spanMs) * w
                drawLine(colors.inkMuted, Offset(x, size.height - 4.dp.toPx()), Offset(x, size.height), 1.dp.toPx())
                val label = textMeasurer.measure(formatDuration(t), type.caption)
                val lx = (x + 2.dp.toPx()).coerceAtMost(w - label.size.width)
                if (lx > x - 1f) drawText(label, colors.inkMuted, Offset(lx, 0f))
                t += step
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(ZoomBedHeight)
                .background(colors.sunken)
                .border(JamSpacing.edgeStroke, colors.edge),
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    // Before the scrub gestures, and in the Initial pass, so a press on the grip
                    // is taken as an edge drag and never reaches the tap or scrub handlers.
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val edge = currentEdge ?: return@awaitEachGesture
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val span = currentSpan
                            val edgeX = (edge - currentFrom).toFloat() / span * w
                            if (abs(down.position.x - edgeX) > (HandleTouchWidth / 2).toPx()) return@awaitEachGesture
                            down.consume()
                            currentDragStart()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    change.consume()
                                    if (!change.pressed) break
                                    val dx = change.position.x - down.position.x
                                    currentDrag(edge + (dx / w * span).toLong())
                                }
                            } finally {
                                currentDragEnd()
                            }
                        }
                    }
                    .scrubGestures(
                        enabled = true,
                        timeAt = { x, width -> fromMs + (x / width.coerceAtLeast(1) * spanMs).toLong() },
                        onTap = onTapTime,
                        onScrubStart = onScrubStart,
                        onScrub = onScrub,
                        onScrubEnd = onScrubEnd,
                        onScrubCancel = onScrubCancel,
                    )
                    .clearAndSetSemantics {
                        contentDescription = "Zoom on the selected edge"
                        if (edgeMs != null) {
                            stateDescription = "$spokenEdge at ${spokenTenths(edgeMs)}"
                            customActions = listOf(
                                CustomAccessibilityAction("Move 0.1 seconds earlier") { currentNudge(-1); true },
                                CustomAccessibilityAction("Move 0.1 seconds later") { currentNudge(1); true },
                            )
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                fun xOf(ms: Long) = ((ms - fromMs).toFloat() / spanMs) * w

                // Slices: a tint of their colour (or the short-bit hatching).
                slices.forEachIndexed { i, s ->
                    if (s.endMs <= fromMs || s.startMs >= toMs) return@forEachIndexed
                    val left = xOf(s.startMs).coerceAtLeast(0f)
                    val right = xOf(s.endMs).coerceAtMost(w)
                    if (songIndex[i] >= 0) {
                        val slot = SongPalette.slotForIndex(songIndex[i])
                        drawRect(SongPalette.color(slot, colors), Offset(left, 0f), Size(right - left, h), alpha = 0.18f)
                    } else {
                        drawShortBitHatch(colors, Offset(left, 0f), Size(right - left, h), alpha = 0.4f)
                    }
                }

                // Waveform: peak in inkMuted, RMS in ink over it, mirrored about the middle.
                val loaded = (wave as? ZoomWave.Loaded)?.waveform
                if (loaded != null && loaded.columns > 0) {
                    val mid = h / 2
                    val colW = w / loaded.columns
                    val barW = (colW - 0.5f).coerceAtLeast(1f)
                    for (c in 0 until loaded.columns) {
                        val x = c * colW
                        val p = loaded.peak[c] * (h / 2 - 2.dp.toPx())
                        val r = loaded.rms[c] * (h / 2 - 2.dp.toPx())
                        if (p > 0f) drawRect(colors.inkMuted, Offset(x, mid - p), Size(barW, 2 * p))
                        if (r > 0f) drawRect(colors.ink, Offset(x, mid - r), Size(barW, 2 * r))
                    }
                }

                // Every slice edge in view.
                val edgeStroke = 2.dp.toPx()
                for (s in slices) {
                    for (t in longArrayOf(s.startMs, s.endMs)) {
                        if (t < fromMs || t > toMs) continue
                        val x = xOf(t)
                        drawLine(colors.ink, Offset(x, 0f), Offset(x, h), edgeStroke)
                    }
                }

                // The selected edge's grip.
                if (edgeMs != null && edgeMs in fromMs..toMs) {
                    val x = xOf(edgeMs)
                    val gw = GripWidth.toPx()
                    val gh = GripHeight.toPx()
                    drawLine(colors.signal, Offset(x, 0f), Offset(x, h), edgeStroke)
                    drawRect(colors.signal, Offset(x - gw / 2, h - gh), Size(gw, gh))
                }

                val playhead = playheadMs()
                if (playhead != null && playhead in fromMs..toMs) {
                    drawPlayhead(xOf(playhead), 0f, h, colors, playheadActive, playheadPath)
                }
            }

            when (wave) {
                ZoomWave.Loading -> DotProgress(
                    progress = null,
                    contentDescription = "Loading the waveform",
                    modifier = Modifier.align(Alignment.Center),
                )
                ZoomWave.Failed -> BasicText(
                    "NO WAVEFORM",
                    style = type.label.copy(color = colors.inkMuted),
                    modifier = Modifier.align(Alignment.TopStart).offset(x = 6.dp, y = 4.dp),
                )
                is ZoomWave.Loaded -> Unit
            }

        }
    }
}

/** Ruler label step: about five labels across the window. */
private fun rulerStepMs(spanMs: Long): Long = when {
    spanMs <= 6_000 -> 1_000
    spanMs <= 25_000 -> 5_000
    spanMs <= 70_000 -> 15_000
    else -> 30_000
}

/** "12 minutes 4.2 seconds", for TalkBack. */
internal fun spokenTenths(ms: Long): String {
    val clamped = ms.coerceAtLeast(0)
    val minutes = clamped / 60_000
    val seconds = (clamped % 60_000) / 1000
    val tenth = (clamped % 1000) / 100
    val sec = "$seconds.$tenth seconds"
    return if (minutes > 0) "$minutes minutes $sec" else sec
}
