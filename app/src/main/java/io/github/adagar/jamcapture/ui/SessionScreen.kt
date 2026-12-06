package io.github.adagar.jamcapture.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.adagar.jamcapture.analysis.AnalysisConstants
import io.github.adagar.jamcapture.analysis.AnalysisScheduler
import io.github.adagar.jamcapture.analysis.FeatureFile
import io.github.adagar.jamcapture.analysis.FrameFeatures
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import io.github.adagar.jamcapture.analysis.SegmentationResult
import io.github.adagar.jamcapture.analysis.Segmenter
import io.github.adagar.jamcapture.analysis.SegmenterPrefs
import io.github.adagar.jamcapture.analysis.SegmenterSettings
import io.github.adagar.jamcapture.analysis.featuresFileFor
import io.github.adagar.jamcapture.data.AnalysisState
import io.github.adagar.jamcapture.data.AppDatabase
import io.github.adagar.jamcapture.data.Session
import io.github.adagar.jamcapture.ui.components.DotProgress
import io.github.adagar.jamcapture.ui.components.Fader
import io.github.adagar.jamcapture.ui.components.JamKey
import io.github.adagar.jamcapture.ui.components.JamToastState
import io.github.adagar.jamcapture.ui.components.JamTopBar
import io.github.adagar.jamcapture.ui.components.KeySize
import io.github.adagar.jamcapture.ui.components.Lamp
import io.github.adagar.jamcapture.ui.components.LampState
import io.github.adagar.jamcapture.ui.components.LocalJamToast
import io.github.adagar.jamcapture.ui.components.PadDetailStrip
import io.github.adagar.jamcapture.ui.components.PadGrid
import io.github.adagar.jamcapture.ui.components.Pictogram
import io.github.adagar.jamcapture.ui.components.PictogramKind
import io.github.adagar.jamcapture.ui.components.Readout
import io.github.adagar.jamcapture.ui.components.SessionTimeline
import io.github.adagar.jamcapture.ui.components.SongPad
import io.github.adagar.jamcapture.ui.components.StatusChip
import io.github.adagar.jamcapture.ui.components.rememberHaptics
import io.github.adagar.jamcapture.ui.components.rule
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import io.github.adagar.jamcapture.util.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAG = "SessionScreen"

private sealed interface SessionLoad {
    data object Loading : SessionLoad
    data object Missing : SessionLoad
    data class Loaded(val session: Session) : SessionLoad
}

private sealed interface FramesLoad {
    data object Loading : FramesLoad
    data object Failed : FramesLoad
    class Loaded(val frames: List<FrameFeatures>) : FramesLoad
}

/** What the body of the session screen shows. */
private sealed interface SessionPhase {
    /** Analysis is done but its results are still being read. */
    data object Loading : SessionPhase

    /** Waiting for analysis to start. */
    data object Pending : SessionPhase

    /** Analysis running; [progress] is 0..100, or null before the first report. */
    data class Analyzing(val progress: Int?) : SessionPhase

    /** Analysis failed. */
    data object Failed : SessionPhase

    /** Analysis finished but its results couldn't be read. */
    data object Unreadable : SessionPhase

    class Done(val result: SegmentationResult) : SessionPhase
}

/** One session: its analysis status, or its songs as pads with the sensitivity faders. */
@Composable
fun SessionScreen(sessionId: Long, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dao = remember(context) { AppDatabase.get(context).sessionDao() }
    val loadFlow: Flow<SessionLoad> = remember(sessionId, dao) {
        dao.observe(sessionId).map { session ->
            if (session == null) SessionLoad.Missing else SessionLoad.Loaded(session)
        }
    }
    val load by loadFlow.collectAsStateWithLifecycle(initialValue = SessionLoad.Loading)
    // The session's number is its rank by start time, oldest first, as on the Sessions list.
    val numberFlow: Flow<Int> = remember(sessionId, dao) {
        dao.observeAll()
            .map { all -> sessionNumber(all, sessionId) }
            .distinctUntilChanged()
    }
    val number by numberFlow.collectAsStateWithLifecycle(initialValue = 0)
    val currentOnBack by rememberUpdatedState(onBack)

    // The session was deleted (or never existed): nothing to show.
    LaunchedEffect(load) {
        if (load is SessionLoad.Missing) currentOnBack()
    }

    when (val current = load) {
        is SessionLoad.Loaded -> SessionContent(current.session, number, onBack, modifier)
        else -> SessionFrame(
            title = sessionTitle(number),
            subtitle = null,
            onBack = onBack,
            modifier = modifier,
        ) {}
    }
}

