@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.midi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.DrumKit
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.SoundPreview
import com.naryzach.pocketstudio.data.SongLogic
import com.naryzach.pocketstudio.music.MidiTools
import com.naryzach.pocketstudio.music.Tunings
import com.naryzach.pocketstudio.ui.containerViewModel
import com.naryzach.pocketstudio.ui.idea.SpeedDial
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val ROW_H = 22.dp
private val LABEL_W = 46.dp

/**
 * The notes of a take played on the piano or drum kit, laid out as a piano roll: time across, pitch down. Tap a note to pick it, tap an
 * empty spot to add one, press and hold a note to drag it; the buttons below the roll do the finer changes. The speed, the pitch and the
 * sound are heard straight away, and kept by playing the notes again into the take.
 */
@Composable
fun MidiEditorScreen(takeId: String, onBack: () -> Unit) {
    val vm = containerViewModel<MidiEditorViewModel>(key = "midi-$takeId") { MidiEditorViewModel(it, takeId) }
    val take by vm.take.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val sound by vm.sound.collectAsStateWithLifecycle()
    val speed by vm.speed.collectAsStateWithLifecycle()
    val transpose by vm.transpose.collectAsStateWithLifecycle()
    val grid by vm.grid.collectAsStateWithLifecycle()
    val bpm by vm.bpm.collectAsStateWithLifecycle()
    val dirty by vm.dirty.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    val canUndo by vm.canUndo.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var dpPerSec by rememberSaveable { mutableFloatStateOf(90f) }
    var confirmLeave by remember { mutableStateOf(false) }
    var saveMenu by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val drums = sound == KeySound.DRUMS

    BackHandler { if (dirty) confirmLeave = true else onBack() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }

    // where the sound being heard has got to, in the notes' own time
    var playheadMs by remember { mutableIntStateOf(-1) }
    LaunchedEffect(playing) {
        while (playing) {
            val sec = SoundPreview.positionSec()
            if (sec == null) { vm.playing.value = false; playheadMs = -1; break }
            playheadMs = (sec * speed * 10).roundToInt()
            delay(40)
        }
        if (!playing) playheadMs = -1
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { if (dirty) confirmLeave = true else onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(take?.label?.let { "Notes · $it" } ?: "Notes", maxLines = 1) },
                actions = {
                    IconButton(onClick = vm::undo, enabled = canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
                    IconButton(onClick = { if (playing) vm.stop() else vm.play() }) { Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "Stop" else "Hear the notes") }
                    Box {
                        TextButton(onClick = { saveMenu = true }, enabled = dirty && !busy) { Text("Save") }
                        DropdownMenu(expanded = saveMenu, onDismissRequest = { saveMenu = false }) {
                            DropdownMenuItem(text = { Text("Replace this take") }, onClick = { saveMenu = false; vm.save(asNew = false) })
                            DropdownMenuItem(text = { Text("Save as a new take") }, onClick = { saveMenu = false; vm.save(asNew = true) })
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            // ---- what is done to all the notes
            FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Text("Speed", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
                SpeedDial.STOPS.forEach { stop ->
                    val percent = (stop * 100).roundToInt()
                    FilterChip(selected = speed == percent, onClick = { vm.setSpeed(percent) }, label = { Text(SpeedDial.label(stop)) })
                }
                if (speed !in SpeedDial.STOPS.map { (it * 100).roundToInt() }) Text("$speed%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
            }
            FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                if (!drums) {
                    Text("Pitch", style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
                    IconButton(onClick = { vm.setTranspose(transpose - 1) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Remove, "A semitone down") }
                    Text(
                        if (transpose == 0) "as played" else "${if (transpose > 0) "+" else ""}$transpose semitone${if (abs(transpose) == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically).width(110.dp),
                    )
                    IconButton(onClick = { vm.setTranspose(transpose + 1) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Add, "A semitone up") }
                }
                SoundChip(sound, vm::setSound)
                GridChip(grid) { vm.grid.value = it }
                AssistChip(onClick = vm::quantize, label = { Text("Tidy timing") })
                IconButton(onClick = { dpPerSec = (dpPerSec / 1.4f).coerceAtLeast(20f) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.ZoomOut, "Zoom out") }
                IconButton(onClick = { dpPerSec = (dpPerSec * 1.4f).coerceAtMost(500f) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.ZoomIn, "Zoom in") }
            }

            // ---- the roll
            Roll(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                vm = vm, notes = notes, selected = selected, rows = vm.rows(), bpm = bpm, gridMs = vm.gridMs(), dpPerSec = dpPerSec, playheadMs = playheadMs, drums = drums,
            )

            // ---- the note picked
            val note = notes.firstOrNull { it.id == selected }
            if (note != null) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text(
                            (if (drums) DrumKit.padFor(note.midi)?.label ?: "Drum" else Tunings.label(note.midi)) + "  ·  starts at ${formatMs(note.start)}  ·  ${formatMs(note.dur)} long",
                            style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp, top = 4.dp),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            TextButton(onClick = { vm.nudge(note.id, -1) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Earlier") }
                            TextButton(onClick = { vm.nudge(note.id, 1) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Later") }
                            IconButton(onClick = { vm.shiftPitch(note.id, 1); vm.select(note.id) }) { Icon(Icons.Filled.ArrowUpward, "Up") }
                            IconButton(onClick = { vm.shiftPitch(note.id, -1) }) { Icon(Icons.Filled.ArrowDownward, "Down") }
                            TextButton(onClick = { vm.lengthen(note.id, -1) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Shorter") }
                            TextButton(onClick = { vm.lengthen(note.id, 1) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Longer") }
                            TextButton(onClick = { vm.setVelocity(note.id, note.vel - 15) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Softer") }
                            TextButton(onClick = { vm.setVelocity(note.id, note.vel + 15) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Harder") }
                            IconButton(onClick = { vm.duplicate(note.id) }) { Icon(Icons.Filled.ContentCopy, "Copy this note after itself") }
                            IconButton(onClick = { vm.delete(note.id) }) { Icon(Icons.Filled.Delete, "Delete this note", tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            } else {
                Text(
                    "Tap a note to pick it, an empty spot to add one. Press and hold a note, then drag, to move it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave without saving?") },
            text = { Text("The changes to the notes have not been kept.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; vm.stop(); onBack() }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep editing") } },
        )
    }
}

private fun formatMs(ms: Int): String = "%d.%02d s".format(ms / 1000, (ms % 1000) / 10)

@Composable
private fun SoundChip(current: KeySound, onPick: (KeySound) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { open = true }, label = { Text(current.label, maxLines = 1) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            var group = ""
            KeySound.entries.forEach { s ->
                if (s.group != group) { group = s.group; Text(group, Modifier.padding(horizontal = 16.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                DropdownMenuItem(modifier = Modifier.height(36.dp), text = { Text(s.label) }, onClick = { open = false; onPick(s) })
            }
        }
    }
}

@Composable
private fun GridChip(index: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val labels = listOf("Snap: 1/4", "Snap: 1/8", "Snap: 1/16", "Snap: free")
    Box {
        AssistChip(onClick = { open = true }, label = { Text(labels[index]) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            labels.forEachIndexed { i, l -> DropdownMenuItem(text = { Text(l) }, onClick = { open = false; onPick(i) }) }
        }
    }
}

/** The piano roll itself: key names down the left, bars and beats across, a rectangle for every note. */
@Composable
private fun Roll(
    modifier: Modifier, vm: MidiEditorViewModel, notes: List<EditNote>, selected: Int?, rows: List<Int>, bpm: Int, gridMs: Int, dpPerSec: Float, playheadMs: Int, drums: Boolean,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val hs = rememberScrollState()
    val vs = rememberScrollState()
    val pxPerMs = with(density) { dpPerSec.dp.toPx() } / 1000f
    val rowPx = with(density) { ROW_H.toPx() }
    val rowOf = remember(rows) { rows.withIndex().associate { it.value to it.index } }
    val lengthMs = maxOf(MidiTools.lengthMs(notes.map { it.toNote() }), 4000) + 3000
    val widthDp = with(density) { (lengthMs * pxPerMs).toDp() }
    val beatMs = SongLogic.beatMs(bpm).toFloat()
    var dragId by remember { mutableStateOf<Int?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val notesNow by rememberUpdatedState(notes)
    val rowsNow by rememberUpdatedState(rows)
    val selectedNow by rememberUpdatedState(selected)
    val gridNow by rememberUpdatedState(gridMs)
    val drumsNow by rememberUpdatedState(drums)

    // keep the sound being heard in view
    LaunchedEffect(playheadMs) {
        if (playheadMs < 0) return@LaunchedEffect
        val x = playheadMs * pxPerMs
        if (x > hs.value + 900f || x < hs.value) hs.animateScrollTo((x - 120f).toInt().coerceIn(0, hs.maxValue.coerceAtLeast(0)))
    }

    fun noteAt(x: Float, y: Float): EditNote? {
        val row = (y / rowPx).toInt()
        return notesNow.asReversed().firstOrNull { n ->
            rowsNow.getOrNull(row) == n.midi && x >= n.start * pxPerMs - 4f && x <= (n.start + n.dur) * pxPerMs + 4f
        }
    }

    Row(modifier.verticalScroll(vs)) {
        // the names of the rows
        Canvas(Modifier.width(LABEL_W).height(ROW_H * rows.size)) {
            rows.forEachIndexed { i, midi ->
                val c = Math.floorMod(midi, 12) == 0
                val black = !drums && KeyBlack(midi)
                drawRect(if (black) scheme.surfaceContainerHighest else scheme.surfaceContainerLow, Offset(0f, i * rowPx), Size(size.width, rowPx))
                val text = if (drums) DrumKit.padFor(midi)?.label ?: "" else if (c) Tunings.label(midi) else ""
                if (text.isNotEmpty()) {
                    val t = measurer.measure(text, TextStyle(fontSize = if (drums) 9.sp else 11.sp, fontWeight = if (c) FontWeight.Bold else FontWeight.Normal, color = scheme.onSurfaceVariant))
                    drawText(t, topLeft = Offset(3.dp.toPx(), i * rowPx + (rowPx - t.size.height) / 2))
                }
                drawLine(scheme.outlineVariant, Offset(0f, (i + 1) * rowPx), Offset(size.width, (i + 1) * rowPx), 1f)
            }
        }
        Box(Modifier.weight(1f).horizontalScroll(hs)) {
            Canvas(
                Modifier.width(widthDp).height(ROW_H * rows.size)
                    .pointerInput(pxPerMs, rows) {
                        detectTapGestures { p ->
                            val hit = noteAt(p.x, p.y)
                            val row = (p.y / rowPx).toInt().coerceIn(0, rowsNow.lastIndex)
                            when {
                                hit != null -> { vm.select(hit.id); vm.audition(hit.midi) }
                                selectedNow != null -> vm.select(null)
                                else -> {
                                    val g = gridNow
                                    vm.add(MidiTools.snap((p.x / pxPerMs).roundToInt(), g), rowsNow[row])
                                    vm.audition(rowsNow[row])
                                }
                            }
                        }
                    }
                    .pointerInput(pxPerMs, rows) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { p -> noteAt(p.x, p.y)?.let { dragId = it.id; vm.select(it.id) } },
                            onDrag = { change, delta -> if (dragId != null) { change.consume(); dragX += delta.x; dragY += delta.y } },
                            onDragEnd = {
                                val id = dragId
                                val n = notesNow.firstOrNull { it.id == id }
                                if (n != null) {
                                    val startRow = rowsNow.indexOf(n.midi).coerceAtLeast(0)
                                    val newRow = (startRow + (dragY / rowPx).roundToInt()).coerceIn(0, rowsNow.lastIndex)
                                    vm.move(n.id, MidiTools.snap((n.start + dragX / pxPerMs).roundToInt(), gridNow), rowsNow[newRow])
                                }
                                dragId = null; dragX = 0f; dragY = 0f
                            },
                            onDragCancel = { dragId = null; dragX = 0f; dragY = 0f },
                        )
                    },
            ) {
                // rows: black keys a shade darker
                rows.forEachIndexed { i, midi ->
                    if (!drums && KeyBlack(midi)) drawRect(scheme.surfaceContainerHigh.copy(alpha = 0.55f), Offset(0f, i * rowPx), Size(size.width, rowPx))
                    drawLine(scheme.outlineVariant.copy(alpha = if (Math.floorMod(midi, 12) == 0 && !drums) 0.9f else 0.35f), Offset(0f, (i + 1) * rowPx), Offset(size.width, (i + 1) * rowPx), 1f)
                }
                // beats and bars
                var beat = 0
                while (beat * beatMs * pxPerMs < size.width) {
                    val x = beat * beatMs * pxPerMs
                    drawLine(scheme.outline.copy(alpha = if (beat % 4 == 0) 0.7f else 0.25f), Offset(x, 0f), Offset(x, size.height), if (beat % 4 == 0) 2f else 1f)
                    if (beat % 4 == 0) {
                        val t = measurer.measure("${beat / 4 + 1}", TextStyle(fontSize = 10.sp, color = scheme.onSurfaceVariant))
                        drawText(t, topLeft = Offset(x + 3.dp.toPx(), 1.dp.toPx()))
                    }
                    beat++
                }
                // the notes
                for (n in notes) {
                    val row = rowOf[n.midi] ?: continue
                    val moving = dragId == n.id
                    val x = n.start * pxPerMs + (if (moving) dragX else 0f)
                    val y = row * rowPx + (if (moving) dragY else 0f)
                    val w = maxOf(n.dur * pxPerMs, 6.dp.toPx())
                    val base = if (drums) drumColor(n.midi) else scheme.primary
                    drawRoundRect(base.copy(alpha = 0.45f + 0.5f * n.vel / 127f), Offset(x, y + 1.5.dp.toPx()), Size(w, rowPx - 3.dp.toPx()), CornerRadius(4.dp.toPx()))
                    if (n.id == selected) drawRoundRect(scheme.tertiary, Offset(x, y + 1.5.dp.toPx()), Size(w, rowPx - 3.dp.toPx()), CornerRadius(4.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
                }
                if (playheadMs >= 0) drawLine(scheme.tertiary, Offset(playheadMs * pxPerMs, 0f), Offset(playheadMs * pxPerMs, size.height), 2.dp.toPx())
            }
        }
    }
}

private fun KeyBlack(midi: Int) = Math.floorMod(midi, 12) in intArrayOf(1, 3, 6, 8, 10)

private fun drumColor(midi: Int): Color = when (DrumKit.kindOf(midi)) {
    DrumKit.Kind.CRASH, DrumKit.Kind.RIDE, DrumKit.Kind.CLOSED_HAT, DrumKit.Kind.OPEN_HAT -> Color(0xFFC9962B)
    DrumKit.Kind.TOM, DrumKit.Kind.CONGA -> Color(0xFF1F6F6B)
    DrumKit.Kind.COWBELL, DrumKit.Kind.TAMBOURINE, DrumKit.Kind.SHAKER -> Color(0xFFA8731F)
    DrumKit.Kind.SNARE, DrumKit.Kind.RIM -> Color(0xFF5B6B8C)
    DrumKit.Kind.KICK -> Color(0xFFB4532A)
    DrumKit.Kind.CLAP -> Color(0xFF7C5CE0)
}
