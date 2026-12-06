package io.github.adagar.jamcapture.ui.components

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.ui.AppIcons
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.ui.theme.ThemeMode
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Height of the fader's track area: cap, tick scale and default mark. */
private val FaderTrackHeight = 60.dp

/** Space at each end of the track so the cap stays inside it. */
private val FaderTrackInset = 12.dp

/** Centre of the groove from the top of the track area (level with the −/+ keys' centres). */
private val FaderGrooveCentre = 24.dp
private val FaderGrooveHeight = 4.dp
private val FaderCapWidth = 20.dp
private val FaderCapHeight = 40.dp

/** Half the cap's touch target: a down this close to the cap grabs it instead of jumping. */
private val FaderCapTouchHalf = 24.dp

/** Minimum spacing for minor ticks. */
private val FaderMinorTickMin = 4.dp

private const val FaderHapticThrottleMs = 30L
private const val FaderRepeatDelayMs = 400L
private const val FaderRepeatIntervalMs = 70L

/**
 * A horizontal hardware fader (DESIGN.md §3, Fader), in place of Material's Slider.
 *
 * Row 1: `01 THRESHOLD` on the left, [valueText] in `readoutM` (+ [unit]) on the right.
 * Row 2: a `[−]` key, the track (a sunken groove filled with ink up to the cap, a tick scale and a
 * ▲ at [defaultValue]) and a `[+]` key. Row 3: [help] in caption.
 *
 * Values snap to multiples of [step] from the start of [range]. Drag the cap or tap the track
 * to set the value; double-tap the cap to go back to [defaultValue]. −/+ move one step per tap
 * and repeat after 400ms of holding. [onValueChangeFinished] runs when a gesture ends and after
 * every key or accessibility change, so it's the place to save.
 *
 * [majorStep] marks the long ticks (round values). [spokenValue] is what TalkBack reads.
 */
