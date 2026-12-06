package io.github.adagar.jamcapture.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.adagar.jamcapture.recording.AacRecorder
import io.github.adagar.jamcapture.recording.AudioSources
import io.github.adagar.jamcapture.recording.LevelReading
import io.github.adagar.jamcapture.recording.RecorderState
import io.github.adagar.jamcapture.recording.RecorderStatus
import io.github.adagar.jamcapture.recording.RecordingFiles
import io.github.adagar.jamcapture.recording.RecordingService
import io.github.adagar.jamcapture.ui.components.JamTopBar
import io.github.adagar.jamcapture.ui.components.Lamp
import io.github.adagar.jamcapture.ui.components.LampState
import io.github.adagar.jamcapture.ui.components.LedMeter
import io.github.adagar.jamcapture.ui.components.Pictogram
import io.github.adagar.jamcapture.ui.components.PictogramKind
import io.github.adagar.jamcapture.ui.components.Readout
import io.github.adagar.jamcapture.ui.components.RecordKey
import io.github.adagar.jamcapture.ui.components.RecordKeyState
import io.github.adagar.jamcapture.ui.components.rule
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import io.github.adagar.jamcapture.util.formatSize
import io.github.adagar.jamcapture.util.hoursOfRecordingSpace
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Below this many hours of free space, the footer's SPACE turns red with an alert lamp. */
private const val LOW_SPACE_HOURS = 1.5

/**
 * Height of everything in the scrolling middle except the idle pictogram (readout, help line,
 * record key, gaps and padding), used to shrink the pictogram on short screens.
 */
private val MiddleWithoutPictogram = 372.dp

private fun requiredPermissions(): List<String> = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}

private fun Context.has(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** Everything the Record screen shows, so the layout can be previewed with fake state. */
private data class RecordUi(
    val phase: RecordKeyState,
    /** Elapsed time of the current (or, while saving, the just-ended) recording. */
    val elapsedMs: Long = 0L,
    /** Start of the current (or just-ended) recording; null when idle. */
    val startedAt: Long? = null,
    val level: LevelReading = LevelReading.SILENT,
    /** The microphone mode in use, or the one that will be tried first when idle. */
    val sourceLabel: String,
    val freeHours: Double,
    val micDenied: Boolean = false,
    /** How the last recording ended (idle only). */
    val message: String? = null,
    val isError: Boolean = false,
    /** Now, for the date of the next session in the top bar. */
    val now: Long,
)

@Composable
fun RecordScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val status by RecorderState.status.collectAsStateWithLifecycle()
    var micDenied by remember { mutableStateOf(false) }

    // Coming back from the system settings with the mic allowed clears the denied state.
    LifecycleResumeEffect(Unit) {
        if (context.has(Manifest.permission.RECORD_AUDIO)) micDenied = false
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (context.has(Manifest.permission.RECORD_AUDIO)) {
            micDenied = false
            RecordingService.start(context)
        } else {
            micDenied = true
        }
    }

    val startRecording: () -> Unit = {
        RecorderState.clearMessage()
        val missing = requiredPermissions().filterNot { context.has(it) }
        if (missing.isEmpty()) RecordingService.start(context) else permissionLauncher.launch(missing.toTypedArray())
    }

    val current = status
    // While saving, the readout and footer freeze on the recording that just ended.
    val lastRecording = remember { arrayOfNulls<RecorderStatus.Recording>(1) }
    if (current is RecorderStatus.Recording) lastRecording[0] = current
    val phase = when (current) {
        is RecorderStatus.Idle -> RecordKeyState.Idle
        is RecorderStatus.Recording -> RecordKeyState.Recording
        RecorderStatus.Saving -> RecordKeyState.Saving
    }
    val shown: RecorderStatus.Recording? = when (current) {
        is RecorderStatus.Recording -> current
        RecorderStatus.Saving -> lastRecording[0]
        is RecorderStatus.Idle -> null
    }
    val idle = current as? RecorderStatus.Idle

    val freeHours = remember(phase) { hoursOfRecordingSpace(RecordingFiles.freeBytes(context), AacRecorder.BIT_RATE) }
    val preferredMic = remember { AudioSources.preferred(context).firstOrNull()?.label ?: "Standard" }
    val now = remember(phase) { System.currentTimeMillis() }

    RecordPanel(
        ui = RecordUi(
            phase = phase,
            elapsedMs = shown?.elapsedMs ?: 0L,
            startedAt = shown?.startedAt,
            level = shown?.level ?: LevelReading.SILENT,
            sourceLabel = shown?.sourceLabel ?: preferredMic,
            freeHours = freeHours,
            micDenied = micDenied,
            message = idle?.message,
            isError = idle?.isError ?: false,
            now = now,
        ),
        onStart = startRecording,
        onStop = { RecordingService.stop(context) },
        modifier = modifier,
    )
}

