package io.github.adagar.jamcapture.ui

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The few icons the app needs beyond the core Material set. Drawing them here
 * avoids the full extended icon library, which added ~40 MB to test builds.
 */
object AppIcons {
    /** A filled record dot. */
    val Record: ImageVector by lazy {
        materialIcon(name = "JamCapture.Record") {
            materialPath {
                moveTo(12f, 4f)
                arcToRelative(8f, 8f, 0f, true, true, 0f, 16f)
                arcToRelative(8f, 8f, 0f, true, true, 0f, -16f)
                close()
            }
        }
    }

    /** A filled square (not in the core Material icon set). */
    val Stop: ImageVector by lazy {
        materialIcon(name = "JamCapture.Stop") {
            materialPath {
                moveTo(6f, 6f); horizontalLineToRelative(12f); verticalLineToRelative(12f); horizontalLineToRelative(-12f); close()
            }
        }
    }

    /** Three bars of different lengths, like a session timeline. */
    val Sessions: ImageVector by lazy {
        materialIcon(name = "JamCapture.Sessions") {
            materialPath {
                moveTo(3f, 5f); horizontalLineToRelative(12f); verticalLineToRelative(3f); horizontalLineToRelative(-12f); close()
                moveTo(3f, 10.5f); horizontalLineToRelative(18f); verticalLineToRelative(3f); horizontalLineToRelative(-18f); close()
                moveTo(3f, 16f); horizontalLineToRelative(9f); verticalLineToRelative(3f); horizontalLineToRelative(-9f); close()
            }
        }
    }

    /** A music note. */
    val Songs: ImageVector by lazy {
        materialIcon(name = "JamCapture.Songs") {
            materialPath {
                // Stem and flag.
                moveTo(10f, 4f); horizontalLineToRelative(9f); verticalLineToRelative(4f); horizontalLineToRelative(-7f)
                verticalLineToRelative(9f); horizontalLineToRelative(-2f); close()
                // Note head.
                moveTo(8f, 14f)
                arcToRelative(3.5f, 3.5f, 0f, true, true, 0f, 7f)
                arcToRelative(3.5f, 3.5f, 0f, true, true, 0f, -7f)
                close()
            }
        }
    }
}
