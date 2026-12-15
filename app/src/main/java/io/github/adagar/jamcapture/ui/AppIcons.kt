package io.github.adagar.jamcapture.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Every glyph the app uses (DESIGN.md §3, Icons): a 24dp grid with 2dp padding, 2dp strokes,
 * square caps and mitred joins. Only the transport glyphs (record, stop, play) are filled.
 * Tint them with Icon's tint as usual.
 */
object AppIcons {
    /** Filled 14dp circle. */
    val Record: ImageVector by lazy {
        filled("Jam.Record") { circle(12f, 12f, 7f) }
    }

    /** Filled 12dp square. */
    val Stop: ImageVector by lazy {
        filled("Jam.Stop") { moveTo(6f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(6f, 18f); close() }
    }

    /** Filled right-pointing triangle. */
    val Play: ImageVector by lazy {
        filled("Jam.Play") { moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close() }
    }

    /** Three bars of different lengths (a session's songs). */
    val Sessions: ImageVector by lazy {
        stroked("Jam.Sessions") {
            moveTo(4f, 6f); lineTo(19f, 6f)
            moveTo(4f, 12f); lineTo(13f, 12f)
            moveTo(4f, 18f); lineTo(16f, 18f)
        }
    }

    /** A note: circle head, stem and square flag. */
    val Songs: ImageVector by lazy {
        stroked("Jam.Songs") {
            circle(8f, 17f, 3f)
            moveTo(11f, 17f); lineTo(11f, 4f); lineTo(18f, 4f); lineTo(18f, 8f); lineTo(11f, 8f)
        }
    }

    /** A box open at the top right, with an arrow leaving it. */
    val Share: ImageVector by lazy {
        stroked("Jam.Share") {
            moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f)
            moveTo(20f, 4f); lineTo(11f, 13f)
            moveTo(17f, 14f); lineTo(17f, 20f); lineTo(4f, 20f); lineTo(4f, 7f); lineTo(10f, 7f)
        }
    }

    /** A 270° arc with an arrowhead: run the analysis again. */
    val Reanalyze: ImageVector by lazy {
        stroked("Jam.Reanalyze") {
            moveTo(12f, 5f)
            arcTo(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = false, x1 = 19f, y1 = 12f)
            moveTo(16f, 15f); lineTo(19f, 12f); lineTo(22f, 15f)
        }
    }

    /** Arrow pointing left. */
    val Back: ImageVector by lazy {
        stroked("Jam.Back") {
            moveTo(20f, 12f); lineTo(5f, 12f)
            moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
        }
    }

    /** A square with an X inside. */
    val Delete: ImageVector by lazy {
        stroked("Jam.Delete") {
            moveTo(5f, 5f); lineTo(19f, 5f); lineTo(19f, 19f); lineTo(5f, 19f); close()
            moveTo(9f, 9f); lineTo(15f, 15f)
            moveTo(15f, 9f); lineTo(9f, 15f)
        }
    }

    /** A line with chevrons pointing away from it. */
    val Split: ImageVector by lazy {
        stroked("Jam.Split") {
            moveTo(12f, 4f); lineTo(12f, 20f)
            moveTo(8f, 8f); lineTo(4f, 12f); lineTo(8f, 16f)
            moveTo(16f, 8f); lineTo(20f, 12f); lineTo(16f, 16f)
        }
    }

    /** A line with chevrons pointing into it. */
    val Merge: ImageVector by lazy {
        stroked("Jam.Merge") {
            moveTo(12f, 4f); lineTo(12f, 20f)
            moveTo(4f, 8f); lineTo(8f, 12f); lineTo(4f, 16f)
            moveTo(20f, 8f); lineTo(16f, 12f); lineTo(20f, 16f)
        }
    }

    /** An arrow pointing down into an open tray: import recordings. */
    val Import: ImageVector by lazy {
        stroked("Jam.Import") {
            moveTo(12f, 3f); lineTo(12f, 15f)
            moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
            moveTo(4f, 13f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 13f)
        }
    }

    /** Plus. */
    val Add: ImageVector by lazy {
        stroked("Jam.Add") {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }

    /** Minus (fader decrease key). */
    val Minus: ImageVector by lazy {
        stroked("Jam.Minus") { moveTo(5f, 12f); lineTo(19f, 12f) }
    }

    /** Chevron down: show more. */
    val Expand: ImageVector by lazy {
        stroked("Jam.Expand") { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }
    }

    /** Chevron up: show less. */
    val Collapse: ImageVector by lazy {
        stroked("Jam.Collapse") { moveTo(6f, 15f); lineTo(12f, 9f); lineTo(18f, 15f) }
    }

    /** Scissors: edit a session's songs. */
    val Edit: ImageVector by lazy {
        stroked("Jam.Edit") {
            circle(7f, 18f, 3f)
            circle(17f, 18f, 3f)
            moveTo(9f, 16f); lineTo(18f, 3f)
            moveTo(15f, 16f); lineTo(6f, 3f)
        }
    }

    /** An arrow curling back to the left: undo. */
    val Undo: ImageVector by lazy {
        stroked("Jam.Undo") {
            moveTo(8f, 5f); lineTo(4f, 9f); lineTo(8f, 13f)
            moveTo(4f, 9f); lineTo(15f, 9f)
            arcTo(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 15f, y1 = 19f)
            lineTo(10f, 19f)
        }
    }

    /** A page with lines of text: save the app's logs (a temporary diagnostics key). */
    val Logs: ImageVector by lazy {
        stroked("Jam.Logs") {
            moveTo(5f, 3f); lineTo(19f, 3f); lineTo(19f, 21f); lineTo(5f, 21f); close()
            moveTo(9f, 8f); lineTo(15f, 8f)
            moveTo(9f, 12f); lineTo(15f, 12f)
            moveTo(9f, 16f); lineTo(13f, 16f)
        }
    }

    /** A circle with its left half filled: the theme key. */
    val Theme: ImageVector by lazy {
        builder("Jam.Theme")
            .path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Square,
                strokeLineJoin = StrokeJoin.Miter) { circle(12f, 12f, 8f) }
            .path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 4f)
                arcTo(8f, 8f, 0f, isMoreThanHalf = false, isPositiveArc = false, x1 = 12f, y1 = 20f)
                close()
            }
            .build()
    }

    private fun builder(name: String) = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )

    private fun stroked(name: String, block: PathBuilder.() -> Unit): ImageVector =
        builder(name)
            .path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Square,
                strokeLineJoin = StrokeJoin.Miter,
                pathBuilder = block,
            )
            .build()

    private fun filled(name: String, block: PathBuilder.() -> Unit): ImageVector =
        builder(name).path(fill = SolidColor(Color.Black), pathBuilder = block).build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx + r, y1 = cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx - r, y1 = cy)
        close()
    }
}
