@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.pads

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.Loops
import com.naryzach.pocketstudio.audio.Pads
import com.naryzach.pocketstudio.data.ChordOption
import com.naryzach.pocketstudio.music.Scales
import com.naryzach.pocketstudio.music.Spelling
import com.naryzach.pocketstudio.music.Tunings
import com.naryzach.pocketstudio.ui.components.formatClock
import com.naryzach.pocketstudio.ui.components.formatClockTenths
import com.naryzach.pocketstudio.ui.containerViewModel
import com.naryzach.pocketstudio.ui.loops.TypeChordsDialog
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A grid of sixteen pads to tap: drums, the chords of the key (or the song), or the notes of a scale. They play over the session's mix, can be
 * recorded with a click and a count-in, and are kept as a layer whose notes can be edited. It stays upright or sideways, whichever the phone is.
 */
@Composable
fun PadsScreen(ideaId: String, onBack: () -> Unit) {
    val container = rememberContainer()
    val vm = containerViewModel<PadsViewModel>(key = "pads-$ideaId") { PadsViewModel(it, ideaId) }
    val synth = container.keys
    val setup by vm.setup.collectAsStateWithLifecycle()
    val pads by vm.pads.collectAsStateWithLifecycle()
    val options by vm.chordOptions.collectAsStateWithLifecycle()
    val down by vm.down.collectAsStateWithLifecycle()
    val lastPad by vm.lastPad.collectAsStateWithLifecycle()
    val click by vm.click.collectAsStateWithLifecycle()
    val snap by vm.snap.collectAsStateWithLifecycle()
    val repeat by vm.repeat.collectAsStateWithLifecycle()
    val dynamics by vm.dynamics.collectAsStateWithLifecycle()
    val bpm by vm.bpm.collectAsStateWithLifecycle()
    val sessionBpm by vm.sessionBpm.collectAsStateWithLifecycle()
    val preparing by vm.preparing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val recording by synth.recording.collectAsStateWithLifecycle()
    val countIn by synth.countIn.collectAsStateWithLifecycle()
    val playing by synth.backingPlaying.collectAsStateWithLifecycle()
    val hasBacking by synth.hasBacking.collectAsStateWithLifecycle()
    val backingMs by synth.backingMs.collectAsStateWithLifecycle()
    val recordedMs by synth.recordedMs.collectAsStateWithLifecycle()
    val failed by synth.failed.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val view = LocalView.current

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        container.player.release() // nothing else should be playing while the pads are
        synth.start()
        vm.prepareBacking()
        onDispose {
            view.keepScreenOn = false
            vm.leave()
        }
    }
    BackHandler { onBack() }
    LaunchedEffect(setup.sound) { synth.sound = setup.sound }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }
    LaunchedEffect(failed) { failed?.let { snackbar.showSnackbar(it) } }

    var typing by remember { mutableStateOf(false) }
    var tempo by remember { mutableStateOf(false) }

    val transport = @Composable {
        Transport(
            recording = recording, playing = playing, hasBacking = hasBacking, preparing = preparing, countIn = countIn,
            recordedMs = recordedMs, backingMs = backingMs, onBack = onBack, onPlay = vm::togglePlay,
            onRecord = { if (recording) vm.stopRecording() else vm.startRecording() },
        )
    }
    val controls = @Composable {
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BankSwitch(setup.bank, enabled = !recording, onPick = vm::setBank)
            when (setup.bank) {
                Pads.Bank.DRUMS -> {}
                Pads.Bank.CHORDS -> ChordControls(setup, options, !recording, vm::chooseChords, { typing = true }, vm::setSound)
                Pads.Bank.NOTES -> NoteControls(setup, pads, !recording, vm::setTonic, vm::setScale, vm::setSound, vm::shiftOctave)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = click, enabled = !recording, onClick = { vm.setClick(!click) }, label = { Text("Click") },
                    leadingIcon = if (click) ({ Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }) else null,
                )
                MenuChip("Snap: ${PadsViewModel.stepName(snap)}", enabled = !recording) { close ->
                    listOf(0, 2, 4).forEach { n ->
                        PickItem(PadsViewModel.stepName(n), n == snap, if (n == 0) "Keep it as I played it" else "Notes on the ${if (n == 2) "eighths" else "sixteenths"}") { vm.setSnap(n); close() }
                    }
                }
                MenuChip("Repeat: ${PadsViewModel.stepName(repeat)}") { close ->
                    listOf(0, 2, 4, 8).forEach { n ->
                        PickItem(PadsViewModel.stepName(n), n == repeat, if (n == 0) "A held pad sounds once" else "A held pad rolls at ${PadsViewModel.stepName(n)}") { vm.setRepeat(n); close() }
                    }
                }
                FilterChip(
                    selected = dynamics, onClick = { vm.setDynamics(!dynamics) }, label = { Text("Touch dynamics") },
                    leadingIcon = if (dynamics) ({ Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }) else null,
                )
                AssistChip(
                    onClick = { tempo = true }, enabled = !recording,
                    label = { Text("$bpm BPM" + if (sessionBpm > 0 && sessionBpm != bpm) " (session $sessionBpm)" else "", maxLines = 1) },
                )
            }
        }
    }
    val window = @Composable { compact: Boolean -> PadWindow(setup.bank, lastPad, down.isNotEmpty(), compact, Modifier.fillMaxWidth()) }
    val grid = @Composable { PadGrid(pads, down, dynamics, onDown = vm::padDown, onUp = vm::padUp) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val screenWidth = maxWidth
                if (maxWidth > maxHeight) {
                    // sideways: the controls down the left, the pads filling the rest
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.width(min(screenWidth.value * 0.42f, 330f).dp).fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            transport()
                            window(true)
                            controls()
                        }
                        Box(Modifier.weight(1f).fillMaxSize().padding(8.dp)) { grid() }
                    }
                } else {
                    // upright: the controls on top, the pads at the bottom where the thumbs are, and what was last played between them if there is room
                    Column(Modifier.fillMaxSize()) {
                        transport()
                        controls()
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                            val room = maxHeight
                            val gridHeight: Dp = min(maxHeight.value, maxWidth.value * 1.1f).dp
                            Column(Modifier.fillMaxSize()) {
                                if (room - gridHeight >= 76.dp) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { window(false) } else Box(Modifier.weight(1f))
                                Box(Modifier.fillMaxWidth().height(gridHeight)) { grid() }
                            }
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
        }
    }

    if (typing) {
        TypeChordsDialog(
            initial = setup.chords.chords.joinToString(" "), label = "One chord a pad",
            onUse = { vm.typeChords(it); typing = false }, onDismiss = { typing = false },
        )
    }
    if (tempo) TempoDialog(bpm, sessionBpm, onSet = { vm.setBpm(it); tempo = false }, onDismiss = { tempo = false })
}

