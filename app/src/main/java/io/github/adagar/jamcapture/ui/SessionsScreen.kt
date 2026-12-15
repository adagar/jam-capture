package io.github.adagar.jamcapture.ui

import android.content.ActivityNotFoundException
import android.media.MediaPlayer
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.adagar.jamcapture.analysis.AnalysisScheduler
import io.github.adagar.jamcapture.analysis.FeatureFile
import io.github.adagar.jamcapture.analysis.Segmenter
import io.github.adagar.jamcapture.analysis.SegmenterPrefs
import io.github.adagar.jamcapture.analysis.featuresFileFor
import io.github.adagar.jamcapture.data.AnalysisState
import io.github.adagar.jamcapture.data.AppDatabase
import io.github.adagar.jamcapture.data.ImportProgress
import io.github.adagar.jamcapture.data.Session
import io.github.adagar.jamcapture.data.SessionImporter
import io.github.adagar.jamcapture.data.SessionStore
import io.github.adagar.jamcapture.ui.components.DotProgress
import io.github.adagar.jamcapture.ui.components.JamDialog
import io.github.adagar.jamcapture.ui.components.JamKey
import io.github.adagar.jamcapture.ui.components.JamTopBar
import io.github.adagar.jamcapture.ui.components.KeySize
import io.github.adagar.jamcapture.ui.components.KeyStyle
import io.github.adagar.jamcapture.ui.components.LampState
import io.github.adagar.jamcapture.ui.components.LocalJamToast
import io.github.adagar.jamcapture.ui.components.Pictogram
import io.github.adagar.jamcapture.ui.components.PictogramKind
import io.github.adagar.jamcapture.ui.components.Readout
import io.github.adagar.jamcapture.ui.components.StatusChip
import io.github.adagar.jamcapture.ui.components.rememberHaptics
import io.github.adagar.jamcapture.ui.components.rule
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.ThemeMode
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

/** The theme mode as the theme key and its toast name it: `DARK`, `LIGHT`, `AUTO`. */
internal val ThemeMode.legend: String
    get() = when (this) {
        ThemeMode.DARK -> "DARK"
        ThemeMode.LIGHT -> "LIGHT"
        ThemeMode.SYSTEM -> "AUTO"
    }

/** How far song-finding has got for a session, as a status chip shows it. */
@Immutable
private data class SessionStatus(val lamp: LampState, val text: String, val spoken: String)

private val QueuedStatus = SessionStatus(LampState.Off, "QUEUED", "Waiting to find songs")
private val FailedStatus = SessionStatus(LampState.Alert, "FAILED · RETRY", "Couldn't analyze. Open to retry.")

private fun runningStatus(percent: Int?): SessionStatus =
    if (percent == null) {
        SessionStatus(LampState.Busy, "FINDING", "Finding songs")
    } else {
        SessionStatus(LampState.Busy, "FINDING $percent%", "Finding songs, $percent percent")
    }

/** [count] is null when the songs couldn't be counted (or not yet). */
private fun doneStatus(count: Int?): SessionStatus = when (count) {
    null -> SessionStatus(LampState.On, "DONE", "Songs found")
    0 -> SessionStatus(LampState.Off, "NO SONGS", "No songs found")
    1 -> SessionStatus(LampState.On, "01 SONG", "1 song found")
    else -> SessionStatus(LampState.On, "${twoDigits(count)} SONGS", "$count songs found")
}

private fun twoDigits(n: Int): String = String.format(Locale.US, "%02d", n)

/** "1 hour 2 minutes 13 seconds", for TalkBack. */
private fun spokenDuration(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val parts = mutableListOf<String>()
    if (h > 0) parts += if (h == 1L) "1 hour" else "$h hours"
    if (m > 0) parts += if (m == 1L) "1 minute" else "$m minutes"
    if (s > 0 || parts.isEmpty()) parts += if (s == 1L) "1 second" else "$s seconds"
    return parts.joinToString(" ")
}

/** A session waiting for the delete dialog, with its number (`SESSION 07`). */
private data class PendingDelete(val session: Session, val number: Int)

