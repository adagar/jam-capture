package io.github.adagar.jamcapture.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.LifecycleStartEffect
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
import io.github.adagar.jamcapture.analysis.SliceEdits
import io.github.adagar.jamcapture.analysis.SliceEdits.Edge
import io.github.adagar.jamcapture.analysis.featuresFileFor
import io.github.adagar.jamcapture.data.AnalysisState
import io.github.adagar.jamcapture.data.AppDatabase
import io.github.adagar.jamcapture.data.Session
import io.github.adagar.jamcapture.data.SliceStore
import io.github.adagar.jamcapture.export.ClipExporter
import io.github.adagar.jamcapture.export.NotEnoughSpaceException
import io.github.adagar.jamcapture.export.clipFileName
import io.github.adagar.jamcapture.export.cuttingLabel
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
import io.github.adagar.jamcapture.ui.components.SliceEditStrip
import io.github.adagar.jamcapture.ui.components.SongPad
import io.github.adagar.jamcapture.ui.components.SongScrubber
import io.github.adagar.jamcapture.ui.components.StatusChip
import io.github.adagar.jamcapture.ui.components.elapsedInSegment
import io.github.adagar.jamcapture.ui.components.rememberHaptics
import io.github.adagar.jamcapture.ui.components.rule
import io.github.adagar.jamcapture.ui.components.spokenSpan
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.SongPalette
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import io.github.adagar.jamcapture.util.formatDuration
import io.github.adagar.jamcapture.util.formatDurationTenths
import kotlin.coroutines.cancellation.CancellationException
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

    // Hand edits: null until the stored ones are read. Once a session is edited, its slices
    // are its own and the faders no longer change it.
    var history by remember(session.id) { mutableStateOf<EditHistory?>(null) }
    LaunchedEffect(session.id) {
        history = try {
            EditHistory(SliceStore.load(context, session.id))
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read the edits of session ${session.id}", e)
            EditHistory(null)
        }
    }
    // While an edge is dragged: the slices as they'd be, and what they were when it started.
    var dragPreview by remember(session.id) { mutableStateOf<List<Segment>?>(null) }
    var dragBase by remember(session.id) { mutableStateOf<List<Segment>?>(null) }
    // The slice being edited, by index, while in edit mode.
    var editIndex by remember(session.id) { mutableStateOf<Int?>(null) }

    // Playback runs freely through the whole recording (it doesn't stop at a song's end).
    val player = remember(session.audioPath) { ScrubPlayer(session.audioPath) }
    // Every failure to play, now or later (preparing, scrubbing, a playback error), says so.
    val cantPlay: () -> Unit = {
        haptics.reject()
        toast.show("CAN'T PLAY THIS RECORDING")
    }
    val currentCantPlay by rememberUpdatedState(cantPlay)
    DisposableEffect(player) {
        player.onFailure = { currentCantPlay() }
        onDispose {
            player.onFailure = null
            player.release()
        }
    }
    // Hidden (another app, the screen off): pause, so an hour of recording doesn't play on
    // unseen, and the poll loop below stops with it. The playhead stays where it paused.
    LifecycleStartEffect(player) {
        onStopOrDispose { player.pause() }
    }
    LaunchedEffect(state) {
        if (state != AnalysisState.DONE) player.pause()
    }
    val currentTotalMs by rememberUpdatedState(totalMs)
    val running = player.isPlaying || player.isScrubbing
    LaunchedEffect(player, running) {
        if (!running) return@LaunchedEffect
        while (player.isPlaying || player.isScrubbing) {
            player.poll()
            // The end of the recording (as the timeline knows it): pause there.
            val end = currentTotalMs
            if (player.isPlaying && end > 0 && player.positionMs >= end) player.pauseAt(end)
            delay(PlaybackPollMs)
        }
    }

    // The playhead moves 20 times a second while playing, so nothing here reads it while
    // composing: the timeline, scrubber, pad progress and detail readout read it themselves
    // through [readPlayhead] (while drawing, or in a small leaf), and what depends on it (the
    // segment under the playhead) is derived, so the screen only recomposes when that changes.
    val readPlayhead: () -> Long? = remember(player) { { if (player.hasPosition) player.positionMs else null } }

    // The segment under the playhead follows the current segments, so when the faders or a
    // re-analysis move them during playback, the highlight follows too.
    val committed = history?.current ?: result?.segments.orEmpty()
    val segments = dragPreview ?: committed
    val editing = clampEditIndex(editIndex, segments)
    val currentSegments by rememberUpdatedState(segments)
    // The last segment the playhead was in (played, scrubbed into or paused in), for the detail
    // strip while the playhead is in a gap or nothing plays.
    var lastSegment by remember(session.id) { mutableStateOf<Segment?>(null) }
    val underPlayheadState = remember(player, session.id) {
        derivedStateOf {
            segmentUnderPlayhead(
                currentSegments,
                readPlayhead(),
                playing = player.isPlaying,
                last = lastSegment,
            )
        }
    }
    val underPlayhead = underPlayheadState.value
    SideEffect {
        if (underPlayhead != null && underPlayhead != lastSegment) lastSegment = underPlayhead
    }
    val active = player.isPlaying || player.isScrubbing
    val playback = PlaybackView(
        positionMs = readPlayhead,
        active = active,
        playing = if (active) underPlayhead else null,
        playingBetween = player.isPlaying && player.hasPosition && underPlayhead == null,
        lastSegment = lastSegment,
    )

    // Remembered, so the same actions (and lambdas) are passed on every pass. Failures are
    // reported through player.onFailure.
    val actions = remember(player, session.id) {
        // A pad (detailKey = false) or the detail strip's key (detailKey = true) for [segment].
        fun press(segment: Segment, detailKey: Boolean) {
            val position = readPlayhead()
            val action = segmentKeyAction(
                segment,
                position,
                playing = player.isPlaying,
                underPlayhead = underPlayheadState.value,
                detailKey = detailKey,
            )
            when (action) {
                SegmentKeyAction.PAUSE -> player.pause()
                SegmentKeyAction.RESUME -> player.playFrom(position ?: segment.startMs)
                SegmentKeyAction.RESTART -> {
                    lastSegment = segment
                    player.playFrom(segment.startMs)
                }
            }
        }
        PlaybackActions(
            onPad = { press(it, detailKey = false) },
            onDetailKey = { press(it, detailKey = true) },
            onPlayFrom = { player.playFrom(it) },
            onScrubStart = { player.scrubStart() },
            onScrub = { player.scrubTo(it) },
            onScrubEnd = { player.scrubEnd(it) },
            onScrubCancel = { player.scrubCancel() },
        )
    }

    // region Editing

    /** Makes [next] the session's slices (null: back to the faders), editing [select] next. */
    fun commit(next: List<Segment>?, select: Int?) {
        val h = history ?: return
        val updated = h.commit(next)
        if (updated === h) return
        history = updated
        SliceStore.save(context, session.id, next)
        editIndex = select
        val now = next ?: result?.segments.orEmpty()
        if (select != null) now.getOrNull(select)?.let { lastSegment = it }
    }

    fun edgeOf(segment: Segment, edge: Edge): Long = if (edge == Edge.START) segment.startMs else segment.endMs

    /** Where to play from to hear [edge] of [segment]: its start, or a little before its end. */
    fun previewFrom(segment: Segment, edge: Edge): Long =
        if (edge == Edge.START) segment.startMs else maxOf(segment.startMs, segment.endMs - EndPreviewMs)

    val edit = EditView(
        edited = history?.edited == true,
        editIndex = editing,
        canUndo = history?.canUndo == true,
        onEdit = { segment ->
            val index = segments.indexOf(segment)
            if (index >= 0) {
                editIndex = index
                lastSegment = segment
            }
        },
        onDone = {
            editing?.let { segments.getOrNull(it) }?.let { lastSegment = it }
            editIndex = null
        },
        onCut = cut@{
            val index = editing ?: return@cut
            val slice = committed.getOrNull(index) ?: return@cut
            val at = readPlayhead()
            when {
                at == null || at < slice.startMs || at > slice.endMs -> {
                    haptics.reject()
                    toast.show("PUT THE PLAYHEAD IN IT FIRST")
                }
                !SliceEdits.canCut(slice, at) -> {
                    haptics.reject()
                    toast.show("TOO NEAR AN EDGE TO CUT")
                }
                else -> commit(SliceEdits.cut(committed, index, at), index + 1)
            }
        },
        onUndo = {
            val h = history
            if (h == null || !h.canUndo) {
                haptics.reject()
            } else {
                val updated = h.undone()
                history = updated
                SliceStore.save(context, session.id, updated.current)
                editIndex = clampEditIndex(editIndex, updated.current ?: result?.segments.orEmpty())
                toast.show("UNDONE")
            }
        },
        onNudge = nudge@{ edge, steps ->
            val index = editing ?: return@nudge
            if (index !in committed.indices) return@nudge
            val next = SliceEdits.nudge(committed, index, edge, steps, totalMs)
            if (next == committed) {
                haptics.reject()
                return@nudge
            }
            commit(next, index)
            player.playFrom(previewFrom(next[index], edge))
        },
        onEdgeStart = {
            dragBase = committed
            player.scrubStart()
        },
        onEdgeMove = move@{ edge, ms ->
            val base = dragBase ?: return@move
            val index = editing ?: return@move
            if (index !in base.indices) return@move
            val next = SliceEdits.moveEdge(base, index, edge, ms, totalMs)
            val before = edgeOf((dragPreview ?: base)[index], edge)
            val after = edgeOf(next[index], edge)
            if (after / SliceEdits.NUDGE_MS != before / SliceEdits.NUDGE_MS) haptics.tick()
            dragPreview = next
            player.scrubTo(after)
        },
        onEdgeEnd = { edge, lifted ->
            val base = dragBase
            val next = dragPreview
            val index = editing
            dragPreview = null
            dragBase = null
            if (base != null && next != null && next != base && index != null) commit(next, index)
            val slice = index?.let { (next ?: committed).getOrNull(it) }
            if (lifted && slice != null) player.scrubEnd(previewFrom(slice, edge)) else player.scrubCancel()
        },
        onBackToSuggestions = {
            commit(null, null)
            toast.show("BACK TO SUGGESTIONS")
        },
    )

    // endregion

    fun reanalyze() {
        player.pause()
        AnalysisScheduler.enqueue(context, session.id, force = true)
        toast.show("FINDING SONGS AGAIN")
    }

    fun share() {
        val loadedFrames = frames ?: return
        val shareSegments = segments
        val shareSettings = settings
        val shareEdited = history?.edited == true
        scope.launch {
            try {
                shareAnalysis(context, toast, session, loadedFrames, shareSegments, shareSettings, shareEdited)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't share the analysis", e)
                toast.show("CAN'T SHARE THE ANALYSIS")
            }
        }
    }

    // A song (or short bit) being cut for sharing; only one at a time.
    var cutting by remember(session.id) { mutableStateOf(false) }

    fun shareSegment(segment: Segment, number: Int) {
        if (cutting) return
        cutting = true
        toast.show(cuttingLabel(segment.kind, number))
        scope.launch {
            try {
                shareClip(context, toast, session, segment, number)
            } catch (e: CancellationException) {
                throw e
            } catch (e: NotEnoughSpaceException) {
                toast.show("NOT ENOUGH SPACE")
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't cut ${segment.kind} $number of ${session.audioPath}", e)
                toast.show(if (segment.kind == SegmentKind.SONG) "CAN'T CUT THIS SONG" else "CAN'T CUT THIS BIT")
            } finally {
                cutting = false
            }
        }
    }

    val phase: SessionPhase = when {
        state == AnalysisState.RUNNING -> SessionPhase.Analyzing(progress)
        state == AnalysisState.FAILED -> SessionPhase.Failed
        state != AnalysisState.DONE -> SessionPhase.Pending
        framesLoad is FramesLoad.Failed -> SessionPhase.Unreadable
        result == null || history == null -> SessionPhase.Loading
        else -> SessionPhase.Done(result)
    }

    SessionBody(
        title = sessionTitle(number),
        subtitle = dateFormat.format(Date(session.startedAt)),
        phase = phase,
        totalMs = totalMs,
        segments = segments,
        settings = settings,
        playback = playback,
        actions = actions,
        edit = edit,
        canShare = frames != null,
        cutting = cutting,
        onBack = onBack,
        onReanalyze = { reanalyze() },
        onShare = { share() },
        onShareSegment = { segment, number -> shareSegment(segment, number) },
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
    segments: List<Segment>,
    settings: SegmenterSettings,
    playback: PlaybackView,
    actions: PlaybackActions,
    edit: EditView,
    canShare: Boolean,
    onBack: () -> Unit,
    onReanalyze: () -> Unit,
    onShare: () -> Unit,
    onSettingsChange: ((SegmenterSettings) -> SegmenterSettings) -> Unit,
    onSettingsChangeFinished: () -> Unit,
    onResetSettings: () -> Unit,
    modifier: Modifier = Modifier,
    cutting: Boolean = false,
    onShareSegment: (Segment, Int) -> Unit = { _, _ -> },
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
                segments = segments,
                score = phase.result.score,
                totalMs = totalMs,
                settings = settings,
                playback = playback,
                actions = actions,
                edit = edit,
                bitsExpanded = bitsExpanded,
                onToggleBits = { bitsExpanded = !bitsExpanded },
                cutting = cutting,
                onShareSegment = onShareSegment,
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

/** The finished analysis: timeline, song pads, short bits, editing and the sensitivity faders. */
private fun LazyListScope.doneItems(
    segments: List<Segment>,
    score: FloatArray,
    totalMs: Long,
    settings: SegmenterSettings,
    playback: PlaybackView,
    actions: PlaybackActions,
    edit: EditView,
    bitsExpanded: Boolean,
    onToggleBits: () -> Unit,
    cutting: Boolean,
    onShareSegment: (Segment, Int) -> Unit,
    onSettingsChange: ((SegmenterSettings) -> SegmenterSettings) -> Unit,
    onSettingsChangeFinished: () -> Unit,
    onResetSettings: () -> Unit,
) {
    val songs = segments.filter { it.kind == SegmentKind.SONG }
    val bits = segments.filter { it.kind == SegmentKind.FRAGMENT }
    val playingNow = playback.playing?.takeIf { it in segments }
    fun isPlaying(segment: Segment) = segment == playingNow
    // Called while drawing a pad's progress bar, so playback only redraws it.
    fun fractionOf(segment: Segment): Float =
        if (segment.durationMs > 0) {
            elapsedInSegment(segment, playback.positionMs()).toFloat() / segment.durationMs
        } else {
            0f
        }

    // The selected song: the one being edited; else the one under the playhead while playing,
    // else the last one played or scrubbed into (also while the playhead is in a gap), else song 01.
    val detail = detailSegment(segments, songs, edit.editIndex, playingNow, playback.lastSegment)
    val editingDetail = edit.editIndex != null && detail != null && segments.getOrNull(edit.editIndex) == detail
    fun isEdited(segment: Segment) = editingDetail && segment == detail
    // A pad plays its slice; while editing, it's also the one edited next.
    fun onPad(segment: Segment) {
        actions.onPad(segment)
        if (edit.editIndex != null) edit.onEdit(segment)
    }

    item("timeline") {
        SessionTimeline(
            totalMs = totalMs,
            segments = segments,
            score = score,
            // Hand-edited slices don't come from the threshold.
            threshold = if (edit.edited) null else settings.threshold,
            playingSegment = playingNow,
            playheadMs = playback.positionMs,
            playheadActive = playback.active,
            onTapTime = actions.onPlayFrom,
            onScrubStart = actions.onScrubStart,
            onScrub = actions.onScrub,
            onScrubEnd = actions.onScrubEnd,
            onScrubCancel = actions.onScrubCancel,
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
                    onClick = { onPad(song) },
                    playing = songPlaying,
                    selected = isEdited(song),
                    progress = { if (songPlaying) fractionOf(song) else 0f },
                    modifier = padModifier,
                )
            }
        }
    }

    if (detail != null) {
        val isSong = detail.kind == SegmentKind.SONG
        val n = (if (isSong) songs else bits).indexOf(detail) + 1
        item("detail") {
            PadDetailStrip(
                title = if (isSong) "SONG ${twoDigits(n)}" else "BIT ${twoDigits(n)}",
                spokenTitle = if (isSong) "song $n" else "short bit $n",
                segment = detail,
                playing = isPlaying(detail),
                playingBetween = playback.playingBetween,
                positionMs = playback.positionMs,
                onToggle = { actions.onDetailKey(detail) },
                onShare = { onShareSegment(detail, n) },
                sharing = cutting,
                modifier = Modifier.padding(top = JamSpacing.s3),
            )
        }
        val slot = if (isSong) SongPalette.slotForIndex(n - 1) else null
        val spokenTitle = if (isSong) "Song $n" else "Short bit $n"
        if (editingDetail && edit.editIndex != null) {
            // Editing: the strip with the edges, the nudge keys and CUT / UNDO / DONE.
            val index = edit.editIndex
            item("edit-strip") {
                SliceEditStrip(
                    slices = segments,
                    index = index,
                    totalMs = totalMs,
                    spokenTitle = spokenTitle,
                    score = score,
                    playheadMs = playback.positionMs,
                    active = playback.active,
                    onPlayFrom = actions.onPlayFrom,
                    onScrubStart = actions.onScrubStart,
                    onScrub = actions.onScrub,
                    onScrubEnd = actions.onScrubEnd,
                    onScrubCancel = actions.onScrubCancel,
                    onEdgeStart = edit.onEdgeStart,
                    onEdgeMove = edit.onEdgeMove,
                    onEdgeEnd = edit.onEdgeEnd,
                    onNudge = edit.onNudge,
                    modifier = Modifier.padding(top = JamSpacing.s2),
                )
            }
            item("edit-edges") {
                EdgeNudges(
                    segment = detail,
                    onNudge = edit.onNudge,
                    modifier = Modifier.padding(top = JamSpacing.s3),
                )
            }
            item("edit-keys") {
                EditKeys(
                    spokenTitle = spokenTitle,
                    canUndo = edit.canUndo,
                    onCut = edit.onCut,
                    onUndo = edit.onUndo,
                    onDone = edit.onDone,
                    modifier = Modifier.padding(top = JamSpacing.s3),
                )
            }
        } else {
            // Scrubbing within the selected song; playback carries on past its end after release.
            item("song-scrubber") {
                SongScrubber(
                    segment = detail,
                    slot = slot,
                    spokenTitle = spokenTitle,
                    score = score,
                    playheadMs = playback.positionMs,
                    active = playback.active,
                    onPlayFrom = actions.onPlayFrom,
                    onScrubStart = actions.onScrubStart,
                    onScrub = actions.onScrub,
                    onScrubEnd = actions.onScrubEnd,
                    onScrubCancel = actions.onScrubCancel,
                    modifier = Modifier.padding(top = JamSpacing.s2),
                )
            }
            item("edit-key") {
                EditKeyRow(
                    spokenTitle = spokenTitle,
                    canUndo = edit.canUndo,
                    onEdit = { edit.onEdit(detail) },
                    onUndo = edit.onUndo,
                    modifier = Modifier.padding(top = JamSpacing.s2),
                )
            }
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
                        onClick = { onPad(bit) },
                        slot = null,
                        playing = bitPlaying,
                        selected = isEdited(bit),
                        progress = { if (bitPlaying) fractionOf(bit) else 0f },
                        compact = true,
                        modifier = padModifier,
                    )
                }
            }
        }
    }

    item("sensitivity") {
        if (edit.edited) {
            EditedPanel(
                onBackToSuggestions = edit.onBackToSuggestions,
                modifier = Modifier.padding(top = JamSpacing.s6),
            )
        } else {
            SensitivityPanel(
                settings = settings,
                onChange = onSettingsChange,
                onChangeFinished = onSettingsChangeFinished,
                onReset = onResetSettings,
                modifier = Modifier.padding(top = JamSpacing.s6),
            )
        }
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

// region Editing

/** Releasing or nudging an end plays from this far before it, to hear the song end. */
private const val EndPreviewMs = 3_000L

/** Hand-editing state and actions for the session body. */
private class EditView(
    /** The session's slices were edited by hand: the faders don't apply. */
    val edited: Boolean,
    /** The slice being edited (an index into the segments shown), or null when not editing. */
    val editIndex: Int?,
    val canUndo: Boolean,
    /** EDIT (or a pad while editing): edit this slice. */
    val onEdit: (Segment) -> Unit,
    val onDone: () -> Unit,
    /** Cut the edited slice at the playhead. */
    val onCut: () -> Unit,
    val onUndo: () -> Unit,
    /** Move an edge of the edited slice by a number of nudge steps (negative is earlier). */
    val onNudge: (Edge, Int) -> Unit,
    val onEdgeStart: (Edge) -> Unit,
    val onEdgeMove: (Edge, Long) -> Unit,
    val onEdgeEnd: (Edge, Boolean) -> Unit,
    val onBackToSuggestions: () -> Unit,
)

/** Under the song scrubber: UNDO (when there's something to undo) and EDIT. */
@Composable
private fun EditKeyRow(
    spokenTitle: String,
    canUndo: Boolean,
    onEdit: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2, Alignment.End),
    ) {
        if (canUndo) JamKey(onClick = onUndo, label = "UNDO", contentDescription = "Undo the last edit")
        JamKey(onClick = onEdit, label = "EDIT", contentDescription = "Edit $spokenTitle")
    }
}

