package io.github.adagar.jamcapture.ui

import android.util.Log
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.adagar.jamcapture.analysis.Segment
import io.github.adagar.jamcapture.analysis.SegmentKind
import io.github.adagar.jamcapture.analysis.SliceEdits
import io.github.adagar.jamcapture.analysis.SliceEdits.Edge
import io.github.adagar.jamcapture.analysis.WaveformLoader
import io.github.adagar.jamcapture.data.TakeStore
import io.github.adagar.jamcapture.ui.components.EdgeZoom
import io.github.adagar.jamcapture.ui.components.JamDialog
import io.github.adagar.jamcapture.ui.components.JamKey
import io.github.adagar.jamcapture.ui.components.KeySize
import io.github.adagar.jamcapture.ui.components.KeyStyle
import io.github.adagar.jamcapture.ui.components.LocalJamToast
import io.github.adagar.jamcapture.ui.components.Readout
import io.github.adagar.jamcapture.ui.components.SessionTimeline
import io.github.adagar.jamcapture.ui.components.StepKey
import io.github.adagar.jamcapture.ui.components.ZoomWave
import io.github.adagar.jamcapture.ui.components.rememberHaptics
import io.github.adagar.jamcapture.ui.components.rule
import io.github.adagar.jamcapture.ui.theme.JamSpacing
import io.github.adagar.jamcapture.ui.theme.JamTheme
import io.github.adagar.jamcapture.util.formatTenths
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "SliceEditor"

/** The zoom's window lengths, cycled by its key. */
private val ZoomSpansMs = longArrayOf(5_000L, 20_000L, 60_000L)
private const val DEFAULT_ZOOM = 1

/** How far the edge keys nudge an edge. */
private const val NUDGE_MS = 100L

/** `▶ EDGE` starts this long before the edge, so the cut is heard coming. */
private const val EDGE_LEAD_IN_MS = 3_000L

/** Columns in the zoom's waveform, whatever the strip's width. */
private const val WAVEFORM_COLUMNS = 480

/** `SONG 02`, `BIT 03`: [slices]`[index]` numbered among its kind. */
internal fun sliceLabel(slices: List<Segment>, index: Int): String {
    val kind = if (slices[index].kind == SegmentKind.SONG) "SONG" else "BIT"
    return String.format(Locale.US, "%s %02d", kind, SliceEdits.numberOf(slices, index))
}

/** "song 2", "short bit 3", for TalkBack. */
private fun spokenSlice(slices: List<Segment>, index: Int): String {
    val kind = if (slices[index].kind == SegmentKind.SONG) "song" else "short bit"
    return "$kind ${SliceEdits.numberOf(slices, index)}"
}

/** A window of [spanMs] centred on [ms], kept inside the recording. */
private fun windowAround(ms: Long, spanMs: Long, totalMs: Long): LongRange {
    val span = spanMs.coerceAtMost(totalMs.coerceAtLeast(1L))
    val from = (ms - span / 2).coerceIn(0L, (totalMs - span).coerceAtLeast(0L))
    return from..(from + span)
}

/**
 * The slice editor (DESIGN.md, Slice editor): the timeline, a zoom on the selected slice's edge,
 * keys to move it, and split / merge / add / delete. Stateless about the slices themselves:
 * every committed change goes to [onEdit] with the slice to select afterwards, which saves it and
 * passes the new [slices] back. [selected] is the slice under the playhead, else the last one
 * selected. While an edge is dragged or nudged, the editor shows its own working copy and
 * commits it once, when the finger lifts or the key is let go.
 *
 * [takeItems] adds the "save as take" section for the selected slice and its label.
 */