// ---- the top of the screen --------------------------------------------------------------------------------

@Composable
private fun Transport(
    recording: Boolean, playing: Boolean, hasBacking: Boolean, preparing: Boolean, countIn: Int, recordedMs: Long, backingMs: Long,
    onBack: () -> Unit, onPlay: () -> Unit, onRecord: () -> Unit,
) {
    val slowPreparing by produceState(false, preparing) { if (preparing) { delay(400); value = true } else value = false }
    val red = MaterialTheme.studio.record
    Box(Modifier.fillMaxWidth().height(60.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            FilledTonalIconButton(onClick = onPlay, enabled = hasBacking && !recording, modifier = Modifier.size(44.dp)) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause the backing" else "Play the backing")
            }
            Box(Modifier.size(44.dp).clip(CircleShape).background(red).clickable(onClick = onRecord), contentAlignment = Alignment.Center) {
                Icon(if (recording) Icons.Filled.Stop else Icons.Filled.Mic, if (recording) "Stop and keep it" else "Record what I play", tint = MaterialTheme.studio.onRecord)
            }
            Column {
                val counting = recording && countIn > 0
                Text(
                    when { counting -> countIn.toString(); recording -> formatClockTenths(recordedMs); hasBacking -> formatClock(backingMs); else -> "0:00" },
                    style = MaterialTheme.typography.titleMedium, color = if (recording) red else MaterialTheme.colorScheme.onSurface, maxLines = 1,
                )
                Text(
                    when { counting -> "Count-in"; recording -> "Recording"; preparing -> "Preparing..."; hasBacking -> "Backing ready"; else -> "No backing" },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
        }
        if (slowPreparing) LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp), trackColor = androidx.compose.ui.graphics.Color.Transparent)
    }
}

@Composable
private fun BankSwitch(bank: Pads.Bank, enabled: Boolean, onPick: (Pads.Bank) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Pads.Bank.entries.forEachIndexed { i, b ->
            SegmentedButton(
                selected = b == bank, onClick = { onPick(b) }, enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(i, Pads.Bank.entries.size), label = { Text(b.label) },
            )
        }
    }
}

// ---- what each bank can be set up as ------------------------------------------------------------------------