@Composable
fun SessionsScreen(
    onOpenSession: (Long) -> Unit,
    themeMode: ThemeMode,
    onCycleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = LocalJamToast.current
    val haptics = rememberHaptics()
    val sessionsFlow = remember { AppDatabase.get(context).sessionDao().observeAll() }
    val sessions by sessionsFlow.collectAsStateWithLifecycle(initialValue = null)
    val player = remember { SessionPlayer() }
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    val importProgress by SessionImporter.progress.collectAsStateWithLifecycle()
    // The import runs in its own scope and carries on if this screen goes away; MainActivity
    // shows its summary toast when it's done.
    val pickRecordings = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && !SessionImporter.start(context, uris)) {
            haptics.reject()
            toast.show("An import is already running")
        }
    }

    DisposableEffect(Unit) { onDispose { player.stop() } }

    SessionsContent(
        sessions = sessions,
        themeMode = themeMode,
        playingId = player.playingId,
        importProgress = importProgress,
        onCycleTheme = onCycleTheme,
        onImport = {
            try {
                pickRecordings.launch(arrayOf("audio/*"))
            } catch (e: ActivityNotFoundException) {
                Log.w("SessionsScreen", "No app to pick files with", e)
                haptics.reject()
                toast.show("Can't open files on this phone")
            }
        },
        onStopImport = { SessionImporter.stop() },
        onSaveLogs = { scope.launch { saveAndShareLogs(context, toast) } },
        onOpen = { session ->
            if (player.playingId != null) player.stop()
            onOpenSession(session.id)
        },
        onPlay = { session ->
            if (!player.toggle(session)) {
                haptics.reject()
                toast.show("Can't play this recording")
            }
        },
        onDelete = { session, number -> pendingDelete = PendingDelete(session, number) },
        statusOf = { session -> rememberSessionStatus(session) },
        modifier = modifier,
    )

    pendingDelete?.let { pending ->
        val session = pending.session
        JamDialog(
            title = "DELETE SESSION ${twoDigits(pending.number)}?",
            body = "The ${formatDuration(session.durationMs)} recording will be deleted for good.",
            confirmLabel = "Delete",
            onConfirm = {
                pendingDelete = null
                if (player.playingId == session.id) player.stop()
                scope.launch { SessionStore.delete(context, session) }
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

/** The status chip's state for [session], from the analysis state, live progress and song count. */
@Composable
private fun rememberSessionStatus(session: Session): SessionStatus {
    val context = LocalContext.current
    return when (session.analysisState) {
        AnalysisState.RUNNING -> {
            val progressFlow = remember(session.id) { AnalysisScheduler.progress(context, session.id) }
            val progress by progressFlow.collectAsStateWithLifecycle(initialValue = null)
            runningStatus(progress)
        }
        AnalysisState.FAILED -> FailedStatus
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
            doneStatus(songCount)
        }
        else -> QueuedStatus
    }
}

/**
 * The Sessions list without its data sources, so it can be previewed. [sessions] is newest
 * first (as the database gives them), or null while loading.
 */
@Composable
private fun SessionsContent(
    sessions: List<Session>?,
    themeMode: ThemeMode,
    playingId: Long?,
    importProgress: ImportProgress?,
    onCycleTheme: () -> Unit,
    onImport: () -> Unit,
    onStopImport: () -> Unit,
    onSaveLogs: () -> Unit,
    onOpen: (Session) -> Unit,
    onPlay: (Session) -> Unit,
    onDelete: (Session, Int) -> Unit,
    statusOf: @Composable (Session) -> SessionStatus,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val toast = LocalJamToast.current
    val dateFormat = remember { SimpleDateFormat("EEE dd MMM · HH:mm", Locale.getDefault()) }
    // Session number = chronological rank, oldest is 1.
    val numbers = remember(sessions) {
        sessions.orEmpty()
            .sortedBy { it.startedAt }
            .mapIndexed { index, session -> session.id to index + 1 }
            .toMap()
    }

    Column(modifier.fillMaxSize().background(colors.ground)) {
        JamTopBar(
            title = "SESSIONS",
            subtitle = "Tap one to see its songs.",
        ) {
            if (!sessions.isNullOrEmpty()) {
                Readout(
                    value = twoDigits(sessions.size),
                    style = type.readoutM,
                    spoken = if (sessions.size == 1) "1 session" else "${sessions.size} sessions",
                    modifier = Modifier.padding(end = JamSpacing.s2),
                )
            }
            JamKey(
                onClick = onImport,
                icon = AppIcons.Import,
                contentDescription = "Import recordings",
                enabled = importProgress == null,
            )
            // Temporary diagnostics: saves the app's logs for review.
            JamKey(
                onClick = onSaveLogs,
                icon = AppIcons.Logs,
                contentDescription = "Save logs",
                onLongClick = { toast.show("SAVE LOGS") },
                onLongClickLabel = "Show name",
            )
            JamKey(
                onClick = onCycleTheme,
                icon = AppIcons.Theme,
                contentDescription = "Theme: ${themeMode.legend.lowercase()}. Tap to change",
            )
        }

        if (importProgress != null) ImportPanel(importProgress, onStop = onStopImport)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                // Loading takes a moment at most; show the bare panel rather than a spinner.
                sessions == null -> Unit
                sessions.isEmpty() -> EmptySessions(onImport = onImport, importEnabled = importProgress == null)
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(sessions, key = { it.id }) { session ->
                        val number = numbers[session.id] ?: 0
                        SessionRow(
                            session = session,
                            number = number,
                            dateText = dateFormat.format(Date(session.startedAt)),
                            status = statusOf(session),
                            playing = playingId == session.id,
                            onOpen = { onOpen(session) },
                            onPlay = { onPlay(session) },
                            onDelete = { onDelete(session, number) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The import in progress, ruled off above the list: `IMPORTING 03 / 12`, the current file's name
 * and how far its copy has got, with a key to stop.
 */
@Composable
private fun ImportPanel(progress: ImportProgress, onStop: () -> Unit) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.ground)
            .rule(colors.rule)
            .padding(horizontal = JamSpacing.gutter, vertical = JamSpacing.s3),
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s2),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(JamSpacing.s3),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clearAndSetSemantics {
                        contentDescription = "Importing recording ${progress.index} of ${progress.total}"
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2),
            ) {
                Text("IMPORTING", style = type.label.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
                Readout(value = twoDigits(progress.index), style = type.readoutM)
                Text("/", style = type.label, color = colors.inkMuted)
                Readout(value = twoDigits(progress.total), style = type.readoutM)
            }
            JamKey(onClick = onStop, icon = AppIcons.Stop, contentDescription = "Stop importing")
        }
        Text(
            progress.fileName.ifEmpty { "Getting ready" },
            style = type.caption,
            color = colors.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        DotProgress(
            progress = progress.fileFraction,
            contentDescription = if (progress.fileName.isEmpty()) "Preparing import" else "Copying ${progress.fileName}",
        )
    }
}

@Composable
private fun EmptySessions(onImport: () -> Unit, importEnabled: Boolean) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = JamSpacing.gutter, vertical = JamSpacing.s6),
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s4, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Pictogram(PictogramKind.TapeReel, Modifier.size(160.dp))
        Readout(value = "", ghost = "00", style = type.readoutL, spoken = "0 sessions")
        Text(
            "No sessions yet. Record one from REC, or import recordings you already have.",
            style = type.body,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
        JamKey(
            onClick = onImport,
            label = "IMPORT RECORDINGS",
            size = KeySize.Wide,
            enabled = importEnabled,
        )
    }
}

/**
 * One ruled row (DESIGN.md §3 List row, §4 Sessions list): play key, name, date, size and source,
 * status chip, then the duration and a delete key. The whole row opens the session.
 */
@Composable
private fun SessionRow(
    session: Session,
    number: Int,
    dateText: String,
    status: SessionStatus,
    playing: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (pressed) colors.sunken else colors.ground)
            .rule(colors.rule)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = "Open",
                role = Role.Button,
                onClick = onOpen,
            )
            .heightIn(min = 88.dp)
            .padding(horizontal = JamSpacing.gutter, vertical = JamSpacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(JamSpacing.s3),
    ) {
        JamKey(
            onClick = onPlay,
            icon = if (playing) AppIcons.Stop else AppIcons.Play,
            contentDescription = if (playing) "Stop session $number" else "Play session $number",
            active = playing,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "SESSION ${twoDigits(number)}",
                    style = type.label.copy(fontWeight = FontWeight.SemiBold),
                    color = if (playing) colors.signalText else colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Readout(
                    value = formatDuration(session.durationMs),
                    style = type.readoutM,
                    spoken = spokenDuration(session.durationMs),
                    modifier = Modifier.padding(start = JamSpacing.s2),
                )
            }
            Text(
                dateText,
                style = type.caption,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${formatSize(session.sizeBytes)} · ${session.audioSource}",
                style = type.caption,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusChip(
                state = status.lamp,
                text = status.text,
                contentDescription = status.spoken,
                modifier = Modifier.padding(top = JamSpacing.s1),
            )
        }
        JamKey(
            onClick = onDelete,
            icon = AppIcons.Delete,
            contentDescription = "Delete session $number",
            style = KeyStyle.Danger,
        )
    }
}

