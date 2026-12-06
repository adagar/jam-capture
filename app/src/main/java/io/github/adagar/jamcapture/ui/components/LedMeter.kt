package io.github.adagar.jamcapture.ui.components

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.theme.JamColors
import io.github.adagar.jamcapture.ui.theme.JamTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val SEGMENTS = 30
private const val DB_PER_SEGMENT = 2f
private const val FLOOR_DB = -60f

/** Segments 0..24 (up to −10 dB) light in ink; 25..28 (−10 to −2 dB) in signal; 29 in record. */
private const val INK_SEGMENTS = 25

private const val PEAK_HOLD_MS = 1500L
private const val PEAK_FALL_STEP_MS = 50L
private const val CLIP_ANNOUNCE_EVERY_MS = 5000L
private const val CLIP_ANNOUNCEMENT = "Too loud. The sound is clipping."

private val BedPadding = 3.dp
private val SegmentGap = 2.dp
private val SegmentHeight = 28.dp
private val BedHeight = SegmentHeight + BedPadding * 2
private val PeakStroke = 2.dp
private val ClipOutline = 2.dp

/** Scale captions under the bed, at their position as a fraction of the −60..0 dB range. */
private val ScaleMarks = listOf(
    "-60" to 0f,
    "-48" to 0.2f,
    "-36" to 0.4f,
    "-24" to 0.6f,
    "-12" to 0.8f,
    "-6" to 0.9f,
    "0" to 1f,
)

/** How many segments a level lights, to the nearest segment (0..30). */
private fun segmentsFor(dbfs: Float): Int =
    ((dbfs - FLOOR_DB) / DB_PER_SEGMENT).roundToInt().coerceIn(0, SEGMENTS)

private fun segmentColor(index: Int, colors: JamColors): Color = when {
    index >= SEGMENTS - 1 -> colors.record
    index >= INK_SEGMENTS -> colors.signal
    else -> colors.ink
}

private fun spokenDb(dbfs: Float): String {
    if (dbfs < FLOOR_DB) return "below −60 dB"
    val n = dbfs.roundToInt()
    return if (n < 0) "−${-n} dB" else "$n dB"
}

/** Holds the highest peak segment for a while, then lets it fall. */
private class PeakHold {
    var index by mutableIntStateOf(-1)
    var heldAt = 0L
}

/**
 * The LED level meter (DESIGN.md §3, Level meter): 30 segments of 2 dB from −60 to 0 dBFS on a
 * sunken bed, a clip lamp at the right and a scale underneath.
 *
 * [rmsDbfs] lights the run of segments, [peakDbfs] is the outlined peak segment (held 1.5 s,
 * then falling one segment per 50ms). [clipping] lights the CLIP lamp and outlines the bed in
 * record red; pass a flag that is already held for a while after a clip, like
 * [io.github.adagar.jamcapture.recording.LevelReading.clipping] (held 2 s by LevelMeter).
 *
 * TalkBack reads "Level −14 dB, peak −6 dB" and politely announces clipping, at most every 5 s.
 */
