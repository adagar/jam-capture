package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.AppIcons
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme

/** Draws a hairline rule along the bottom (or top) edge. */
fun Modifier.rule(color: Color, top: Boolean = false, thickness: Dp = 1.dp): Modifier = drawBehind {
    val t = thickness.toPx()
    val y = if (top) t / 2 else size.height - t / 2
    drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = t)
}

/**
 * The top bar (DESIGN.md §3): 56dp, ground, a rule underneath. Optional back key, a title (pass
 * it in capitals, e.g. `SESSION 07`) with a caption under it, and up to two 48dp keys in
 * [actions] (use JamKey with KeySize.S and a contentDescription).
 *
 * [windowInsets]: pass `WindowInsets.statusBars` when the bar is at the very top of an
 * edge-to-edge screen; leave the default when the parent already pads for the status bar
 * (e.g. inside the main Scaffold's content).
 */
@Composable
fun JamTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    windowInsets: WindowInsets = WindowInsets(0.dp),
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.ground)
            .windowInsetsPadding(windowInsets)
            .heightIn(min = 56.dp)
            .rule(colors.rule)
            .padding(horizontal = JamSpacing.gutter, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (onBack != null) {
            JamKey(onClick = onBack, icon = AppIcons.Back, contentDescription = "Back")
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = type.title, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = type.caption, color = colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions()
    }
}

/** One item in [JamNavBar]. [showRecLamp] adds a blinking record lamp (recording in progress). */
data class JamNavItem(
    val label: String,
    val icon: ImageVector,
    val showRecLamp: Boolean = false,
)

/**
 * The bottom navigation (DESIGN.md §3): 72dp, surface, a rule on top, equal keys with a glyph
 * above a capitalised legend. The selected key gets a 4dp signal bar across its top.
 */
@Composable
fun JamNavBar(
    items: List<JamNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.navigationBars,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val haptics = rememberHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .rule(colors.rule, top = true)
            .windowInsetsPadding(windowInsets)
            .height(72.dp),
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics { this.selected = selected }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                    ) {
                        haptics.tap()
                        onSelect(index)
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(0.64f)
                            .height(4.dp)
                            .background(colors.signal),
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            tint = if (selected) colors.ink else colors.inkMuted,
                            modifier = Modifier.size(24.dp),
                        )
                        if (item.showRecLamp) {
                            Lamp(
                                LampState.RecordBlink,
                                size = 10.dp,
                                modifier = Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-4).dp),
                            )
                        }
                    }
                    Text(
                        item.label.uppercase(),
                        style = if (selected) type.label.copy(fontWeight = FontWeight.SemiBold) else type.label,
                        color = if (selected) colors.ink else colors.inkMuted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