/** The stateless Record screen (DESIGN.md §4, Record). */
@Composable
private fun RecordPanel(
    ui: RecordUi,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    Column(
        modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        RecordTopBar(ui)
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val bounded = constraints.hasBoundedHeight
            val viewport = maxHeight
            val pictogramSize = if (bounded) (viewport - MiddleWithoutPictogram).coerceIn(72.dp, 170.dp) else 170.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .then(if (bounded) Modifier.heightIn(min = viewport) else Modifier)
                    .padding(horizontal = JamSpacing.gutter, vertical = JamSpacing.s3),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(JamSpacing.s4, Alignment.CenterVertically),
            ) {
                ElapsedReadout(ui)
                if (ui.phase == RecordKeyState.Recording) {
                    MeterBlock(ui.level)
                } else {
                    IdleBlock(ui.phase, pictogramSize)
                }
                StatusLines(ui)
                RecordKey(
                    state = ui.phase,
                    onStart = onStart,
                    onStop = onStop,
                    micAllowed = !ui.micDenied,
                )
            }
        }
        RecordFooter(ui)
    }
}

@Composable
private fun RecordTopBar(ui: RecordUi) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val title = when (ui.phase) {
        RecordKeyState.Idle -> "READY"
        RecordKeyState.Recording -> "RECORD"
        RecordKeyState.Saving -> "SAVING…"
    }
    val caption = remember(ui.phase, ui.startedAt, ui.now) { sessionCaption(ui) }
    JamTopBar(title = title, subtitle = caption) {
        if (ui.phase == RecordKeyState.Recording) {
            Row(
                modifier = Modifier
                    .heightIn(min = JamSpacing.minTarget)
                    .clearAndSetSemantics { contentDescription = "Recording" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2),
            ) {
                Lamp(LampState.RecordBlink)
                Text("REC", style = type.label, color = colors.record)
            }
        }
    }
}

@Composable
private fun ElapsedReadout(ui: RecordUi) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val (ghost, digits) = timerDigits(ui.elapsedMs)
    // Past 1.3x font scale the XL digits would not fit on one line: step down a size instead.
    val style = if (LocalDensity.current.fontScale > 1.3f) type.readoutL else type.readoutXL
    Readout(
        value = digits,
        ghost = ghost,
        style = style,
        color = if (ui.phase == RecordKeyState.Idle) colors.inkMuted else colors.ink,
        label = "ELAPSED",
        spoken = "Elapsed, ${spokenDuration(ui.elapsedMs)}",
        horizontalAlignment = Alignment.CenterHorizontally,
    )
}

@Composable
private fun MeterBlock(level: LevelReading) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(JamSpacing.s2)) {
        LedMeter(
            rmsDbfs = level.rmsDbfs,
            peakDbfs = level.peakDbfs,
            clipping = level.clipping,
            modifier = Modifier.fillMaxWidth(),
        )
        if (level.clipping) {
            Text("TOO LOUD. MOVE AWAY FROM THE AMPS.", style = type.label, color = colors.record)
        } else {
            Text("Loud parts should reach orange, not red.", style = type.caption, color = colors.inkMuted)
        }
    }
}

