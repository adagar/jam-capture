package io.github.adagar.jamcapture

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.adagar.jamcapture.data.SessionImporter
import io.github.adagar.jamcapture.data.summary
import io.github.adagar.jamcapture.recording.RecorderState
import io.github.adagar.jamcapture.recording.RecorderStatus
import io.github.adagar.jamcapture.ui.AppIcons
import io.github.adagar.jamcapture.ui.RecordScreen
import io.github.adagar.jamcapture.ui.SessionScreen
import io.github.adagar.jamcapture.ui.SessionsScreen
import io.github.adagar.jamcapture.ui.components.JamNavBar
import io.github.adagar.jamcapture.ui.components.JamNavItem
import io.github.adagar.jamcapture.ui.components.JamToastHost
import io.github.adagar.jamcapture.ui.components.JamToastState
import io.github.adagar.jamcapture.ui.components.LocalJamToast
import io.github.adagar.jamcapture.ui.components.Pictogram
import io.github.adagar.jamcapture.ui.components.PictogramKind
import io.github.adagar.jamcapture.ui.legend
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import io.github.adagar.jamcapture.ui.theme.ThemePrefs
import io.github.adagar.jamcapture.ui.theme.isDark
import android.graphics.Color as AndroidColor

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val savedMode = ThemePrefs.load(this)
        // Edge to edge from the first frame, with bar icons for the saved theme; the effect
        // below updates them whenever the resolved theme changes.
        applySystemBars(dark = savedMode.resolvesDarkOutsideCompose())
        setContent {
            var themeMode by remember { mutableStateOf(savedMode) }
            val toast = remember { JamToastState() }
            val dark = themeMode.isDark()
            DisposableEffect(dark) {
                applySystemBars(dark)
                onDispose { }
            }
            JamTheme(themeMode) {
                CompositionLocalProvider(LocalJamToast provides toast) {
                    JamCaptureApp(
                        themeMode = themeMode,
                        onCycleTheme = {
                            val next = themeMode.next()
                            themeMode = next
                            ThemePrefs.save(this@MainActivity, next)
                            toast.show("THEME: ${next.legend}")
                        },
                    )
                }
            }
        }
    }

    /** Light bar icons over the dark panel, dark icons over the light one. */
    private fun applySystemBars(dark: Boolean) {
        val style = if (dark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    /** [ThemeMode.isDark] for use before composition. */
    private fun ThemeMode.resolvesDarkOutsideCompose(): Boolean = when (this) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM ->
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Record("REC", AppIcons.Record),
    Sessions("SESSIONS", AppIcons.Sessions),
    Songs("SONGS", AppIcons.Songs),
}

/** [JamCaptureApp]'s open session id when no session is open. */
private const val NO_SESSION = -1L

/**
 * The app shell: three tabs over a [JamNavBar], or one session full screen. Shows toasts from
 * [LocalJamToast] above the nav bar (or at the bottom of a session).
 */
@Composable
fun JamCaptureApp(themeMode: ThemeMode, onCycleTheme: () -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var openSessionId by rememberSaveable { mutableLongStateOf(NO_SESSION) }
    val tab = Tab.entries[selected]
    val toast = LocalJamToast.current

    // An import started from Sessions finishes in the background; say how it went on whatever
    // screen is showing (or when the app comes back to the front).
    val importResult by SessionImporter.result.collectAsStateWithLifecycle()
    LaunchedEffect(importResult) {
        val result = importResult ?: return@LaunchedEffect
        toast.show(result.summary())
        SessionImporter.acknowledge(result)
    }

    val sessionId = openSessionId
    if (sessionId != NO_SESSION) {
        // A session fills the screen, without the tabs, until the user goes back.
        BackHandler { openSessionId = NO_SESSION }
        Box(Modifier.fillMaxSize()) {
            SessionScreen(sessionId = sessionId, onBack = { openSessionId = NO_SESSION })
            JamToastHost(
                toast,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }
    } else {
        val recorderStatus by RecorderState.status.collectAsStateWithLifecycle()
        val recording = recorderStatus is RecorderStatus.Recording
        val navItems = Tab.entries.map { t ->
            JamNavItem(label = t.label, icon = t.icon, showRecLamp = t == Tab.Record && recording)
        }
        Scaffold(
            bottomBar = {
                JamNavBar(
                    items = navItems,
                    selectedIndex = selected,
                    onSelect = { selected = it },
                )
            },
            // Scaffold puts this above the bottom bar without changing the content's padding.
            snackbarHost = { JamToastHost(toast) },
        ) { padding ->
            val screenModifier = Modifier.padding(padding)
            when (tab) {
                Tab.Record -> RecordScreen(screenModifier)
                Tab.Sessions -> SessionsScreen(
                    onOpenSession = { openSessionId = it },
                    themeMode = themeMode,
                    onCycleTheme = onCycleTheme,
                    modifier = screenModifier,
                )
                Tab.Songs -> SongsPlaceholder(screenModifier)
            }
        }
    }
}

/** The Songs tab until the song library exists. */
@Composable
private fun SongsPlaceholder(modifier: Modifier = Modifier) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = JamSpacing.gutter, vertical = JamSpacing.s6),
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s4, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Pictogram(PictogramKind.Pads, Modifier.size(160.dp))
        Text("SONGS", style = type.title, color = colors.ink)
        Text(
            "Saved takes grouped by song, so you can compare how you play each one over time.",
            style = type.body,
            color = colors.ink,
            textAlign = TextAlign.Center,
        )
        Text("COMING SOON", style = type.label, color = colors.inkMuted)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0C0C0C)
@Composable
private fun JamCaptureAppPreview() {
    JamTheme(ThemeMode.DARK) { JamCaptureApp(themeMode = ThemeMode.DARK, onCycleTheme = {}) }
}