/** 1-based rank of [sessionId] among [all] by start time, oldest first; 0 if it isn't there. */
private fun sessionNumber(all: List<Session>, sessionId: Long): Int =
    all.sortedBy { it.startedAt }.indexOfFirst { it.id == sessionId } + 1

private fun sessionTitle(number: Int): String =
    if (number > 0) String.format(Locale.US, "SESSION %02d", number) else "SESSION"

private fun twoDigits(n: Int): String = String.format(Locale.US, "%02d", n)

@Composable
private fun SessionContent(session: Session, number: Int, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = LocalJamToast.current
    val haptics = rememberHaptics()
    val dateFormat = remember { SimpleDateFormat("EEE dd MMM · HH:mm", Locale.getDefault()) }
    val state = session.analysisState

    val progressFlow = remember(session.id) { AnalysisScheduler.progress(context, session.id) }
    val progress by progressFlow.collectAsStateWithLifecycle(initialValue = null)

    // Make sure a session that's waiting is actually queued. Does nothing if it already is.
    LaunchedEffect(session.id, state) {
        if (state == AnalysisState.PENDING) AnalysisScheduler.enqueue(context, session.id)
    }

    val framesLoad by produceState<FramesLoad>(
        FramesLoad.Loading,
        session.id,
        session.analysisState,
        session.audioPath,
    ) {
        value = FramesLoad.Loading
        if (state != AnalysisState.DONE) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                FramesLoad.Loaded(FeatureFile.read(featuresFileFor(session.audioPath)))
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't read features for ${session.audioPath}", e)
                FramesLoad.Failed
            }
        }
    }
    val frames = (framesLoad as? FramesLoad.Loaded)?.frames

    var settings by remember { mutableStateOf(SegmenterPrefs.load(context)) }
    // The frames cover the audio actually decoded. A session saved as raw .aac only has a
    // size-based duration estimate (about 2% long), so trust the frames when they're shorter.
    val totalMs = when {
        frames != null && session.durationMs > 0 ->
            minOf(session.durationMs, frames.size * AnalysisConstants.FRAME_MS)
        session.durationMs > 0 -> session.durationMs
        frames != null -> frames.size * AnalysisConstants.FRAME_MS
        else -> 0L
    }
    val result: SegmentationResult? = remember(frames, settings, totalMs) {
        frames?.let { Segmenter.segment(it, settings, totalMs) }
    }

    val player = remember(session.audioPath) { RegionPlayer(session.audioPath) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(state) {
        if (state != AnalysisState.DONE) player.stop()
    }
    val playingSegment = player.playing
    LaunchedEffect(player, playingSegment) {
        val segment = playingSegment ?: return@LaunchedEffect
        while (true) {
            val position = player.poll() ?: break
            if (position >= segment.endMs) {
                player.stop()
                break
            }
            delay(100)
        }
    }
    // The song shown in the detail strip once playback stops.
    var lastPlayed by remember(session.id) { mutableStateOf<Segment?>(null) }

    fun toggle(segment: Segment) {
        if (player.isPlaying(segment)) {
            player.stop()
        } else if (player.play(segment)) {
            lastPlayed = segment
        } else {
            haptics.reject()
            toast.show("CAN'T PLAY THIS RECORDING")
        }
    }

    fun reanalyze() {
        player.stop()
        AnalysisScheduler.enqueue(context, session.id, force = true)
        toast.show("FINDING SONGS AGAIN")
    }

    fun share() {
        val loadedFrames = frames ?: return
        val segments = result?.segments.orEmpty()
        val shareSettings = settings
        scope.launch {
            try {
                shareAnalysis(context, toast, session, loadedFrames, segments, shareSettings)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't share the analysis", e)
                toast.show("CAN'T SHARE THE ANALYSIS")
            }
        }
    }

    val phase: SessionPhase = when {
        state == AnalysisState.RUNNING -> SessionPhase.Analyzing(progress)
        state == AnalysisState.FAILED -> SessionPhase.Failed
        state != AnalysisState.DONE -> SessionPhase.Pending
        framesLoad is FramesLoad.Failed -> SessionPhase.Unreadable
        result == null -> SessionPhase.Loading
        else -> SessionPhase.Done(result)
    }

    SessionBody(
        title = sessionTitle(number),
        subtitle = dateFormat.format(Date(session.startedAt)),
        phase = phase,
        totalMs = totalMs,
        settings = settings,
        playing = playingSegment,
        positionMs = player.positionMs,
        lastPlayed = lastPlayed,
        canShare = frames != null,
        onBack = onBack,
        onReanalyze = { reanalyze() },
        onShare = { share() },
        onToggle = { toggle(it) },
        onTimelineTap = { timeMs ->
            val hit = result?.segments?.firstOrNull { timeMs >= it.startMs && timeMs < it.endMs }
            if (hit != null) toggle(hit) else player.stop()
        },
        onSettingsChange = { transform -> settings = transform(settings) },
        onSettingsChangeFinished = { SegmenterPrefs.save(context, settings) },
        onResetSettings = {
            settings = SegmenterSettings.DEFAULT
            SegmenterPrefs.reset(context)
        },
        modifier = modifier,
    )
}