@Composable
internal fun SliceEditor(
    title: String,
    subtitle: String?,
    audioPath: String,
    totalMs: Long,
    slices: List<Segment>,
    score: FloatArray,
    selected: Segment?,
    playback: PlaybackView,
    actions: PlaybackActions,
    canUndo: Boolean,
    isTake: (Segment) -> Boolean,
    onEdit: (slices: List<Segment>, selected: Segment?) -> Unit,
    onUndo: () -> Unit,
    onUseSuggestions: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    takeItems: LazyListScope.(selected: Segment, label: String) -> Unit = { _, _ -> },
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    val toast = LocalJamToast.current
    val haptics = rememberHaptics()

    var edge by rememberSaveable { mutableStateOf(Edge.START) }
    var zoom by rememberSaveable { mutableIntStateOf(DEFAULT_ZOOM) }
    var confirmReset by remember { mutableStateOf(false) }

    // An edge being dragged or nudged: the slices it started from, which one, and where it is now.
    var adjustBase by remember { mutableStateOf<List<Segment>?>(null) }
    var adjustIndex by remember { mutableIntStateOf(-1) }
    var adjusted by remember { mutableStateOf<List<Segment>?>(null) }
    var lastTenth by remember { mutableStateOf(0L) }
    var hitLimit by remember { mutableStateOf(false) }

    val shown = adjusted ?: slices
    val selIndex = if (adjusted != null) adjustIndex else slices.indexOf(selected)
    val sel = shown.getOrNull(selIndex)
    val edgeMs = sel?.let { if (edge == Edge.START) it.startMs else it.endMs }

    // The zoom's window follows the selected edge, moving only when the edge nears its sides
    // (or the zoom changes), so nudging doesn't reload the waveform each time.
    val spanMs = ZoomSpansMs[zoom]
    var window by remember { mutableStateOf<LongRange?>(null) }
    val adjusting = adjusted != null
    LaunchedEffect(edgeMs, spanMs, totalMs, adjusting) {
        if (edgeMs == null || adjusting) return@LaunchedEffect
        val w = window
        val margin = spanMs / 10
        val fits = w != null && w.last - w.first == spanMs.coerceAtMost(totalMs.coerceAtLeast(1L)) &&
            (edgeMs in (w.first + margin)..(w.last - margin) || w.first == 0L || w.last == totalMs)
        if (!fits || (w != null && edgeMs !in w)) window = windowAround(edgeMs, spanMs, totalMs)
    }
    val shownWindow = window ?: edgeMs?.let { windowAround(it, spanMs, totalMs) }
    val wave by produceState<ZoomWave>(ZoomWave.Loading, audioPath, shownWindow) {
        val w = shownWindow ?: return@produceState
        value = ZoomWave.Loading
        value = try {
            ZoomWave.Loaded(WaveformLoader.load(audioPath, w.first, w.last, WAVEFORM_COLUMNS))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't load the waveform of $audioPath at ${w.first}..${w.last}", e)
            ZoomWave.Failed
        }
    }

    fun beginAdjust(): Boolean {
        if (adjusted != null) return true
        val index = slices.indexOf(selected)
        if (index < 0) return false
        adjustBase = slices
        adjustIndex = index
        adjusted = slices
        val start = if (edge == Edge.START) slices[index].startMs else slices[index].endMs
        lastTenth = start / 100
        hitLimit = false
        return true
    }

    fun adjustTo(targetMs: Long) {
        val base = adjustBase ?: return
        val move = SliceEdits.moveEdge(base, adjustIndex, edge, targetMs, totalMs)
        adjusted = move.slices
        if (move.edgeMs / 100 != lastTenth) {
            lastTenth = move.edgeMs / 100
            haptics.tick()
        }
        if (move.limited && !hitLimit) {
            hitLimit = true
            haptics.reject()
        }
    }

    fun endAdjust() {
        val moved = adjusted
        val base = adjustBase
        val index = adjustIndex
        adjusted = null
        adjustBase = null
        if (moved != null && moved != base) onEdit(moved, moved[index])
    }

    fun nudge(direction: Int) {
        if (!beginAdjust()) return
        val current = adjusted?.getOrNull(adjustIndex) ?: return
        val from = if (edge == Edge.START) current.startMs else current.endMs
        adjustTo(from + direction * NUDGE_MS)
    }

    fun reject(message: String) {
        haptics.reject()
        toast.show(message)
    }

    fun split() {
        val at = playback.positionMs() ?: return reject("PUT THE PLAYHEAD IN A SLICE")
        val index = SliceEdits.indexAt(slices, at)
        val edit = SliceEdits.split(slices, at) ?: return reject("CAN'T SPLIT HERE")
        onEdit(edit.slices, edit.slices[edit.selected])
        toast.show("SPLIT ${sliceLabel(slices, index)}")
    }

    fun merge() {
        val index = slices.indexOf(selected)
        val edit = SliceEdits.merge(slices, index) ?: return reject("NOTHING AFTER IT TO MERGE")
        val a = sliceLabel(slices, index)
        val b = sliceLabel(slices, index + 1)
        val bothSongs = a.startsWith("SONG") && b.startsWith("SONG")
        onEdit(edit.slices, edit.slices[edit.selected])
        toast.show(if (bothSongs) "MERGED SONGS ${a.takeLast(2)} + ${b.takeLast(2)}" else "MERGED $a + $b")
    }

    fun add() {
        val at = playback.positionMs() ?: return reject("PUT THE PLAYHEAD IN A GAP")
        val before = SliceEdits.indexAt(slices, at)
        val added = SliceEdits.add(slices, at, totalMs) ?: return reject("CAN'T ADD A SONG HERE")
        val edit = added.edit
        onEdit(edit.slices, edit.slices[edit.selected])
        toast.show(
            when (added.kind) {
                SliceEdits.AddKind.PROMOTED -> "${sliceLabel(slices, before)} IS NOW A SONG"
                SliceEdits.AddKind.ADDED -> "ADDED ${sliceLabel(edit.slices, edit.selected)}"
            },
        )
    }

    fun delete() {
        val index = slices.indexOf(selected)
        val edit = SliceEdits.delete(slices, index) ?: return
        onEdit(edit.slices, edit.slices.getOrNull(edit.selected))
        toast.show("DELETED ${sliceLabel(slices, index)}")
    }

    SessionFrame(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        modifier = modifier,
        actions = {
            JamKey(
                onClick = onUndo,
                icon = AppIcons.Undo,
                contentDescription = "Undo",
                size = KeySize.S,
                enabled = canUndo,
                onLongClick = { toast.show("UNDO") },
                onLongClickLabel = "Show name",
            )
        },
    ) {
        item("timeline") {
            SessionTimeline(
                totalMs = totalMs,
                segments = shown,
                score = score,
                playingSegment = sel,
                playheadMs = playback.positionMs,
                playheadActive = playback.active,
                onTapTime = actions.onPlayFrom,
                onScrubStart = actions.onScrubStart,
                onScrub = actions.onScrub,
                onScrubEnd = actions.onScrubEnd,
                onScrubCancel = actions.onScrubCancel,
            )
        }

        item("selected") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = JamSpacing.s3)
                    .semantics(mergeDescendants = true) { heading() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(JamSpacing.s3),
            ) {
                if (sel == null) {
                    Text(
                        if (shown.isEmpty()) "NO SONGS" else "NOTHING SELECTED",
                        style = type.label,
                        color = colors.inkMuted,
                    )
                } else {
                    Text(sliceLabel(shown, selIndex), style = type.label, color = colors.ink)
                    Text(
                        "${formatTenths(sel.startMs)} – ${formatTenths(sel.endMs)}",
                        style = type.caption,
                        color = colors.inkMuted,
                        modifier = Modifier.weight(1f),
                    )
                    if (isTake(sel)) {
                        Text(
                            "T",
                            style = type.label,
                            color = colors.ink,
                            modifier = Modifier
                                .border(2.dp, colors.ink)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                // Read as "T" alone otherwise.
                                .semantics { contentDescription = "saved as a take" },
                        )
                    }
                }
            }
        }

        if (sel != null && shownWindow != null) {
            item("zoom") {
                EdgeZoom(
                    fromMs = shownWindow.first,
                    toMs = shownWindow.last,
                    wave = wave,
                    slices = shown,
                    edgeMs = edgeMs,
                    spokenEdge = "${if (edge == Edge.START) "Start" else "End"} of ${spokenSlice(shown, selIndex)}",
                    playheadMs = playback.positionMs,
                    playheadActive = playback.active,
                    onEdgeDragStart = { beginAdjust() },
                    onEdgeDrag = { adjustTo(it) },
                    onEdgeDragEnd = { endAdjust() },
                    onNudge = { direction ->
                        nudge(direction)
                        endAdjust()
                    },
                    onTapTime = actions.onPlayFrom,
                    onScrubStart = actions.onScrubStart,
                    onScrub = actions.onScrub,
                    onScrubEnd = actions.onScrubEnd,
                    onScrubCancel = actions.onScrubCancel,
                    modifier = Modifier.padding(top = JamSpacing.s2),
                )
            }

            item("edge") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = JamSpacing.s3),
                    verticalArrangement = Arrangement.spacedBy(JamSpacing.s2),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2),
                    ) {
                        JamKey(
                            onClick = { edge = Edge.START },
                            label = "START",
                            active = edge == Edge.START,
                            size = KeySize.M,
                        )
                        JamKey(
                            onClick = { edge = Edge.END },
                            label = "END",
                            active = edge == Edge.END,
                            size = KeySize.M,
                        )
                        Spacer(Modifier.weight(1f))
                        Readout(
                            value = edgeMs?.let(::formatTenths).orEmpty(),
                            style = type.readoutM,
                            spoken = edgeMs?.let { "Edge at ${formatTenths(it)}" },
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2),
                    ) {
                        StepKey(
                            icon = AppIcons.Minus,
                            contentDescription = "Move the edge 0.1 seconds earlier",
                            enabled = true,
                            onStep = { nudge(-1) },
                            onFinished = { endAdjust() },
                        )
                        StepKey(
                            icon = AppIcons.Add,
                            contentDescription = "Move the edge 0.1 seconds later",
                            enabled = true,
                            onStep = { nudge(1) },
                            onFinished = { endAdjust() },
                        )
                        Spacer(Modifier.weight(1f))
                        JamKey(
                            onClick = { zoom = (zoom + 1) % ZoomSpansMs.size },
                            label = "ZOOM ${zoomLegend(spanMs)}",
                            size = KeySize.Wide,
                            modifier = Modifier.width(128.dp),
                        )
                    }
                }
            }
        }

        item("play") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = JamSpacing.s4),
                horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2),
            ) {
                JamKey(
                    onClick = { edgeMs?.let { actions.onPlayFrom((it - EDGE_LEAD_IN_MS).coerceAtLeast(0L)) } },
                    label = "PLAY EDGE",
                    size = KeySize.Wide,
                    enabled = edgeMs != null,
                    modifier = Modifier.weight(1f),
                )
                JamKey(
                    onClick = { sel?.let { actions.onPlayFrom(it.startMs) } },
                    label = if (sel?.kind == SegmentKind.FRAGMENT) "PLAY BIT" else "PLAY SONG",
                    size = KeySize.Wide,
                    enabled = sel != null,
                    modifier = Modifier.weight(1f),
                )
                JamKey(
                    onClick = actions.onPause,
                    label = "PAUSE",
                    size = KeySize.Wide,
                    enabled = playback.active,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item("operations") {
            Operations(
                slices = slices,
                totalMs = totalMs,
                positionMs = playback.positionMs,
                canMergeSelected = SliceEdits.canMerge(slices, slices.indexOf(selected)),
                canDelete = selected != null && selected in slices,
                onSplit = { split() },
                onMerge = { merge() },
                onAdd = { add() },
                onDelete = { delete() },
            )
        }

        if (sel != null && adjusted == null) takeItems(sel, sliceLabel(shown, selIndex))

        item("reset") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = JamSpacing.s6)
                    .rule(colors.rule, top = true),
            ) {
                JamKey(
                    onClick = { confirmReset = true },
                    label = "USE SUGGESTIONS",
                    size = KeySize.Wide,
                    style = KeyStyle.Danger,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = JamSpacing.s4),
                )
                Text(
                    "Drops your edits; the songs go back to what the faders suggest.",
                    style = type.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = JamSpacing.s2),
                )
            }
        }
    }

    if (confirmReset) {
        JamDialog(
            title = "USE SUGGESTIONS?",
            body = "${title.substringBefore(" ·")} goes back to the suggested songs. Saved takes are kept.",
            confirmLabel = "Use suggestions",
            onConfirm = {
                confirmReset = false
                onUseSuggestions()
            },
            onDismiss = { confirmReset = false },
        )
    }
}