/** `START ◀ 12:04.0 ▶` and `END ◀ 16:51.0 ▶`: half-second nudges of the edited slice's edges. */
@Composable
private fun EdgeNudges(segment: Segment, onNudge: (Edge, Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(JamSpacing.s2)) {
        for (edge in Edge.entries) {
            val start = edge == Edge.START
            EdgeNudgeRow(
                name = if (start) "START" else "END",
                spokenName = if (start) "start" else "end",
                ms = if (start) segment.startMs else segment.endMs,
                onEarlier = { onNudge(edge, -1) },
                onLater = { onNudge(edge, 1) },
            )
        }
    }
}

@Composable
private fun EdgeNudgeRow(name: String, spokenName: String, ms: Long, onEarlier: () -> Unit, onLater: () -> Unit) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = type.label, color = colors.ink, modifier = Modifier.weight(1f))
        JamKey(onClick = onEarlier, icon = AppIcons.NudgeBack, contentDescription = "Move $spokenName earlier")
        Readout(
            value = formatDurationTenths(ms),
            style = type.readoutM,
            spoken = "${spokenName.replaceFirstChar { it.uppercase() }} at ${spokenSpan(ms)}",
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = JamSpacing.s2)
                .widthIn(min = 112.dp),
        )
        JamKey(onClick = onLater, icon = AppIcons.NudgeForward, contentDescription = "Move $spokenName later")
    }
}