// region Layout

/** The screen's frame: the top bar over a list that clears the navigation bar. */
@Composable
private fun SessionFrame(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val colors = JamTheme.colors
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        // This screen fills the window outside the main Scaffold, so it pads for the system bars.
        JamTopBar(
            title = title,
            subtitle = subtitle,
            onBack = onBack,
            windowInsets = WindowInsets.statusBars,
            actions = { actions() },
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
            contentPadding = PaddingValues(
                start = JamSpacing.gutter,
                end = JamSpacing.gutter,
                top = JamSpacing.s4,
                bottom = JamSpacing.s6 + navBottom,
            ),
            content = content,
        )
    }
}

/** Everything below the data: stateless, so previews can show each phase. */
@Composable
private fun SessionBody(
    title: String,
    subtitle: String?,
    phase: SessionPhase,
    totalMs: Long,
    settings: SegmenterSettings,
    playing: Segment?,
    positionMs: Long,
    lastPlayed: Segment?,
    canShare: Boolean,
    onBack: () -> Unit,
    onReanalyze: () -> Unit,
    onShare: () -> Unit,
    onToggle: (Segment) -> Unit,
    onTimelineTap: (Long) -> Unit,
    onSettingsChange: ((SegmenterSettings) -> SegmenterSettings) -> Unit,
    onSettingsChangeFinished: () -> Unit,
    onResetSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val toast = LocalJamToast.current
    var bitsExpanded by rememberSaveable { mutableStateOf(false) }

    SessionFrame(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        modifier = modifier,
        actions = {
            // Legends are in the content descriptions, and shown as a toast on long press.
            JamKey(
                onClick = onReanalyze,
                icon = AppIcons.Reanalyze,
                contentDescription = "Re-analyze",
                size = KeySize.S,
                onLongClick = { toast.show("RE-ANALYZE") },
                onLongClickLabel = "Show name",
            )
            JamKey(
                onClick = onShare,
                icon = AppIcons.Share,
                contentDescription = "Share analysis as CSV",
                size = KeySize.S,
                enabled = canShare,
                onLongClick = { toast.show("SHARE CSV") },
                onLongClickLabel = "Show name",
            )
        },
    ) {
        when (phase) {
            SessionPhase.Loading -> item("timeline") { SessionTimeline(totalMs = totalMs) }

            SessionPhase.Pending -> {
                item("timeline") {
                    SessionTimeline(totalMs = totalMs) {
                        StatusChip(LampState.Off, "QUEUED", contentDescription = "Queued")
                    }
                }
                item("status") {
                    Text(
                        "Waiting to find songs. It runs in the background.",
                        style = type.body,
                        color = colors.ink,
                        modifier = Modifier.padding(top = JamSpacing.s4),
                    )
                }
            }

            is SessionPhase.Analyzing -> {
                val percent = phase.progress?.coerceIn(0, 100)
                item("timeline") {
                    SessionTimeline(totalMs = totalMs) {
                        DotProgress(
                            progress = percent?.let { it / 100f },
                            contentDescription = "Finding songs",
                        )
                    }
                }
                item("status") {
                    Column(Modifier.padding(top = JamSpacing.s4)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                            Text(
                                "FINDING",
                                style = type.title,
                                color = colors.ink,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = 6.dp),
                            )
                            val text = percent?.toString().orEmpty()
                            Readout(
                                value = text,
                                ghost = "8".repeat((2 - text.length).coerceAtLeast(0)),
                                unit = "%",
                                style = type.readoutL,
                                spoken = if (percent == null) "Starting" else "$percent percent",
                            )
                        }
                        Text(
                            "You can leave this screen.",
                            style = type.caption,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(top = JamSpacing.s1),
                        )
                    }
                }
            }

            SessionPhase.Failed, SessionPhase.Unreadable -> {
                item("timeline") { SessionTimeline(totalMs = totalMs) }
                item("status") {
                    FailedStatus(
                        detail = if (phase == SessionPhase.Failed) {
                            "You can still play it from the Sessions list."
                        } else {
                            "Its results couldn't be read. Analyzing it again usually fixes this."
                        },
                        onRetry = onReanalyze,
                    )
                }
            }

            is SessionPhase.Done -> doneItems(
                result = phase.result,
                totalMs = totalMs,
                settings = settings,
                playing = playing,
                positionMs = positionMs,
                lastPlayed = lastPlayed,
                bitsExpanded = bitsExpanded,
                onToggleBits = { bitsExpanded = !bitsExpanded },
                onToggle = onToggle,
                onTimelineTap = onTimelineTap,
                onSettingsChange = onSettingsChange,
                onSettingsChangeFinished = onSettingsChangeFinished,
                onResetSettings = onResetSettings,
            )
        }
    }
}

