package io.github.adagar.jamcapture.ui

import android.media.MediaPlayer
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.adagar.jamcapture.analysis.AnalysisScheduler
import io.github.adagar.jamcapture.analysis.FeatureFile
import io.github.adagar.jamcapture.analysis.Segmenter
import io.github.adagar.jamcapture.analysis.SegmenterPrefs
import io.github.adagar.jamcapture.analysis.featuresFileFor
import io.github.adagar.jamcapture.data.AnalysisState
import io.github.adagar.jamcapture.data.AppDatabase
import io.github.adagar.jamcapture.data.Session
import io.github.adagar.jamcapture.data.SessionStore
import io.github.adagar.jamcapture.util.formatDuration
import io.github.adagar.jamcapture.util.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Plays one session at a time, start to finish. */
private class SessionPlayer {
    var playingId by mutableStateOf<Long?>(null)
        private set
    private var player: MediaPlayer? = null

    /** Returns false if the file couldn't be played. */
    fun toggle(session: Session): Boolean {
        if (playingId == session.id) {
            stop()
            return true
        }
        stop()
        return try {
            player = MediaPlayer().apply {
                setDataSource(session.audioPath)
                setOnCompletionListener { this@SessionPlayer.stop() }
                prepare()
                start()
            }
            playingId = session.id
            true
        } catch (e: Exception) {
            Log.w("SessionPlayer", "Couldn't play ${session.audioPath}", e)
            stop()
            false
        }
    }

    fun stop() {
        player?.release()
        player = null
        playingId = null
    }
}

@Composable
fun SessionsScreen(onOpenSession: (Long) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessionsFlow = remember { AppDatabase.get(context).sessionDao().observeAll() }
    val sessions by sessionsFlow.collectAsStateWithLifecycle(initialValue = null)
    val player = remember { SessionPlayer() }
    var pendingDelete by remember { mutableStateOf<Session?>(null) }
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.getDefault()) }

    DisposableEffect(Unit) { onDispose { player.stop() } }

    val list = sessions
    when {
        list == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        list.isEmpty() -> Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "No sessions yet. Record one from the Record tab and it will show up here.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Tap a session to see the songs found in it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(list, key = { it.id }) { session ->
                SessionCard(
                    session = session,
                    title = dateFormat.format(Date(session.startedAt)),
                    playing = player.playingId == session.id,
                    onOpen = {
                        if (player.playingId != null) player.stop()
                        onOpenSession(session.id)
                    },
                    onPlay = {
                        if (!player.toggle(session)) {
                            Toast.makeText(context, "Couldn't play this recording", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDelete = { pendingDelete = session },
                )
            }
        }
    }

    pendingDelete?.let { session ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this session?") },
            text = { Text("The ${formatDuration(session.durationMs)} recording will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    if (player.playingId == session.id) player.stop()
                    scope.launch { SessionStore.delete(context, session) }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SessionCard(
    session: Session,
    title: String,
    playing: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = onPlay) {
                Icon(
                    if (playing) AppIcons.Stop else Icons.Filled.PlayArrow,
                    contentDescription = if (playing) "Stop" else "Play",
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                val source = if (session.audioSource == "Recovered") "recovered" else "${session.audioSource} mic"
                Text(
                    "${formatDuration(session.durationMs)} · ${formatSize(session.sizeBytes)} · $source",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AnalysisStatusLine(session)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = "Delete session")
            }
        }
    }
}

/** One line saying how far song-finding has got for [session]. */
@Composable
private fun AnalysisStatusLine(session: Session) {
    val context = LocalContext.current
    val text = when (session.analysisState) {
        AnalysisState.RUNNING -> {
            val progressFlow = remember(session.id) { AnalysisScheduler.progress(context, session.id) }
            val progress by progressFlow.collectAsStateWithLifecycle(initialValue = null)
            val percent = progress
            if (percent == null) "Finding songs…" else "Finding songs… $percent%"
        }
        AnalysisState.FAILED -> "Couldn't analyze. Open to retry."
        AnalysisState.DONE -> {
            val songCount by produceState<Int?>(null, session.id, session.audioPath, session.durationMs) {
                value = withContext(Dispatchers.IO) {
                    try {
                        val frames = FeatureFile.read(featuresFileFor(session.audioPath))
                        Segmenter.segment(frames, SegmenterPrefs.load(context), session.durationMs).songs.size
                    } catch (e: Exception) {
                        Log.w("SessionsScreen", "Couldn't count songs for ${session.audioPath}", e)
                        null
                    }
                }
            }
            when (val count = songCount) {
                null -> "Songs found"
                0 -> "No songs found"
                1 -> "1 song found"
                else -> "$count songs found"
            }
        }
        else -> "Waiting to find songs"
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (session.analysisState == AnalysisState.FAILED) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primary
        },
    )
}
