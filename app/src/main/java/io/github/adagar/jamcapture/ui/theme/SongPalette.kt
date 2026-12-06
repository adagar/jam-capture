package io.github.adagar.jamcapture.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/** How a song slot is patterned, so songs differ by shape as well as colour. */
enum class SongPattern { SOLID, VERTICAL_STRIPES, DOTS, HORIZONTAL_LINES, BRICK, GRID }

/**
 * The six song slots (DESIGN.md §2, Song palette). A song keeps its slot everywhere it appears:
 * its timeline block, its pad and, later, its library page.
 *
 * Slots are 0-based here. Until songs can be named, a session's suggested songs take slots in
 * order: song 01 is slot 0, song 07 is slot 0 again ([slotForIndex]).
 */
object SongPalette {
    const val SLOTS = 6

    private val light = listOf(
        Color(0xFF2F6E91), // blue
        Color(0xFFA8441C), // rust
        Color(0xFF1F6B4A), // green
        Color(0xFF86244A), // plum
        Color(0xFF7A7414), // olive
        Color(0xFF35408A), // indigo
    )
    private val dark = listOf(
        Color(0xFF5B9CC2),
        Color(0xFFD46A3C),
        Color(0xFF3F9A70),
        Color(0xFFC2567E),
        Color(0xFFB5AC3A),
        Color(0xFF7C8AD8),
    )

    /** The slot for the song at 0-based [index] in a session's list of songs. */
    fun slotForIndex(index: Int): Int = Math.floorMod(index, SLOTS)

    fun color(slot: Int, colors: JamColors): Color =
        (if (colors.isDark) dark else light)[Math.floorMod(slot, SLOTS)]

    fun pattern(slot: Int): SongPattern = SongPattern.entries[Math.floorMod(slot, SLOTS)]

    /** Slot names, for TalkBack-free debugging and previews. */
    val names = listOf("blue", "rust", "green", "plum", "olive", "indigo")
}

/**
 * Fills the rectangle at [topLeft] with [size] in song [slot]'s colour and pattern, with [alpha]
 * applied to both. The pattern is anchored to the canvas origin, so neighbouring blocks of the
 * same song line up.
 */
fun DrawScope.drawSongFill(
    slot: Int,
    colors: JamColors,
    topLeft: Offset = Offset.Zero,
    size: Size = this.size,
    alpha: Float = 1f,
) {
    if (size.width <= 0f || size.height <= 0f) return
    drawRect(SongPalette.color(slot, colors), topLeft, size, alpha = alpha)
    val pc = colors.songPattern
    val left = topLeft.x
    val top = topLeft.y
    val right = left + size.width
    val bottom = top + size.height
    clipRect(left, top, right, bottom) {
        when (SongPalette.pattern(slot)) {
            SongPattern.SOLID -> Unit
            SongPattern.VERTICAL_STRIPES -> {
                val step = 5.dp.toPx()
                val w = 1.5.dp.toPx()
                var x = floor(left / step) * step
                while (x < right) {
                    drawRect(pc, Offset(x, top), Size(w, size.height), alpha = alpha)
                    x += step
                }
            }
            SongPattern.HORIZONTAL_LINES -> {
                val step = 5.dp.toPx()
                val h = 1.5.dp.toPx()
                var y = floor(top / step) * step
                while (y < bottom) {
                    drawRect(pc, Offset(left, y), Size(size.width, h), alpha = alpha)
                    y += step
                }
            }
            SongPattern.DOTS -> {
                val step = 6.dp.toPx()
                val r = 1.1.dp.toPx()
                var y = floor(top / step) * step
                while (y < bottom) {
                    var x = floor(left / step) * step
                    while (x < right) {
                        drawCircle(pc, r, Offset(x + step / 2, y + step / 2), alpha = alpha)
                        x += step
                    }
                    y += step
                }
            }
            SongPattern.BRICK -> {
                val course = 4.dp.toPx()
                val brick = 8.dp.toPx()
                val line = 1.dp.toPx()
                var y = floor(top / course) * course
                while (y < bottom) {
                    drawRect(pc, Offset(left, y), Size(size.width, line), alpha = alpha)
                    // Alternate courses are offset by half a brick.
                    val row = Math.round(y / course)
                    val offset = if (row % 2 == 0) 0f else brick / 2
                    var x = floor((left - offset) / brick) * brick + offset
                    while (x < right) {
                        drawRect(pc, Offset(x, y), Size(line, course), alpha = alpha)
                        x += brick
                    }
                    y += course
                }
            }
            SongPattern.GRID -> {
                val step = 6.dp.toPx()
                val line = 1.dp.toPx()
                var x = floor(left / step) * step
                while (x < right) {
                    drawRect(pc, Offset(x, top), Size(line, size.height), alpha = alpha)
                    x += step
                }
                var y = floor(top / step) * step
                while (y < bottom) {
                    drawRect(pc, Offset(left, y), Size(size.width, line), alpha = alpha)
                    y += step
                }
            }
        }
    }
}

/**
 * Grey 45° hatching for short bits (fragments): 1dp lines 4dp apart in inkMuted. Reserved for
 * short bits; no song slot uses it.
 */
fun DrawScope.drawShortBitHatch(
    colors: JamColors,
    topLeft: Offset = Offset.Zero,
    size: Size = this.size,
    alpha: Float = 1f,
) {
    if (size.width <= 0f || size.height <= 0f) return
    val step = 4.dp.toPx()
    val stroke = 1.dp.toPx()
    val left = topLeft.x
    val top = topLeft.y
    val right = left + size.width
    val bottom = top + size.height
    clipRect(left, top, right, bottom) {
        // Lines of the form x - y = c (rising to the right), anchored to the canvas origin.
        var c = floor((left - bottom) / step) * step
        while (c < right - top) {
            drawLine(
                colors.inkMuted,
                start = Offset(c + bottom, bottom),
                end = Offset(c + top, top),
                strokeWidth = stroke,
                alpha = alpha,
            )
            c += step
        }
    }
}
