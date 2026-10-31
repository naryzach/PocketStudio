@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.loops

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.Loops
import com.naryzach.pocketstudio.data.ChordOption
import com.naryzach.pocketstudio.music.ChordVoicing
import com.naryzach.pocketstudio.ui.containerViewModel
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Drum beats, bass lines and synth pads made to fit the session: pick the tempo, how many bars and the chords, hear a loop, and add it
 * to the mix as a layer. Pads and bass follow the chords (the lyrics', the session's, a ready-made progression, or typed in).
 */
@Composable
fun LoopsScreen(ideaId: String, onBack: () -> Unit) {
    val vm = containerViewModel<LoopsViewModel>(key = "loops-$ideaId") { LoopsViewModel(it, ideaId) }
    val idea by vm.idea.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    val bpm by vm.bpm.collectAsStateWithLifecycle()
    val bars by vm.bars.collectAsStateWithLifecycle()
    val chords by vm.chords.collectAsStateWithLifecycle()
    val chordSource by vm.chordSource.collectAsStateWithLifecycle()
    val options by vm.options.collectAsStateWithLifecycle()
    val previewing by vm.previewing.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val longestMs by vm.longestMs.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var typing by remember { mutableStateOf(false) }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }
    DisposableEffect(Unit) { onDispose { vm.stopPreview() } }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(idea?.title?.takeIf { it.isNotBlank() }?.let { "Loops · $it" } ?: "Loops", maxLines = 1) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TempoAndLength(
                bpm = bpm, sessionBpm = idea?.bpm ?: 0, bars = bars, chordCount = chords.size,
                wholeMixBars = ceil(longestMs * bpm / (Loops.BEATS * 60000.0)).toInt(),
                onBpm = vm::setBpm, onBars = vm::setBars,
            )

            val tabs = Loops.Kind.entries
            TabRow(selectedTabIndex = tabs.indexOf(kind)) {
                tabs.forEach { k -> Tab(selected = k == kind, onClick = { vm.selectKind(k) }, text = { Text(k.label) }) }
            }

            if (kind != Loops.Kind.DRUMS) {
                ChordsCard(chords = chords, source = chordSource, options = options, onPick = vm::choose, onType = { typing = true })
            }

            busy?.let {
                Text(it, style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Loops.of(kind).forEach { style ->
                    StyleRow(
                        style = style, playing = previewing == style.id, enabled = busy == null,
                        onPreview = { vm.togglePreview(style) }, onAdd = { vm.add(style) },
                    )
                }
            }

            Text(
                "Made from the session's tempo and chords, one chord a bar, and added as a layer in the mix. " +
                    "The pencil on the layer opens its notes, to change them.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (typing) {
        TypeChordsDialog(initial = chords.joinToString(" "), onUse = { vm.chooseTyped(it); typing = false }, onDismiss = { typing = false })
    }
}

@Composable
private fun TempoAndLength(bpm: Int, sessionBpm: Int, bars: Int, chordCount: Int, wholeMixBars: Int, onBpm: (Int) -> Unit, onBars: (Int) -> Unit) {
    var slider by remember(bpm) { mutableFloatStateOf(bpm.toFloat()) }
    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tempo", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("${slider.roundToInt()} BPM", style = MaterialTheme.typography.titleSmall)
            }
            Slider(
                value = slider, onValueChange = { slider = it }, onValueChangeFinished = { onBpm(slider.roundToInt()) },
                valueRange = Loops.MIN_BPM.toFloat()..Loops.MAX_BPM.toFloat(),
            )
            when {
                sessionBpm <= 0 -> Hint("This session has no tempo yet: the first loop you add sets it.")
                sessionBpm != bpm -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "The session is at $sessionBpm BPM; a loop at another tempo will not line up with it.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onBpm(sessionBpm) }) { Text("Match") }
                }
                else -> Hint("Same as the session.")
            }
            Text("Length", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
            // a whole round of the chords is always on offer, and so is a loop that runs as long as the mix
            val whole = wholeMixBars.takeIf { it in 2..Loops.MAX_BARS }
            val lengths = (listOf(2, 4, 8, 16) + bars + chordCount.coerceIn(1, Loops.MAX_BARS) + listOfNotNull(whole)).distinct().sorted()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                lengths.forEach { n ->
                    FilterChip(selected = n == bars, onClick = { onBars(n) }, label = { Text(if (n == whole) "$n bars · whole mix" else "$n bars") })
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun ChordsCard(chords: List<String>, source: String, options: List<ChordOption>, onPick: (ChordOption) -> Unit, onType: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Chords", style = MaterialTheme.typography.titleSmall)
                    if (source.isNotBlank()) Hint(source)
                }
                Box {
                    TextButton(onClick = { open = true }) { Text("Change") }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        options.forEach { o ->
                            DropdownMenuItem(
                                text = { Column { Text(o.label); Hint(o.chords.joinToString(" ")) } },
                                onClick = { open = false; onPick(o) },
                            )
                        }
                        DropdownMenuItem(text = { Text("Type your own...") }, onClick = { open = false; onType() })
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chords.forEach { chord ->
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(chord, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleRow(style: Loops.Style, playing: Boolean, enabled: Boolean, onPreview: () -> Unit, onAdd: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp,
        color = if (playing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPreview) {
                Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "Stop" else "Hear ${style.label}", tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(style.label, style = MaterialTheme.typography.titleSmall)
                Text(style.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = onAdd, enabled = enabled, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add", maxLines = 1)
            }
        }
    }
}

@Composable
internal fun TypeChordsDialog(initial: String, onUse: (String) -> Unit, onDismiss: () -> Unit, label: String = "One chord a bar") {
    // the chords already there are selected, so typing replaces them; the keyboard is up straight away
    var text by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    val tokens = text.text.split(Regex("[\\s,|]+")).filter { it.isNotBlank() }
    val unknown = tokens.filter { ChordVoicing.parts(it) == null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your chords") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // asked from inside the dialog, once its field exists; if the window is not ready the field simply waits to be tapped
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.focusRequester(focus),
                    label = { Text(label) }, placeholder = { Text("Am F C G") },
                )
                if (unknown.isNotEmpty()) Text("Not a chord: ${unknown.joinToString(" ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                else Hint("Spaces or commas between them, for example Am F C G7.")
            }
        },
        confirmButton = { TextButton(onClick = { onUse(text.text) }, enabled = tokens.isNotEmpty() && unknown.isEmpty()) { Text("Use") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
