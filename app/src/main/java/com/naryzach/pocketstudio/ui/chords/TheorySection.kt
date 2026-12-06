@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.chords

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.SoundPreview
import com.naryzach.pocketstudio.data.StudioRepository
import com.naryzach.pocketstudio.music.ChordTheory
import com.naryzach.pocketstudio.music.Circle
import com.naryzach.pocketstudio.music.KeyboardGeometry
import com.naryzach.pocketstudio.music.MusicKey
import com.naryzach.pocketstudio.music.ScalePractice
import com.naryzach.pocketstudio.music.Scales
import com.naryzach.pocketstudio.music.Spelling
import com.naryzach.pocketstudio.music.Theory
import com.naryzach.pocketstudio.music.TheoryPlayback
import com.naryzach.pocketstudio.music.Tunings
import com.naryzach.pocketstudio.ui.components.Collapsible
import com.naryzach.pocketstudio.ui.components.Notice
import com.naryzach.pocketstudio.ui.idea.TextPromptDialog
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar

/**
 * The sound the theory cards play with: the one chosen for the piano screen, but a drum kit makes no sense for hearing a chord, a key or a
 * scale, so then it is a piano (the choice itself is left alone, so the piano screen still opens with the kit).
 */
internal fun previewSound(chosen: KeySound): KeySound = if (chosen == KeySound.DRUMS) KeySound.GRAND else chosen

@Composable
fun TheoryScreen(onShowChord: (String) -> Unit, onOpenIdea: (String) -> Unit = {}) {
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Theory") })
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
        ) {
            TheorySection(onShowChord = onShowChord, onOpenIdea = onOpenIdea)
        }
    }
}

/**
 * Music theory, in four cards that start closed: name the chord being played by listening, an interactive circle of fifths, a progression
 * builder, and a scale reference that shows what to play and listens while you play it.
 */
@Composable
fun TheorySection(onShowChord: (String) -> Unit, onOpenIdea: (String) -> Unit = {}) {
    val container = rememberContainer()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val key = MusicKey.parse(settings.theoryKey) ?: MusicKey(0, false)
    val sound = previewSound(settings.keySound)
    val scope = rememberCoroutineScope()

    fun setKey(k: MusicKey) = container.settings.update { it.copy(theoryKey = k.name) }
    fun hear(name: String) { scope.launch { SoundPreview.playEvents(TheoryPlayback.chord(name), sound, tailSec = 0.8) } }

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ListenCard(onShowChord)
        CircleCard(
            key = key, onKey = ::setKey, onHear = ::hear,
            onAdd = { token -> container.settings.update { it.copy(progression = it.progression + token) } },
        )
        ProgressionCard(key = key, onKey = ::setKey, onHear = ::hear, onShowChord = onShowChord, onOpenIdea = onOpenIdea)
        ScalesCard()
    }
}

// ---- 1. what chord is this? ------------------------------------------------------------------------------------------------

