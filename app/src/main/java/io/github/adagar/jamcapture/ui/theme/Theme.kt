package io.github.adagar.jamcapture.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.adagar.jamcapture.R

/*
 * The app's look, as specified in docs/DESIGN.md: a flat panel, ink, one amber signal colour,
 * a red kept for recording, and a colour and pattern per song (see SongPalette.kt).
 * Read tokens with JamTheme.colors / JamTheme.type inside a JamTheme.
 */

/** Colour tokens (DESIGN.md §2). */
@Immutable
data class JamColors(
    /** Screen background, "the panel". */
    val ground: Color,
    /** Key faces, dialogs, the bottom bar. */
    val surface: Color,
    /** Beds for the timeline, meter and fader tracks; pressed keys. */
    val sunken: Color,
    /** Text, glyphs, lit meter segments, playhead. */
    val ink: Color,
    /** Secondary text, captions, scale numbers. */
    val inkMuted: Color,
    /** Hairline dividers and unlit segments (decorative only). */
    val rule: Color,
    /** Key outlines and component boundaries (3:1 against ground). */
    val edge: Color,
    /** Active/selected/playing fills, focus ring, lit lamps. Never text on the light ground. */
    val signal: Color,
    /** Signal-coloured text on ground or surface. */
    val signalText: Color,
    /** Text and glyphs on a signal fill. */
    val onSignal: Color,
    /** Record key, REC lamp, clipping, destructive actions. */
    val record: Color,
    /** Text and glyphs on a record fill. */
    val onRecord: Color,
    /** Song pattern lines, drawn over a song colour. */
    val songPattern: Color,
    /** Text and glyphs on a song colour. */
    val onSong: Color,
    val isDark: Boolean,
)

val LightJamColors = JamColors(
    ground = Color(0xFFECECE8),
    surface = Color(0xFFFFFFFF),
    sunken = Color(0xFFDCDCD7),
    ink = Color(0xFF111111),
    inkMuted = Color(0xFF5C5C58),
    rule = Color(0xFFC4C4BE),
    edge = Color(0xFF858580),
    signal = Color(0xFFFF9500),
    signalText = Color(0xFF8F4C00),
    onSignal = Color(0xFF111111),
    record = Color(0xFFCC1F17),
    onRecord = Color(0xFFFFFFFF),
    songPattern = Color(0x47000000), // black at 28%
    onSong = Color(0xFFFFFFFF),
    isDark = false,
)

val DarkJamColors = JamColors(
    ground = Color(0xFF0C0C0C),
    surface = Color(0xFF1C1C1B),
    sunken = Color(0xFF151514),
    ink = Color(0xFFEFEFEA),
    inkMuted = Color(0xFF9E9E98),
    rule = Color(0xFF34342F),
    edge = Color(0xFF636360),
    signal = Color(0xFFFFA21A),
    signalText = Color(0xFFFFA21A),
    onSignal = Color(0xFF0C0C0C),
    record = Color(0xFFFF3B2F),
    onRecord = Color(0xFF0C0C0C),
    songPattern = Color(0x59000000), // black at 35%
    onSong = Color(0xFF0C0C0C),
    isDark = true,
)

/** Dot-matrix display face, for numeric readouts only. A static weight-900 instance of Doto. */
val DotoFamily = FontFamily(Font(R.font.doto_black, FontWeight.Black))

/** All text that isn't a readout. */
val PlexMonoFamily = FontFamily(
    Font(R.font.plex_mono_regular, FontWeight.Normal),
    Font(R.font.plex_mono_medium, FontWeight.Medium),
    Font(R.font.plex_mono_semibold, FontWeight.SemiBold),
)

/** Type scale (DESIGN.md §2). Labels and titles are shown in capitals: pass upper-case text. */
@Immutable
data class JamType(
    /** Record timer. */
    val readoutXL: TextStyle,
    /** Session duration, song count, progress %. */
    val readoutL: TextStyle,
    /** Fader values, list durations, pad numbers. */
    val readoutM: TextStyle,
    /** Top bar, screen and section titles. */
    val title: TextStyle,
    /** Instructions, dialog text. */
    val body: TextStyle,
    /** Key legends, nav labels, lamp text, row names. */
    val label: TextStyle,
    /** Help lines and meta. */
    val caption: TextStyle,
)

private fun readout(size: Int, line: Int) = TextStyle(
    fontFamily = DotoFamily,
    fontWeight = FontWeight.Black,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp,
)

val DefaultJamType = JamType(
    readoutXL = readout(64, 64),
    readoutL = readout(36, 40),
    readoutM = readout(24, 28),
    title = TextStyle(
        fontFamily = PlexMonoFamily, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = 0.02.em,
    ),
    body = TextStyle(
        fontFamily = PlexMonoFamily, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 22.sp,
    ),
    label = TextStyle(
        fontFamily = PlexMonoFamily, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.08.em,
    ),
    caption = TextStyle(
        fontFamily = PlexMonoFamily, fontWeight = FontWeight.Normal,
        fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum",
    ),
)