@Composable
private fun FailedStatus(detail: String, onRetry: () -> Unit) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = JamSpacing.s4),
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s2),
    ) {
        Row(
            Modifier.semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(JamSpacing.s3),
        ) {
            Lamp(LampState.Alert)
            Text("COULDN'T ANALYZE", style = type.title, color = colors.ink)
        }
        Text(detail, style = type.body, color = colors.ink)
        JamKey(
            onClick = onRetry,
            label = "TRY AGAIN",
            size = KeySize.Wide,
            modifier = Modifier.padding(top = JamSpacing.s2),
        )
    }
}

/** The finished analysis: timeline, song pads, short bits and the sensitivity faders. */
private fun LazyListScope.doneItems(
    result: SegmentationResult,
    totalMs: Long,
    settings: SegmenterSettings,
    playing: Segment?,
    positionMs: Long,
    lastPlayed: Segment?,
    bitsExpanded: Boolean,
    onToggleBits: () -> Unit,
    onToggle: (Segment) -> Unit,
    onTimelineTap: (Long) -> Unit,
    onSettingsChange: ((SegmenterSettings) -> SegmenterSettings) -> Unit,
    onSettingsChangeFinished: () -> Unit,
    onResetSettings: () -> Unit,
) {
    val segments = result.segments
    val songs = segments.filter { it.kind == SegmentKind.SONG }
    val bits = segments.filter { it.kind == SegmentKind.FRAGMENT }
    fun isPlaying(segment: Segment) = segmentIsPlaying(playing, positionMs, segment)
    fun fractionOf(segment: Segment): Float =
        if (segment.durationMs > 0) {
            ((positionMs - segment.startMs).toFloat() / segment.durationMs).coerceIn(0f, 1f)
        } else {
            0f
        }

    val playingNow = segments.firstOrNull { isPlaying(it) }
    // The detail strip follows the playing song, else the last one played, else song 01.
    val detail = playingNow
        ?: lastPlayed?.let { last ->
            segments.firstOrNull { it == last }
                ?: segments.firstOrNull { it.kind == last.kind && last.startMs >= it.startMs && last.startMs < it.endMs }
        }
        ?: songs.firstOrNull()

    item("timeline") {
        SessionTimeline(
            totalMs = totalMs,
            segments = segments,
            score = result.score,
            threshold = settings.threshold,
            playingSegment = playingNow,
            playheadMs = { if (playing != null) positionMs else null },
            onTapTime = onTimelineTap,
        )
    }

    item("songs-header") {
        SongsHeader(songCount = songs.size, bitCount = bits.size)
    }

    if (songs.isEmpty()) {
        item("no-songs") { NoSongs() }
    } else {
        item("pads") {
            PadGrid(songs) { index, song, padModifier ->
                val songPlaying = isPlaying(song)
                SongPad(
                    number = index + 1,
                    segment = song,
                    onClick = { onToggle(song) },
                    playing = songPlaying,
                    progress = { if (songPlaying) fractionOf(song) else 0f },
                    modifier = padModifier,
                )
            }
        }
    }

    if (detail != null) {
        item("detail") {
            val isSong = detail.kind == SegmentKind.SONG
            val list = if (isSong) songs else bits
            val n = list.indexOf(detail) + 1
            PadDetailStrip(
                title = if (isSong) "SONG ${twoDigits(n)}" else "BIT ${twoDigits(n)}",
                spokenTitle = if (isSong) "song $n" else "short bit $n",
                segment = detail,
                playing = isPlaying(detail),
                elapsedMs = positionMs,
                onToggle = { onToggle(detail) },
                modifier = Modifier.padding(top = JamSpacing.s3),
            )
        }
    }

    if (bits.isNotEmpty()) {
        item("bits-header") {
            ShortBitsHeader(count = bits.size, expanded = bitsExpanded, onToggle = onToggleBits)
        }
        if (bitsExpanded) {
            item("bits") {
                PadGrid(
                    bits,
                    columns = 5,
                    modifier = Modifier.padding(top = JamSpacing.s3),
                ) { index, bit, padModifier ->
                    val bitPlaying = isPlaying(bit)
                    SongPad(
                        number = index + 1,
                        segment = bit,
                        onClick = { onToggle(bit) },
                        slot = null,
                        playing = bitPlaying,
                        progress = { if (bitPlaying) fractionOf(bit) else 0f },
                        compact = true,
                        modifier = padModifier,
                    )
                }
            }
        }
    }

    item("sensitivity") {
        SensitivityPanel(
            settings = settings,
            onChange = onSettingsChange,
            onChangeFinished = onSettingsChangeFinished,
            onReset = onResetSettings,
            modifier = Modifier.padding(top = JamSpacing.s6),
        )
    }
}

