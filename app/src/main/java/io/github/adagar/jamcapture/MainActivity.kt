package io.github.adagar.jamcapture

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.ViewTimeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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

private enum class Tab(val label: String, val icon: ImageVector, val comingSoon: String) {
    Record(
        "Record",
        Icons.Filled.FiberManualRecord,
        "Record your whole jam session here, with a level meter so you can place the phone well.",
    ),
    Sessions(
        "Sessions",
        Icons.Filled.ViewTimeline,
        "Your recorded sessions will show up here, with suggested song slices you can adjust and save.",
    ),
    Songs(
        "Songs",
        Icons.Filled.LibraryMusic,
        "Saved takes grouped by song, so you can compare how you play each one over time.",
    ),
}

@Composable
fun JamCaptureApp() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val tab = Tab.entries[selected]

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
        PlaceholderScreen(tab, Modifier.padding(padding))
    }
}

@Composable
private fun PlaceholderScreen(tab: Tab, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(tab.label, style = MaterialTheme.typography.headlineMedium)
        Text(
            tab.comingSoon,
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
