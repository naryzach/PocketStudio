@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.studio

import android.content.ActivityNotFoundException
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.Peaks
import com.naryzach.pocketstudio.data.Snap
import com.naryzach.pocketstudio.data.SongLogic
import com.naryzach.pocketstudio.data.db.SongClipEntity
import com.naryzach.pocketstudio.data.db.SongTrackEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.ui.components.EmptyState
import com.naryzach.pocketstudio.ui.components.formatClock
import com.naryzach.pocketstudio.ui.components.formatClockTenths
import com.naryzach.pocketstudio.ui.containerViewModel
import com.naryzach.pocketstudio.ui.rememberContainer
import kotlin.math.roundToInt

private val LANE_H = 64.dp
private val HEADER_W = 96.dp
private val RULER_H = 28.dp

/** The colors layers are drawn in: all dark enough to carry white text, and none of them the red of recording. */
private val LayerColors = listOf(
    Color(0xFF1F6F6B), Color(0xFFB4532A), Color(0xFF6B4FBB), Color(0xFFB5446E), Color(0xFF2F6FB0), Color(0xFF6F7A2A),
)

private val LayerNames = listOf("Vocals", "Guitar", "Bass", "Keys", "Drums", "Other")

/**
 * The song builder: layers (Vocals, Guitar, ...) as lanes along a timeline. Takes are put on a layer at a moment of the song, moved by
 * pressing and dragging them, trimmed, cut and repeated, and the whole arrangement plays from the line. It lays out the same in portrait
 * and in landscape.
 */
