package io.github.adagar.jamcapture

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.AppIcons
import io.github.adagar.jamcapture.ui.RecordScreen
import io.github.adagar.jamcapture.ui.SessionScreen
import io.github.adagar.jamcapture.ui.SessionsScreen
import io.github.adagar.jamcapture.ui.theme.JamCaptureTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JamCaptureTheme {
                JamCaptureApp()
            }
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Record("Record", AppIcons.Record),
    Sessions("Sessions", AppIcons.Sessions),
    Songs("Songs", AppIcons.Songs),
}

/** [JamCaptureApp]'s open session id when no session is open. */
private const val NO_SESSION = -1L

@Composable
fun JamCaptureApp() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var openSessionId by rememberSaveable { mutableLongStateOf(NO_SESSION) }
    val tab = Tab.entries[selected]

    val sessionId = openSessionId
    if (sessionId != NO_SESSION) {
        // A session fills the screen, without the tabs, until the user goes back.
        BackHandler { openSessionId = NO_SESSION }
        SessionScreen(sessionId = sessionId, onBack = { openSessionId = NO_SESSION })
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEachIndexed { index, t ->
                        NavigationBarItem(
                            selected = index == selected,
                            onClick = { selected = index },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
        ) { padding ->
            val screenModifier = Modifier.padding(padding)
            when (tab) {
                Tab.Record -> RecordScreen(screenModifier)
                Tab.Sessions -> SessionsScreen(
                    onOpenSession = { openSessionId = it },
                    modifier = screenModifier,
                )
                Tab.Songs -> ComingSoonScreen(
                    title = "Songs",
                    description = "Saved takes grouped by song, so you can compare how you play each one over time.",
                    modifier = screenModifier,
                )
            }
        }
    }
}

@Composable
private fun ComingSoonScreen(title: String, description: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(
            description,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Coming soon", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Preview(showBackground = true)
@Composable
private fun JamCaptureAppPreview() {
    JamCaptureTheme(dynamicColor = false) { JamCaptureApp() }
}
