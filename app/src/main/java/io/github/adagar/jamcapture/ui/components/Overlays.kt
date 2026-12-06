package io.github.adagar.jamcapture.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import kotlinx.coroutines.delay

/**
 * A square, outlined dialog (DESIGN.md §3) with two wide keys side by side: [dismissLabel] on
 * the left, [confirmLabel] on the right in [confirmStyle] (DangerFilled for deleting).
 * Pass the title in capitals (`DELETE SESSION 07?`).
 */
@Composable
fun JamDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancel",
    confirmStyle: KeyStyle = KeyStyle.DangerFilled,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .padding(horizontal = JamSpacing.gutter)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .background(colors.surface)
                .border(JamSpacing.edgeStroke, colors.ink)
                .padding(JamSpacing.s6),
            verticalArrangement = Arrangement.spacedBy(JamSpacing.s3),
        ) {
            Text(title, style = type.title, color = colors.ink)
            Text(body, style = type.body, color = colors.ink)
            Row(
                modifier = Modifier.padding(top = JamSpacing.s2),
                horizontalArrangement = Arrangement.spacedBy(JamSpacing.s3),
            ) {
                JamKey(onClick = onDismiss, label = dismissLabel, size = KeySize.Wide, modifier = Modifier.weight(1f))
                JamKey(
                    onClick = onConfirm,
                    label = confirmLabel,
                    size = KeySize.Wide,
                    style = confirmStyle,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** A short message for [JamToastHost], with an optional action key. */
data class JamToastMessage(
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    /** Distinguishes repeats of the same text, so each one restarts the timer. */
    val id: Long = System.nanoTime(),
)

/** Shows in-app toasts (replaces Android Toast). Get it with LocalJamToast.current. */
@Stable
class JamToastState {
    var current: JamToastMessage? by mutableStateOf(null)
        private set

    fun show(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        current = JamToastMessage(text, actionLabel, onAction)
    }

    fun dismiss() {
        current = null
    }
}

/**
 * The app's toast state, provided once at the root by MainActivity. The default is a detached
 * state so previews and tests don't crash (messages shown there go nowhere).
 */
val LocalJamToast = staticCompositionLocalOf { JamToastState() }

/**
 * The toast bar (DESIGN.md §3): 48dp, ink fill, ground text, square, for 3 s. Place it above
 * the bottom navigation. Slides up 8dp in 120ms; fades only under reduced motion.
 */
@Composable
fun JamToastHost(state: JamToastState, modifier: Modifier = Modifier) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val reducedMotion = rememberReducedMotion()
    val message = state.current
    // Keeps the last message on screen while the bar animates out.
    val last = remember { arrayOfNulls<JamToastMessage>(1) }
    if (message != null) last[0] = message
    LaunchedEffect(message?.id) {
        if (message != null) {
            delay(3000)
            if (state.current?.id == message.id) state.dismiss()
        }
    }
    AnimatedVisibility(
        visible = message != null,
        modifier = modifier,
        enter = if (reducedMotion) fadeIn(tween(120)) else slideInVertically(tween(120)) { it / 3 } + fadeIn(tween(120)),
        exit = if (reducedMotion) fadeOut(tween(120)) else slideOutVertically(tween(120)) { it / 3 } + fadeOut(tween(120)),
    ) {
        val m = last[0] ?: return@AnimatedVisibility
        Row(
            modifier = Modifier
                .padding(horizontal = JamSpacing.gutter, vertical = JamSpacing.s2)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(colors.ink)
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(m.text.uppercase(), style = type.label, color = colors.ground, modifier = Modifier.weight(1f))
            if (m.actionLabel != null && m.onAction != null) {
                JamKey(
                    onClick = {
                        m.onAction.invoke()
                        state.dismiss()
                    },
                    label = m.actionLabel,
                )
            }
        }
    }
}