/**
 * SPLIT, MERGE, ADD and DELETE. Whether SPLIT and ADD apply depends on the playhead, which is
 * read here (in a leaf, through derived state) so playback only recomposes this row when one
 * of them turns on or off.
 */
@Composable
private fun Operations(
    slices: List<Segment>,
    totalMs: Long,
    positionMs: () -> Long?,
    canMergeSelected: Boolean,
    canDelete: Boolean,
    onSplit: () -> Unit,
    onMerge: () -> Unit,
    onAdd: () -> Unit,
    onDelete: () -> Unit,
) {
    val canSplit by remember(slices, positionMs) {
        derivedStateOf { positionMs()?.let { SliceEdits.canSplit(slices, it) } ?: false }
    }
    val canAdd by remember(slices, positionMs, totalMs) {
        derivedStateOf { positionMs()?.let { SliceEdits.add(slices, it, totalMs) != null } ?: false }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = JamSpacing.s2),
        horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2),
    ) {
        JamKey(onClick = onSplit, label = "SPLIT", size = KeySize.Wide, enabled = canSplit, modifier = Modifier.weight(1f))
        JamKey(onClick = onMerge, label = "MERGE", size = KeySize.Wide, enabled = canMergeSelected, modifier = Modifier.weight(1f))
        JamKey(onClick = onAdd, label = "ADD", size = KeySize.Wide, enabled = canAdd, modifier = Modifier.weight(1f))
        JamKey(
            onClick = onDelete,
            label = "DELETE",
            size = KeySize.Wide,
            style = KeyStyle.Danger,
            enabled = canDelete,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun zoomLegend(spanMs: Long): String =
    if (spanMs >= 60_000) "${spanMs / 60_000} MIN" else "${spanMs / 1000} S"

/** Up to this many matching song names are offered under the name field. */
private const val MAX_NAME_SUGGESTIONS = 4

/** The song names offered for [typed]: those containing it (ignoring case), not itself, starts first. */
internal fun nameSuggestions(songNames: List<String>, typed: String): List<String> {
    val query = typed.trim()
    if (query.isEmpty()) return emptyList()
    return songNames
        .filter { it.contains(query, ignoreCase = true) && !it.equals(query, ignoreCase = true) }
        .sortedWith(compareBy({ !it.startsWith(query, ignoreCase = true) }, { it.lowercase(Locale.ROOT) }))
        .take(MAX_NAME_SUGGESTIONS)
}

/**
 * NAME and SAVE AS TAKE for the selected slice ([label], e.g. `SONG 02`). The name starts empty
 * for each slice; [songNames] are the songs saved so far, offered as the name is typed.
 */
@Composable
internal fun TakePanel(
    label: String,
    sliceKey: Any,
    songNames: List<String>,
    saving: Boolean,
    onSave: (name: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = JamTheme.colors
    val type = JamTheme.type
    var name by rememberSaveable(sliceKey) { mutableStateOf("") }
    val suggestions = remember(songNames, name) { nameSuggestions(songNames, name) }
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = JamSpacing.s6)
            .rule(colors.rule, top = true)
            .padding(top = JamSpacing.s4),
        verticalArrangement = Arrangement.spacedBy(JamSpacing.s2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(JamSpacing.s3)) {
            Text("NAME", style = type.label, color = colors.ink)
            BasicTextField(
                value = name,
                onValueChange = { name = it.take(80) },
                singleLine = true,
                textStyle = type.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.signal),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                modifier = Modifier
                    .weight(1f)
                    .border(JamSpacing.edgeStroke, colors.edge)
                    .padding(horizontal = JamSpacing.s3, vertical = JamSpacing.s3)
                    .semantics { contentDescription = "Song name for $label" },
                decorationBox = { field ->
                    if (name.isEmpty()) Text(TakeStore.UNTITLED, style = type.body, color = colors.inkMuted)
                    field()
                },
            )
        }
        if (suggestions.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(JamSpacing.s2),
            ) {
                for (suggestion in suggestions) {
                    Text(
                        suggestion,
                        style = type.caption,
                        color = colors.ink,
                        modifier = Modifier
                            .clickable(onClickLabel = "Use this name") { name = suggestion }
                            .border(JamSpacing.edgeStroke, colors.rule)
                            .padding(horizontal = JamSpacing.s3, vertical = JamSpacing.s3),
                    )
                }
            }
        }
        JamKey(
            onClick = { onSave(name) },
            label = if (saving) "SAVING…" else "SAVE AS TAKE",
            size = KeySize.Wide,
            style = KeyStyle.Signal,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Saves $label as its own audio file, a take of that song.",
            style = type.caption,
            color = colors.inkMuted,
        )
    }
}