@Composable
private fun ListenCard(onShowChord: (String) -> Unit) {
    val container = rememberContainer()
    val ear = container.ear
    val earOwner = remember { Any() }
    val heard by ear.heard.collectAsStateWithLifecycle()
    val notes by ear.notes.collectAsStateWithLifecycle()
    val listening by ear.listening.collectAsStateWithLifecycle()
    val session by container.recording.session.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    val recording = session.phase != RecPhase.IDLE

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        error = if (granted) ear.start(earOwner) else "Microphone permission is needed to listen."
    }
    fun begin() {
        if (recording) return
        if (ear.hasPermission()) error = ear.start(earOwner) else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun end() { ear.stop(earOwner) }

    Collapsible("What chord is this?", summary = "Listens and names it", stateKey = "theory-listen") {
        // listening stops when the card is closed or the tab is left
        DisposableEffect(Unit) { onDispose { ear.stop(earOwner) } }
        LaunchedEffect(recording) { if (recording && listening) end() }
        if (recording) Notice("A recording is in progress. Finish it before listening.")
        error?.let { Notice(it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (listening) OutlinedButton(onClick = ::end) { Icon(Icons.Filled.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Stop listening") }
            else Button(onClick = ::begin, enabled = !recording) { Icon(Icons.Filled.Hearing, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Listen") }
            val h = heard
            if (listening) Text(
                if (h == null) "Play a chord and let it ring..." else "",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val h = heard
        val names = h?.let { ChordTheory.notes(it.name) }.orEmpty()
        val inChord = names.map { Spelling.pitchClass(it) }.toSet()
        if (listening || h != null) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(h?.name ?: "-", fontSize = 48.sp, fontWeight = FontWeight.Light, color = if (h != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                if (names.isNotEmpty()) Text(names.joinToString("  "), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
            }
            NoteBars(notes, inChord)
            if (h != null) TextButton(onClick = { onShowChord(h.name) }) { Text("Show fingerings for ${h.name}") }
        }
        Hint("Play the whole chord and let it ring, with the phone near the instrument in a fairly quiet room. It hears the notes, not the shape: Am7 and C6 are the same notes, so the lowest note decides.")
    }
}

/** Twelve bars, one for each note, tallest where the sound is strongest; the notes of the named chord are coloured. */
@Composable
private fun NoteBars(strength: DoubleArray, highlight: Set<Int>) {
    val measurer = rememberTextMeasurer()
    val primary = MaterialTheme.colorScheme.primary
    val quiet = MaterialTheme.colorScheme.outlineVariant
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(86.dp)) {
        val slot = size.width / 12f
        val labelH = 16.dp.toPx()
        for (i in 0 until 12) {
            val h = (strength.getOrElse(i) { 0.0 }.toFloat() * (size.height - labelH - 4.dp.toPx())).coerceAtLeast(3.dp.toPx())
            val x = i * slot + slot * 0.2f
            drawRoundRect(if (i in highlight) primary else quiet, Offset(x, size.height - labelH - h), Size(slot * 0.6f, h), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            val t = measurer.measure(Spelling.name(i, false), TextStyle(fontSize = 10.sp, color = label))
            drawText(t, topLeft = Offset(i * slot + (slot - t.size.width) / 2, size.height - labelH + 2.dp.toPx()))
        }
    }
}

// ---- 2. circle of fifths --------------------------------------------------------------------------------------------------

@Composable
private fun CircleCard(key: MusicKey, onKey: (MusicKey) -> Unit, onHear: (String) -> Unit, onAdd: (String) -> Unit) {
    var sevenths by rememberSaveable { mutableStateOf(false) }
    val position = Circle.positionOf(key)
    val chords = Theory.diatonic(key, sevenths)
    Collapsible("Circle of fifths", summary = "${key.name} · ${Circle.signature(position).text}", stateKey = "theory-circle") {
        Text("Tap a key. The chords that belong together are the ones beside it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CircleWheel(key, onPick = { k -> onKey(k); onHear(Theory.diatonic(k)[0].name) })
        Text(
            "${key.name}: ${Circle.signature(position).text}. " + if (key.minor) "Shares its notes with ${key.relativeMajor.name}." else "Shares its notes with ${key.relativeMinor.name}.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Chords in ${key.name}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            FilterChip(selected = sevenths, onClick = { sevenths = !sevenths }, label = { Text("7ths") })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chords.forEach { c -> DegreeCard(c.roman, c.name, c.role, onHear = { onHear(c.name) }, onAdd = { onAdd(c.roman) }) }
        }
        Hint("Tap a chord to hear it. The + adds it to the progression builder below.")
    }
}

@Composable
private fun DegreeCard(roman: String, name: String, role: String, onHear: () -> Unit, onAdd: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.clickable(onClick = onHear).padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.widthIn(min = 56.dp)) {
                Text(roman, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onAdd, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Add, "Add $name to the progression", Modifier.size(18.dp)) }
        }
    }
}

/** The wheel: majors round the outside, their relative minors inside; the key's own place and its neighbours (the chords of the key) are lit. */
@Composable
private fun CircleWheel(key: MusicKey, onPick: (MusicKey) -> Unit) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val home = scheme.primary
    val near = scheme.primaryContainer
    val idle = scheme.surfaceContainerHigh
    val position = Circle.positionOf(key)
    val (left, center, right) = Circle.neighbors(position)
    val pick by androidx.compose.runtime.rememberUpdatedState(onPick)

    // which place on the ring is the Roman numeral of which chord
    fun romanOf(index: Int, minorRing: Boolean): String? {
        val spot = when (index) { left -> -1; center -> 0; right -> 1; else -> return null }
        // a major key: outer ring holds IV, I, V and the inner ring ii, vi, iii; a minor key: inner ring iv, i, v and the outer VI, III, VII
        return if (!key.minor) { if (!minorRing) listOf("IV", "I", "V")[spot + 1] else listOf("ii", "vi", "iii")[spot + 1] }
        else { if (minorRing) listOf("iv", "i", "v")[spot + 1] else listOf("VI", "III", "VII")[spot + 1] }
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f).pointerInput(Unit) {
                detectTapGestures { tap ->
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val dx = tap.x - c.x
                    val dy = tap.y - c.y
                    val r = sqrt(dx * dx + dy * dy) / (size.width / 2f)
                    if (r < 0.34f || r > 1f) return@detectTapGestures
                    val angle = (atan2(dx, -dy) + 2 * PI) % (2 * PI)
                    val place = ((angle / (2 * PI / 12)).roundToInt()) % 12
                    pick(Circle.keyAt(place, minor = r < 0.62f))
                }
            },
        ) {
            val radius = size.width / 2f
            val sweep = 28f
            fun ring(mid: Float, width: Float, index: Int, fill: Color) {
                val start = -90f + index * 30f - sweep / 2
                drawArc(fill, start, sweep, false, topLeft = Offset(radius - mid, radius - mid), size = Size(mid * 2, mid * 2), style = Stroke(width))
            }
            val outerMid = radius * 0.80f
            val outerW = radius * 0.36f
            val innerMid = radius * 0.47f
            val innerW = radius * 0.26f
            for (i in 0 until 12) {
                val outerFill = when { !key.minor && i == center -> home; romanOf(i, false) != null -> near; else -> idle }
                val innerFill = when { key.minor && i == center -> home; romanOf(i, true) != null -> near; else -> idle }
                ring(outerMid, outerW, i, outerFill)
                ring(innerMid, innerW, i, innerFill)
                for (minorRing in listOf(false, true)) {
                    val mid = if (minorRing) innerMid else outerMid
                    val angle = (-90.0 + i * 30.0) * PI / 180.0
                    val cx = radius + (mid * kotlin.math.cos(angle)).toFloat()
                    val cy = radius + (mid * kotlin.math.sin(angle)).toFloat()
                    val roman = romanOf(i, minorRing)
                    val isHome = (key.minor == minorRing) && i == center
                    val color = if (isHome) scheme.onPrimary else scheme.onSurface
                    val label = measurer.measure(
                        if (minorRing) Circle.MINOR_LABELS[i] else Circle.MAJOR_LABELS[i],
                        TextStyle(fontSize = if (minorRing) 11.sp else 15.sp, fontWeight = if (isHome) FontWeight.Bold else FontWeight.Medium, color = color, textAlign = TextAlign.Center),
                    )
                    val numeral = roman?.let { measurer.measure(it, TextStyle(fontSize = 9.sp, color = color.copy(alpha = 0.75f))) }
                    val total = label.size.height + (numeral?.size?.height ?: 0)
                    drawText(label, topLeft = Offset(cx - label.size.width / 2f, cy - total / 2f))
                    if (numeral != null) drawText(numeral, topLeft = Offset(cx - numeral.size.width / 2f, cy - total / 2f + label.size.height))
                }
            }
        }
        // the middle of the wheel: the key
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(key.name, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(if (key.minor) "minor" else "major", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- 3. progression builder ---------------------------------------------------------------------------------------------

@Composable
private fun ProgressionCard(
    key: MusicKey,
    onKey: (MusicKey) -> Unit,
    onHear: (String) -> Unit,
    onShowChord: (String) -> Unit,
    onOpenIdea: (String) -> Unit = {},
) {
    val container = rememberContainer()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val tokens = settings.progression
    val chords = remember(key, tokens) { tokens.map { Theory.resolve(key, it) ?: "?" } }
    var sevenths by rememberSaveable { mutableStateOf(false) }
    var loop by rememberSaveable { mutableStateOf(true) }
    var playing by remember { mutableStateOf(false) }
    var bar by remember { mutableIntStateOf(-1) }
    var selected by remember { mutableIntStateOf(-1) }
    var sessionMenu by remember { mutableStateOf(false) }
    var creatingSession by remember { mutableStateOf(false) }
    var sentTo by remember { mutableStateOf<String?>(null) }
    val rows by remember { container.repo.rows("", false) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val bpm = settings.bpm
    val barSec = TheoryPlayback.barSec(bpm)

    fun setTokens(list: List<String>) { container.settings.update { it.copy(progression = list) } }
    fun stopPlaying() { SoundPreview.stop(); playing = false; bar = -1 }
    fun play() {
        val real = chords.filter { it != "?" }
        if (real.isEmpty()) return
        playing = true
        scope.launch { SoundPreview.playEvents(TheoryPlayback.progression(real, bpm), previewSound(settings.keySound), loop = loop, loopSec = real.size * barSec) }
    }
    // changing anything stops what is playing: it was made from the old chords
    LaunchedEffect(chords, bpm, loop, key) { if (playing) stopPlaying() }
    LaunchedEffect(playing) {
        while (playing) {
            val pos = SoundPreview.positionSec()
            if (pos == null) { if (!loop) { playing = false; bar = -1 }; delay(60); continue }
            bar = (pos / barSec).toInt().coerceIn(0, (chords.size - 1).coerceAtLeast(0))
            delay(40)
        }
    }
    DisposableEffect(Unit) { onDispose { SoundPreview.stop() } }

    var noteMenuOpen by remember { mutableStateOf(false) }
    var modeMenuOpen by remember { mutableStateOf(false) }
    val currentRootName = Spelling.ROOTS.firstOrNull { Spelling.pitchClass(it) == key.tonic } ?: Spelling.name(key.tonic, false)

    Collapsible(
        "Progression builder", stateKey = "theory-progression",
        summary = if (tokens.isEmpty()) "Build a chord progression" else "${key.name} · ${chords.joinToString(" ")}",
    ) {
        // the key: note and mode dropdowns on the same line
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { noteMenuOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Key: $currentRootName", modifier = Modifier.weight(1f), maxLines = 1)
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = noteMenuOpen, onDismissRequest = { noteMenuOpen = false }) {
                    Spelling.ROOTS.forEach { r ->
                        DropdownMenuItem(
                            text = { Text(r) },
                            onClick = {
                                noteMenuOpen = false
                                onKey(MusicKey(Spelling.pitchClass(r), key.minor))
                            },
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { modeMenuOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(if (key.minor) "Minor" else "Major", modifier = Modifier.weight(1f), maxLines = 1)
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = modeMenuOpen, onDismissRequest = { modeMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Major") },
                        onClick = {
                            modeMenuOpen = false
                            onKey(MusicKey(key.tonic, false))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Minor") },
                        onClick = {
                            modeMenuOpen = false
                            onKey(MusicKey(key.tonic, true))
                        },
                    )
                }
            }
        }
        // ideas to start from
        Text("Start from", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(Theory.PROGRESSIONS.filter { it.minor == key.minor }) { p ->
                FilterChip(selected = tokens == p.steps, onClick = { setTokens(p.steps); selected = -1 }, label = { Text(p.name) })
            }
        }
        Theory.PROGRESSIONS.firstOrNull { it.steps == tokens && it.minor == key.minor }?.let { Text(it.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        // the progression itself
        if (tokens.isEmpty()) {
            Text("Nothing yet. Add chords below, or start from one of the ideas above.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                items(tokens.size) { i ->
                    val on = playing && bar == i
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = when { on -> MaterialTheme.colorScheme.primary; selected == i -> MaterialTheme.colorScheme.primaryContainer; else -> MaterialTheme.colorScheme.surfaceContainerHigh },
                    ) {
                        Row(Modifier.clickable { selected = i; if (chords[i] != "?") onHear(chords[i]) }.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.widthIn(min = 48.dp)) {
                                val ink = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                Text(tokens[i], style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.7f))
                                Text(chords[i], style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                            }
                            IconButton(onClick = { setTokens(tokens.filterIndexed { n, _ -> n != i }); if (selected == i) selected = -1 }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Close, "Remove ${chords[i]}", Modifier.size(16.dp), tint = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledIconButton(onClick = { if (playing) stopPlaying() else play() }, enabled = chords.any { it != "?" }) {
                    Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "Stop" else "Play the progression")
                }
                FilterChip(selected = loop, onClick = { loop = !loop }, label = { Text("Loop") })
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { container.settings.update { it.copy(bpm = (it.bpm - 4).coerceIn(30, 300)) } }) { Icon(Icons.Filled.Remove, "Slower") }
                Text("$bpm BPM", style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = { container.settings.update { it.copy(bpm = (it.bpm + 4).coerceIn(30, 300)) } }) { Icon(Icons.Filled.Add, "Faster") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                selected.takeIf { it in chords.indices && chords[it] != "?" }?.let { i -> TextButton(onClick = { onShowChord(chords[i]) }) { Text("Fingerings for ${chords[i]}") } }
                Box {
                    TextButton(onClick = { sessionMenu = true }, enabled = chords.any { it != "?" }) { Text("Use in a session...") }
                    DropdownMenu(expanded = sessionMenu, onDismissRequest = { sessionMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("New session...") },
                            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                            onClick = {
                                sessionMenu = false
                                creatingSession = true
                            },
                        )
                        rows.take(8).forEach { r ->
                            DropdownMenuItem(
                                text = { Text(r.title) },
                                onClick = {
                                    sessionMenu = false
                                    scope.launch { container.repo.setChordSet(r.id, chords.filter { it != "?" }.distinct()); sentTo = r.title }
                                },
                            )
                        }
                    }
                }
                TextButton(onClick = { setTokens(emptyList()); selected = -1 }) { Text("Clear") }
            }
            sentTo?.let { Text("Chords sent to $it: they are its chord set now.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.studio.good) }
        }

        // adding chords
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Add a chord", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            FilterChip(selected = sevenths, onClick = { sevenths = !sevenths }, label = { Text("7ths") })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Theory.diatonic(key, sevenths).forEach { c -> DegreeCard(c.roman, c.name, c.role, onHear = { onHear(c.name) }, onAdd = { setTokens(tokens + c.roman) }) }
        }
        Hint("Each chord plays for a bar of four beats. The numerals stay the same when you change key, so a progression you like can be heard in any key.")
    }

    if (creatingSession) {
        TextPromptDialog(
            title = "New session",
            label = "Title",
            initial = StudioRepository.defaultTitle(),
            confirm = "Create",
            onConfirm = { title ->
                creatingSession = false
                scope.launch {
                    val cleanTitle = title.ifBlank { StudioRepository.defaultTitle() }
                    val id = container.repo.newIdea(cleanTitle)
                    container.repo.setChordSet(id, chords.filter { it != "?" }.distinct())
                    container.repo.setMeta(id, bpm, key.name)
                    sentTo = cleanTitle
                    onOpenIdea(id)
                }
            },
            onDismiss = { creatingSession = false },
        )
    }
}

// ---- 4. scales ----------------------------------------------------------------------------------------------------------------

@Composable
private fun ScalesCard() {
    val container = rememberContainer()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var root by rememberSaveable { mutableStateOf("A") }
    var scaleId by rememberSaveable { mutableStateOf("minpent") }
    var onPiano by rememberSaveable { mutableStateOf(false) }
    var both by rememberSaveable { mutableStateOf(false) }
    val scale = Scales.find(scaleId)
    val rootPc = Spelling.pitchClass(root)
    val names = remember(root, scaleId) { Scales.names(root, scale) }
    val pcs = remember(root, scaleId) { Scales.pitchClasses(rootPc, scale) }
    val tuning = Tunings.find(settings.tuningId, settings.customTunings).takeIf { !it.isChromatic } ?: Tunings.find(Tunings.DEFAULT_ID, emptyList())
    val nameOf = remember(root, scaleId) { pcs.zip(names).toMap() }

    val minMidi = tuning.notes.minOrNull() ?: 40
    val maxMidi = (tuning.notes.maxOrNull() ?: 64) + 12
    val guitarLow = (minMidi + 12).coerceAtMost((maxMidi - 23).coerceAtLeast(minMidi))
    val scaleRunMidis = remember(rootPc, scale, both, onPiano, guitarLow) {
        Scales.runMidis(rootPc, scale, if (onPiano) 60 else guitarLow, both)
    }

    // playback & highlighting state
    var playingMidis by remember { mutableStateOf<List<Int>>(emptyList()) }
    var playingStartStep by remember { mutableIntStateOf(-1) }
    var playingNoteSec by remember { mutableStateOf(0.4) }
    var activeMidi by remember { mutableStateOf<Int?>(null) }
    var activeStepIndex by remember { mutableIntStateOf(-1) }
    var heardMidi by remember { mutableStateOf<Int?>(null) }

    fun playNotes(midis: List<Int>, noteSec: Double = 0.4, startStep: Int = -1) {
        playingMidis = midis
        playingNoteSec = noteSec
        playingStartStep = startStep
        activeMidi = midis.firstOrNull()
        activeStepIndex = startStep
        scope.launch {
            SoundPreview.playEvents(TheoryPlayback.run(midis, noteSec), previewSound(settings.keySound))
        }
    }

    fun stopPreview() {
        SoundPreview.stop()
        playingMidis = emptyList()
        activeMidi = null
        activeStepIndex = -1
    }

    LaunchedEffect(playingMidis, playingStartStep, playingNoteSec) {
        if (playingMidis.isEmpty()) {
            activeMidi = null
            activeStepIndex = -1
            return@LaunchedEffect
        }
        var started = false
        var waitTicks = 0
        while (playingMidis.isNotEmpty()) {
            val pos = SoundPreview.positionSec()
            if (pos == null) {
                if (!started && waitTicks < 25) {
                    waitTicks++
                    delay(25)
                    continue
                }
                break
            }
            started = true
            val idx = (pos / playingNoteSec).toInt()
            if (idx in playingMidis.indices) {
                activeMidi = playingMidis[idx]
                activeStepIndex = if (playingStartStep >= 0) playingStartStep + idx else -1
            } else {
                break
            }
            delay(25)
        }
        playingMidis = emptyList()
        activeMidi = null
        activeStepIndex = -1
    }

    // practising by listening
    val reading by container.tuner.reading.collectAsStateWithLifecycle()
    val tunerListening by container.tuner.listening.collectAsStateWithLifecycle()
    val session by container.recording.session.collectAsStateWithLifecycle()
    val tunerOwner = remember { Any() }
    var practice by remember { mutableStateOf<ScalePractice?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var wrong by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val recording = session.phase != RecPhase.IDLE

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) error = container.tuner.start(tunerOwner) else error = "Microphone permission is needed to listen."
        if (error == null) { practice = ScalePractice(Scales.run(rootPc, scale, both)); progress = 0; wrong = null }
    }
    fun beginPractice() {
        error = null
        if (recording) return
        stopPreview()
        if (!container.tuner.hasPermission()) { permission.launch(Manifest.permission.RECORD_AUDIO); return }
        error = container.tuner.start(tunerOwner)
        if (error == null) { practice = ScalePractice(Scales.run(rootPc, scale, both)); progress = 0; wrong = null }
    }
    fun endPractice() { container.tuner.stop(tunerOwner); practice = null; wrong = null; heardMidi = null }
    // if another listener (such as chord identification or recording) takes over the microphone, end scale practice
    LaunchedEffect(tunerListening, recording) {
        if ((recording || !container.tuner.isOwnedBy(tunerOwner)) && practice != null) {
            if (recording) container.tuner.stop(tunerOwner)
            practice = null
            wrong = null
            heardMidi = null
        }
    }
    // a new scale or root means starting the practice again
    LaunchedEffect(root, scaleId, both) {
        if (practice != null) endPractice()
        if (playingMidis.isNotEmpty()) stopPreview()
    }
    // each note heard goes to the practice, which decides if it is the one asked for
    LaunchedEffect(reading) {
        val p = practice
        if (p == null) {
            heardMidi = null
            return@LaunchedEffect
        }
        val r = reading
        val midiInt = r?.let { n ->
            val midi = 69 + 12 * ln(n.frequency / 440.0) / ln(2.0)
            if (kotlin.math.abs(midi - midi.roundToInt()) <= 0.4) midi.roundToInt() else null
        }
        heardMidi = midiInt
        val pc = midiInt?.let { Math.floorMod(it, 12) }
        when (p.hear(pc)) {
            ScalePractice.Verdict.RIGHT -> { progress = p.index; wrong = null }
            ScalePractice.Verdict.WRONG -> wrong = p.lastWrong
            ScalePractice.Verdict.NONE -> Unit
        }
    }
    DisposableEffect(Unit) { onDispose { container.tuner.stop(tunerOwner); SoundPreview.stop() } }

    val displayMidi = activeMidi ?: heardMidi
    var rootMenuOpen by remember { mutableStateOf(false) }
    var scaleMenuOpen by remember { mutableStateOf(false) }

    Collapsible("Scales", summary = "$root ${scale.name}", stateKey = "theory-scales") {
        DisposableEffect(Unit) { onDispose { endPractice(); stopPreview() } }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(0.42f)) {
                OutlinedButton(
                    onClick = { rootMenuOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Root: $root", modifier = Modifier.weight(1f), maxLines = 1)
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = rootMenuOpen, onDismissRequest = { rootMenuOpen = false }) {
                    Spelling.ROOTS.forEach { r ->
                        DropdownMenuItem(
                            text = { Text(r) },
                            onClick = {
                                root = r
                                rootMenuOpen = false
                            },
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(0.58f)) {
                OutlinedButton(
                    onClick = { scaleMenuOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(scale.name, modifier = Modifier.weight(1f), maxLines = 1)
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = scaleMenuOpen, onDismissRequest = { scaleMenuOpen = false }) {
                    Scales.ALL.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(s.name) },
                            onClick = {
                                scaleId = s.id
                                scaleMenuOpen = false
                            },
                        )
                    }
                }
            }
        }
        Text("$root ${scale.name}: ${scale.blurb}.", style = MaterialTheme.typography.bodyMedium)

        // the notes, as a row that doubles as the practice track
        val run = practice?.targets
        val shown = run ?: Scales.run(rootPc, scale, both)
        val fallbackStep = if (activeStepIndex == -1 && displayMidi != null) {
            val exactIdx = scaleRunMidis.indexOf(displayMidi)
            if (exactIdx >= 0) exactIdx else shown.indexOfFirst { it == Math.floorMod(displayMidi, 12) }
        } else -1
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEachIndexed { i, pc ->
                val done = practice != null && i < progress
                val next = practice != null && i == progress
                val isPlayingStep = i == activeStepIndex || i == fallbackStep
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isPlayingStep -> MaterialTheme.colorScheme.tertiary
                        next -> MaterialTheme.colorScheme.primary
                        done -> MaterialTheme.studio.good.copy(alpha = 0.35f)
                        pc == rootPc -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ) {
                    Text(
                        nameOf[pc] ?: Spelling.name(pc, false), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        color = when {
                            isPlayingStep -> MaterialTheme.colorScheme.onTertiary
                            next -> MaterialTheme.colorScheme.onPrimary
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.clickable {
                            val baseLow = if (onPiano) 60 else guitarLow
                            val targetMidi = scaleRunMidis.getOrElse(i) { baseLow + Math.floorMod(pc - baseLow, 12) }
                            playNotes(listOf(targetMidi), noteSec = 0.6, startStep = i)
                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // listening practice
        if (recording) Notice("A recording is in progress. Finish it before listening.")
        error?.let { Notice(it) }
        val p = practice
        if (p == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = ::beginPractice,
                    enabled = !recording,
                    modifier = Modifier.weight(1f, fill = false),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Filled.Hearing, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Practice: listen to me", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        if (playingMidis.size > 1) stopPreview()
                        else playNotes(scaleRunMidis, noteSec = 0.4, startStep = 0)
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    val isPlayingRun = playingMidis.size > 1
                    Icon(if (isPlayingRun) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(if (isPlayingRun) "Stop" else "Hear it", maxLines = 1, softWrap = false)
                }
            }
            FilterChip(selected = both, onClick = { both = !both }, label = { Text("Up and back down") })
        } else {
            Text(
                when {
                    p.done -> "Scale complete. Well played."
                    wrong != null -> "That was ${Spelling.name(wrong!!, Spelling.prefersFlats(root))}. Next is ${nameOf[p.next] ?: ""}."
                    else -> "Play ${nameOf[p.next] ?: ""}"
                },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                color = when { p.done -> MaterialTheme.studio.good; wrong != null -> MaterialTheme.studio.record; else -> MaterialTheme.colorScheme.primary },
            )
            Text(
                "It listens for each note in turn, in any octave. Let each one ring for a moment.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = ::endPractice) { Text("Stop") }
                if (p.done) Button(onClick = { endPractice(); beginPractice() }) { Text("Again") }
            }
        }

        // what to play
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Where to play it", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            FilterChip(selected = !onPiano, onClick = { onPiano = false }, label = { Text("Guitar") })
            FilterChip(selected = onPiano, onClick = { onPiano = true }, label = { Text("Piano") })
        }
        if (onPiano) {
            PianoDiagram(rootPc, pcs.toSet(), nameOf, activeMidi = displayMidi) { midi ->
                playNotes(listOf(midi), noteSec = 0.6, startStep = -1)
            }
        } else {
            Text(tuning.summary + if (tuning.name.isNotBlank()) "  (${tuning.name})" else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Fretboard(rootPc, scale, tuning.notes, nameOf, activeMidi = displayMidi) { midi ->
                playNotes(listOf(midi), noteSec = 0.6, startStep = -1)
            }
        }
        Hint("Tap a note to hear it. The root is filled in; the other scale notes are outlined.")
    }
}

/** A guitar neck lying flat (the high string on top), with a dot wherever the scale has a note. */
@Composable
private fun Fretboard(
    rootPc: Int,
    scale: com.naryzach.pocketstudio.music.ScaleDef,
    tuning: List<Int>,
    nameOf: Map<Int, String>,
    activeMidi: Int? = null,
    onNote: (Int) -> Unit,
) {
    val frets = 12
    val strings = tuning.size
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val notes = remember(rootPc, scale, tuning) { Scales.fretboard(rootPc, scale, tuning, frets) }
    val tap by androidx.compose.runtime.rememberUpdatedState(onNote)
    val rowH = 30.dp
    Canvas(
        Modifier.fillMaxWidth().height(rowH * strings + 22.dp).pointerInput(tuning) {
            detectTapGestures { p ->
                val nutW = 22.dp.toPx()
                val cellW = (size.width - nutW) / (frets + 1)
                val col = ((p.x - nutW) / cellW + 0.5f).toInt().coerceIn(0, frets)
                val row = (p.y / rowH.toPx()).toInt().coerceIn(0, strings - 1)
                val string = strings - 1 - row
                if (col in notes[string]) tap(tuning[string] + col)
            }
        },
    ) {
        val nutW = 22.dp.toPx()
        val cellW = (size.width - nutW) / (frets + 1)
        val rowPx = rowH.toPx()
        // frets
        for (f in 0..frets + 1) {
            val x = nutW + (f - 0.5f) * cellW + cellW / 2f
            if (f in 1..frets + 1) drawLine(scheme.outlineVariant, Offset(nutW + (f - 1) * cellW + cellW / 2f, rowPx / 2), Offset(nutW + (f - 1) * cellW + cellW / 2f, rowPx * strings - rowPx / 2), if (f == 1) 4.dp.toPx() else 1.dp.toPx())
        }
        // inlay markers under the strings
        for (f in listOf(3, 5, 7, 9, 12)) {
            val x = nutW + f * cellW
            val t = measurer.measure("$f", TextStyle(fontSize = 10.sp, color = scheme.onSurfaceVariant))
            drawText(t, topLeft = Offset(x - t.size.width / 2f + 0f, rowPx * strings + 2.dp.toPx()))
        }
        for (row in 0 until strings) {
            val string = strings - 1 - row
            val y = row * rowPx + rowPx / 2
            drawLine(scheme.outline, Offset(nutW, y), Offset(size.width, y), (1 + string * 0.25f).dp.toPx())
            val open = measurer.measure(Tunings.noteName(tuning[string]), TextStyle(fontSize = 11.sp, color = scheme.onSurfaceVariant))
            drawText(open, topLeft = Offset(2.dp.toPx(), y - open.size.height / 2f))
            for (fret in notes[string]) {
                val x = nutW + fret * cellW + cellW / 2f - (if (fret == 0) cellW / 2f - 2.dp.toPx() else 0f)
                val midi = tuning[string] + fret
                val pc = Math.floorMod(midi, 12)
                val isRoot = pc == rootPc
                val isLit = activeMidi != null && midi == activeMidi
                val r = 11.dp.toPx()
                if (isLit) {
                    drawCircle(scheme.tertiary.copy(alpha = 0.35f), 14.dp.toPx(), Offset(x, y))
                    drawCircle(scheme.tertiary, r, Offset(x, y))
                } else if (isRoot) {
                    drawCircle(scheme.primary, r, Offset(x, y))
                } else {
                    drawCircle(scheme.primary, r, Offset(x, y), style = Stroke(1.5.dp.toPx())).also { drawCircle(scheme.surface, r - 1.5.dp.toPx(), Offset(x, y)) }
                }
                val label = measurer.measure(
                    nameOf[pc] ?: Spelling.name(pc, false),
                    TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = when { isLit -> scheme.onTertiary; isRoot -> scheme.onPrimary; else -> scheme.onSurface }),
                )
                drawText(label, topLeft = Offset(x - label.size.width / 2f, y - label.size.height / 2f))
            }
        }
    }
}

/** Two octaves of piano keys with the notes of the scale marked. */
@Composable
private fun PianoDiagram(
    rootPc: Int,
    scale: Set<Int>,
    nameOf: Map<Int, String>,
    activeMidi: Int? = null,
    onNote: (Int) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val tap by androidx.compose.runtime.rememberUpdatedState(onNote)
    val targetPianoMidi = activeMidi?.let { if (it in 60..83) it else 60 + Math.floorMod(it, 12) }
    Canvas(
        Modifier.fillMaxWidth().height(120.dp).pointerInput(Unit) {
            detectTapGestures { p ->
                val geo = KeyboardGeometry(60, 2, size.width.toFloat(), size.height.toFloat())
                geo.keyAt(p.x, p.y)?.let { midi -> if (Math.floorMod(midi, 12) in scale) tap(midi) }
            }
        },
    ) {
        val geo = KeyboardGeometry(60, 2, size.width, size.height)
        geo.whites.forEachIndexed { i, midi ->
            val pc = Math.floorMod(midi, 12)
            val x = geo.whiteLeft(i)
            val lit = pc in scale
            val isPlaying = targetPianoMidi == midi
            drawRect(
                when {
                    isPlaying -> scheme.tertiary
                    pc == rootPc -> scheme.primary
                    lit -> scheme.primaryContainer
                    else -> Color(0xFFFAF8F2)
                },
                Offset(x + 0.5f, 0f),
                Size(geo.keyWidth - 1f, size.height),
            )
            drawLine(Color(0xFF9A9A94), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            if (lit) {
                val t = measurer.measure(
                    nameOf[pc] ?: "",
                    TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isPlaying -> scheme.onTertiary
                            pc == rootPc -> scheme.onPrimary
                            else -> Color(0xFF1C1C1E)
                        },
                    ),
                )
                drawText(t, topLeft = Offset(x + (geo.keyWidth - t.size.width) / 2, size.height - t.size.height - 6.dp.toPx()))
            }
        }
        for (b in geo.blacks) {
            val pc = Math.floorMod(b.midi, 12)
            val lit = pc in scale
            val isPlaying = targetPianoMidi == b.midi
            drawRect(
                when {
                    isPlaying -> scheme.tertiary
                    pc == rootPc -> scheme.primary
                    lit -> scheme.primary.copy(alpha = 0.65f)
                    else -> Color(0xFF1C1C1E)
                },
                Offset(b.centerX - geo.blackWidth / 2, 0f),
                Size(geo.blackWidth, geo.blackHeight),
            )
            if (lit) {
                val t = measurer.measure(
                    nameOf[pc] ?: "",
                    TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = if (isPlaying) scheme.onTertiary else Color.White),
                )
                drawText(t, topLeft = Offset(b.centerX - t.size.width / 2f, geo.blackHeight - t.size.height - 4.dp.toPx()))
            }
        }
        drawLine(Color(0xFF9A9A94), Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1.dp.toPx())
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
