package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import kotlin.math.floor

private const val DotProgressStepMs = 70L

/**
 * A row of [cells] square cells that light left to right (DESIGN.md §4, Analyzing), in place of
 * Material's progress indicators. Lit cells are ink, unlit ones rule-coloured, like the meter.
 *
 * [progress] is 0..1, or null for indeterminate: one lit cell runs across the row (it stays
 * still, in the middle, when animations are off).
 */
@Composable
fun DotProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
    cells: Int = 30,
    height: Dp = 12.dp,
    contentDescription: String? = null,
) {
    val colors = JamTheme.colors
    val reducedMotion = rememberReducedMotion()
    val running = remember { mutableIntStateOf(0) }
    if (progress == null && !reducedMotion) {
        LaunchedEffect(cells) {
            while (true) {
                delay(DotProgressStepMs)
                running.intValue = (running.intValue + 1) % cells.coerceAtLeast(1)
            }
        }
    }
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                progressBarRangeInfo = if (progress == null) {
                    ProgressBarRangeInfo.Indeterminate
                } else {
                    ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                }
            }
            .drawBehind {
                val count = cells.coerceAtLeast(1)
                val gap = 2.dp.toPx()
                val cellW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
                val lit = if (progress != null) floor(progress.coerceIn(0f, 1f) * count + 1e-4f).toInt() else 0
                // Read in the draw phase only, so the animation just redraws.
                val head = when {
                    progress != null -> -1
                    reducedMotion -> count / 2
                    else -> running.intValue
                }
                for (i in 0 until count) {
                    val color = when {
                        progress != null -> if (i < lit) colors.ink else colors.rule
                        i == head -> colors.ink
                        i == (head - 1 + count) % count && !reducedMotion -> colors.ink.copy(alpha = 0.35f)
                        else -> colors.rule
                    }
                    drawRect(color, Offset(i * (cellW + gap), 0f), Size(cellW, size.height))
                }
            },
    )
}

@Preview(name = "DotProgress, dark", widthDp = 360)
@Composable
private fun DotProgressPreviewDark() {
    JamTheme(ThemeMode.DARK) { DotProgressPreviewContent() }
}

@Preview(name = "DotProgress, light", widthDp = 360)
@Composable
private fun DotProgressPreviewLight() {
    JamTheme(ThemeMode.LIGHT) { DotProgressPreviewContent() }
}

@Composable
private fun DotProgressPreviewContent() {
    Column(
        Modifier
            .background(JamTheme.colors.sunken)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DotProgress(progress = 0.4f)
        DotProgress(progress = null)
    }
}