/** `SONGS 05` with `BITS 02` on the right. */
@Composable
private fun SongsHeader(songCount: Int, bitCount: Int) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val songsSpoken = when (songCount) {
        0 -> "No songs"
        1 -> "1 song"
        else -> "$songCount songs"
    }
    val bitsSpoken = when (bitCount) {
        0 -> "no short bits"
        1 -> "1 short bit"
        else -> "$bitCount short bits"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = JamSpacing.s6, bottom = JamSpacing.s3)
            .clearAndSetSemantics {
                heading()
                contentDescription = "$songsSpoken, $bitsSpoken"
            },
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            "SONGS",
            style = type.title,
            color = colors.ink,
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 2.dp),
        )
        Readout(value = twoDigits(songCount), style = type.readoutM)
        Spacer(Modifier.width(JamSpacing.s4))
        Text(
            "BITS ${twoDigits(bitCount)}",
            style = type.label,
            color = colors.inkMuted,
            modifier = Modifier.padding(bottom = 5.dp),
        )
    }
}

@Composable
private fun NoSongs() {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = JamSpacing.s2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s4),
    ) {
        Pictogram(PictogramKind.Pads, Modifier.size(160.dp))
        Text(
            "Try a lower threshold or a shorter MIN SONG.",
            style = type.body,
            color = colors.ink,
            textAlign = TextAlign.Center,
        )
    }
}

/** `SHORT BITS 02` and the key that shows or hides them, over a rule. */
@Composable
private fun ShortBitsHeader(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = JamSpacing.s4)
            .rule(colors.rule)
            .padding(bottom = JamSpacing.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "SHORT BITS ${twoDigits(count)}",
            style = type.label,
            color = colors.ink,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        JamKey(
            onClick = onToggle,
            icon = if (expanded) AppIcons.Collapse else AppIcons.Expand,
            contentDescription = if (expanded) "Hide short bits" else "Show short bits",
            size = KeySize.S,
        )
    }
}

