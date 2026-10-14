package com.naryzach.pocketstudio.ui.idea

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.naryzach.pocketstudio.music.Chords

private val SECTIONS = listOf("Intro", "Verse", "Pre-chorus", "Chorus", "Bridge", "Solo", "Outro")
private val STARTER_CHORDS = listOf("C", "G", "Am", "F", "D", "Em", "A", "E", "Dm", "Bm")

/** Puts [text] at the cursor (replacing any selection) and leaves the cursor after it. */
internal fun insertAtCursor(v: TextFieldValue, text: String): TextFieldValue {
    val start = v.selection.min.coerceIn(0, v.text.length)
    val end = v.selection.max.coerceIn(0, v.text.length)
    return TextFieldValue(v.text.substring(0, start) + text + v.text.substring(end), TextRange(start + text.length))
}

/** Puts a "[Verse]" heading at the cursor, on its own line, and leaves the cursor underneath it. */
internal fun insertSection(v: TextFieldValue, name: String): TextFieldValue {
    val at = v.selection.start.coerceIn(0, v.text.length)
    val before = v.text.substring(0, at)
    val after = v.text.substring(at)
    val lead = if (before.isEmpty() || before.endsWith("\n\n")) "" else if (before.endsWith("\n")) "\n" else "\n\n"
    val heading = "$lead[$name]\n"
    return TextFieldValue(before + heading + after, TextRange(before.length + heading.length))
}

/**
 * The lyrics, in two modes: Write (a text box with one-tap sections and chords) and Chords (the song laid out with each chord over its
 * word, with transpose and capo).
 */
@Composable
fun LyricsPane(
    value: TextFieldValue?,
    onChange: (TextFieldValue) -> Unit,
    capo: Int,
    onCapo: (Int) -> Unit,
    musicalKey: String,
    onTranspose: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (value == null) return
    var mode by rememberSaveable { mutableStateOf(0) }
    var picking by remember { mutableStateOf(false) }
    var diagram by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    val chordsInSong = remember(value.text) { Chords.chordsIn(value.text) }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Write") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Chords") })
        }

        if (mode == 0) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SECTIONS) { name -> AssistChip(onClick = { onChange(insertSection(value, name)) }, label = { Text("+ $name") }) }
            }
            // the song's own chords first, then the key's chords, then the usual suspects
            val suggestions = remember(value.text, musicalKey) { (chordsInSong + Chords.keyChords(musicalKey) + STARTER_CHORDS).distinct().take(14) }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { AssistChip(onClick = { picking = true }, label = { Text("Chord...") }) }
                items(suggestions) { c -> AssistChip(onClick = { onChange(insertAtCursor(value, "[$c]")) }, label = { Text(c) }) }
            }
            OutlinedTextField(
                value = value, onValueChange = onChange,
                placeholder = { Text("Write lyrics here. Put a chord before the word it falls on, like [Am]Walking [G]down. Everything is saved as you go.") },
                textStyle = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            val plain = Chords.stripChords(value.text)
            val words = plain.split(Regex("\\s+")).count { it.isNotBlank() && !(it.startsWith("[") && it.endsWith("]")) }
            val lines = if (plain.isBlank()) 0 else plain.lines().count { it.isNotBlank() }
            Text(
                "$words words · $lines lines" + if (chordsInSong.isNotEmpty()) " · ${chordsInSong.size} chords" else "",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Transpose", style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = { onTranspose(-1) }) { Icon(Icons.Filled.Remove, "Down a semitone") }
                IconButton(onClick = { onTranspose(1) }) { Icon(Icons.Filled.Add, "Up a semitone") }
                Box(Modifier.weight(1f))
                Text("Capo", style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = { onCapo((capo - 1).coerceAtLeast(0)) }) { Icon(Icons.Filled.Remove, "Capo down") }
                Text(if (capo == 0) "off" else "$capo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.size(width = 32.dp, height = 24.dp))
                IconButton(onClick = { onCapo((capo + 1).coerceAtMost(11)) }) { Icon(Icons.Filled.Add, "Capo up") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    val best = Chords.suggestCapo(chordsInSong)
                    onCapo(best)
                    val shapes = chordsInSong.map { Chords.shapeWithCapo(it, best) }
                    hint = if (chordsInSong.isEmpty()) "Add some chords first." else if (best == 0) "No capo makes it easier: the chords are already friendly." else "Capo $best turns the chords into ${shapes.joinToString(", ")}."
                }) { Text("Suggest a capo") }
            }
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (capo > 0) Text("Showing the shapes to play with the capo on fret $capo. It sounds as written.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (chordsInSong.isEmpty()) {
                    Text("No chords in the lyrics yet. In Write mode, tap a chord to put it at the cursor.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ChordLyricsView(value.text, capo, Modifier.fillMaxWidth(), onChordClick = { diagram = it })
                }
            }
        }
    }

    if (picking) ChordPickerDialog(onPick = { onChange(insertAtCursor(value, "[$it]")); picking = false }, onDismiss = { picking = false })
    diagram?.let { ChordDiagramDialog(it, capo) { diagram = null } }
}