@Composable
fun SongBuilder(ideaId: String, snackbar: SnackbarHostState, modifier: Modifier = Modifier) {
    val container = rememberContainer()
    val vm = containerViewModel<SongViewModel>(key = "song-$ideaId") { SongViewModel(it, ideaId) }
    val idea by vm.idea.collectAsStateWithLifecycle()
    val takes by vm.takes.collectAsStateWithLifecycle()
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val clips by vm.clips.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val rendering by vm.rendering.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val undo by vm.undoAction.collectAsStateWithLifecycle()
    val cursor by vm.cursorMs.collectAsStateWithLifecycle()
    val selectedClipId by vm.selectedClip.collectAsStateWithLifecycle()
    val selectedTrackId by vm.selectedTrack.collectAsStateWithLifecycle()
    val snap by vm.snap.collectAsStateWithLifecycle()
    val dpPerSec by vm.dpPerSec.collectAsStateWithLifecycle()
    val extraLengthMs by vm.extraLengthMs.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val bpm = (idea?.bpm ?: 0).takeIf { it > 0 } ?: settings.bpm

    DisposableEffect(ideaId) { onDispose { vm.stopPlayback() } }
    LaunchedEffect(message) {
        val msg = message ?: return@LaunchedEffect
        val action = undo
        try {
            val res = snackbar.showSnackbar(
                message = msg,
                actionLabel = if (action != null) "Undo" else null,
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed && action != null) {
                vm.runUndo(action)
            }
        } finally {
            vm.consumeMessage()
        }
    }

    val takeById = remember(takes) { takes.associateBy { it.id } }
    val durations = remember(takes) { takes.associate { it.id to it.durationMs } }
    val lengthMs = remember(clips, durations) { SongLogic.lengthMs(clips, durations) }
    val loaded = player.takeId == vm.songId
    val playing = loaded && player.playing
    val posMs = if (loaded && (player.playing || player.positionMs > 0)) player.positionMs else cursor
    val selectedClip = clips.firstOrNull { it.id == selectedClipId }
    var addingTo by remember { mutableStateOf<SongTrackEntity?>(null) }
    var addingLayer by remember { mutableStateOf(false) }
    var editingTrack by remember { mutableStateOf<SongTrackEntity?>(null) }
    var insertingSilence by remember { mutableStateOf(false) }
    var showBars by rememberSaveable { mutableStateOf(true) }
    var snapMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }

    fun share(e: com.naryzach.pocketstudio.data.Exported) {
        try { context.startActivity(vm.shareIntent(e)) } catch (_: ActivityNotFoundException) { }
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // the timeline is drawn in a different place when the phone is sideways, so where it is scrolled to is kept up here to survive the turn
    val timelineH = rememberScrollState()
    val timelineV = rememberScrollState()
    // ---- transport
    val transport: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.seek(0L) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.SkipPrevious, "Rewind to start", modifier = Modifier.size(20.dp))
            }
            FilledIconButton(onClick = vm::play, enabled = !rendering && clips.isNotEmpty(), modifier = Modifier.size(34.dp)) {
                if (rendering) CircularProgressIndicator(Modifier.padding(6.dp), strokeWidth = 2.dp)
                else Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause the song" else "Play the song", modifier = Modifier.size(20.dp))
            }
            Surface(
                onClick = { showBars = !showBars },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        if (showBars) Icons.Filled.MusicNote else Icons.Filled.AccessTime,
                        contentDescription = if (showBars) "Switch to minutes/seconds" else "Switch to bars/beats",
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        if (showBars) "${SongLogic.formatBarBeat(posMs, bpm)} / ${SongLogic.formatTotalBars(lengthMs, bpm).replace(" bars", "b").replace(" bar", "b")}"
                        else "${formatClock(posMs)} / ${formatClock(lengthMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            IconButton(onClick = { vm.setZoom(dpPerSec / 1.4f) }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.ZoomOut, "Zoom out", modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = { vm.setZoom(dpPerSec * 1.4f) }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.ZoomIn, "Zoom in", modifier = Modifier.size(19.dp))
            }
            Box {
                Surface(
                    onClick = { snapMenu = true },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        "Snap: ${if (snap == Snap.SEGMENT) "End" else snap.label}",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                    )
                }
                DropdownMenu(expanded = snapMenu, onDismissRequest = { snapMenu = false }) {
                    Snap.entries.forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { snapMenu = false; vm.snap.value = s }) }
                }
            }
            Box {
                IconButton(onClick = { moreMenu = true }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.MoreVert, "Song options", modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (showBars) "Show time (minutes)" else "Show time (bars & beats)") },
                        leadingIcon = { Icon(if (showBars) Icons.Filled.AccessTime else Icons.Filled.MusicNote, null) },
                        onClick = { moreMenu = false; showBars = !showBars },
                    )
                    DropdownMenuItem(text = { Text("Add a layer") }, onClick = { moreMenu = false; addingLayer = true })
                    if (takes.isNotEmpty()) DropdownMenuItem(text = { Text("Add a layer for each take") }, onClick = { moreMenu = false; vm.startFromTakes() })
                    DropdownMenuItem(text = { Text("Insert silent break at line...") }, onClick = { moreMenu = false; insertingSilence = true })
                    DropdownMenuItem(text = { Text("Extend timeline (+32 bars)") }, onClick = { moreMenu = false; vm.extendTimeline(SongLogic.barMs(bpm).toLong() * 32) })
                    if (clips.isNotEmpty()) {
                        DropdownMenuItem(text = { Text("Save the song as a take") }, onClick = { moreMenu = false; vm.saveAsTake() })
                        DropdownMenuItem(text = { Text("Share as M4A") }, onClick = { moreMenu = false; vm.export(true, ::share) })
                        DropdownMenuItem(text = { Text("Share as WAV") }, onClick = { moreMenu = false; vm.export(false, ::share) })
                    }
                }
            }
        }
        busy?.let {
            Text(it, style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

    }
        val timeline: @Composable (Modifier) -> Unit = { m ->
        Timeline(
            modifier = m, hs = timelineH, vs = timelineV,
            tracks = tracks, clips = clips, durations = durations, takeById = takeById, bpm = bpm, dpPerSec = dpPerSec, lengthMs = lengthMs, extraLengthMs = extraLengthMs, posMs = posMs, playing = playing,
            selectedClipId = selectedClipId, selectedTrackId = selectedTrackId, snap = snap, showBars = showBars,
            onSeek = { vm.seek(it) },
            onSelectClip = { clip -> vm.selectedClip.value = clip.id; vm.selectedTrack.value = clip.trackId },
            onSelectTrack = { vm.selectedTrack.value = it.id },
            onMoveClip = { clip, toStartMs, trackId -> vm.moveClip(clip.id, toStartMs, trackId) },
            onAddClip = { addingTo = it },
            onToggleMute = { t -> vm.setTrackMix(t, t.volume, !t.muted) },
            onTrackOptions = { editingTrack = it },
            onAddLayer = { addingLayer = true },
        )
        }
        val panel: @Composable () -> Unit = {
        if (selectedClip != null) {
            val take = takeById[selectedClip.takeId]
            if (take != null) {
                ClipPanel(
                    clip = selectedClip, allClips = clips, durations = durations, take = take, trackName = tracks.firstOrNull { it.id == selectedClip.trackId }?.name.orEmpty(),
                    bpm = bpm, cursor = posMs,
                    onChange = vm::setClip, onSplit = { vm.splitAtCursor(selectedClip.id, posMs) },
                    onFuse = { partner -> vm.fuseClips(selectedClip.id, partner.id) },
                    onInsertSilence = { insertingSilence = true },
                    onDuplicate = { vm.duplicateClip(selectedClip.id) },
                    onDelete = { vm.deleteClip(selectedClip.id) }, onClose = { vm.selectedClip.value = null },
                    side = landscape,
                )
            }
        }
        }

    Column(modifier.fillMaxSize().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (tracks.isEmpty()) {
            transport()
            EmptyState(
                "Build your song",
                if (takes.isEmpty()) "Record a few takes first, then lay them out here: vocals, guitar, piano, each on its own layer, placed where they belong in the song."
                else "Make a layer for each of your takes to start from, or add layers yourself (Vocals, Guitar...) and place takes on them at the right moments.",
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (takes.isNotEmpty()) Button(onClick = vm::startFromTakes) { Text("Start from my takes") }
                        OutlinedButton(onClick = { addingLayer = true }) { Text("Add a layer") }
                    }
                },
            )
        } else if (landscape) {
            // sideways there is little height: the clip's panel goes beside the timeline, all the way down, instead of under it
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    transport()
                    timeline(Modifier.weight(1f))
                }
                panel()
            }
        } else {
            transport()
            timeline(Modifier.weight(1f))
            panel()
        }
    }

    addingTo?.let { track ->
        AddClipDialog(
            track.name, takes,
            onPick = { take ->
                addingTo = null
                val snapPoints = if (snap == Snap.SEGMENT) SongLogic.segmentEndPoints(clips, durations) else emptyList()
                val at = SongLogic.snap(posMs, bpm, snap, snapPoints)
                vm.addClip(track, take, at)
            },
            onDismiss = { addingTo = null }
        )
    }
    if (addingLayer) {
        AddLayerDialog(onAdd = { name -> addingLayer = false; vm.addTrack(name) }, onDismiss = { addingLayer = false })
    }
    if (insertingSilence) {
        InsertSilenceDialog(
            bpm = bpm,
            posMs = posMs,
            onInsert = { durMs ->
                insertingSilence = false
                vm.insertSilence(posMs, durMs)
            },
            onDismiss = { insertingSilence = false },
        )
    }
    editingTrack?.let { track ->
        LayerDialog(
            track,
            onSave = { name, volume -> editingTrack = null; if (name != track.name) vm.renameTrack(track, name); if (volume != track.volume) vm.setTrackMix(track, volume, track.muted) },
            onDelete = { editingTrack = null; vm.deleteTrack(track) },
            onDismiss = { editingTrack = null },
        )
    }
}

