package io.github.adagar.jamcapture.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import io.github.adagar.jamcapture.util.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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

/** One session: its analysis status, or the songs found in it with the sensitivity sliders. */
@Composable
fun SessionScreen(sessionId: Long, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val loadFlow: Flow<SessionLoad> = remember(sessionId) {
        AppDatabase.get(context).sessionDao().observe(sessionId).map { session ->
            if (session == null) SessionLoad.Missing else SessionLoad.Loaded(session)
        }
    }
    val load by loadFlow.collectAsStateWithLifecycle(initialValue = SessionLoad.Loading)
    val currentOnBack by rememberUpdatedState(onBack)

    // The session was deleted (or never existed): nothing to show.
    LaunchedEffect(load) {
        if (load is SessionLoad.Missing) currentOnBack()
    }

    when (val current = load) {
        is SessionLoad.Loaded -> SessionContent(current.session, onBack, modifier)
        else -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionContent(session: Session, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.getDefault()) }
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

    fun toggle(segment: Segment) {
        if (player.isPlaying(segment)) {
            player.stop()
        } else if (!player.play(segment)) {
            Toast.makeText(context, "Couldn't play this recording", Toast.LENGTH_SHORT).show()
        }
    }

    fun reanalyze() {
        player.stop()
        AnalysisScheduler.enqueue(context, session.id, force = true)
        Toast.makeText(context, "Finding songs again…", Toast.LENGTH_SHORT).show()
    }

    fun share() {
        val loadedFrames = frames ?: return
        val segments = result?.segments.orEmpty()
        val shareSettings = settings
        scope.launch {
            try {
                shareAnalysis(context, session, loadedFrames, segments, shareSettings)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't share the analysis", e)
                Toast.makeText(context, "Couldn't share the analysis", Toast.LENGTH_SHORT).show()
            }
        }
    }

    var menuOpen by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        dateFormat.format(Date(session.startedAt)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Re-analyze") },
                                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    reanalyze()
                                },
                            )
                            if (frames != null) {
                                DropdownMenuItem(
                                    text = { Text("Share analysis (CSV)") },
                                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        share()
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        when {
            state != AnalysisState.DONE -> AnalysisStatus(
                state = state,
                progress = progress,
                onRetry = { reanalyze() },
                modifier = contentModifier,
            )
            framesLoad is FramesLoad.Failed -> StatusMessage(
                title = "Couldn't read the analysis",
                body = "Analyzing the session again usually fixes this.",
                modifier = contentModifier,
            ) {
                Button(onClick = { reanalyze() }) { Text("Re-analyze") }
            }
            result == null -> Box(contentModifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> SongsContent(
                result = result,
                totalMs = totalMs,
                settings = settings,
                player = player,
                onToggle = { toggle(it) },
                onTimelineTap = { timeMs ->
                    val hit = result.segments.firstOrNull { timeMs >= it.startMs && timeMs < it.endMs }
                    if (hit != null) toggle(hit) else player.stop()
                },
                onSettingsChange = { transform -> settings = transform(settings) },
                onSettingsChangeFinished = { SegmenterPrefs.save(context, settings) },
                onResetSettings = {
                    settings = SegmenterSettings.DEFAULT
                    SegmenterPrefs.reset(context)
                },
                modifier = contentModifier,
            )
        }
    }
}

// region Status

@Composable
private fun AnalysisStatus(state: String, progress: Int?, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    when (state) {
        AnalysisState.RUNNING -> StatusMessage(
            title = if (progress == null) "Finding songs…" else "Finding songs… $progress%",
            body = "This keeps going in the background, so you can leave this screen.",
            modifier = modifier,
        ) {
            if (progress == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0, 100) / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        AnalysisState.FAILED -> StatusMessage(
            title = "Couldn't analyze this session",
            body = "You can still play it from the Sessions list.",
            modifier = modifier,
        ) {
            Button(onClick = onRetry) { Text("Try again") }
        }
        else -> StatusMessage(
            title = "Waiting to find songs",
            body = "The session will be analyzed shortly, in the background.",
            modifier = modifier,
        )
    }
}

@Composable
private fun StatusMessage(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        extra()
    }
}

// endregion

// region Songs

@Composable
private fun SongsContent(
    result: SegmentationResult,
    totalMs: Long,
    settings: SegmenterSettings,
    player: RegionPlayer,
    onToggle: (Segment) -> Unit,
    onTimelineTap: (Long) -> Unit,
    onSettingsChange: ((SegmenterSettings) -> SegmenterSettings) -> Unit,
    onSettingsChangeFinished: () -> Unit,
    onResetSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val songs = result.songs
    val fragments = result.segments.filter { it.kind == SegmentKind.FRAGMENT }
    var fragmentsExpanded by rememberSaveable { mutableStateOf(false) }
    val playheadMs = if (player.playing != null) player.positionMs else null

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Timeline(
                result = result,
                totalMs = totalMs,
                threshold = settings.threshold,
                playheadMs = playheadMs,
                onTap = onTimelineTap,
            )
        }
        item {
            Text(
                songsHeader(songs.size, fragments.size),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (songs.isEmpty()) {
            item {
                Text(
                    "Try a lower threshold or a shorter minimum song length below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(songs) { index, song ->
            SegmentRow(
                label = "Song ${index + 1}",
                segment = song,
                playing = player.isPlaying(song),
                positionMs = player.positionMs,
                onToggle = { onToggle(song) },
            )
        }
        if (fragments.isNotEmpty()) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { fragmentsExpanded = !fragmentsExpanded }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Short bits (${fragments.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        if (fragmentsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (fragmentsExpanded) "Hide short bits" else "Show short bits",
                    )
                }
            }
            if (fragmentsExpanded) {
                itemsIndexed(fragments) { index, fragment ->
                    SegmentRow(
                        label = "Short bit ${index + 1}",
                        segment = fragment,
                        playing = player.isPlaying(fragment),
                        positionMs = player.positionMs,
                        onToggle = { onToggle(fragment) },
                    )
                }
            }
        }
        item {
            SensitivityPanel(
                settings = settings,
                onChange = onSettingsChange,
                onChangeFinished = onSettingsChangeFinished,
                onReset = onResetSettings,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private fun songsHeader(songCount: Int, fragmentCount: Int): String {
    val songsText = when (songCount) {
        0 -> "No songs found"
        1 -> "1 song found"
        else -> "$songCount songs found"
    }
    val fragmentsText = when (fragmentCount) {
        0 -> ""
        1 -> " · 1 short bit"
        else -> " · $fragmentCount short bits"
    }
    return songsText + fragmentsText
}

@Composable
private fun SegmentRow(
    label: String,
    segment: Segment,
    playing: Boolean,
    positionMs: Long,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(onClick = onToggle) {
            Icon(
                if (playing) AppIcons.Stop else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Stop $label" else "Play $label",
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(
                "${formatDuration(segment.startMs)} – ${formatDuration(segment.endMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (playing) {
                val fraction = if (segment.durationMs > 0) {
                    ((positionMs - segment.startMs).toFloat() / segment.durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
            }
        }
        Text(
            formatDuration(segment.durationMs),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// endregion

// region Timeline

/** Colors for the timeline, all from the theme so a restyle only touches this. */
private class TimelineColors(
    val background: Color,
    val song: Color,
    val fragment: Color,
    val score: Color,
    val threshold: Color,
    val playhead: Color,
)

@Composable
private fun timelineColors(): TimelineColors {
    val scheme = MaterialTheme.colorScheme
    return TimelineColors(
        background = scheme.surfaceVariant,
        song = scheme.primary.copy(alpha = 0.22f),
        fragment = scheme.onSurfaceVariant.copy(alpha = 0.10f),
        score = scheme.primary.copy(alpha = 0.75f),
        threshold = scheme.onSurfaceVariant.copy(alpha = 0.8f),
        playhead = scheme.tertiary,
    )
}

@Composable
private fun Timeline(
    result: SegmentationResult,
    totalMs: Long,
    threshold: Float,
    playheadMs: Long?,
    onTap: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = timelineColors()
    val currentOnTap by rememberUpdatedState(onTap)
    val currentTotalMs by rememberUpdatedState(totalMs)

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(100.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.background)
                .semantics { contentDescription = "Session timeline. Tap a song to play it." }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val width = size.width
                        if (width > 0 && currentTotalMs > 0) {
                            val fraction = (offset.x / width).coerceIn(0f, 1f)
                            currentOnTap((fraction * currentTotalMs).toLong())
                        }
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            if (totalMs <= 0L || w <= 0f) return@Canvas
            fun xOf(ms: Long): Float = ms.toFloat() / totalMs * w

            // Suggested slices behind the score.
            for (segment in result.segments) {
                val left = xOf(segment.startMs)
                val right = xOf(segment.endMs)
                drawRect(
                    color = if (segment.kind == SegmentKind.SONG) colors.song else colors.fragment,
                    topLeft = Offset(left, 0f),
                    size = Size(max(right - left, 1f), h),
                )
            }

            // The score, downsampled to one value (the max) per pixel column.
            val score = result.score
            if (score.isNotEmpty()) {
                val columns = max(w.toInt(), 1)
                val framesPerColumn = (totalMs.toFloat() / AnalysisConstants.FRAME_MS) / columns
                val path = Path()
                path.moveTo(0f, h)
                for (c in 0 until columns) {
                    val from = (c * framesPerColumn).toInt()
                    val to = max(((c + 1) * framesPerColumn).toInt(), from + 1)
                    var peak = 0f
                    var i = from
                    val end = min(to, score.size)
                    while (i < end) {
                        if (score[i] > peak) peak = score[i]
                        i++
                    }
                    val y = h - peak.coerceIn(0f, 1f) * h
                    path.lineTo(c.toFloat(), y)
                    path.lineTo((c + 1).toFloat(), y)
                }
                path.lineTo(w, h)
                path.close()
                drawPath(path = path, color = colors.score)
            }

            // Threshold.
            val thresholdY = h - threshold.coerceIn(0f, 1f) * h
            drawLine(
                color = colors.threshold,
                start = Offset(0f, thresholdY),
                end = Offset(w, thresholdY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()), 0f),
            )

            // Playhead.
            if (playheadMs != null) {
                val x = xOf(playheadMs).coerceIn(0f, w)
                drawLine(
                    color = colors.playhead,
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 2.dp.toPx(),
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val labelStyle = MaterialTheme.typography.labelSmall
            val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
            Text("0:00", style = labelStyle, color = labelColor)
            Text(formatDuration(totalMs / 2), style = labelStyle, color = labelColor)
            Text(formatDuration(totalMs), style = labelStyle, color = labelColor)
        }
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
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Sensitivity",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onReset) { Text("Reset to defaults") }
            }
            Text(
                "These apply to every session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SettingSlider(
                label = "Threshold",
                valueText = "${(settings.threshold * 100).roundToInt()}%",
                help = "Lower finds quieter songs; higher ignores noodling.",
                value = settings.threshold,
                range = SegmenterSettings.THRESHOLD_RANGE,
                step = 0.01f,
                onValueChange = { v -> onChange { it.copy(threshold = v) } },
                onValueChangeFinished = onChangeFinished,
            )
            SettingSlider(
                label = "Minimum gap",
                valueText = "${settings.minGapSec.roundToInt()} s",
                help = "Breaks shorter than this don't split a song.",
                value = settings.minGapSec,
                range = SegmenterSettings.MIN_GAP_RANGE_SEC,
                step = 1f,
                onValueChange = { v -> onChange { it.copy(minGapSec = v) } },
                onValueChangeFinished = onChangeFinished,
            )
            SettingSlider(
                label = "Minimum song length",
                valueText = formatDuration((settings.minSongSec * 1000).toLong()),
                help = "Anything shorter is listed as a short bit.",
                value = settings.minSongSec,
                range = SegmenterSettings.MIN_SONG_RANGE_SEC,
                step = 5f,
                onValueChange = { v -> onChange { it.copy(minSongSec = v) } },
                onValueChangeFinished = onChangeFinished,
            )
            SettingSlider(
                label = "Edge padding",
                valueText = String.format(Locale.US, "%.1f s", settings.padSec),
                help = "Extra time kept before and after each song.",
                value = settings.padSec,
                range = SegmenterSettings.PAD_RANGE_SEC,
                step = 0.5f,
                onValueChange = { v -> onChange { it.copy(padSec = v) } },
                onValueChangeFinished = onChangeFinished,
            )
        }
    }
}

/**
 * A labeled slider. Values snap to multiples of [step] without drawing tick
 * marks (some ranges would need dozens).
 */
@Composable
private fun SettingSlider(
    label: String,
    valueText: String,
    help: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Column(Modifier.padding(top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range),
            onValueChange = { raw ->
                val snapped = ((raw / step).roundToInt() * step).coerceIn(range)
                onValueChange(snapped)
            },
            valueRange = range,
            onValueChangeFinished = onValueChangeFinished,
        )
        Text(
            help,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// endregion

// region Playback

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
    fun isPlaying(segment: Segment): Boolean {
        val current = playing ?: return false
        return current == segment ||
            (current.kind == segment.kind && positionMs >= segment.startMs && positionMs < segment.endMs)
    }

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
        Toast.makeText(context, "No app can receive the file", Toast.LENGTH_SHORT).show()
    }
}

// endregion
