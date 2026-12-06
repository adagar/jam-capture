package io.github.adagar.jamcapture.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.theme.JamColors
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.SongPalette
import io.github.adagar.jamcapture.ui.theme.drawSongFill

/** The flat pictures for idle and empty states (DESIGN.md §3, Pictogram). */
enum class PictogramKind {
    /** Idle Record screen: a microphone on a stand. */
    Microphone,

    /** No sessions yet: a tape reel. */
    TapeReel,

    /** No songs found: three overlapping pads. */
    Pads,
}

/**
 * Draws a pictogram from plain shapes in song-palette colours and ink, on a 200-unit square
 * scaled to the composable's size. Decorative: TalkBack skips it; the text beside it explains.
 */
@Composable
fun Pictogram(kind: PictogramKind, modifier: Modifier = Modifier.size(200.dp)) {
    val colors = JamTheme.colors
    Canvas(modifier) {
        val unit = minOf(size.width, size.height) / 200f
        val left = (size.width - 200f * unit) / 2f
        val top = (size.height - 200f * unit) / 2f
        when (kind) {
            PictogramKind.Microphone -> microphone(colors, left, top, unit)
            PictogramKind.TapeReel -> tapeReel(colors, left, top, unit)
            PictogramKind.Pads -> pads(colors, left, top, unit)
        }
    }
}

private fun DrawScope.at(left: Float, top: Float, unit: Float, x: Float, y: Float) =
    Offset(left + x * unit, top + y * unit)

private fun DrawScope.microphone(colors: JamColors, left: Float, top: Float, unit: Float) {
    fun o(x: Float, y: Float) = at(left, top, unit, x, y)
    fun s(w: Float, h: Float) = Size(w * unit, h * unit)
    drawCircle(SongPalette.color(0, colors), radius = 44f * unit, center = o(100f, 62f))
    for (y in listOf(44f, 59f, 74f)) drawRect(colors.ground, o(65f, y), s(70f, 6f))
    drawRect(SongPalette.color(4, colors), o(84f, 104f), s(32f, 40f))
    drawRect(colors.ink, o(97f, 144f), s(6f, 40f))
    drawRect(colors.ink, o(60f, 184f), s(80f, 8f))
}

private fun DrawScope.tapeReel(colors: JamColors, left: Float, top: Float, unit: Float) {
    fun o(x: Float, y: Float) = at(left, top, unit, x, y)
    drawCircle(SongPalette.color(1, colors), radius = 70f * unit, center = o(92f, 96f))
    val holes = listOf(92f to 56f, 126.6f to 76f, 126.6f to 116f, 92f to 136f, 57.4f to 116f, 57.4f to 76f)
    for ((x, y) in holes) drawCircle(colors.ground, radius = 12f * unit, center = o(x, y))
    drawCircle(colors.ground, radius = 10f * unit, center = o(92f, 96f))
    drawRect(colors.ink, o(92f, 158f), Size(104f * unit, 8f * unit))
}

private fun DrawScope.pads(colors: JamColors, left: Float, top: Float, unit: Float) {
    fun o(x: Float, y: Float) = at(left, top, unit, x, y)
    val padSize = Size(84f * unit, 84f * unit)
    drawSongFill(2, colors, o(14f, 66f), padSize)
    drawSongFill(3, colors, o(62f, 30f), padSize)
    drawSongFill(5, colors, o(104f, 96f), padSize)
}