// endregion

// region Sensitivity

@Composable
private fun SensitivityPanel(
    settings: SegmenterSettings,
    onChange: ((SegmenterSettings) -> SegmenterSettings) -> Unit,
    onChangeFinished: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val defaults = SegmenterSettings.DEFAULT
    Column(
        modifier
            .fillMaxWidth()
            .rule(colors.rule, top = true)
            .padding(top = JamSpacing.s4),
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s6),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "SENSITIVITY",
                    style = type.title,
                    color = colors.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text("Applies to every session.", style = type.caption, color = colors.inkMuted)
            }
            JamKey(
                onClick = onReset,
                label = "RESET",
                contentDescription = "Reset sensitivity to defaults",
            )
        }

        val thresholdPercent = (settings.threshold * 100).roundToInt()
        Fader(
            number = 1,
            name = "Threshold",
            value = settings.threshold,
            onValueChange = { v -> onChange { it.copy(threshold = v) } },
            range = SegmenterSettings.THRESHOLD_RANGE,
            step = 0.01f,
            defaultValue = defaults.threshold,
            valueText = "$thresholdPercent",
            unit = "%",
            spokenValue = "$thresholdPercent percent",
            majorStep = 0.1f,
            help = "Lower finds quieter songs; higher ignores noodling.",
            onValueChangeFinished = onChangeFinished,
        )
        val gapSec = settings.minGapSec.roundToInt()
        Fader(
            number = 2,
            name = "Min gap",
            value = settings.minGapSec,
            onValueChange = { v -> onChange { it.copy(minGapSec = v) } },
            range = SegmenterSettings.MIN_GAP_RANGE_SEC,
            step = 1f,
            defaultValue = defaults.minGapSec,
            valueText = "$gapSec",
            unit = "S",
            spokenValue = if (gapSec == 1) "1 second" else "$gapSec seconds",
            majorStep = 5f,
            help = "Breaks shorter than this don't split a song.",
            onValueChangeFinished = onChangeFinished,
        )
        val minSongMs = (settings.minSongSec * 1000).roundToInt().toLong()
        Fader(
            number = 3,
            name = "Min song",
            value = settings.minSongSec,
            onValueChange = { v -> onChange { it.copy(minSongSec = v) } },
            range = SegmenterSettings.MIN_SONG_RANGE_SEC,
            step = 5f,
            defaultValue = defaults.minSongSec,
            valueText = formatDuration(minSongMs),
            spokenValue = spokenMinutesSeconds(minSongMs),
            majorStep = 60f,
            help = "Anything shorter is listed as a short bit.",
            onValueChangeFinished = onChangeFinished,
        )
        val padText = String.format(Locale.US, "%.1f", settings.padSec)
        Fader(
            number = 4,
            name = "Edge pad",
            value = settings.padSec,
            onValueChange = { v -> onChange { it.copy(padSec = v) } },
            range = SegmenterSettings.PAD_RANGE_SEC,
            step = 0.5f,
            defaultValue = defaults.padSec,
            valueText = padText,
            unit = "S",
            spokenValue = "$padText seconds",
            majorStep = 1f,
            help = "Extra time kept before and after each song.",
            onValueChangeFinished = onChangeFinished,
        )
    }
}

/** "1 minute 15 seconds". */
private fun spokenMinutesSeconds(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val m = total / 60
    val s = total % 60
    val parts = mutableListOf<String>()
    if (m > 0) parts += if (m == 1L) "1 minute" else "$m minutes"
    if (s > 0 || parts.isEmpty()) parts += if (s == 1L) "1 second" else "$s seconds"
    return parts.joinToString(" ")
}

// endregion

// region Playback

/**
 * Whether [segment] is the one playing. Also true for the slice under the playhead when the
 * sliders moved its edges, so the same song stays lit.
 */
private fun segmentIsPlaying(playing: Segment?, positionMs: Long, segment: Segment): Boolean {
    val current = playing ?: return false
    return current == segment ||
        (current.kind == segment.kind && positionMs >= segment.startMs && positionMs < segment.endMs)
}

/** Plays one slice of the session at a time. Main thread only. */
private class RegionPlayer(private val audioPath: String) {
    /** The slice being played, or null. */
    var playing by mutableStateOf<Segment?>(null)
        private set