/** Spacing on the 4dp grid, radii and strokes (DESIGN.md §2). */
object JamSpacing {
    val s1 = 4.dp
    val s2 = 8.dp
    val s3 = 12.dp
    val s4 = 16.dp
    val s6 = 24.dp
    val s8 = 32.dp
    val s12 = 48.dp

    /** Screen side gutter. */
    val gutter = 16.dp

    /** Keys and chips. */
    val radiusKey = 4.dp

    /** The big record key. */
    val radiusRecord = 12.dp

    val hairline = 1.dp
    val edgeStroke = 1.5.dp
    val iconStroke = 2.dp
    val focusStroke = 2.dp

    /** Smallest touch target. */
    val minTarget = 48.dp
}

/** The owner's theme choice. Dark is the default: the app is used in a dim rehearsal room. */
enum class ThemeMode {
    DARK, LIGHT, SYSTEM;

    /** The next mode for the theme key: dark → light → system → dark. */
    fun next(): ThemeMode = entries[(ordinal + 1) % entries.size]
}

/** Saves the theme choice in SharedPreferences. */
object ThemePrefs {
    private const val FILE = "ui"
    private const val KEY_THEME = "theme"

    fun load(context: Context): ThemeMode {
        val saved = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_THEME, null)
        return ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.DARK
    }

    fun save(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY_THEME, mode.name).apply()
    }
}

val LocalJamColors = staticCompositionLocalOf { DarkJamColors }
val LocalJamType = staticCompositionLocalOf { DefaultJamType }

/** Token access: `JamTheme.colors.ink`, `JamTheme.type.label`. */
object JamTheme {
    val colors: JamColors
        @Composable @ReadOnlyComposable
        get() = LocalJamColors.current

    val type: JamType
        @Composable @ReadOnlyComposable
        get() = LocalJamType.current
}

/** Whether [mode] resolves to the dark palette right now. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

/**
 * Provides the Jam tokens, and a Material theme mapped from them so any Material pieces still
 * in use (text selection, ripples, Scaffold backgrounds) match. Default text is Plex Mono in ink.
 */
@Composable
fun JamTheme(mode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) {
    val dark = mode.isDark()
    val colors = if (dark) DarkJamColors else LightJamColors
    val type = DefaultJamType
    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.signal, onPrimary = colors.onSignal,
            secondary = colors.ink, onSecondary = colors.ground,
            background = colors.ground, onBackground = colors.ink,
            surface = colors.ground, onSurface = colors.ink,
            surfaceVariant = colors.sunken, onSurfaceVariant = colors.inkMuted,
            surfaceContainer = colors.surface, surfaceContainerHigh = colors.surface,
            surfaceContainerHighest = colors.surface, surfaceContainerLow = colors.surface,
            surfaceContainerLowest = colors.ground,
            error = colors.record, onError = colors.onRecord,
            outline = colors.edge, outlineVariant = colors.rule,
        )
    } else {
        lightColorScheme(
            primary = colors.signal, onPrimary = colors.onSignal,
            secondary = colors.ink, onSecondary = colors.ground,
            background = colors.ground, onBackground = colors.ink,
            surface = colors.ground, onSurface = colors.ink,
            surfaceVariant = colors.sunken, onSurfaceVariant = colors.inkMuted,
            surfaceContainer = colors.surface, surfaceContainerHigh = colors.surface,
            surfaceContainerHighest = colors.surface, surfaceContainerLow = colors.surface,
            surfaceContainerLowest = colors.ground,
            error = colors.record, onError = colors.onRecord,
            outline = colors.edge, outlineVariant = colors.rule,
        )
    }
    CompositionLocalProvider(LocalJamColors provides colors, LocalJamType provides type) {
        MaterialTheme(colorScheme = scheme, typography = plexTypography()) {
            CompositionLocalProvider(
                LocalContentColor provides colors.ink,
                LocalTextStyle provides type.body,
                content = content,
            )
        }
    }
}

private fun plexTypography(): Typography {
    val d = Typography()
    fun TextStyle.plex() = copy(fontFamily = PlexMonoFamily)
    return Typography(
        displayLarge = d.displayLarge.plex(), displayMedium = d.displayMedium.plex(),
        displaySmall = d.displaySmall.plex(), headlineLarge = d.headlineLarge.plex(),
        headlineMedium = d.headlineMedium.plex(), headlineSmall = d.headlineSmall.plex(),
        titleLarge = d.titleLarge.plex(), titleMedium = d.titleMedium.plex(),
        titleSmall = d.titleSmall.plex(), bodyLarge = d.bodyLarge.plex(),
        bodyMedium = d.bodyMedium.plex(), bodySmall = d.bodySmall.plex(),
        labelLarge = d.labelLarge.plex(), labelMedium = d.labelMedium.plex(),
        labelSmall = d.labelSmall.plex(),
    )
}
