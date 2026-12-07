package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.theme.JamColors

// Gesture and drawing code shared by SessionTimeline and SongScrubber.

/**
 * Tap and horizontal-drag scrubbing on a strip. [timeAt] turns an x position on a strip of the
 * given width into a time. A tap calls [onTap]; a horizontal drag calls [onScrubStart], then
 * [onScrub] with the time under the finger (absolute: the playhead jumps to the finger), then
 * [onScrubEnd] with the last time when the finger lifts.
 *
 * A drag that doesn't end with the finger lifting (the gesture is cancelled, or the gesture
 * handler itself is: a key changes, or the strip leaves the composition mid-drag) calls
 * [onScrubCancel] instead, so the caller always leaves scrub mode; with no [onScrubCancel] it
 * gets [onScrubEnd]. [onDraggingChange] reports whether a drag is under way, for the time label.
 *
 * Only horizontal drags are taken, so a list around the strip still scrolls vertically.
 */
@Composable
internal fun Modifier.scrubGestures(
    enabled: Boolean,
    timeAt: (x: Float, width: Int) -> Long,
    onTap: ((Long) -> Unit)?,
    onScrubStart: (() -> Unit)?,
    onScrub: ((Long) -> Unit)?,
    onScrubEnd: ((Long) -> Unit)?,
    onScrubCancel: (() -> Unit)? = null,
    onDraggingChange: (Boolean) -> Unit = {},
): Modifier {
    val currentTimeAt by rememberUpdatedState(timeAt)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnStart by rememberUpdatedState(onScrubStart)
    val currentOnScrub by rememberUpdatedState(onScrub)
    val currentOnEnd by rememberUpdatedState(onScrubEnd)
    val currentOnCancel by rememberUpdatedState(onScrubCancel)
    val currentOnDragging by rememberUpdatedState(onDraggingChange)
    val canTap = enabled && onTap != null
    val canDrag = enabled && onScrub != null
    return this
        .pointerInput(canTap) {
            if (!canTap) return@pointerInput
            detectTapGestures { offset ->
                if (size.width > 0) currentOnTap?.invoke(currentTimeAt(offset.x, size.width))
            }
        }
        .pointerInput(canDrag) {
            if (!canDrag) return@pointerInput
            var lastMs = 0L
            var inDrag = false
            // Ends the drag under way, once: lifted, or cancelled either way.
            fun finish(lifted: Boolean) {
                if (!inDrag) return
                inDrag = false
                currentOnDragging(false)
                val cancel = currentOnCancel
                if (lifted || cancel == null) currentOnEnd?.invoke(lastMs) else cancel()
            }
            try {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        lastMs = currentTimeAt(offset.x, size.width)
                        inDrag = true
                        currentOnDragging(true)
                        currentOnStart?.invoke()
                        currentOnScrub?.invoke(lastMs)
                    },
                    onDragEnd = { finish(lifted = true) },
                    onDragCancel = { finish(lifted = false) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val ms = currentTimeAt(change.position.x, size.width)
                        if (ms != lastMs) {
                            lastMs = ms
                            currentOnScrub?.invoke(ms)
                        }
                    },
                )
            } finally {
                // The handler was cancelled mid-drag (a key changed, or the strip left the
                // composition): onDragCancel doesn't run then, so end the scrub here.
                finish(lifted = false)
            }
        }
}

/**
 * The playhead (DESIGN.md §2, `tlPlayhead`): a 2dp line from [top] to [bottom] at [x] with a
 * small downward triangle at the top, drawn into the reusable [path].
 *
 * [active] (playing or scrubbing) draws it in `signal`; paused it's `ink`. In the light theme an
 * active playhead keeps a 1dp ink edge on each side, since signal alone is too faint for a
 * thin line on the light bed (DESIGN.md §2, contrast).
 */
internal fun DrawScope.drawPlayhead(
    x: Float,
    top: Float,
    bottom: Float,
    colors: JamColors,
    active: Boolean,
    path: Path,
) {
    val line = 2.dp.toPx()
    val half = 4.dp.toPx()
    val headH = 6.dp.toPx()
    val edged = active && !colors.isDark
    val color = if (active) colors.signal else colors.ink
    path.reset()
    path.moveTo(x - half, top)
    path.lineTo(x + half, top)
    path.lineTo(x, top + headH)
    path.close()
    if (edged) {
        val edge = 1.dp.toPx()
        drawLine(colors.ink, Offset(x, top), Offset(x, bottom), strokeWidth = line + 2 * edge)
        // An ink triangle 1dp bigger all round, under the signal one.
        drawPath(path, colors.ink)
        drawLine(colors.ink, Offset(x - half - edge, top), Offset(x + half + edge, top), strokeWidth = 2 * edge)
    }
    drawLine(color, Offset(x, top), Offset(x, bottom), strokeWidth = line)
    if (edged) {
        val inset = 1.dp.toPx()
        path.reset()
        path.moveTo(x - half + inset, top)
        path.lineTo(x + half - inset, top)
        path.lineTo(x, top + headH - 1.5f * inset)
        path.close()
    }
    drawPath(path, color)
}

/**
 * The time label shown beside the playhead while scrubbing, in the style of the timeline's
 * `THR 30` tag: [label] (`label` style) in ink on a ground patch, [top] down, to the right of
 * the playhead at [x], flipped to its left near the right edge.
 */
internal fun DrawScope.drawScrubLabel(label: TextLayoutResult, x: Float, top: Float, colors: JamColors) {
    val padX = 3.dp.toPx()
    val tw = label.size.width.toFloat()
    val th = label.size.height.toFloat()
    val boxLeft = scrubLabelLeft(x, tw + 2 * padX, 6.dp.toPx(), size.width)
    drawRect(colors.ground, Offset(boxLeft, top), Size(tw + 2 * padX, th))
    drawText(label, color = colors.ink, topLeft = Offset(boxLeft + padX, top))
}