    /** Last known playback position in the recording, updated by [poll]. */
    var positionMs by mutableLongStateOf(0L)
        private set

    private var player: MediaPlayer? = null
    private var prepared = false

    /** Slice to start once the player finishes preparing (prepare runs off the main thread). */
    private var pending: Segment? = null
    private var seekStartedAt = 0L
    private var seeking = false

    /** Whether [segment] is playing. Also true for the slice under the playhead if the sliders moved the edges. */
    fun isPlaying(segment: Segment): Boolean = segmentIsPlaying(playing, positionMs, segment)

    /** Starts playing [segment] from its start. Returns false if the audio couldn't be played. */
    fun play(segment: Segment): Boolean {
        return try {
            val mp = player ?: createPlayer()
            positionMs = segment.startMs
            playing = segment
            if (prepared) startAt(mp, segment) else pending = segment
            true
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't play $audioPath", e)
            release()
            false
        }
    }

    private fun startAt(mp: MediaPlayer, segment: Segment) {
        pending = null
        seeking = true
        seekStartedAt = SystemClock.uptimeMillis()
        mp.seekTo(segment.startMs, MediaPlayer.SEEK_CLOSEST)
        mp.start()
    }

    /** Creates the player and starts preparing it in the background; [play] resumes once it's ready. */
    private fun createPlayer(): MediaPlayer {
        val mp = MediaPlayer()
        try {
            mp.setDataSource(audioPath)
            mp.setOnPreparedListener { readyPlayer ->
                if (player !== readyPlayer) return@setOnPreparedListener // released meanwhile
                prepared = true
                val next = pending
                if (next != null && playing != null) {
                    try {
                        startAt(readyPlayer, next)
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "Couldn't start $audioPath", e)
                        this@RegionPlayer.release()
                    }
                }
            }
            mp.setOnSeekCompleteListener { seeking = false }
            mp.setOnCompletionListener { this@RegionPlayer.stop() }
            mp.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Playback error $what/$extra for $audioPath")
                this@RegionPlayer.release()
                true
            }
            prepared = false
            mp.prepareAsync()
        } catch (e: Exception) {
            mp.release()
            throw e
        }
        player = mp
        return mp
    }

    /** Refreshes [positionMs]. Returns null when nothing is playing. */
    fun poll(): Long? {
        val mp = player ?: return null
        if (playing == null) return null
        if (!prepared) return positionMs // still loading
        // Right after a seek the reported position can still be the old one.
        if (seeking && SystemClock.uptimeMillis() - seekStartedAt < 1_000L) return positionMs
        return try {
            val position = mp.currentPosition.toLong()
            positionMs = position
            position
        } catch (e: IllegalStateException) {
            null
        }
    }

    fun stop() {
        try {
            val mp = player
            if (mp != null && prepared && mp.isPlaying) mp.pause()
        } catch (e: IllegalStateException) {
            release()
        }
        pending = null
        playing = null
    }

    fun release() {
        val mp = player
        player = null
        prepared = false
        pending = null
        playing = null
        seeking = false
        try {
            mp?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't release the player", e)
        }
    }
}

// endregion

// region Sharing

/** Writes the features plus the current suggestions to a CSV in the share cache and opens the share sheet. */
private suspend fun shareAnalysis(
    context: Context,
    toast: JamToastState,
    session: Session,
    frames: List<FrameFeatures>,
    segments: List<Segment>,
    settings: SegmenterSettings,
) {
    val uri: Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "session-${session.startedAt}-analysis.csv")
        file.bufferedWriter().use { out ->
            FeatureFile.writeCsv(frames, out)
            out.append('\n')
            out.append("# Suggested slices for the settings below\n")
            out.append(String.format(Locale.US, "# threshold=%.2f\n", settings.threshold))
            out.append(String.format(Locale.US, "# min_gap_s=%.1f\n", settings.minGapSec))
            out.append(String.format(Locale.US, "# min_song_s=%.1f\n", settings.minSongSec))
            out.append(String.format(Locale.US, "# pad_s=%.1f\n", settings.padSec))
            out.append(String.format(Locale.US, "# smoothing_s=%.1f\n", settings.smoothingSec))
            out.append(String.format(Locale.US, "# session_duration_s=%.3f\n", session.durationMs / 1000.0))
            out.append("kind,start_s,end_s\n")
            for (segment in segments) {
                out.append(
                    String.format(
                        Locale.US,
                        "%s,%.3f,%.3f\n",
                        segment.kind.name.lowercase(Locale.US),
                        segment.startMs / 1000.0,
                        segment.endMs / 1000.0,
                    ),
                )
            }
        }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, "Share analysis"))
    } catch (e: ActivityNotFoundException) {
        toast.show("NO APP CAN TAKE THE FILE")
    }
}

