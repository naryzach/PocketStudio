@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.studio

import android.content.ActivityNotFoundException
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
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
import androidx.compose.material3.SnackbarHostState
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
    val cursor by vm.cursorMs.collectAsStateWithLifecycle()
    val selectedClipId by vm.selectedClip.collectAsStateWithLifecycle()
    val selectedTrackId by vm.selectedTrack.collectAsStateWithLifecycle()
    val snap by vm.snap.collectAsStateWithLifecycle()
    val dpPerSec by vm.dpPerSec.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val bpm = (idea?.bpm ?: 0).takeIf { it > 0 } ?: settings.bpm

    DisposableEffect(ideaId) { onDispose { vm.stopPlayback() } }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }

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
    var snapMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }

    fun share(e: com.naryzach.pocketstudio.data.Exported) {
        try { context.startActivity(vm.shareIntent(e)) } catch (_: ActivityNotFoundException) { }
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // ---- transport
    val transport: @Composable () -> Unit = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
            FilledIconButton(onClick = vm::play, enabled = !rendering && clips.isNotEmpty()) {
                if (rendering) CircularProgressIndicator(Modifier.padding(8.dp), strokeWidth = 2.dp)
                else Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause the song" else "Play the song")
            }
            Text("${formatClock(posMs)} / ${formatClock(lengthMs)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 4.dp).align(Alignment.CenterVertically))
            IconButton(onClick = { vm.setZoom(dpPerSec / 1.4f) }) { Icon(Icons.Filled.ZoomOut, "Zoom out") }
            IconButton(onClick = { vm.setZoom(dpPerSec * 1.4f) }) { Icon(Icons.Filled.ZoomIn, "Zoom in") }
            Box {
                AssistChip(onClick = { snapMenu = true }, label = { Text("Snap: ${snap.label}") })
                DropdownMenu(expanded = snapMenu, onDismissRequest = { snapMenu = false }) {
                    Snap.entries.forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { snapMenu = false; vm.snap.value = s }) }
                }
            }
            Box {
                IconButton(onClick = { moreMenu = true }) { Icon(Icons.Filled.MoreVert, "Song options") }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(text = { Text("Add a layer") }, onClick = { moreMenu = false; addingLayer = true })
                    if (takes.isNotEmpty()) DropdownMenuItem(text = { Text("Add a layer for each take") }, onClick = { moreMenu = false; vm.startFromTakes() })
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
            modifier = m,
            tracks = tracks, clips = clips, takeById = takeById, bpm = bpm, dpPerSec = dpPerSec, lengthMs = lengthMs, posMs = posMs, playing = playing,
            selectedClipId = selectedClipId, selectedTrackId = selectedTrackId, snap = snap,
            onSeek = { vm.seek(SongLogic.snap(it, bpm, snap)); vm.selectedClip.value = null },
            onSelectClip = { clip -> vm.selectedClip.value = clip.id; vm.selectedTrack.value = clip.trackId },
            onSelectTrack = { vm.selectedTrack.value = it.id },
            onMoveClip = { clip, deltaMs, laneDelta ->
                val from = tracks.indexOfFirst { it.id == clip.trackId }
                val to = (from + laneDelta).coerceIn(0, tracks.lastIndex)
                vm.moveClip(clip.id, SongLogic.snap((clip.startMs + deltaMs).coerceAtLeast(0), bpm, snap), tracks[to].id)
            },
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
                    clip = selectedClip, take = take, trackName = tracks.firstOrNull { it.id == selectedClip.trackId }?.name.orEmpty(),
                    bpm = bpm, cursor = cursor,
                    onChange = vm::setClip, onSplit = { vm.splitAtCursor(selectedClip.id) }, onDuplicate = { vm.duplicateClip(selectedClip.id) },
                    onDelete = { vm.deleteClip(selectedClip.id) }, onClose = { vm.selectedClip.value = null },
                    side = landscape,
                )
            }
        }
        }

    Column(modifier.fillMaxSize().padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
        AddClipDialog(track.name, takes, onPick = { take -> addingTo = null; vm.addClip(track, take) }, onDismiss = { addingTo = null })
    }
    if (addingLayer) {
        AddLayerDialog(onAdd = { name -> addingLayer = false; vm.addTrack(name) }, onDismiss = { addingLayer = false })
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
    tracks: List<SongTrackEntity>,
    clips: List<SongClipEntity>,
    takeById: Map<String, TakeEntity>,
    bpm: Int,
    dpPerSec: Float,
    lengthMs: Long,
    posMs: Long,
    playing: Boolean,
    selectedClipId: String?,
    selectedTrackId: String?,
    snap: Snap,
    onSeek: (Long) -> Unit,
    onSelectClip: (SongClipEntity) -> Unit,
    onSelectTrack: (SongTrackEntity) -> Unit,
    onMoveClip: (SongClipEntity, Long, Int) -> Unit,
    onAddClip: (SongTrackEntity) -> Unit,
    onToggleMute: (SongTrackEntity) -> Unit,
    onTrackOptions: (SongTrackEntity) -> Unit,
    onAddLayer: () -> Unit,
) {
    val density = LocalDensity.current
    val hs = rememberScrollState()
    val vs = rememberScrollState()
    val pxPerMs = with(density) { dpPerSec.dp.toPx() } / 1000f
    val playheadColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val viewport = maxWidth - HEADER_W
        val contentWidth = maxOf(viewport, ((lengthMs / 1000f + 12f) * dpPerSec).dp)
        val viewportPx = with(density) { viewport.toPx() }
        val headerPx = with(density) { HEADER_W.toPx() }

        // follow the playhead while it plays, so it never runs off the edge
        LaunchedEffect(posMs, playing) {
            if (!playing) return@LaunchedEffect
            val x = posMs * pxPerMs
            if (x < hs.value || x > hs.value + viewportPx * 0.85f) hs.animateScrollTo((x - viewportPx * 0.15f).toInt().coerceAtLeast(0))
        }

        Column(Modifier.fillMaxSize()) {
            // the ruler: bars and beats; tap to put the line there
            Row(Modifier.fillMaxWidth().height(RULER_H)) {
                Box(Modifier.width(HEADER_W).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerHigh))
                Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hs)) {
                    Ruler(contentWidth, pxPerMs, bpm, posMs, playheadColor, gridColor, onSeek)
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
                                            onTapEmpty = { ms -> onSelectTrack(track); onSeek(ms) },
                                            onSelectClip = onSelectClip,
                                            onMoveClip = onMoveClip,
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
    widthDp: androidx.compose.ui.unit.Dp, pxPerMs: Float, bpm: Int, posMs: Long, playheadColor: Color, gridColor: Color, onSeek: (Long) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val tap by rememberUpdatedState(onSeek)
    Box(
        Modifier.width(widthDp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .pointerInput(pxPerMs) { detectTapGestures { off -> tap((off.x / pxPerMs).toLong()) } },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val barPx = (SongLogic.barMs(bpm) * pxPerMs).toFloat()
            val beatPx = barPx / 4f
            val minLabel = 40.dp.toPx()
            val every = listOf(1, 2, 4, 8, 16, 32).firstOrNull { it * barPx >= minLabel } ?: 64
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
            val x = posMs * pxPerMs
            drawLine(playheadColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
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
            val barPx = (SongLogic.barMs(bpm) * pxPerMs).toFloat()
            var x = 0f
            while (x < size.width) { drawLine(gridColor.copy(alpha = 0.5f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()); x += barPx }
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
    clip: SongClipEntity, take: TakeEntity, trackName: String, bpm: Int, cursor: Long,
    onChange: (SongClipEntity) -> Unit, onSplit: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit, onClose: () -> Unit,
    side: Boolean = false,
) {
    var volume by remember(clip.id, clip.volume) { mutableFloatStateOf(clip.volume) }
    var from by remember(clip.id, clip.srcStartMs) { mutableFloatStateOf(clip.srcStartMs.toFloat()) }
    var to by remember(clip.id, clip.srcEndMs) { mutableFloatStateOf(SongLogic.srcEnd(clip, take.durationMs).toFloat()) }
    val beat = SongLogic.beatMs(bpm).toLong()
    val bar = SongLogic.barMs(bpm).toLong()
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = if (side) Modifier.width(330.dp).fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = 250.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(take.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("on $trackName · starts ${formatClockTenths(clip.startMs)} · plays ${formatClockTenths(SongLogic.playedMs(clip, take.durationMs))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onSplit) { Icon(Icons.Filled.ContentCut, "Cut the clip at the line") }
                IconButton(onClick = onDuplicate) { Icon(Icons.Filled.ContentCopy, "Repeat the clip after itself") }
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Remove the clip from the song", tint = MaterialTheme.colorScheme.error) }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                Text("Move", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 4.dp).align(Alignment.CenterVertically))
                TextButton(onClick = { onChange(clip.copy(startMs = (clip.startMs - bar).coerceAtLeast(0))) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("-bar", maxLines = 1) }
                TextButton(onClick = { onChange(clip.copy(startMs = (clip.startMs - beat).coerceAtLeast(0))) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("-beat", maxLines = 1) }
                TextButton(onClick = { onChange(clip.copy(startMs = clip.startMs + beat)) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("+beat", maxLines = 1) }
                TextButton(onClick = { onChange(clip.copy(startMs = clip.startMs + bar)) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("+bar", maxLines = 1) }
                TextButton(onClick = { onChange(clip.copy(startMs = cursor)) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("To the line", maxLines = 1) }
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(72.dp))
        Slider(value = current.coerceIn(range.start, range.endInclusive), onValueChange = onChange, onValueChangeFinished = onFinish, valueRange = range, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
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