/** `[CUT] [UNDO]  …  [DONE]`, with a hint. */
@Composable
private fun EditKeys(
    spokenTitle: String,
    canUndo: Boolean,
    onCut: () -> Unit,
    onUndo: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(JamSpacing.s2)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2)) {
            JamKey(
                onClick = onCut,
                label = "CUT",
                icon = AppIcons.Split,
                contentDescription = "Cut $spokenTitle in two at the playhead",
            )
            JamKey(onClick = onUndo, label = "UNDO", contentDescription = "Undo the last edit", enabled = canUndo)
            Spacer(Modifier.weight(1f))
            JamKey(onClick = onDone, label = "DONE", contentDescription = "Done editing")
        }
        Text(
            "Drag an edge, or put the playhead where it should split and press CUT.",
            style = type.caption,
            color = colors.inkMuted,
        )
    }
}

/** In place of the faders once the session is edited by hand. */
@Composable
private fun EditedPanel(onBackToSuggestions: () -> Unit, modifier: Modifier = Modifier) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(
        modifier
            .fillMaxWidth()
            .rule(colors.rule, top = true)
            .padding(top = JamSpacing.s4),
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s3),
    ) {
        Text(
            "SENSITIVITY",
            style = type.title,
            color = colors.ink,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "You edited this session's songs by hand, so the faders don't change it.",
            style = type.body,
            color = colors.ink,
        )
        JamKey(
            onClick = onBackToSuggestions,
            label = "BACK TO SUGGESTIONS",
            size = KeySize.Wide,
            contentDescription = "Throw away the edits and go back to the suggested songs",
        )
        Text(
            "Throws the edits away and lets the faders find the songs again. UNDO brings them back.",
            style = type.caption,
            color = colors.inkMuted,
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

/** How often the playhead is read from the player while playing or scrubbing. */
private const val PlaybackPollMs = 50L

/**
 * The playhead as the session body shows it. Nothing in it changes as the playhead merely
 * moves, so playback alone doesn't recompose the body: equal values compare equal, and
 * [positionMs] is one remembered lambda.
 */
@Immutable
private data class PlaybackView(
    /**
     * Reads the playhead in the recording, playing or paused; null before anything was played.
     * It reads the player's state, so call it while drawing or in a small leaf composable: only
     * that part then updates as the playhead moves.
     */
    val positionMs: () -> Long?,
    /** Playing or scrubbing. */
    val active: Boolean,
    /** The segment under the playhead while [active]; it lights up. */
    val playing: Segment?,
    /** Playing (not scrubbing) with the playhead between segments: the detail key pauses. */
    val playingBetween: Boolean,
    /** The last segment the playhead was in. */
    val lastSegment: Segment?,
)

/** What the session body's playback controls do. Remembered, so it's the same object on every pass. */
@Immutable
private class PlaybackActions(
    /** A song or short-bit pad: pause if it's playing there, else play it from its start. */
    val onPad: (Segment) -> Unit,
    /** The detail strip's key: pause if it's playing there, resume from a paused playhead inside it, else play from its start. */
    val onDetailKey: (Segment) -> Unit,
    /** Play from a time in the recording (a tap on the timeline or the song scrubber). */
    val onPlayFrom: (Long) -> Unit,
    val onScrubStart: () -> Unit,
    val onScrub: (Long) -> Unit,
    /** Play on from where the finger lifted. */
    val onScrubEnd: (Long) -> Unit,
    /** The drag was cancelled: leave scrub mode paused where the finger was. */
    val onScrubCancel: () -> Unit,
)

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
    edited: Boolean,
) {
    val uri: Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "session-${session.startedAt}-analysis.csv")
        file.bufferedWriter().use { out ->
            FeatureFile.writeCsv(frames, out)
            out.append('\n')
            if (edited) {
                out.append("# Slices edited by hand (the settings below didn't make them)\n")
            } else {
                out.append("# Suggested slices for the settings below\n")
            }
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

/**
 * Cuts [segment] (song or short bit [number]) out of [session] into the share cache and opens
 * the share sheet with it.
 */
private suspend fun shareClip(
    context: Context,
    toast: JamToastState,
    session: Session,
    segment: Segment,
    number: Int,
) {
    val uri = ClipExporter.export(context, session, segment, number)
    val name = clipFileName(session.startedAt, segment.kind, number)
    val send = Intent(Intent.ACTION_SEND)
        .setType("audio/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TITLE, name.removeSuffix(".m4a"))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val title = if (segment.kind == SegmentKind.SONG) "Share song" else "Share short bit"
    try {
        context.startActivity(Intent.createChooser(send, title))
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
private fun SessionBodyPreview(
    phase: SessionPhase,
    playing: Segment? = null,
    positionMs: Long = 0L,
    editIndex: Int? = null,
) {
    SessionBody(
        title = "SESSION 07",
        subtitle = "Sat 14 Nov · 19:32",
        phase = phase,
        totalMs = PreviewTotalMs,
        segments = (phase as? SessionPhase.Done)?.result?.segments.orEmpty(),
        settings = SegmenterSettings.DEFAULT,
        playback = PlaybackView(
            positionMs = { if (playing != null) positionMs else null },
            active = playing != null,
            playing = playing,
            playingBetween = false,
            lastSegment = playing,
        ),
        actions = PlaybackActions(
            onPad = {},
            onDetailKey = {},
            onPlayFrom = {},
            onScrubStart = {},
            onScrub = {},
            onScrubEnd = {},
            onScrubCancel = {},
        ),
        edit = EditView(
            edited = false,
            editIndex = editIndex,
            canUndo = editIndex != null,
            onEdit = {},
            onDone = {},
            onCut = {},
            onUndo = {},
            onNudge = { _, _ -> },
            onEdgeStart = {},
            onEdgeMove = { _, _ -> },
            onEdgeEnd = { _, _ -> },
            onBackToSuggestions = {},
        ),
        canShare = phase is SessionPhase.Done,
        onBack = {},
        onReanalyze = {},
        onShare = {},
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

@Preview(name = "Session, editing a song", widthDp = 360, heightDp = 1400)
@Composable
private fun SessionEditingPreview() {
    JamTheme(ThemeMode.DARK) {
        SessionBodyPreview(
            SessionPhase.Done(remember { previewResult() }),
            playing = PreviewSegments[2],
            positionMs = 820_000L,
            editIndex = 2,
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