@Composable
private fun IdleBlock(phase: RecordKeyState, pictogramSize: Dp) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s3),
    ) {
        Pictogram(PictogramKind.Microphone, Modifier.size(pictogramSize))
        Text(
            if (phase == RecordKeyState.Saving) {
                "Saving the session…"
            } else {
                "Put the phone central, away from the loudest amp. You can lock the screen."
            },
            style = type.body,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** The mic-denied note and how the last recording ended, as single lines above the key. */
@Composable
private fun StatusLines(ui: RecordUi) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    if (ui.phase != RecordKeyState.Idle) return
    if (ui.micDenied) {
        Text(
            "Jam Capture needs microphone access to record. You can allow it in the app's settings.",
            style = type.body,
            color = colors.record,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    ui.message?.let {
        Text(
            it,
            style = type.body,
            color = if (ui.isError) colors.record else colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** Three ruled cells: MIC, FILE and SPACE. */
@Composable
private fun RecordFooter(ui: RecordUi) {
    val colors = JamTheme.colors
    val low = ui.freeHours < LOW_SPACE_HOURS

    val fileValue: String
    val fileSpoken: String
    if (ui.phase == RecordKeyState.Idle) {
        fileValue = "AAC"
        fileSpoken = "File format AAC"
    } else {
        // AAC at a constant bit rate, so size follows from the elapsed time.
        val size = formatSize(ui.elapsedMs * (AacRecorder.BIT_RATE / 8) / 1000)
        fileValue = "~$size"
        fileSpoken = "File about $size"
    }
    val spaceSpoken = "Space for about ${spokenHours(ui.freeHours)} of recording" + if (low) ", running low" else ""

    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .rule(colors.rule, top = true)
            .rule(colors.rule),
    ) {
        FooterCell(
            label = "MIC",
            value = ui.sourceLabel.uppercase(),
            spoken = "Microphone: ${ui.sourceLabel}",
            startPadding = JamSpacing.gutter,
            modifier = Modifier.weight(1.3f),
        )
        CellDivider()
        FooterCell(
            label = "FILE",
            value = fileValue,
            spoken = fileSpoken,
            modifier = Modifier.weight(0.85f),
        )
        CellDivider()
        FooterCell(
            label = "SPACE",
            value = spaceText(ui.freeHours),
            spoken = spaceSpoken,
            valueColor = if (low) colors.record else colors.ink,
            lamp = if (low) LampState.Alert else null,
            modifier = Modifier.weight(0.85f),
        )
    }
}

@Composable
private fun FooterCell(
    label: String,
    value: String,
    spoken: String,
    modifier: Modifier = Modifier,
    valueColor: Color = JamTheme.colors.ink,
    lamp: LampState? = null,
    startPadding: Dp = JamSpacing.s3,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(start = startPadding, end = JamSpacing.s2, top = JamSpacing.s3, bottom = JamSpacing.s3),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = type.label, color = colors.inkMuted, maxLines = 1)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (lamp != null) Lamp(lamp)
            Text(value, style = type.label, color = valueColor)
        }
    }
}

@Composable
private fun CellDivider() {
    Box(
        Modifier
            .width(JamSpacing.hairline)
            .fillMaxHeight()
            .background(JamTheme.colors.rule),
    )
}

/** The top bar caption: the session's date (today's when idle), with its start time once started. */
private fun sessionCaption(ui: RecordUi): String {
    val started = ui.startedAt
    return if (started != null && ui.phase != RecordKeyState.Idle) {
        SimpleDateFormat("EEE dd MMM · HH:mm", Locale.getDefault()).format(Date(started))
    } else {
        SimpleDateFormat("EEE dd MMM", Locale.getDefault()).format(Date(ui.now))
    }
}

/**
 * The timer as ghost and lit parts of `H:MM:SS`: under an hour the hour digit is a ghost `0`,
 * so the digits never shift when it reaches `1:00:00`.
 */
private fun timerDigits(ms: Long): Pair<String, String> {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h == 0L) {
        "0" to String.format(Locale.US, ":%02d:%02d", m, s)
    } else {
        "" to String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    }
}

/** "47 minutes 12 seconds", "1 hour 2 minutes 3 seconds", "0 seconds". */
private fun spokenDuration(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    fun unit(n: Long, name: String) = if (n == 1L) "1 $name" else "$n ${name}s"
    val parts = buildList {
        if (h > 0) add(unit(h, "hour"))
        if (m > 0) add(unit(m, "minute"))
        if (s > 0 || isEmpty()) add(unit(s, "second"))
    }
    return parts.joinToString(" ")
}

private fun spaceText(hours: Double): String = when {
    hours >= 99.5 -> ">99 H"
    hours >= 10 -> String.format(Locale.US, "~%.0f H", hours)
    else -> String.format(Locale.US, "~%.1f H", hours)
}

private fun spokenHours(hours: Double): String = when {
    hours >= 99.5 -> "more than 99 hours"
    hours >= 10 -> String.format(Locale.US, "%.0f hours", hours)
    else -> String.format(Locale.US, "%.1f hours", hours)
}

// Previews: the stateless panel with fake state, light and dark.

private const val PREVIEW_NOW = 1_765_049_520_000L // Sat 06 Dec 2025, 19:32 UTC

private val PreviewIdle = RecordUi(
    phase = RecordKeyState.Idle,
    sourceLabel = "Unprocessed",
    freeHours = 31.4,
    now = PREVIEW_NOW,
)

private val PreviewRecording = RecordUi(
    phase = RecordKeyState.Recording,
    elapsedMs = (47 * 60 + 12) * 1000L,
    startedAt = PREVIEW_NOW,
    level = LevelReading(rmsDbfs = -14f, peakDbfs = -6f, clipping = false),
    sourceLabel = "Unprocessed",
    freeHours = 1.2,
    now = PREVIEW_NOW,
)

@Composable
private fun PreviewPanel(mode: ThemeMode, ui: RecordUi) {
    JamTheme(mode) {
        RecordPanel(ui = ui, onStart = {}, onStop = {})
    }
}

@Preview(name = "Idle, light", widthDp = 360, heightDp = 568)
@Composable
private fun RecordIdleLightPreview() = PreviewPanel(ThemeMode.LIGHT, PreviewIdle)

@Preview(name = "Idle, dark", widthDp = 360, heightDp = 568)
@Composable
private fun RecordIdleDarkPreview() = PreviewPanel(ThemeMode.DARK, PreviewIdle)

@Preview(name = "Recording, light", widthDp = 360, heightDp = 568)
@Composable
private fun RecordRecordingLightPreview() = PreviewPanel(ThemeMode.LIGHT, PreviewRecording)

@Preview(name = "Recording, dark", widthDp = 360, heightDp = 568)
@Composable
private fun RecordRecordingDarkPreview() = PreviewPanel(ThemeMode.DARK, PreviewRecording)

@Preview(name = "Clipping, dark", widthDp = 360, heightDp = 568)
@Composable
private fun RecordClippingDarkPreview() = PreviewPanel(
    ThemeMode.DARK,
    PreviewRecording.copy(level = LevelReading(rmsDbfs = -3f, peakDbfs = 0f, clipping = true)),
)
