@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.piano

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerId
import kotlin.math.abs
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.data.NotationKind
import kotlinx.coroutines.delay
import com.naryzach.pocketstudio.music.ChordTheory
import com.naryzach.pocketstudio.music.KeyNames
import com.naryzach.pocketstudio.music.KeyboardGeometry
import com.naryzach.pocketstudio.music.Tunings
import com.naryzach.pocketstudio.ui.components.formatClock
import com.naryzach.pocketstudio.ui.components.formatClockTenths
import com.naryzach.pocketstudio.ui.containerViewModel
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio

/** Colors of the keys the written music is playing: the sheet music and the guitar tab each have their own, and neither is the teal of a finger on a key. */
private val ScoreLit = Color(0xFF7C5CE0)
private val TabLit = Color(0xFFE8821E)

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/**
 * A piano to play over the session. It turns the phone sideways, plays the layers underneath on request, and can record what is played
 * as a new layer that lines up exactly with them. The header has play and record, a window showing the chord being held, and a small
 * pair of arrows to move the keys up and down an octave.
 */
@Composable
fun PianoScreen(ideaId: String, onBack: () -> Unit) {
    val container = rememberContainer()
    val vm = containerViewModel<PianoViewModel>(key = "piano-$ideaId") { PianoViewModel(it, ideaId) }
    val synth = container.keys
    val midiOut = container.midiOut
    val midiOutState by midiOut.state.collectAsStateWithLifecycle()
    var showMidiOutSheet by remember { mutableStateOf(false) }
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val idea by vm.idea.collectAsStateWithLifecycle()
    val notation by vm.notation.collectAsStateWithLifecycle()
    val preparing by vm.preparing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val recording by synth.recording.collectAsStateWithLifecycle()
    val playing by synth.backingPlaying.collectAsStateWithLifecycle()
    val hasBacking by synth.hasBacking.collectAsStateWithLifecycle()
    val backingMs by synth.backingMs.collectAsStateWithLifecycle()
    val recordedMs by synth.recordedMs.collectAsStateWithLifecycle()
    val failed by synth.failed.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val view = LocalView.current
    val activity = LocalContext.current.findActivity()

    // A phone is turned sideways for the keys. A tablet or an unfolded foldable (smallest width 600 dp or more) is left as it is: Android 16
    // ignores an orientation lock there anyway, and the keys and the drum kit are drawn to fit whatever shape the window is.
    val turnSideways = LocalConfiguration.current.smallestScreenWidthDp < 600
    DisposableEffect(turnSideways) {
        if (turnSideways) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (turnSideways) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        container.player.release() // nothing else should be playing while the keys are
        synth.start()
        vm.prepareBacking()
        onDispose {
            view.keepScreenOn = false
            vm.leave()
        }
    }
    BackHandler { onBack() }
    // the keys sound like the chosen instrument; a score mixed into the backing is made again in it
    var heardSound by remember { mutableStateOf(settings.keySound) }
    LaunchedEffect(settings.keySound) {
        synth.sound = settings.keySound
        if (settings.keySound != heardSound) { heardSound = settings.keySound; vm.soundChanged() }
    }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }
    LaunchedEffect(failed) { failed?.let { snackbar.showSnackbar(it) } }

    var lowMidi by rememberSaveable { mutableIntStateOf(48) }
    var held by remember { mutableStateOf(emptySet<Int>()) }
    var lastShown by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var lastPad by remember { mutableStateOf<Int?>(null) }
    val drums = settings.keySound == KeySound.DRUMS
    val notations = vm.availableNotation(idea)
    // the notes the written music is playing right now (only while it plays), shown on the keys
    val lit by remember(notation, settings.showNotesOnKeys) { derivedStateOf { if (settings.showNotesOnKeys && notation != NotationKind.OFF && playing) vm.litNotes(backingMs) else emptySet() } }
    val litColor = if (notation == NotationKind.TAB) TabLit else ScoreLit

    fun press(midi: Int, velocity: Float) {
        if (!midiOutState.muteLocalAudio) synth.noteOn(midi, velocity)
        midiOut.noteOn(midi, velocity, channelOverride = if (drums) 10 else null)
        held = held + midi; lastShown = held; lastPad = midi
    }
    fun release(midi: Int) {
        synth.noteOff(midi)
        midiOut.noteOff(midi, channelOverride = if (drums) 10 else null)
        held = held - midi
    }
    fun releaseAll() {
        held.forEach {
            synth.noteOff(it)
            midiOut.noteOff(it, channelOverride = if (drums) 10 else null)
        }
        held = emptySet()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            // ---- the header
            val slowPreparing by produceState(false, preparing) { if (preparing) { delay(400); value = true } else value = false }
            Box(Modifier.fillMaxWidth().height(60.dp)) {
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                FilledTonalIconButton(onClick = vm::togglePlay, enabled = hasBacking && !recording, modifier = Modifier.size(44.dp)) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause the backing" else "Play the backing")
                }
                val red = MaterialTheme.studio.record
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(red).clickable { if (recording) vm.stopRecording() else vm.startRecording() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (recording) Icons.Filled.Stop else Icons.Filled.Mic, if (recording) "Stop and keep it" else "Record what I play", tint = MaterialTheme.studio.onRecord)
                }
                Column(Modifier.width(96.dp)) {
                    Text(
                        if (recording) formatClockTenths(recordedMs) else if (hasBacking) formatClock(backingMs) else "0:00",
                        style = MaterialTheme.typography.titleMedium, color = if (recording) red else MaterialTheme.colorScheme.onSurface, maxLines = 1,
                    )
                    Text(
                        when { recording -> "Recording"; preparing -> "Preparing..."; hasBacking -> "Backing ready"; else -> "No backing" },
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                notations.forEach { kind ->
                    FilterChip(
                        selected = notation == kind, enabled = !recording, onClick = { vm.chooseNotation(kind) },
                        label = { Text(if (kind == NotationKind.SCORE) "Score" else "Tab", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Filled.MusicNote, null, Modifier.size(16.dp), tint = if (settings.showNotesOnKeys) (if (kind == NotationKind.TAB) TabLit else ScoreLit) else LocalContentColor.current) },
                    )
                }
                SoundPicker(settings.keySound) { s -> container.settings.update { it.copy(keySound = s) } }
                FilterChip(
                    selected = midiOutState.isConnected,
                    onClick = { showMidiOutSheet = true },
                    label = { Text(if (midiOutState.isConnected) "MIDI Out ●" else "MIDI Out", maxLines = 1) },
                )
                Spacer(Modifier.weight(1f))
                if (drums) DrumWindow(lastPad?.let { com.naryzach.pocketstudio.audio.DrumKit.padFor(it)?.label }, held.isNotEmpty())
                else ChordWindow(
                    shown = held.ifEmpty { lastShown }, live = held.isNotEmpty(), lowMidi = lowMidi,
                    onDown = { releaseAll(); lowMidi = lowMidi - 12 }, onUp = { releaseAll(); lowMidi = lowMidi + 12 },
                )
            }
            if (slowPreparing) LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp), trackColor = Color.Transparent)
            }

            // ---- the keys
            // the kit is another face for the same instrument: pads instead of keys
            if (drums) Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 6.dp, vertical = 6.dp)) {
                DrumKitView(held, onHit = ::press, onRelease = ::release)
            } else Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                // on a tall window (a tablet held upright) the keys stay a sensible length, down at the bottom where the hands are
                BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(horizontal = 6.dp, vertical = 6.dp)) {
                    val octaves = KeyboardGeometry.octavesFor(maxWidth.value)
                    val low = KeyboardGeometry.clampLow(lowMidi, octaves)
                    if (low != lowMidi) lowMidi = low
                    Keyboard(low, octaves, held, lit, litColor, onPress = ::press, onRelease = ::release)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
        }
        if (showMidiOutSheet) {
            MidiOutSheet(controller = midiOut, onDismiss = { showMidiOutSheet = false })
        }
    }
}