@Composable
fun Fader(
    number: Int,
    name: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    defaultValue: Float,
    valueText: String,
    help: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    spokenValue: String = listOfNotNull(valueText, unit).joinToString(" "),
    majorStep: Float = step * 10f,
    enabled: Boolean = true,
    onValueChangeFinished: () -> Unit = {},
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val haptics = rememberHaptics()

    val steps = remember(range, step) {
        ((range.endInclusive - range.start) / step).roundToInt().coerceAtLeast(1)
    }

    fun valueAt(i: Int): Float = (range.start + i.coerceIn(0, steps) * step).coerceIn(range)
    fun indexOf(v: Float): Int = ((v - range.start) / step).roundToInt().coerceIn(0, steps)

    val index = indexOf(value)
    val defaultIndex = indexOf(defaultValue)

    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    var dragging by remember { mutableStateOf(false) }

    // The last index set, ahead of recomposition (a fast drag can move several steps per frame).
    val latestIndex = remember { intArrayOf(index) }
    SideEffect { latestIndex[0] = index }
    val lastTickAt = remember { longArrayOf(0L) }

    fun setIndex(target: Int) {
        val clamped = target.coerceIn(0, steps)
        if (clamped == latestIndex[0]) return
        latestIndex[0] = clamped
        currentOnChange(valueAt(clamped))
        if (clamped == defaultIndex) {
            // A stronger click at the default.
            haptics.tap()
            lastTickAt[0] = SystemClock.uptimeMillis()
        } else {
            val now = SystemClock.uptimeMillis()
            if (now - lastTickAt[0] >= FaderHapticThrottleMs) {
                haptics.tick()
                lastTickAt[0] = now
            }
        }
    }

    fun nudge(delta: Int) {
        setIndex(latestIndex[0] + delta)
    }

    val numberText = String.format(Locale.US, "%02d", number)
    val spokenName = name.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
    val tickPath = remember { Path() }

    Column(modifier.fillMaxWidth()) {
        // Row 1: name and value. Read through the track's semantics, so hidden here.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {},
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                "$numberText ${name.uppercase(Locale.US)}",
                style = type.label,
                color = if (enabled) colors.ink else colors.inkMuted,
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = 6.dp),
                maxLines = 1,
            )
            Readout(
                value = valueText,
                unit = unit,
                style = type.readoutM,
                color = when {
                    !enabled -> colors.inkMuted
                    dragging -> colors.signalText
                    else -> colors.ink
                },
            )
        }

        // Row 2: [−] track [+].
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2),
        ) {
            FaderStepKey(
                icon = AppIcons.Minus,
                contentDescription = "Decrease $spokenName",
                enabled = enabled,
                onStep = { nudge(-1) },
                onFinished = { currentOnFinished() },
            )
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .height(FaderTrackHeight)
                    .semantics {
                        contentDescription = spokenName
                        stateDescription = spokenValue
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = valueAt(index),
                            range = range,
                            steps = (steps - 1).coerceAtLeast(0),
                        )
                        if (enabled) {
                            setProgress { target ->
                                setIndex(indexOf(target))
                                currentOnFinished()
                                true
                            }
                            customActions = listOf(
                                CustomAccessibilityAction("Increase") {
                                    nudge(1)
                                    currentOnFinished()
                                    true
                                },
                                CustomAccessibilityAction("Decrease") {
                                    nudge(-1)
                                    currentOnFinished()
                                    true
                                },
                                CustomAccessibilityAction("Reset") {
                                    setIndex(defaultIndex)
                                    currentOnFinished()
                                    true
                                },
                            )
                        } else {
                            disabled()
                        }
                    }
                    .pointerInput(enabled, steps, defaultIndex) {
                        if (!enabled) return@pointerInput
                        val inset = FaderTrackInset.toPx()
                        val capTouchHalf = FaderCapTouchHalf.toPx()
                        var lastCapTapAt = 0L
                        var lastMoveTapAt = 0L

                        fun usableWidth(): Float = (size.width - 2 * inset).coerceAtLeast(1f)
                        fun indexAtX(x: Float): Int =
                            (((x - inset) / usableWidth()).coerceIn(0f, 1f) * steps).roundToInt()
                        fun capX(): Float = inset + usableWidth() * latestIndex[0] / steps

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val capCentre = capX()
                            val onCap = abs(down.position.x - capCentre) <= capTouchHalf
                            // Grabbing the cap keeps it under the finger instead of jumping.
                            val grab = if (onCap) capCentre - down.position.x else 0f
                            val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                                change.consume()
                            }
                            if (slop == null) {
                                // Either a tap, or a vertical scroll took the pointer.
                                val up = currentEvent.changes.firstOrNull { it.id == down.id }
                                if (up != null && up.changedToUp()) {
                                    up.consume()
                                    if (onCap) {
                                        val now = up.uptimeMillis
                                        if (lastCapTapAt != 0L &&
                                            now - lastCapTapAt <= viewConfiguration.doubleTapTimeoutMillis
                                        ) {
                                            lastCapTapAt = 0L
                                            setIndex(defaultIndex)
                                            currentOnFinished()
                                        } else if (now - lastMoveTapAt > viewConfiguration.doubleTapTimeoutMillis) {
                                            // A tap that just moved the cap here doesn't arm a double-tap.
                                            lastCapTapAt = now
                                        }
                                    } else {
                                        lastCapTapAt = 0L
                                        lastMoveTapAt = up.uptimeMillis
                                        setIndex(indexAtX(down.position.x))
                                        currentOnFinished()
                                    }
                                }
                            } else {
                                lastCapTapAt = 0L
                                dragging = true
                                try {
                                    setIndex(indexAtX(slop.position.x + grab))
                                    horizontalDrag(slop.id) { change ->
                                        setIndex(indexAtX(change.position.x + grab))
                                        change.consume()
                                    }
                                } finally {
                                    dragging = false
                                    // Save even if the gesture was cancelled mid-drag.
                                    currentOnFinished()
                                }
                            }
                        }
                    }
                    .drawBehind {
                        val inset = FaderTrackInset.toPx()
                        val left = inset
                        val usable = (size.width - 2 * inset).coerceAtLeast(1f)
                        val grooveY = FaderGrooveCentre.toPx()
                        val grooveH = FaderGrooveHeight.toPx()
                        val hairline = 1.dp.toPx()
                        val stepPx = usable / steps
                        val capX = left + stepPx * index
                        val fill = if (enabled) colors.ink else colors.inkMuted.copy(alpha = 0.5f)

                        // Groove, with the travelled part in ink.
                        drawRect(colors.sunken, Offset(left, grooveY - grooveH / 2), Size(usable, grooveH))
                        drawRect(
                            colors.rule,
                            Offset(left + hairline / 2, grooveY - grooveH / 2 + hairline / 2),
                            Size(usable - hairline, grooveH - hairline),
                            style = Stroke(hairline),
                        )
                        drawRect(fill, Offset(left, grooveY - grooveH / 2), Size(capX - left, grooveH))

                        // Tick scale under the cap: minor ticks where they fit, major at round values.
                        val tickTop = grooveY + FaderCapHeight.toPx() / 2 + 2.dp.toPx()
                        val every = minorTickEvery(stepPx, FaderMinorTickMin.toPx())
                        val minorLen = 4.dp.toPx()
                        val majorLen = 8.dp.toPx()
                        for (i in 0..steps) {
                            val v = range.start + i * step
                            val major = isMultipleOf(v, majorStep) || i == 0 || i == steps
                            if (!major && i % every != 0) continue
                            val x = left + stepPx * i
                            drawLine(
                                colors.inkMuted,
                                Offset(x, tickTop),
                                Offset(x, tickTop + if (major) majorLen else minorLen),
                                strokeWidth = hairline,
                            )
                        }

                        // ▲ at the default value.
                        val dx = left + stepPx * defaultIndex
                        val markTop = tickTop + majorLen + 1.dp.toPx()
                        val half = 4.dp.toPx()
                        tickPath.reset()
                        tickPath.moveTo(dx, markTop)
                        tickPath.lineTo(dx + half, markTop + 5.dp.toPx())
                        tickPath.lineTo(dx - half, markTop + 5.dp.toPx())
                        tickPath.close()
                        drawPath(tickPath, colors.inkMuted)

                        // The cap.
                        val capW = FaderCapWidth.toPx()
                        val capH = FaderCapHeight.toPx()
                        val capTop = grooveY - capH / 2
                        val capFill = when {
                            !enabled -> colors.surface
                            dragging -> colors.signal
                            else -> colors.surface
                        }
                        val capLine = if (enabled) colors.ink else colors.inkMuted.copy(alpha = 0.5f)
                        val edge = JamSpacing.edgeStroke.toPx()
                        drawRect(capFill, Offset(capX - capW / 2, capTop), Size(capW, capH))
                        drawRect(
                            capLine,
                            Offset(capX - capW / 2 + edge / 2, capTop + edge / 2),
                            Size(capW - edge, capH - edge),
                            style = Stroke(edge),
                        )
                        drawLine(
                            capLine,
                            Offset(capX, capTop + 7.dp.toPx()),
                            Offset(capX, capTop + capH - 7.dp.toPx()),
                            strokeWidth = 2.dp.toPx(),
                        )
                    },
            )
            FaderStepKey(
                icon = AppIcons.Add,
                contentDescription = "Increase $spokenName",
                enabled = enabled,
                onStep = { nudge(1) },
                onFinished = { currentOnFinished() },
            )
        }

        // Row 3: help line, under the track.
        Text(
            help,
            style = type.caption,
            color = colors.inkMuted,
            modifier = Modifier.padding(start = JamSpacing.s12 + JamSpacing.s2, end = JamSpacing.s12 + JamSpacing.s2),
        )
    }
}

