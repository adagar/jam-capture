package io.github.adagar.jamcapture.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the record key shows (DESIGN.md §3, Record key). */
enum class RecordKeyState {
    /** Red disc, `REC`. A tap starts recording. */
    Idle,

    /** Record-red face, square glyph, `HOLD TO STOP`. Holding for 1 s stops. */
    Recording,

    /** Disabled, dot spinner, `SAVING`. */
    Saving,
}

private val FaceSize = 160.dp
private val SkirtHeight = 3.dp
private val RingGap = 2.dp
private val RingStroke = 4.dp

/** The key plus room for the hold ring around it. */
private val OuterSize = FaceSize + (RingGap + RingStroke) * 2

private const val HOLD_MS = 1000
private const val DRAIN_MS = 150
private const val HOLD_HINT = "HOLD TO STOP"

/**
 * The big 160dp record key (DESIGN.md §3, Record key).
 *
 * - [RecordKeyState.Idle]: a tap calls [onStart] (with a confirm haptic). With [micAllowed]
 *   false the disc is muted; the key still responds, so [onStart] can ask for the permission
 *   again.
 * - [RecordKeyState.Recording]: **hold to stop**. Holding fills an ink ring around the key over
 *   1 s, ticking every 250ms; completing it calls [onStop]. Letting go early drains the ring and
 *   does nothing; a plain tap shows a `HOLD TO STOP` toast. TalkBack gets a "Stop recording"
 *   custom action and long-press action, since a timed hold is hard with a screen reader.
 * - [RecordKeyState.Saving]: disabled, with a dot spinner.
 */
@Composable
fun RecordKey(
    state: RecordKeyState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    micAllowed: Boolean = true,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val haptics = rememberHaptics()
    val toast = LocalJamToast.current
    val scope = rememberCoroutineScope()
    val currentOnStart by rememberUpdatedState(onStart)
    val currentOnStop by rememberUpdatedState(onStop)

    val hold = remember { HoldToStop() }
    var holdPressed by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val clickPressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()

    // A fresh ring for each state; e.g. the notification's Stop ends a recording mid-hold.
    LaunchedEffect(state) {
        hold.reset()
        hold.progress.snapTo(0f)
        holdPressed = false
    }

    val pressed = when (state) {
        RecordKeyState.Idle -> clickPressed
        RecordKeyState.Recording -> holdPressed
        RecordKeyState.Saving -> false
    }
    val enabled = state != RecordKeyState.Saving

    val stopNow: () -> Unit = {
        haptics.confirm()
        currentOnStop()
    }

    val input: Modifier = when (state) {
        RecordKeyState.Idle -> Modifier
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = "Start recording",
                role = Role.Button,
            ) {
                haptics.confirm()
                currentOnStart()
            }
            .semantics(mergeDescendants = true) {
                contentDescription = if (micAllowed) "Record" else "Record. Microphone access is off"
            }

        RecordKeyState.Recording -> Modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    holdPressed = true
                    haptics.tap()
                    hold.start(scope, haptics) { currentOnStop() }
                    val up = waitForUpOrCancellation()
                    holdPressed = false
                    val fired = hold.fired
                    hold.release(scope)
                    if (!fired && up != null &&
                        up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                    ) {
                        toast.show(HOLD_HINT)
                    }
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "Recording. Hold to stop"
                onClick(label = "Show how to stop") {
                    toast.show(HOLD_HINT)
                    true
                }
                onLongClick(label = "Stop recording") {
                    stopNow()
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction("Stop recording") {
                        stopNow()
                        true
                    },
                )
            }

        RecordKeyState.Saving -> Modifier.semantics(mergeDescendants = true) {
            contentDescription = "Saving"
            disabled()
        }
    }

    val faceShape = RoundedCornerShape(JamSpacing.radiusRecord)
    val fill: Color
    val border: Color
    val legendColor: Color
    when (state) {
        RecordKeyState.Idle -> {
            fill = if (pressed) colors.sunken else colors.surface
            border = colors.edge
            legendColor = colors.ink
        }
        RecordKeyState.Recording -> {
            fill = colors.record
            border = colors.record
            legendColor = colors.onRecord
        }
        RecordKeyState.Saving -> {
            fill = colors.surface
            border = colors.rule
            legendColor = colors.inkMuted
        }
    }
    val skirtColor = if (state == RecordKeyState.Recording) colors.record.copy(alpha = 0.6f) else colors.edge
    val showSkirt = enabled && !pressed
    val drop = if (enabled && pressed) SkirtHeight else 0.dp
    val ringColor = colors.ink
    val focusColor = colors.signal
    val showFocus = focused && state == RecordKeyState.Idle

    Box(
        modifier = modifier
            .size(OuterSize)
            .drawWithCache {
                val stroke = RingStroke.toPx()
                val inset = (RingStroke / 2).toPx()
                val radius = (JamSpacing.radiusRecord + RingGap + RingStroke / 2).toPx()
                val outline = clockwiseRoundRect(inset, inset, size.width - inset, size.height - inset, radius)
                val measure = PathMeasure()
                measure.setPath(outline, false)
                val length = measure.length
                val segment = Path()
                val ringStyle = Stroke(width = stroke)
                val focusStyle = Stroke(width = JamSpacing.focusStroke.toPx())
                onDrawBehind {
                    if (showFocus) drawPath(outline, focusColor, style = focusStyle)
                    val p = hold.progress.value
                    if (p > 0f) {
                        segment.reset()
                        measure.getSegment(0f, length * p.coerceAtMost(1f), segment, true)
                        drawPath(segment, ringColor, style = ringStyle)
                    }
                }
            }
            .then(input),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(FaceSize)) {
            if (showSkirt) {
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(top = SkirtHeight)
                        .background(skirtColor, faceShape),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FaceSize - SkirtHeight)
                    .offset(y = drop)
                    .background(fill, faceShape)
                    .border(JamSpacing.edgeStroke, border, faceShape)
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                        when (state) {
                            RecordKeyState.Idle -> {
                                val disc by animateDpAsState(
                                    targetValue = if (pressed) 76.dp else 72.dp,
                                    animationSpec = tween(80),
                                    label = "recordDisc",
                                )
                                Box(
                                    Modifier
                                        .size(disc)
                                        .background(if (micAllowed) colors.record else colors.inkMuted, CircleShape),
                                )
                            }
                            RecordKeyState.Recording -> Box(Modifier.size(56.dp).background(colors.onRecord))
                            RecordKeyState.Saving -> DotSpinner(lit = colors.ink, unlit = colors.rule)
                        }
                    }
                    Text(
                        text = when (state) {
                            RecordKeyState.Idle -> "REC"
                            RecordKeyState.Recording -> HOLD_HINT
                            RecordKeyState.Saving -> "SAVING"
                        },
                        style = type.label,
                        color = legendColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
        }
    }
}