@Composable
private fun ChordControls(
    setup: PadSetup, options: List<ChordOption>, enabled: Boolean, onPick: (ChordOption) -> Unit, onType: () -> Unit, onSound: (KeySound) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val keyChords = setup.chords.chords.isEmpty()
        MenuChip(if (keyChords) "Chords of ${setup.key.name}" else setup.chords.label, enabled) { close ->
            options.forEach { o ->
                val isKey = o.chords.isEmpty()
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(if (isKey) "The chords of ${setup.key.name}" else o.label)
                            Text(if (isKey) "Seven triads and seven fours, as in the key" else o.chords.joinToString(" "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    onClick = { onPick(o); close() },
                    trailingIcon = { if (o.label == setup.chords.label) Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) },
                )
            }
            DropdownMenuItem(text = { Text("Type your own...") }, onClick = { onType(); close() })
        }
        SoundChip(setup.chordSound, enabled, onSound)
    }
}

@Composable
private fun NoteControls(
    setup: PadSetup, pads: List<Pads.Pad?>, enabled: Boolean, onTonic: (Int) -> Unit, onScale: (String) -> Unit, onSound: (KeySound) -> Unit, onOctave: (Int) -> Unit,
) {
    val flats = com.naryzach.pocketstudio.music.MusicKey(setup.tonic, setup.scale.intervals.getOrNull(2) == 3).flats
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
        MenuChip("Key: ${Spelling.name(setup.tonic, flats)}", enabled) { close ->
            (0..11).forEach { pc -> PickItem(Spelling.name(pc, com.naryzach.pocketstudio.music.MusicKey(pc, false).flats), pc == setup.tonic) { onTonic(pc); close() } }
        }
        MenuChip(setup.scale.name, enabled) { close ->
            Scales.ALL.forEach { s -> PickItem(s.name, s.id == setup.scaleId) { onScale(s.id); close() } }
        }
        SoundChip(setup.noteSound, enabled, onSound)
        val keys = pads.filterNotNull().flatMap { it.midis }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onOctave(-1) }, enabled = enabled && setup.octave > 0, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.KeyboardArrowDown, "Down an octave") }
            Text(if (keys.isEmpty()) "" else "${Tunings.label(keys.min())} to ${Tunings.label(keys.max())}", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            IconButton(onClick = { onOctave(1) }, enabled = enabled && setup.octave < com.naryzach.pocketstudio.audio.Pads.highestOctave(setup.tonic, setup.scale), modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.KeyboardArrowUp, "Up an octave") }
        }
    }
}

/** The instrument the chords or the notes sound like. */
@Composable
private fun SoundChip(current: KeySound, enabled: Boolean, onPick: (KeySound) -> Unit) {
    MenuChip(current.label, enabled) { close ->
        var group = ""
        KeySound.entries.filter { it != KeySound.DRUMS }.forEach { sound ->
            if (sound.group != group) {
                group = sound.group
                Text(group, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PickItem(sound.label, sound == current) { onPick(sound); close() }
        }
    }
}

/** A chip that opens a menu under it. */
@Composable
private fun MenuChip(label: String, enabled: Boolean = true, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true }, enabled = enabled, label = { Text(label, maxLines = 1) },
            trailingIcon = { Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { content { open = false } }
    }
}

@Composable
private fun PickItem(text: String, selected: Boolean, sub: String? = null, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            if (sub == null) Text(text)
            else Column { Text(text); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
        onClick = onClick, trailingIcon = { if (selected) Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) },
    )
}

// ---- the rest ---------------------------------------------------------------------------------------------

/** What was just played: the name of the pad, and for a chord or a note the keys it sounded. On a short screen it is one line. */
@Composable
private fun PadWindow(bank: Pads.Bank, pad: Pads.Pad?, live: Boolean, compact: Boolean, modifier: Modifier = Modifier) {
    val keys = when {
        pad == null -> bank.blurb
        bank == Pads.Bank.DRUMS -> "Drum kit"
        else -> pad.midis.joinToString(" ") { Tunings.label(it) }
    }
    val color = if (live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(modifier.padding(horizontal = 12.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        if (compact) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(pad?.label ?: "-", fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = color)
                Text(keys, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(pad?.label ?: "-", fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = color)
                Text(keys, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun TempoDialog(bpm: Int, sessionBpm: Int, onSet: (Int) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableFloatStateOf(bpm.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tempo of the click") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${value.roundToInt()} BPM", style = MaterialTheme.typography.titleMedium)
                Slider(value = value, onValueChange = { value = it }, valueRange = Loops.MIN_BPM.toFloat()..Loops.MAX_BPM.toFloat())
                Text(
                    if (sessionBpm > 0) "The session is at $sessionBpm BPM. Playing at another tempo will not line up with the layers already in it."
                    else "The session has no tempo yet. It takes this one when you keep what you play.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSet(value.roundToInt()) }) { Text("Set") } },
        dismissButton = {
            Row {
                if (sessionBpm > 0 && sessionBpm != value.roundToInt()) TextButton(onClick = { value = sessionBpm.toFloat() }) { Text("Match session") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