/** What the kit shows where the chord window is: the pad just hit. */
@Composable
private fun DrumWindow(last: String?, live: Boolean) {
    Surface(Modifier.widthIn(min = 150.dp, max = 232.dp).height(52.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.Center) {
            Text(last ?: "-", fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = if (live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Drum kit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** What the menu leaves of the window: the popup keeps 48 dp clear above it, 8 dp of padding sits above and below the items, and a little more is room to breathe. */
private val MenuMargin = 48.dp + 16.dp + 12.dp

/** The instrument the keys play, picked from a short list: pianos first, then synthesizers. */
@Composable
private fun SoundPicker(current: KeySound, onPick: (KeySound) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // the keyboard is sideways, so the screen is short: the menu is no taller than the window leaves room for, and scrolls inside that
    val view = LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box {
        AssistChip(
            onClick = { open = true },
            label = {
                Text(
                    when (current) {
                        KeySound.GRAND -> "Grand"; KeySound.BRIGHT -> "Bright"; KeySound.SOFT -> "Soft"; KeySound.ELECTRIC -> "E-piano"
                        KeySound.PAD -> "Pad"; KeySound.LEAD -> "Lead"; KeySound.ORGAN -> "Organ"; KeySound.BASS -> "Bass"; KeySound.DRUMS -> "Drums"
                    },
                    maxLines = 1,
                )
            },
            trailingIcon = { Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp)) },
        )
        val windowHeight = with(density) { android.graphics.Rect().also { view.getWindowVisibleDisplayFrame(it) }.bottom.toDp() }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = (windowHeight - MenuMargin).coerceAtLeast(120.dp))) {
            var group = ""
            KeySound.entries.forEach { sound ->
                if (sound.group != group) {
                    group = sound.group
                    Text(group, Modifier.height(16.dp).padding(horizontal = 16.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenuItem(
                    modifier = Modifier.height(34.dp),
                    text = { Text(sound.label) },
                    onClick = { open = false; onPick(sound) },
                    trailingIcon = { if (sound == current) Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) },
                )
            }
        }
    }
}

/** What is being played, as a chord name when it is one, and the notes; the octave arrows sit at the right edge, quietly. */
@Composable
private fun ChordWindow(shown: Set<Int>, live: Boolean, lowMidi: Int, onDown: () -> Unit, onUp: () -> Unit, modifier: Modifier = Modifier) {
    val sorted = shown.sorted()
    val name = when {
        sorted.isEmpty() -> "-"
        sorted.size == 1 -> Tunings.label(sorted.first())
        else -> ChordTheory.identifyMidi(sorted) ?: "..."
    }
    Surface(modifier.widthIn(min = 150.dp, max = 232.dp).height(52.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).alpha(if (live || sorted.isEmpty()) 1f else 0.45f), verticalArrangement = Arrangement.Center) {
                Text(name, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = MaterialTheme.colorScheme.primary)
                Text(
                    if (sorted.size > 1) sorted.joinToString(" ") { Tunings.label(it) } else "C${lowMidi / 12 - 1} to C${lowMidi / 12 + 2}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Clip,
                )
            }
            Column(Modifier.fillMaxHeight().alpha(0.6f), verticalArrangement = Arrangement.Center) {
                IconButton(onClick = onUp, enabled = lowMidi + 12 <= KeyboardGeometry.HIGHEST - 12 * 2, modifier = Modifier.size(width = 36.dp, height = 26.dp)) {
                    Icon(Icons.Filled.KeyboardArrowUp, "Up an octave", Modifier.size(20.dp))
                }
                IconButton(onClick = onDown, enabled = lowMidi - 12 >= KeyboardGeometry.LOWEST_C, modifier = Modifier.size(width = 36.dp, height = 26.dp)) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Down an octave", Modifier.size(20.dp))
                }
            }
        }
    }
}