/**
 * The hold ring's progress and the coroutine driving it. One instance per key; all calls come
 * from the main thread (gesture handling and effects).
 */
private class HoldToStop {
    val progress = Animatable(0f)

    /** True once a hold has completed and stopped the recording. */
    var fired = false
        private set

    private var job: Job? = null

    /** Fills the ring from empty over [HOLD_MS]; ticks at each quarter, calls [onComplete] at the end. */
    fun start(scope: CoroutineScope, haptics: Haptics, onComplete: () -> Unit) {
        job?.cancel()
        fired = false
        job = scope.launch {
            // Every hold takes the full second, even if a previous one is still draining.
            progress.snapTo(0f)
            var quarter = 0
            val remaining = HOLD_MS
            progress.animateTo(1f, tween(durationMillis = remaining, easing = LinearEasing)) {
                val q = (value * 4f).toInt()
                if (q > quarter) {
                    quarter = q
                    if (q < 4) haptics.tick()
                }
            }
            fired = true
            haptics.confirm()
            onComplete()
        }
    }

    /** Finger lifted or moved away: drain the ring back to empty. */
    fun release(scope: CoroutineScope) {
        job?.cancel()
        job = scope.launch {
            progress.animateTo(0f, tween(durationMillis = DRAIN_MS, easing = LinearEasing))
        }
    }

    fun reset() {
        job?.cancel()
        job = null
        fired = false
    }
}

/**
 * A rounded rectangle traced clockwise from the middle of its top edge, so a partial segment
 * of it reads like a clock hand sweeping round the key.
 */
private fun clockwiseRoundRect(left: Float, top: Float, right: Float, bottom: Float, radius: Float): Path {
    val r = radius.coerceAtMost(minOf(right - left, bottom - top) / 2f)
    val d = r * 2f
    val cx = (left + right) / 2f
    return Path().apply {
        moveTo(cx, top)
        lineTo(right - r, top)
        arcTo(Rect(right - d, top, right, top + d), -90f, 90f, false)
        lineTo(right, bottom - r)
        arcTo(Rect(right - d, bottom - d, right, bottom), 0f, 90f, false)
        lineTo(left + r, bottom)
        arcTo(Rect(left, bottom - d, left + d, bottom), 90f, 90f, false)
        lineTo(left, top + r)
        arcTo(Rect(left, top, left + d, top + d), 180f, 90f, false)
        lineTo(cx, top)
        close()
    }
}

/** Three dots lit in turn, like a dot-matrix busy sign. Steady under reduced motion. */
@Composable
private fun DotSpinner(lit: Color, unlit: Color, modifier: Modifier = Modifier, dot: Dp = 12.dp) {
    val reducedMotion = rememberReducedMotion()
    var current by remember { mutableIntStateOf(0) }
    if (!reducedMotion) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(220)
                current = (current + 1) % 3
            }
        }
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { i ->
            Box(
                Modifier
                    .size(dot)
                    .background(if (reducedMotion || i == current) lit else unlit, CircleShape),
            )
        }
    }
}