// ---- the timeline ---------------------------------------------------------------------------------------------------

@Composable
private fun Timeline(
    modifier: Modifier,
    hs: ScrollState,
    vs: ScrollState,
    tracks: List<SongTrackEntity>,
    clips: List<SongClipEntity>,
    durations: Map<String, Long>,
    takeById: Map<String, TakeEntity>,
    bpm: Int,
    dpPerSec: Float,
    lengthMs: Long,
    extraLengthMs: Long,
    posMs: Long,
    playing: Boolean,
    selectedClipId: String?,
    selectedTrackId: String?,
    snap: Snap,
    showBars: Boolean,
    onSeek: (Long) -> Unit,
    onSelectClip: (SongClipEntity) -> Unit,
    onSelectTrack: (SongTrackEntity) -> Unit,
    onMoveClip: (SongClipEntity, Long, String) -> Unit,
    onAddClip: (SongTrackEntity) -> Unit,
    onToggleMute: (SongTrackEntity) -> Unit,
    onTrackOptions: (SongTrackEntity) -> Unit,
    onAddLayer: () -> Unit,
) {
    val density = LocalDensity.current
    val pxPerMs = with(density) { dpPerSec.dp.toPx() } / 1000f
    val playheadColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val segmentEnds = remember(clips, durations) { SongLogic.segmentEndPoints(clips, durations) }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val viewport = maxWidth - HEADER_W
        val barMs = SongLogic.barMs(bpm).toLong()
        val minBarsMs = barMs * 64
        val furthestMs = maxOf(lengthMs, posMs, extraLengthMs)
        val totalTimelineMs = maxOf(minBarsMs, furthestMs + barMs * 16)
        // Compose cannot lay anything out wider than about 262,000 px, so a very long song at full zoom is stopped short of that instead of crashing
        val widestDp = (240_000f / density.density).dp
        val contentWidth = maxOf(viewport, minOf(((totalTimelineMs / 1000f) * dpPerSec).dp, widestDp))
        val viewportPx = with(density) { viewport.toPx() }
        val headerPx = with(density) { HEADER_W.toPx() }

        // follow the playhead while it plays, so it never runs off the edge
        LaunchedEffect(posMs, playing) {
            if (!playing) return@LaunchedEffect
            val x = posMs * pxPerMs
            if (x < hs.value || x > hs.value + viewportPx * 0.85f) hs.animateScrollTo((x - viewportPx * 0.15f).toInt().coerceAtLeast(0))
        }

        Column(Modifier.fillMaxSize()) {
            // the ruler: bars and beats (or min/sec); tap or scrub to put the line there
            Row(Modifier.fillMaxWidth().height(RULER_H)) {
                Box(Modifier.width(HEADER_W).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerHigh))
                Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hs)) {
                    Ruler(
                        widthDp = contentWidth, pxPerMs = pxPerMs, bpm = bpm, snap = snap,
                        showBars = showBars, segmentEnds = segmentEnds, posMs = posMs,
                        playheadColor = playheadColor, gridColor = gridColor,
                        onSeek = { ms ->
                            val snapped = SongLogic.snap(ms, bpm, snap, segmentEnds)
                            onSeek(snapped)
                        },
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize().verticalScroll(vs)) {
                    Row {
                        Column(Modifier.width(HEADER_W)) {
                            tracks.forEach { t ->
                                LaneHeader(t, t.id == selectedTrackId, onSelect = { onSelectTrack(t) }, onAdd = { onAddClip(t) }, onMute = { onToggleMute(t) }, onOptions = { onTrackOptions(t) })
                            }
                            TextButton(onClick = onAddLayer, modifier = Modifier.width(HEADER_W)) {
                                Icon(Icons.Filled.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Layer", maxLines = 1)
                            }
                        }
                        Box(Modifier.weight(1f).horizontalScroll(hs)) {
                            Box(Modifier.width(contentWidth)) {
                                Column {
                                    tracks.forEachIndexed { index, track ->
                                        Lane(
                                            track = track, clips = clips.filter { it.trackId == track.id }, takeById = takeById, widthDp = contentWidth, pxPerMs = pxPerMs,
                                            bpm = bpm, gridColor = gridColor, selected = track.id == selectedTrackId, selectedClipId = selectedClipId,
                                            showBars = showBars,
                                            onTapEmpty = { ms ->
                                                onSelectTrack(track)
                                                val snapped = SongLogic.snap(ms, bpm, snap, segmentEnds)
                                                onSeek(snapped)
                                            },
                                            onSelectClip = onSelectClip,
                                            onMoveClip = { clip, deltaMs, laneDelta ->
                                                val from = tracks.indexOfFirst { it.id == clip.trackId }
                                                val to = (from + laneDelta).coerceIn(0, tracks.lastIndex)
                                                val targetMs = (clip.startMs + deltaMs).coerceAtLeast(0)
                                                val otherEnds = if (snap == Snap.SEGMENT) SongLogic.segmentEndPoints(clips, durations, clip.id) else emptyList()
                                                val thresholdMs = maxOf((36f / (dpPerSec / 1000f)).toLong(), SongLogic.beatMs(bpm).toLong())
                                                val snapped = SongLogic.snap(targetMs, bpm, snap, otherEnds, thresholdMs)
                                                onMoveClip(clip, snapped, tracks[to].id)
                                            },
                                        )
                                    }
                                    Spacer(Modifier.height(LANE_H / 2))
                                }
                                // the line
                                Canvas(Modifier.matchParentSize()) {
                                    val x = posMs * pxPerMs
                                    drawLine(playheadColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Ruler(
    widthDp: androidx.compose.ui.unit.Dp,
    pxPerMs: Float,
    bpm: Int,
    snap: Snap,
    showBars: Boolean,
    segmentEnds: List<Long>,
    posMs: Long,
    playheadColor: Color,
    gridColor: Color,
    onSeek: (Long) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val seekUpdated by rememberUpdatedState(onSeek)
    Box(
        Modifier
            .width(widthDp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .pointerInput(pxPerMs, bpm, snap, segmentEnds) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val initialMs = (down.position.x / pxPerMs).toLong().coerceAtLeast(0)
                    seekUpdated(initialMs)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        val currentMs = (change.position.x / pxPerMs).toLong().coerceAtLeast(0)
                        seekUpdated(currentMs)
                    }
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            if (showBars) {
                val barPx = (SongLogic.barMs(bpm) * pxPerMs).toFloat()
                val beatPx = barPx / 4f
                val minLabel = 40.dp.toPx()
                val every = listOf(1, 2, 4, 8, 16, 32, 64, 128, 256).firstOrNull { it * barPx >= minLabel } ?: 256
                var bar = 0
                while (bar * barPx < size.width) {
                    val x = bar * barPx
                    drawLine(gridColor, Offset(x, size.height * 0.45f), Offset(x, size.height), 1.dp.toPx())
                    if (bar % every == 0) {
                        val label = measurer.measure("${bar + 1}", TextStyle(fontSize = 11.sp, color = labelColor))
                        drawText(label, topLeft = Offset(x + 3.dp.toPx(), 2.dp.toPx()))
                    }
                    if (beatPx >= 12.dp.toPx()) for (b in 1..3) {
                        val bx = x + b * beatPx
                        drawLine(gridColor, Offset(bx, size.height * 0.75f), Offset(bx, size.height), 1.dp.toPx())
                    }
                    bar++
                }
            } else {
                val minLabelPx = 42.dp.toPx()
                val timeStepsMs = listOf(
                    1_000L, 2_000L, 5_000L, 10_000L, 15_000L, 30_000L,
                    60_000L, 120_000L, 300_000L, 600_000L, 1_800_000L, 3_600_000L
                )
                val stepMs = timeStepsMs.firstOrNull { it * pxPerMs >= minLabelPx } ?: 60_000L
                val subDivisions = when {
                    stepMs % 5L == 0L -> 5
                    stepMs % 4L == 0L -> 4
                    stepMs % 2L == 0L -> 2
                    else -> 2
                }
                val subStepMs = stepMs / subDivisions
                val subStepPx = subStepMs * pxPerMs
                var tMs = 0L
                while (tMs * pxPerMs < size.width) {
                    val x = tMs * pxPerMs
                    drawLine(gridColor, Offset(x, size.height * 0.45f), Offset(x, size.height), 1.dp.toPx())
                    val label = measurer.measure(formatClock(tMs), TextStyle(fontSize = 11.sp, color = labelColor))
                    drawText(label, topLeft = Offset(x + 3.dp.toPx(), 2.dp.toPx()))
                    if (subStepPx >= 8.dp.toPx()) {
                        var sub = subStepMs
                        while (sub < stepMs) {
                            val sx = x + sub * pxPerMs
                            if (sx < size.width) {
                                drawLine(gridColor, Offset(sx, size.height * 0.75f), Offset(sx, size.height), 1.dp.toPx())
                            }
                            sub += subStepMs
                        }
                    }
                    tMs += stepMs
                }
            }
            val x = posMs * pxPerMs
            drawLine(playheadColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            val handleW = 14.dp.toPx()
            val handleH = 10.dp.toPx()
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(x - handleW / 2f, 0f)
                lineTo(x + handleW / 2f, 0f)
                lineTo(x + handleW / 2f, handleH * 0.5f)
                lineTo(x, handleH)
                lineTo(x - handleW / 2f, handleH * 0.5f)
                close()
            }
            drawPath(path, playheadColor)
        }
    }
}

@Composable
private fun LaneHeader(
    track: SongTrackEntity, selected: Boolean, onSelect: () -> Unit, onAdd: () -> Unit, onMute: () -> Unit, onOptions: () -> Unit,
) {
    val color = LayerColors[track.colorIndex.mod(LayerColors.size)]
    Row(
        Modifier.fillMaxWidth().height(LANE_H)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onSelect),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(color))
        Column(Modifier.weight(1f).padding(start = 6.dp, top = 4.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                track.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(onClick = onOptions), color = if (track.muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Row {
                IconButton(onClick = onMute, modifier = Modifier.size(32.dp)) {
                    Icon(if (track.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, if (track.muted) "Unmute ${track.name}" else "Mute ${track.name}", Modifier.size(18.dp))
                }
                IconButton(onClick = onAdd, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Add, "Put a take on ${track.name}", Modifier.size(18.dp)) }
            }
        }
    }
}

@Composable
private fun Lane(
    track: SongTrackEntity,
    clips: List<SongClipEntity>,
    takeById: Map<String, TakeEntity>,
    widthDp: androidx.compose.ui.unit.Dp,
    pxPerMs: Float,
    bpm: Int,
    gridColor: Color,
    selected: Boolean,
    selectedClipId: String?,
    showBars: Boolean,
    onTapEmpty: (Long) -> Unit,
    onSelectClip: (SongClipEntity) -> Unit,
    onMoveClip: (SongClipEntity, Long, Int) -> Unit,
) {
    val color = LayerColors[track.colorIndex.mod(LayerColors.size)]
    val tapEmpty by rememberUpdatedState(onTapEmpty)
    Box(
        Modifier.width(widthDp).height(LANE_H)
            .background(if (selected) color.copy(alpha = 0.10f) else Color.Transparent)
            .pointerInput(pxPerMs) { detectTapGestures { off -> tapEmpty((off.x / pxPerMs).toLong()) } },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val stepPx = if (showBars) {
                (SongLogic.barMs(bpm) * pxPerMs).toFloat()
            } else {
                val minLabelPx = 42.dp.toPx()
                val timeStepsMs = listOf(
                    1_000L, 2_000L, 5_000L, 10_000L, 15_000L, 30_000L,
                    60_000L, 120_000L, 300_000L, 600_000L, 1_800_000L, 3_600_000L
                )
                val stepMs = timeStepsMs.firstOrNull { it * pxPerMs >= minLabelPx } ?: 60_000L
                (stepMs * pxPerMs).toFloat()
            }
            var x = 0f
            while (x < size.width) {
                drawLine(gridColor.copy(alpha = 0.5f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                x += stepPx
            }
            drawLine(gridColor, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx())
        }
        clips.forEach { clip ->
            ClipBlock(
                clip = clip, take = takeById[clip.takeId], color = if (track.muted) color.copy(alpha = 0.35f) else color, pxPerMs = pxPerMs,
                selected = clip.id == selectedClipId, onSelect = { onSelectClip(clip) }, onDrop = { dx, lanes -> onMoveClip(clip, dx, lanes) },
            )
        }
    }
}

/** A take on a layer: drawn with its waveform, selected by a tap, moved by pressing and dragging it (sideways in time, up or down to another layer). */
@Composable
private fun ClipBlock(
    clip: SongClipEntity, take: TakeEntity?, color: Color, pxPerMs: Float, selected: Boolean, onSelect: () -> Unit, onDrop: (deltaMs: Long, laneDelta: Int) -> Unit,
) {
    val density = LocalDensity.current
    val laneHpx = with(density) { LANE_H.toPx() }
    val duration = take?.durationMs ?: 1000L
    val lengthMs = SongLogic.playedMs(clip, duration)
    val widthPx = (lengthMs * pxPerMs).coerceAtLeast(with(density) { 10.dp.toPx() })
    val peaks = remember(take?.peaks) { take?.let { Peaks.heights(it.peaks) } ?: FloatArray(0) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val drop by rememberUpdatedState(onDrop)
    val select by rememberUpdatedState(onSelect)
    val baseX = clip.startMs * pxPerMs
    val pad = with(density) { 4.dp.roundToPx() }

    Box(
        Modifier
            .offset { IntOffset((baseX + dragX).roundToInt(), pad + dragY.roundToInt()) }
            .size(with(density) { widthPx.toDp() }, LANE_H - 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = if (dragging) 0.95f else 0.82f))
            .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(8.dp)) else Modifier)
            .clickable { select() }
            .pointerInput(clip.id, pxPerMs) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { dragging = true; select() },
                    onDrag = { change, delta -> change.consume(); dragX += delta.x; dragY += delta.y },
                    onDragEnd = {
                        val dx = dragX; val dy = dragY
                        dragging = false; dragX = 0f; dragY = 0f
                        drop((dx / pxPerMs).toLong(), (dy / laneHpx).roundToInt())
                    },
                    onDragCancel = { dragging = false; dragX = 0f; dragY = 0f },
                )
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            if (peaks.isNotEmpty() && take != null && take.durationMs > 0) {
                val from = clip.srcStartMs.toFloat() / take.durationMs
                val to = SongLogic.srcEnd(clip, take.durationMs).toFloat() / take.durationMs
                val step = 3.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    val f = from + (to - from) * (x / size.width)
                    val h = peaks[(f * peaks.size).toInt().coerceIn(0, peaks.size - 1)].coerceIn(0.04f, 1f) * size.height * 0.8f
                    drawLine(Color.White.copy(alpha = 0.55f), Offset(x, (size.height - h) / 2 + 6.dp.toPx()), Offset(x, (size.height + h) / 2 + 6.dp.toPx()), 1.5.dp.toPx())
                    x += step
                }
            }
        }
        Text(
            take?.label ?: "(missing)", color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// ---- the panel for the selected clip ---------------------------------------------------------------------------------

@Composable
private fun ClipPanel(
    clip: SongClipEntity,
    allClips: List<SongClipEntity>,
    durations: Map<String, Long>,
    take: TakeEntity,
    trackName: String,
    bpm: Int,
    cursor: Long,
    onChange: (SongClipEntity) -> Unit,
    onSplit: () -> Unit,
    onFuse: (SongClipEntity) -> Unit,
    onInsertSilence: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    side: Boolean = false,
) {
    var volume by remember(clip.id, clip.volume) { mutableFloatStateOf(clip.volume) }
    var from by remember(clip.id, clip.srcStartMs) { mutableFloatStateOf(clip.srcStartMs.toFloat()) }
    var to by remember(clip.id, clip.srcEndMs) { mutableFloatStateOf(SongLogic.srcEnd(clip, take.durationMs).toFloat()) }
    val beat = SongLogic.beatMs(bpm).toLong()
    val bar = SongLogic.barMs(bpm).toLong()
    val fusePartner = remember(clip, allClips, durations) {
        SongLogic.findFusePartner(clip, allClips, durations)
    }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = if (side) Modifier.width(330.dp).fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = 210.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(take.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (fusePartner != null) {
                    TextButton(
                        onClick = { onFuse(fusePartner) },
                        modifier = Modifier.height(30.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.CallMerge, contentDescription = "Fuse split segments", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Fuse", fontSize = 12.sp, maxLines = 1)
                    }
                }
                IconButton(onClick = onSplit, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.ContentCut, "Cut the clip at the line", Modifier.size(18.dp)) }
                IconButton(onClick = onInsertSilence, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.SpaceBar, "Insert silent break at the line", Modifier.size(18.dp)) }
                IconButton(onClick = onDuplicate, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.ContentCopy, "Repeat the clip after itself", Modifier.size(18.dp)) }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Delete, "Remove the clip from the song", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) }
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Close, "Close", Modifier.size(18.dp)) }
            }
            Text(
                "on $trackName · starts ${formatClockTenths(clip.startMs)} · plays ${formatClockTenths(SongLogic.playedMs(clip, take.durationMs))}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Text("Move", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 4.dp))
                TextButton(onClick = { onChange(clip.copy(startMs = (clip.startMs - bar).coerceAtLeast(0))) }, modifier = Modifier.height(28.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("-bar", fontSize = 12.sp, maxLines = 1) }
                TextButton(onClick = { onChange(clip.copy(startMs = (clip.startMs - beat).coerceAtLeast(0))) }, modifier = Modifier.height(28.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("-beat", fontSize = 12.sp, maxLines = 1) }
                TextButton(onClick = { onChange(clip.copy(startMs = clip.startMs + beat)) }, modifier = Modifier.height(28.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("+beat", fontSize = 12.sp, maxLines = 1) }
                TextButton(onClick = { onChange(clip.copy(startMs = clip.startMs + bar)) }, modifier = Modifier.height(28.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("+bar", fontSize = 12.sp, maxLines = 1) }
                TextButton(onClick = { onChange(clip.copy(startMs = cursor)) }, modifier = Modifier.height(28.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("To the line", fontSize = 12.sp, maxLines = 1) }
                TextButton(
                    onClick = {
                        val target = SongLogic.findTargetSegmentEnd(clip, allClips, durations)
                        if (target != null) onChange(clip.copy(startMs = target))
                    },
                    modifier = Modifier.height(28.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text("Snap to end", fontSize = 12.sp, maxLines = 1)
                }
            }
            PanelSlider("Starts at", formatClockTenths(from.toLong()), from, 0f..take.durationMs.toFloat(), { from = it }) {
                onChange(SongLogic.trimStart(clip, from.toLong(), take.durationMs))
            }
            PanelSlider("Ends at", formatClockTenths(to.toLong()), to, 0f..take.durationMs.toFloat(), { to = it }) {
                onChange(SongLogic.trimEnd(clip, to.toLong(), take.durationMs))
            }
            PanelSlider("Level", "${(volume * 100).roundToInt()}%", volume, 0f..1.5f, { volume = it }) { onChange(clip.copy(volume = volume)) }
        }
    }
}

@Composable
private fun PanelSlider(label: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, onFinish: () -> Unit) {
    Row(modifier = Modifier.height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(68.dp))
        Slider(value = current.coerceIn(range.start, range.endInclusive), onValueChange = onChange, onValueChangeFinished = onFinish, valueRange = range, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(56.dp))
    }
}

// ---- dialogs ----------------------------------------------------------------------------------------------------

@Composable
private fun AddClipDialog(layer: String, takes: List<TakeEntity>, onPick: (TakeEntity) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Put on $layer") },
        text = {
            if (takes.isEmpty()) Text("This session has no takes yet. Record one and it will show up here.")
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                takes.sortedBy { it.createdAt }.forEach { t ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatClock(t.durationMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("It goes where the line is.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddLayerDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New layer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LayerNames.forEach { n -> FilterChip(selected = name == n, onClick = { name = n }, label = { Text(n) }) }
                }
                OutlinedTextField(value = name, onValueChange = { name = it.take(24) }, label = { Text("Name") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(name) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LayerDialog(track: SongTrackEntity, onSave: (String, Float) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember(track.id) { mutableStateOf(track.name) }
    var volume by remember(track.id) { mutableFloatStateOf(track.volume) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Layer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(24) }, label = { Text("Name") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Level", Modifier.width(56.dp), style = MaterialTheme.typography.labelLarge)
                    Slider(value = volume, onValueChange = { volume = it }, valueRange = 0f..1.5f, modifier = Modifier.weight(1f))
                    Text("${(volume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                }
                if (!confirmDelete) TextButton(onClick = { confirmDelete = true }) { Text("Delete this layer", color = MaterialTheme.colorScheme.error) }
                else Text(
                    "This takes the layer and its clips off the song. The takes themselves stay. Tap Delete again to confirm.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (confirmDelete) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim().ifEmpty { track.name }, volume) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun InsertSilenceDialog(
    bpm: Int,
    posMs: Long,
    onInsert: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val barMs = SongLogic.barMs(bpm).toLong()
    val barOptions = listOf(
        "1 bar" to barMs,
        "2 bars" to barMs * 2,
        "4 bars" to barMs * 4,
        "8 bars" to barMs * 8,
        "16 bars" to barMs * 16,
    )
    val timeOptions = listOf(
        "15 seconds" to 15_000L,
        "30 seconds" to 30_000L,
        "1 minute" to 60_000L,
        "2 minutes" to 120_000L,
        "5 minutes" to 300_000L,
    )
    var isCustom by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf(0) } // 0 = Bar option, 1 = Time option
    var selectedBarLabel by remember { mutableStateOf("4 bars") }
    var selectedBarMs by remember { mutableStateOf(barMs * 4) }
    var selectedTimeLabel by remember { mutableStateOf("30 seconds") }
    var selectedTimeMs by remember { mutableStateOf(30_000L) }
    var barMenuOpen by remember { mutableStateOf(false) }
    var timeMenuOpen by remember { mutableStateOf(false) }

    var customUnit by remember { mutableStateOf(0) } // 0 = Time (Min / Sec), 1 = Bars
    var customMinText by remember { mutableStateOf("1") }
    var customSecText by remember { mutableStateOf("0") }
    var customBarsText by remember { mutableStateOf("8") }

    val customMinutes = customMinText.toLongOrNull() ?: 0L
    val customSeconds = customSecText.toLongOrNull() ?: 0L
    val customBars = customBarsText.toLongOrNull() ?: 0L

    val effectiveDuration = if (!isCustom) {
        if (selectedCategory == 0) selectedBarMs else selectedTimeMs
    } else {
        if (customUnit == 0) {
            (customMinutes * 60_000L) + (customSeconds * 1_000L)
        } else {
            customBars * barMs
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Insert silent break") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Insert silence at the playhead (${formatClock(posMs)} · Bar ${SongLogic.formatBarBeat(posMs, bpm)}). Clips at or after this point will be shifted forward.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("Preset lengths", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        FilterChip(
                            selected = !isCustom && selectedCategory == 0,
                            onClick = { barMenuOpen = true },
                            label = {
                                Text(
                                    text = if (!isCustom && selectedCategory == 0) "Bars: $selectedBarLabel" else "Bars ($selectedBarLabel)",
                                    maxLines = 1,
                                )
                            },
                            trailingIcon = {
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                        )
                        DropdownMenu(expanded = barMenuOpen, onDismissRequest = { barMenuOpen = false }) {
                            barOptions.forEach { (label, ms) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        selectedBarLabel = label
                                        selectedBarMs = ms
                                        selectedCategory = 0
                                        isCustom = false
                                        barMenuOpen = false
                                    },
                                )
                            }
                        }
                    }

                    Box {
                        FilterChip(
                            selected = !isCustom && selectedCategory == 1,
                            onClick = { timeMenuOpen = true },
                            label = {
                                Text(
                                    text = if (!isCustom && selectedCategory == 1) "Time: $selectedTimeLabel" else "Time ($selectedTimeLabel)",
                                    maxLines = 1,
                                )
                            },
                            trailingIcon = {
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                        )
                        DropdownMenu(expanded = timeMenuOpen, onDismissRequest = { timeMenuOpen = false }) {
                            timeOptions.forEach { (label, ms) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        selectedTimeLabel = label
                                        selectedTimeMs = ms
                                        selectedCategory = 1
                                        isCustom = false
                                        timeMenuOpen = false
                                    },
                                )
                            }
                        }
                    }

                    FilterChip(
                        selected = isCustom,
                        onClick = { isCustom = true },
                        leadingIcon = {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Custom...") },
                    )
                }

                if (isCustom) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Custom Length", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = customUnit == 0,
                                onClick = { customUnit = 0 },
                                label = { Text("Minutes & Seconds") },
                            )
                            FilterChip(
                                selected = customUnit == 1,
                                onClick = { customUnit = 1 },
                                label = { Text("Bars") },
                            )
                        }

                        if (customUnit == 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = customMinText,
                                    onValueChange = { customMinText = it.filter { ch -> ch.isDigit() }.take(4) },
                                    label = { Text("Min") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                )
                                OutlinedTextField(
                                    value = customSecText,
                                    onValueChange = { customSecText = it.filter { ch -> ch.isDigit() }.take(3) },
                                    label = { Text("Sec") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                )
                            }
                        } else {
                            OutlinedTextField(
                                value = customBarsText,
                                onValueChange = { customBarsText = it.filter { ch -> ch.isDigit() }.take(4) },
                                label = { Text("Bars") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        }
                    }
                }

                if (effectiveDuration > 0) {
                    val barBreakdown = if (barMs > 0) {
                        val fullBars = effectiveDuration / barMs
                        val remBeats = ((effectiveDuration % barMs) * 4) / barMs
                        if (remBeats > 0) "~$fullBars bars $remBeats beats" else "$fullBars bars"
                    } else "0 bars"
                    Text(
                        text = "Break duration: ${formatClock(effectiveDuration)} ($barBreakdown at $bpm BPM)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Text(
                        text = "Enter a duration greater than 0",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onInsert(effectiveDuration) },
                enabled = effectiveDuration > 0,
            ) {
                Text("Insert")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