// Previews --------------------------------------------------------------------------------

private val previewSessions: List<Session> = listOf(
    Triple(3_733_000L, 58_000_000L, "Unprocessed"),
    Triple(3_520_000L, 54_000_000L, "Standard"),
    Triple(4_202_000L, 63_000_000L, "Unprocessed"),
    Triple(2_710_000L, 33_000_000L, "Imported"),
    Triple(3_302_000L, 50_000_000L, "Unprocessed"),
).mapIndexed { index, (duration, size, source) ->
    Session(
        id = (5 - index).toLong(),
        startedAt = 1_731_612_720_000L - index * 7L * 24 * 3600 * 1000,
        durationMs = duration,
        audioPath = "/preview/session-$index.m4a",
        sizeBytes = size,
        audioSource = source,
    )
}

private val previewStatuses: List<SessionStatus> = listOf(
    doneStatus(5),
    runningStatus(40),
    QueuedStatus,
    FailedStatus,
    doneStatus(0),
)

private val previewImport = ImportProgress(
    index = 3,
    total = 12,
    fileName = "Band practice 2026-08-10.m4a",
    bytesCopied = 14_000_000L,
    bytesTotal = 33_000_000L,
    imported = 2,
    skipped = 0,
    duplicates = 0,
)

@Composable
private fun SessionsListPreviewContent(importProgress: ImportProgress? = null) {
    SessionsContent(
        sessions = previewSessions,
        themeMode = ThemeMode.DARK,
        playingId = previewSessions[2].id,
        importProgress = importProgress,
        onCycleTheme = {},
        onImport = {},
        onStopImport = {},
        onSaveLogs = {},
        onOpen = {},
        onPlay = {},
        onDelete = { _, _ -> },
        statusOf = { session ->
            previewStatuses[previewSessions.indexOf(session).coerceAtLeast(0) % previewStatuses.size]
        },
    )
}

