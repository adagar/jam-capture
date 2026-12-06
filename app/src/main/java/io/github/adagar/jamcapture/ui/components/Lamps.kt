package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import kotlinx.coroutines.delay

enum class LampState {
    /** Hollow ring. */
    Off,

    /** Signal fill. */
    On,

    /** Record fill: failed, clipping, recording. */
    Alert,

    /** Signal fill blinking at 1Hz (steady under reduced motion). */
    Busy,

    /** Record fill blinking at 1Hz (steady under reduced motion): recording in progress. */
    RecordBlink,
}

/** A round indicator lamp (DESIGN.md §3). Decorative: describe the state in nearby text. */
@Composable
fun Lamp(state: LampState, modifier: Modifier = Modifier, size: Dp = 12.dp) {
    val colors = JamTheme.colors
    val blinking = state == LampState.Busy || state == LampState.RecordBlink
    val reducedMotion = rememberReducedMotion()
    var lit by remember { mutableStateOf(true) }
    if (blinking && !reducedMotion) {
        LaunchedEffect(state) {
            while (true) {
                lit = true
                delay(500)
                lit = false
                delay(500)
            }
        }
    }
    val fill: Color? = when (state) {
        LampState.Off -> null
        LampState.On -> colors.signal
        LampState.Alert -> colors.record
        LampState.Busy -> if (lit || reducedMotion) colors.signal else colors.signal.copy(alpha = 0.15f)
        LampState.RecordBlink -> if (lit || reducedMotion) colors.record else colors.record.copy(alpha = 0.15f)
    }
    val ring = when (state) {
        LampState.Off -> colors.edge
        LampState.On, LampState.Busy -> colors.signal
        LampState.Alert, LampState.RecordBlink -> colors.record
    }
    Box(
        modifier
            .size(size)
            .then(if (fill != null) Modifier.background(fill, CircleShape) else Modifier)
            .border(JamSpacing.edgeStroke, ring, CircleShape),
    )
}

/**
 * A lamp and short capitalised text in a 28dp outlined box, used for analysis status:
 * `QUEUED`, `FINDING 40%`, `05 SONGS`, `NO SONGS`, `FAILED · RETRY` (DESIGN.md §3).
 */
@Composable
fun StatusChip(
    state: LampState,
    text: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val colors = JamTheme.colors
    val textColor = if (state == LampState.Alert) colors.record else colors.ink
    Row(
        modifier = modifier
            .height(28.dp)
            .border(1.dp, colors.edge, RoundedCornerShape(JamSpacing.radiusKey))
            .padding(horizontal = 9.dp)
            .semantics(mergeDescendants = true) {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Lamp(state)
        Text(text.uppercase(), style = JamTheme.type.label, color = textColor, maxLines = 1)
    }
}