// endregion

// region Previews

private val PreviewTotalMs = 62 * 60_000L

private val PreviewSegments = listOf(
    Segment(192_000, 460_000, SegmentKind.SONG),
    Segment(560_000, 600_000, SegmentKind.FRAGMENT),
    Segment(724_000, 1_011_000, SegmentKind.SONG),
    Segment(1_100_000, 1_432_000, SegmentKind.SONG),
    Segment(1_600_000, 1_894_000, SegmentKind.SONG),
    Segment(2_100_000, 2_150_000, SegmentKind.FRAGMENT),
    Segment(2_400_000, 2_778_000, SegmentKind.SONG),
)

private fun previewResult(): SegmentationResult {
    val frames = (PreviewTotalMs / AnalysisConstants.FRAME_MS).toInt()
    val score = FloatArray(frames) { i ->
        val t = i * AnalysisConstants.FRAME_MS
        val wobble = 0.08f * sin(i / 9f)
        val base = when (PreviewSegments.firstOrNull { t >= it.startMs && t < it.endMs }?.kind) {
            SegmentKind.SONG -> 0.78f
            SegmentKind.FRAGMENT -> 0.5f
            null -> 0.1f
        }
        (base + wobble).coerceIn(0f, 1f)
    }
    return SegmentationResult(PreviewSegments, score)
}

@Composable
private fun SessionBodyPreview(phase: SessionPhase, playing: Segment? = null, positionMs: Long = 0L) {
    SessionBody(
        title = "SESSION 07",
        subtitle = "Sat 14 Nov · 19:32",
        phase = phase,
        totalMs = PreviewTotalMs,
        settings = SegmenterSettings.DEFAULT,
        playing = playing,
        positionMs = positionMs,
        lastPlayed = playing,
        canShare = phase is SessionPhase.Done,
        onBack = {},
        onReanalyze = {},
        onShare = {},
        onToggle = {},
        onTimelineTap = {},
        onSettingsChange = {},
        onSettingsChangeFinished = {},
        onResetSettings = {},
    )
}

@Preview(name = "Session, done, dark", widthDp = 360, heightDp = 1400)
@Composable
private fun SessionDoneDarkPreview() {
    JamTheme(ThemeMode.DARK) {
        SessionBodyPreview(
            SessionPhase.Done(remember { previewResult() }),
            playing = PreviewSegments[2],
            positionMs = 820_000L,
        )
    }
}

@Preview(name = "Session, done, light", widthDp = 360, heightDp = 1400)
@Composable
private fun SessionDoneLightPreview() {
    JamTheme(ThemeMode.LIGHT) {
        SessionBodyPreview(
            SessionPhase.Done(remember { previewResult() }),
            playing = PreviewSegments[2],
            positionMs = 820_000L,
        )
    }
}

@Preview(name = "Session, analyzing", widthDp = 360, heightDp = 640)
@Composable
private fun SessionAnalyzingPreview() {
    JamTheme(ThemeMode.DARK) { SessionBodyPreview(SessionPhase.Analyzing(40)) }
}

@Preview(name = "Session, failed", widthDp = 360, heightDp = 640)
@Composable
private fun SessionFailedPreview() {
    JamTheme(ThemeMode.DARK) { SessionBodyPreview(SessionPhase.Failed) }
}

@Preview(name = "Session, no songs", widthDp = 360, heightDp = 900)
@Composable
private fun SessionNoSongsPreview() {
    JamTheme(ThemeMode.LIGHT) {
        SessionBodyPreview(
            SessionPhase.Done(remember { SegmentationResult(emptyList(), FloatArray(0)) }),
        )
    }
}

// endregion