/** The keys. Any number of fingers at once; sliding a finger onto the next key plays that one. */
@Composable
private fun Keyboard(low: Int, octaves: Int, held: Set<Int>, lit: Set<Int>, litColor: Color, onPress: (Int, Float) -> Unit, onRelease: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val primary = MaterialTheme.colorScheme.primary
    val ivory = Color(0xFFFAF8F2)
    val ebony = Color(0xFF1C1C1E)
    val line = Color(0xFF9A9A94)
    val press by rememberUpdatedState(onPress)
    val lift by rememberUpdatedState(onRelease)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() }
        val h = with(androidx.compose.ui.platform.LocalDensity.current) { maxHeight.toPx() }
        val geo = remember(low, octaves, w, h) { KeyboardGeometry(low, octaves, w, h) }
        // every key says what it is: the Cs in bold with their octave, the black keys with their sharp over their flat
        val whiteLabels = remember(geo) {
            geo.whites.map { m ->
                val c = KeyNames.isC(m)
                measurer.measure(
                    KeyNames.white(m),
                    TextStyle(fontSize = if (c) 13.sp else 11.sp, fontWeight = if (c) FontWeight.Bold else FontWeight.Normal, color = if (c) Color(0xFF1C1C1E) else Color(0xFF6E6E68)),
                )
            }
        }
        val blackLabels = remember(geo) {
            geo.blacks.map { b ->
                measurer.measure(
                    KeyNames.sharp(b.midi) + "\n" + KeyNames.flat(b.midi),
                    TextStyle(fontSize = 9.sp, lineHeight = 11.sp, textAlign = TextAlign.Center, color = Color(0xFFD6D6D0)),
                )
            }
        }
        // an inward swipe from the screen edge is the Back gesture: leave the keys alone while playing them
        val view = LocalView.current
        var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        DisposableEffect(bounds) {
            bounds?.let { b -> androidx.core.view.ViewCompat.setSystemGestureExclusionRects(view, listOf(android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))) }
            onDispose { androidx.core.view.ViewCompat.setSystemGestureExclusionRects(view, emptyList()) }
        }
        Canvas(
            Modifier.fillMaxSize().onGloballyPositioned { bounds = it.boundsInWindow() }.pointerInput(geo) {
                val fingers = HashMap<PointerId, Int>()
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            val id = change.id
                            if (change.pressed) {
                                val key = geo.keyAt(change.position.x, change.position.y)
                                val current = fingers[id]
                                if (key != current) {
                                    if (current != null) {
                                        fingers.remove(id)
                                        if (fingers.values.none { it == current }) lift(current)
                                    }
                                    if (key != null) {
                                        val already = fingers.values.any { it == key }
                                        fingers[id] = key
                                        if (!already) press(key, geo.velocityAt(change.position.y))
                                    }
                                }
                                change.consume()
                            } else {
                                fingers.remove(id)?.let { key -> if (fingers.values.none { it == key }) lift(key) }
                            }
                        }
                    }
                }
            },
        ) {
            val radius = CornerRadius(7.dp.toPx())
            geo.whites.forEachIndexed { i, midi ->
                val x = geo.whiteLeft(i)
                drawRoundRect(if (midi in held) primary.copy(alpha = 0.55f) else if (midi in lit) litColor.copy(alpha = 0.7f) else ivory, Offset(x + 0.5f, -radius.y), Size(geo.keyWidth - 1f, size.height + radius.y), radius)
                drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                val label = whiteLabels[i]
                drawText(label, topLeft = Offset(x + (geo.keyWidth - label.size.width) / 2, size.height - label.size.height - 6.dp.toPx()))
            }
            drawLine(line, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1.dp.toPx())
            // a lit note out of sight is marked at the edge it lies beyond, so there is a hint to move the octave
            val tri = 12.dp.toPx()
            if (lit.any { it < geo.whites.first() }) {
                drawPath(Path().apply { moveTo(0f, size.height / 2 - tri); lineTo(tri, size.height / 2); lineTo(0f, size.height / 2 + tri); close() }, litColor)
            }
            if (lit.any { it > geo.whites.last() }) {
                drawPath(Path().apply { moveTo(size.width, size.height / 2 - tri); lineTo(size.width - tri, size.height / 2); lineTo(size.width, size.height / 2 + tri); close() }, litColor)
            }
            geo.blacks.forEachIndexed { i, b ->
                drawRoundRect(
                    if (b.midi in held) primary else if (b.midi in lit) litColor else ebony,
                    Offset(b.centerX - geo.blackWidth / 2, -radius.y), Size(geo.blackWidth, geo.blackHeight + radius.y), CornerRadius(5.dp.toPx()),
                )
                val label = blackLabels[i]
                drawText(label, topLeft = Offset(b.centerX - label.size.width / 2f, geo.blackHeight - label.size.height - 6.dp.toPx()))
            }
        }
    }
}
