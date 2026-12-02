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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.adagar.jamcapture.recording.AacRecorder
import io.github.adagar.jamcapture.recording.LevelMeter
import io.github.adagar.jamcapture.recording.LevelReading
import io.github.adagar.jamcapture.recording.RecorderState
import io.github.adagar.jamcapture.recording.RecorderStatus
import io.github.adagar.jamcapture.recording.RecordingFiles
import io.github.adagar.jamcapture.recording.RecordingService
import io.github.adagar.jamcapture.util.formatDuration
import io.github.adagar.jamcapture.util.hoursOfRecordingSpace
import java.util.Locale

private val RecordRed = Color(0xFFD32F2F)
private val MeterGreen = Color(0xFF43A047)
private val MeterAmber = Color(0xFFFFB300)

private fun requiredPermissions(): List<String> = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}

private fun Context.has(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun RecordScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val status by RecorderState.status.collectAsStateWithLifecycle()
    var micDenied by remember { mutableStateOf(false) }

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

    val startRecording = {
        RecorderState.clearMessage()
        val missing = requiredPermissions().filterNot { context.has(it) }
        if (missing.isEmpty()) RecordingService.start(context) else permissionLauncher.launch(missing.toTypedArray())
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
    ) {
        when (val s = status) {
            is RecorderStatus.Idle -> IdleContent(s, micDenied, startRecording)
            is RecorderStatus.Recording -> RecordingContent(s, onStop = { RecordingService.stop(context) })
            RecorderStatus.Saving -> SavingContent()
        }
    }
}

@Composable
private fun IdleContent(status: RecorderStatus.Idle, micDenied: Boolean, onStart: () -> Unit) {
    val context = LocalContext.current
    val freeHours = remember { hoursOfRecordingSpace(RecordingFiles.freeBytes(context), AacRecorder.BIT_RATE) }

    Text("Ready to record", style = MaterialTheme.typography.headlineMedium)
    Text(
        "Put the phone somewhere central, away from the loudest amp, then tap record. " +
            "You can lock the screen while you play.",
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = onStart,
        shape = CircleShape,
        modifier = Modifier.size(160.dp),
        colors = ButtonDefaults.buttonColors(containerColor = RecordRed, contentColor = Color.White),
    ) {
        Icon(Icons.Filled.FiberManualRecord, contentDescription = "Start recording", modifier = Modifier.size(64.dp))
    }
    Text(
        if (freeHours >= 100) "Plenty of space for recordings"
        else String.format(Locale.US, "Space for about %.0f hours of recording", freeHours),
        style = MaterialTheme.typography.bodyMedium,
        color = if (freeHours < 1.5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (micDenied) {
        Text(
            "Jam Capture needs microphone access to record. You can allow it in the app's settings.",
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
    }
    status.message?.let {
        Text(
            it,
            color = if (status.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun RecordingContent(status: RecorderStatus.Recording, onStop: () -> Unit) {
    var confirmStop by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.FiberManualRecord, contentDescription = null, tint = RecordRed)
        Spacer(Modifier.width(8.dp))
        Text("Recording", style = MaterialTheme.typography.titleLarge)
    }
    Text(
        formatDuration(status.elapsedMs),
        style = MaterialTheme.typography.displayLarge,
        fontFamily = FontFamily.Monospace,
    )
    LevelMeterBar(status.level)
    Text(
        if (status.level.clipping) "Too loud: the sound is distorting. Move the phone away from the amps."
        else "During the loudest parts the bar should reach the yellow, not the red.",
        color = if (status.level.clipping) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Text(
        "Microphone: ${status.sourceLabel}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedButton(onClick = { confirmStop = true }) {
        Icon(Icons.Filled.Stop, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Stop & save")
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop recording?") },
            text = { Text("The session so far will be saved.") },
            confirmButton = {
                TextButton(onClick = { confirmStop = false; onStop() }) { Text("Stop & save") }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) { Text("Keep recording") }
            },
        )
    }
}

@Composable
private fun SavingContent() {
    CircularProgressIndicator()
    Text("Saving the session…", style = MaterialTheme.typography.titleMedium)
}

/** A horizontal meter from -60 dB to 0 dB: the bar is the average level, the thin line is the peak. */
@Composable
fun LevelMeterBar(level: LevelReading, modifier: Modifier = Modifier) {
    val rms = LevelMeter.meterFraction(level.rmsDbfs)
    val peak = LevelMeter.meterFraction(level.peakDbfs)
    val color = when {
        level.clipping || level.peakDbfs > -1f -> RecordRed
        level.peakDbfs > -9f -> MeterAmber
        else -> MeterGreen
    }
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(rms)
                    .background(color),
            )
            if (peak > 0f) {
                Box(
                    Modifier
                        .offset(x = (maxWidth * peak - 3.dp).coerceAtLeast(0.dp))
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.onSurface),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("-60 dB", style = MaterialTheme.typography.labelSmall)
            Text("0 dB", style = MaterialTheme.typography.labelSmall)
        }
    }
}