@Composable
fun LedMeter(
    rmsDbfs: Float,
    peakDbfs: Float,
    clipping: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type

    val lit = segmentsFor(rmsDbfs)
    val peakTop = segmentsFor(peakDbfs) - 1

    val hold = remember { PeakHold() }
    val latestPeak by rememberUpdatedState(peakTop)
    LaunchedEffect(peakTop) {
        if (peakTop >= hold.index) {
            hold.index = peakTop
            hold.heldAt = SystemClock.uptimeMillis()
        }
    }
    LaunchedEffect(hold) {
        while (true) {
            delay(PEAK_FALL_STEP_MS)
            val now = SystemClock.uptimeMillis()
            if (latestPeak >= hold.index) {
                // Still at (or back up to) the held peak: keep holding from now.
                hold.index = latestPeak
                hold.heldAt = now
            } else if (now - hold.heldAt >= PEAK_HOLD_MS) {
                hold.index -= 1
            }
        }
    }
    val peakShown = maxOf(hold.index, peakTop)

    // Read inside the draw lambda so a new reading only redraws, keeping the cached geometry.
    val litState = rememberUpdatedState(lit)
    val peakState = rememberUpdatedState(peakShown)
    val clipState = rememberUpdatedState(clipping)

    // Polite clip announcement, at most every 5 s. The node is empty in between, so going quiet
    // announces nothing.
    var announcement by remember { mutableStateOf<String?>(null) }
    val lastAnnounced = remember { LongArray(1) { Long.MIN_VALUE / 2 } }
    LaunchedEffect(clipping) {
        if (clipping) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastAnnounced[0] >= CLIP_ANNOUNCE_EVERY_MS) {
                lastAnnounced[0] = now
                announcement = CLIP_ANNOUNCEMENT
            }
        }
    }
    LaunchedEffect(announcement) {
        if (announcement != null) {
            delay(3000)
            announcement = null
        }
    }

    val description = buildString {
        append("Level ")
        append(spokenDb(rmsDbfs))
        append(", peak ")
        append(spokenDb(peakDbfs))
        if (clipping) append(", clipping")
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(BedHeight)
                    .drawWithCache {
                        val pad = BedPadding.toPx()
                        val gap = SegmentGap.toPx()
                        val segWidth = ((size.width - pad * 2 - gap * (SEGMENTS - 1)) / SEGMENTS).coerceAtLeast(1f)
                        val segHeight = size.height - pad * 2
                        val segSize = Size(segWidth, segHeight)
                        val peakPx = PeakStroke.toPx()
                        val peakStyle = Stroke(width = peakPx)
                        val peakSize = Size(segWidth - peakPx, segHeight - peakPx)
                        val clipPx = ClipOutline.toPx()
                        val clipStyle = Stroke(width = clipPx)
                        val clipSize = Size(size.width - clipPx, size.height - clipPx)
                        onDrawBehind {
                            val litNow = litState.value
                            val peakNow = peakState.value
                            drawRect(colors.sunken)
                            for (i in 0 until SEGMENTS) {
                                val x = pad + i * (segWidth + gap)
                                drawRect(
                                    color = if (i < litNow) segmentColor(i, colors) else colors.rule,
                                    topLeft = Offset(x, pad),
                                    size = segSize,
                                )
                            }
                            if (peakNow in 0 until SEGMENTS) {
                                val x = pad + peakNow * (segWidth + gap)
                                drawRect(
                                    color = colors.ink,
                                    topLeft = Offset(x + peakPx / 2, pad + peakPx / 2),
                                    size = peakSize,
                                    style = peakStyle,
                                )
                            }
                            if (clipState.value) {
                                drawRect(
                                    color = colors.record,
                                    topLeft = Offset(clipPx / 2, clipPx / 2),
                                    size = clipSize,
                                    style = clipStyle,
                                )
                            }
                        }
                    }
                    .semantics { contentDescription = description },
            )
            MeterScale(Modifier.fillMaxWidth())
        }
        Box(Modifier.height(BedHeight), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.clearAndSetSemantics { },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Lamp(if (clipping) LampState.Alert else LampState.Off, size = 16.dp)
                Text("CLIP", style = type.label, color = if (clipping) colors.record else colors.inkMuted, maxLines = 1)
            }
            val spoken = announcement
            Box(
                Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {
                        liveRegion = LiveRegionMode.Polite
                        if (spoken != null) contentDescription = spoken
                    },
            )
        }
    }
}

/** `-60 -48 -36 -24 -12 -6 0`, each centred under its place on the bed (ends kept inside). */
@Composable
private fun MeterScale(modifier: Modifier = Modifier) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Layout(
        content = {
            ScaleMarks.forEach { (text, _) ->
                Text(text, style = type.caption, color = colors.inkMuted, maxLines = 1, softWrap = false)
            }
        },
        modifier = modifier.clearAndSetSemantics { },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placeables.sumOf { it.width }
        val height = placeables.maxOf { it.height }
        layout(width, height) {
            placeables.forEachIndexed { i, p ->
                val centre = ScaleMarks[i].second * width
                val x = (centre - p.width / 2f).roundToInt().coerceIn(0, (width - p.width).coerceAtLeast(0))
                p.placeRelative(x, 0)
            }
        }
    }
}
