@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.idea

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
 * The chords offered while writing: the ones picked for this session if there are any, otherwise the song's own, then the key's, then the
 * usual suspects.
 */
internal fun mainChords(sessionChords: List<String>, songChords: List<String>, musicalKey: String): List<String> =
    if (sessionChords.isNotEmpty()) sessionChords else (songChords + Chords.keyChords(musicalKey) + STARTER_CHORDS).distinct().take(12)

/**
 * The lyrics, in two modes: Write (a text box with a Sections menu and a Chords menu, all on one toolbar line) and Chords (the song laid
 * out with each chord over its word, with a Transpose & capo menu).
 */
@Composable
fun LyricsPane(
    value: TextFieldValue?,
    onChange: (TextFieldValue) -> Unit,
    capo: Int,
    onCapo: (Int) -> Unit,
    musicalKey: String,
    onTranspose: (Int) -> Unit,
    sessionChords: List<String>,
    onSessionChords: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (value == null) return
    var mode by rememberSaveable { mutableStateOf(0) }
    var sections by remember { mutableStateOf(false) }
    var chordMenu by remember { mutableStateOf(false) }
    var capoMenu by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var choosingSet by remember { mutableStateOf(false) }
    var diagram by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    val chordsInSong = remember(value.text) { Chords.chordsIn(value.text) }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // one line: the mode, then whatever that mode needs
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Write") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Chords") })
            if (mode == 0) {
                Box {
                    AssistChip(onClick = { sections = true }, label = { Text("Section") }, trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) })
                    DropdownMenu(expanded = sections, onDismissRequest = { sections = false }) {
                        SECTIONS.forEach { name -> DropdownMenuItem(text = { Text(name) }, onClick = { sections = false; onChange(insertSection(value, name)) }) }
                    }
                }
                Box {
                    AssistChip(onClick = { chordMenu = true }, label = { Text("Chord") }, trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) })
                    DropdownMenu(expanded = chordMenu, onDismissRequest = { chordMenu = false }) {
                        Column(Modifier.widthIn(max = 300.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (sessionChords.isNotEmpty()) "Chords for this session" else "Main chords",
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                mainChords(sessionChords, chordsInSong, musicalKey).forEach { c ->
                                    AssistChip(onClick = { chordMenu = false; onChange(insertAtCursor(value, "[$c]")) }, label = { Text(c) })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { chordMenu = false; picking = true }) { Text("Any chord...") }
                                TextButton(onClick = { chordMenu = false; choosingSet = true }) { Text("Pick for this session...") }
                            }
                        }
                    }
                }
            } else {
                Box {
                    AssistChip(
                        onClick = { capoMenu = true }, label = { Text(if (capo > 0) "Capo $capo" else "Transpose & capo") },
                        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
                    )
                    DropdownMenu(expanded = capoMenu, onDismissRequest = { capoMenu = false }) {
                        Column(Modifier.widthIn(max = 300.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Transpose", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                IconButton(onClick = { onTranspose(-1) }) { Icon(Icons.Filled.Remove, "Down a semitone") }
                                IconButton(onClick = { onTranspose(1) }) { Icon(Icons.Filled.Add, "Up a semitone") }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Capo", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                IconButton(onClick = { onCapo((capo - 1).coerceAtLeast(0)) }) { Icon(Icons.Filled.Remove, "Capo down") }
                                Text(if (capo == 0) "off" else "$capo", style = MaterialTheme.typography.titleMedium)
                                IconButton(onClick = { onCapo((capo + 1).coerceAtMost(11)) }) { Icon(Icons.Filled.Add, "Capo up") }
                            }
                            OutlinedButton(onClick = {
                                val best = Chords.suggestCapo(chordsInSong)
                                onCapo(best)
                                val shapes = chordsInSong.map { Chords.shapeWithCapo(it, best) }
                                hint = if (chordsInSong.isEmpty()) "Add some chords first." else if (best == 0) "No capo makes it easier: the chords are already friendly." else "Capo $best turns the chords into ${shapes.joinToString(", ")}."
                            }) { Text("Suggest a capo") }
                            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }

        if (mode == 0) {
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
            if (capo > 0) Text("Shapes to play with the capo on fret $capo. It sounds as written.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (chordsInSong.isEmpty()) {
                    Text("No chords in the lyrics yet. In Write mode, open Chord and tap one to put it at the cursor.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ChordLyricsView(value.text, capo, Modifier.fillMaxWidth(), onChordClick = { diagram = it })
                }
            }
        }
    }

    if (picking) ChordPickerDialog(onPick = { onChange(insertAtCursor(value, "[$it]")); picking = false }, onDismiss = { picking = false })
    if (choosingSet) {
        SessionChordsDialog(
            current = sessionChords, songChords = chordsInSong, musicalKey = musicalKey,
            onSave = { onSessionChords(it); choosingSet = false }, onDismiss = { choosingSet = false },
        )
    }
    diagram?.let { ChordDiagramDialog(it, capo) { diagram = null } }
}

/** Choose the chords this song uses, so the Chord menu offers just those. Empty means "work it out from the song and key". */
@Composable
private fun SessionChordsDialog(current: List<String>, songChords: List<String>, musicalKey: String, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val list = remember { mutableStateListOf<String>().also { it.addAll(current) } }
    var root by remember { mutableStateOf("A") }
    var quality by remember { mutableStateOf("m") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chords for this session") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (list.isEmpty()) "Nothing picked: the menu shows the song's chords, then the key's, then common ones."
                    else "The Chord menu will offer just these.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.toList().forEach { c ->
                        InputChip(selected = false, onClick = { list.remove(c) }, label = { Text(c) }, trailingIcon = { Icon(Icons.Filled.Close, "Remove $c", Modifier.padding(0.dp)) })
                    }
                }
                ChordMaker(root, quality, onRoot = { root = it }, onQuality = { quality = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { val c = root + quality; if (c !in list) list.add(c) }) { Text("Add ${root + quality}") }
                    if (songChords.isNotEmpty()) TextButton(onClick = { songChords.forEach { if (it !in list) list.add(it) } }) { Text("Add the song's") }
                }
                if (Chords.keyChords(musicalKey).isNotEmpty()) {
                    TextButton(onClick = { Chords.keyChords(musicalKey).forEach { if (it !in list) list.add(it) } }) { Text("Add the chords of $musicalKey") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(list.toList()) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(emptyList()) }) { Text("Automatic") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
