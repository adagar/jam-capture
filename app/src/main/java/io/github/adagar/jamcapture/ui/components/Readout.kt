package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.theme.JamTheme

/**
 * Dot-matrix numbers on the panel (DESIGN.md §3, Readout).
 *
 * [ghost] is drawn before [value] in the `rule` colour, like unlit digits on a display, so a
 * value never shifts as it grows (`ghost = "0"` with `value = ":47:12"` for a timer under an
 * hour). [label] is a small caption above (`ELAPSED`), [unit] a small legend after the digits
 * (`%`, `S`, `DB`). [spoken] is what TalkBack reads instead of the digits
 * ("47 minutes 12 seconds"); pass it whenever the digits alone read badly.
 */
@Composable
fun Readout(
    value: String,
    modifier: Modifier = Modifier,
    style: TextStyle = JamTheme.type.readoutL,
    color: Color = JamTheme.colors.ink,
    ghost: String = "",
    label: String? = null,
    unit: String? = null,
    spoken: String? = null,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val description = spoken ?: listOfNotNull(label, ghost + value, unit).joinToString(" ")
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (label != null) {
            Text(label.uppercase(), style = type.label, color = colors.inkMuted)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                buildAnnotatedString {
                    if (ghost.isNotEmpty()) withStyle(SpanStyle(color = colors.rule)) { append(ghost) }
                    append(value)
                },
                style = style,
                color = color,
                maxLines = 1,
                softWrap = false,
            )
            if (unit != null) {
                Text(
                    unit.uppercase(),
                    style = type.label,
                    color = color,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                )
            }
        }
    }
}