@Composable
private fun EmptySessionsPreviewContent(mode: ThemeMode) {
    SessionsContent(
        sessions = emptyList(),
        themeMode = mode,
        playingId = null,
        importProgress = null,
        onCycleTheme = {},
        onImport = {},
        onStopImport = {},
        onSaveLogs = {},
        onOpen = {},
        onPlay = {},
        onDelete = { _, _ -> },
        statusOf = { QueuedStatus },
    )
}

@Preview(name = "Sessions, dark", widthDp = 360, heightDp = 720)
@Composable
private fun SessionsListDarkPreview() {
    JamTheme(ThemeMode.DARK) { SessionsListPreviewContent() }
}

@Preview(name = "Sessions, light", widthDp = 360, heightDp = 720)
@Composable
private fun SessionsListLightPreview() {
    JamTheme(ThemeMode.LIGHT) { SessionsListPreviewContent() }
}

@Preview(name = "Sessions, importing", widthDp = 360, heightDp = 720)
@Composable
private fun SessionsImportingPreview() {
    JamTheme(ThemeMode.DARK) { SessionsListPreviewContent(previewImport) }
}

@Preview(name = "No sessions, dark", widthDp = 360, heightDp = 720)
@Composable
private fun EmptySessionsDarkPreview() {
    JamTheme(ThemeMode.DARK) { EmptySessionsPreviewContent(ThemeMode.DARK) }
}

@Preview(name = "No sessions, light", widthDp = 360, heightDp = 720)
@Composable
private fun EmptySessionsLightPreview() {
    JamTheme(ThemeMode.LIGHT) { EmptySessionsPreviewContent(ThemeMode.LIGHT) }
}