/**
 * A −/+ key: one step per tap, repeating every 70ms once held for 400ms. A hold doesn't also
 * count as a tap when it's released.
 */
@Composable
private fun FaderStepKey(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onStep: () -> Unit,
    onFinished: () -> Unit,
) {
    val currentStep by rememberUpdatedState(onStep)
    val currentFinished by rememberUpdatedState(onFinished)
    // Set once the hold starts repeating; the click that ends the hold is then ignored.
    val repeated = remember { booleanArrayOf(false) }
    Box(
        Modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            coroutineScope {
                awaitEachGesture {
                    // Watch in the Initial pass without consuming, so the key still sees the press.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    repeated[0] = false
                    val job = launch {
                        delay(FaderRepeatDelayMs)
                        while (true) {
                            repeated[0] = true
                            currentStep()
                            delay(FaderRepeatIntervalMs)
                        }
                    }
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            // Stop repeating once the finger slides away or a scroll takes over,
                            // so scrolling past a held key can't run a setting to its end.
                            val change = event.changes.firstOrNull { it.id == down.id }
                            val strayed = change == null || change.isConsumed ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                                change.position.x < 0f || change.position.y < 0f ||
                                change.position.x > size.width || change.position.y > size.height
                            if (strayed) job.cancel()
                        } while (event.changes.any { it.pressed })
                    } finally {
                        job.cancel()
                    }
                    if (repeated[0]) currentFinished()
                }
            }
        },
    ) {
        JamKey(
            onClick = {
                if (repeated[0]) {
                    repeated[0] = false
                } else {
                    currentStep()
                    currentFinished()
                }
            },
            icon = icon,
            contentDescription = contentDescription,
            size = KeySize.S,
            enabled = enabled,
        )
    }
}

/** Smallest of 1, 2, 5, 10, 20, 50… steps whose ticks are at least [minPx] apart. */
private fun minorTickEvery(stepPx: Float, minPx: Float): Int {
    if (stepPx <= 0f) return Int.MAX_VALUE
    var magnitude = 1
    while (magnitude < 1_000_000) {
        for (m in intArrayOf(1, 2, 5)) {
            val k = m * magnitude
            if (stepPx * k >= minPx) return k
        }
        magnitude *= 10
    }
    return Int.MAX_VALUE
}

private fun isMultipleOf(value: Float, of: Float): Boolean {
    if (of <= 0f) return false
    val q = value / of
    return abs(q - q.roundToInt()) < 1e-3f
}

@Preview(name = "Fader, dark", widthDp = 360)
@Composable
private fun FaderPreviewDark() {
    JamTheme(ThemeMode.DARK) { FaderPreviewContent() }
}

@Preview(name = "Fader, light", widthDp = 360)
@Composable
private fun FaderPreviewLight() {
    JamTheme(ThemeMode.LIGHT) { FaderPreviewContent() }
}

@Composable
private fun FaderPreviewContent() {
    var threshold by remember { mutableStateOf(0.30f) }
    Column(
        Modifier
            .background(JamTheme.colors.ground)
            .padding(16.dp),
    ) {
        Fader(
            number = 1,
            name = "Threshold",
            value = threshold,
            onValueChange = { threshold = it },
            range = 0.05f..0.90f,
            step = 0.01f,
            defaultValue = 0.30f,
            valueText = "${(threshold * 100).roundToInt()}",
            unit = "%",
            majorStep = 0.1f,
            help = "Lower finds quieter songs.",
        )
    }
}
