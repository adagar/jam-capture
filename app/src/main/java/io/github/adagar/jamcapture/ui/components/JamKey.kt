package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme

/** Key sizes (DESIGN.md §3, Key). The skirt is included in the height. */
enum class KeySize(val width: Dp?, val height: Dp) {
    /** 48x48dp, glyph only (rows, top bar). */
    S(48.dp, 48.dp),

    /** 64x56dp, glyph and legend. */
    M(64.dp, 56.dp),

    /** Full width (of the modifier's constraints) x 56dp, legend only. */
    Wide(null, 56.dp),
}

enum class KeyStyle {
    /** Surface face, ink legend. */
    Plain,

    /** Signal fill: the active or chosen key. Same as Plain with active = true. */
    Signal,

    /** Record-coloured legend: delete and other destructive actions. */
    Danger,

    /** Record fill: the confirm key of a destructive dialog. */
    DangerFilled,
}

private val SkirtHeight = 2.dp

/**
 * A hardware-style key: a flat face with a 1.5dp outline over a 2dp solid "skirt". Pressing
 * drops the face onto its skirt. Haptic tap on press.
 *
 * Give it an [icon], a [label] (shown in capitals), or both. A key with only an icon must have a
 * [contentDescription]; a key with a label is read by its label unless [contentDescription] is
 * given. [active] lights the key in the signal colour (a toggle that's on, a playing item).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JamKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    size: KeySize = if (label == null) KeySize.S else KeySize.M,
    style: KeyStyle = KeyStyle.Plain,
    active: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(JamSpacing.radiusKey)

    val lit = active || style == KeyStyle.Signal
    val fill: Color
    val content: Color
    val border: Color
    when {
        !enabled -> {
            fill = colors.surface
            content = colors.inkMuted.copy(alpha = 0.5f)
            border = colors.rule
        }
        style == KeyStyle.DangerFilled -> {
            fill = colors.record
            content = colors.onRecord
            border = colors.record
        }
        lit -> {
            fill = colors.signal
            content = colors.onSignal
            border = colors.ink
        }
        else -> {
            fill = if (pressed) colors.sunken else colors.surface
            content = if (style == KeyStyle.Danger) colors.record else colors.ink
            border = colors.edge
        }
    }
    val showSkirt = enabled && !pressed
    val drop = if (enabled && pressed) SkirtHeight else 0.dp

    val sizeModifier = when (size) {
        KeySize.S -> Modifier.size(width = 48.dp, height = size.height)
        // An M key grows to fit a longer legend rather than wrapping it.
        KeySize.M -> Modifier.height(size.height) // width follows the face (at least 64dp)
        KeySize.Wide -> Modifier.fillMaxWidth().height(size.height)
    }
    val description = contentDescription

    Box(
        modifier = modifier
            .then(sizeModifier)
            .then(
                if (focused) {
                    Modifier.border(JamSpacing.focusStroke, colors.signal, RoundedCornerShape(JamSpacing.radiusKey + 2.dp))
                } else {
                    Modifier
                },
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
                onClick = {
                    haptics.tap()
                    onClick()
                },
            )
            .semantics(mergeDescendants = true) {
                if (description != null) this.contentDescription = description
            },
    ) {
        if (showSkirt) {
            Box(
                Modifier
                    .matchParentSize()
                    .padding(top = SkirtHeight)
                    .background(if (style == KeyStyle.DangerFilled) colors.record.copy(alpha = 0.6f) else colors.edge, shape),
            )
        }
        Box(
            modifier = Modifier
                .then(if (size == KeySize.M) Modifier.widthIn(min = 64.dp) else Modifier.fillMaxWidth())
                .height(size.height - SkirtHeight)
                .offset(y = drop)
                .background(fill, shape)
                .border(JamSpacing.edgeStroke, border, shape)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                if (icon != null) {
                    Icon(
                        icon,
                        contentDescription = null, // the key itself carries the description
                        tint = content,
                        modifier = Modifier.size(if (label == null) 24.dp else 20.dp),
                    )
                }
                if (label != null) {
                    Text(
                        label.uppercase(),
                        style = type.label,
                        color = content,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
