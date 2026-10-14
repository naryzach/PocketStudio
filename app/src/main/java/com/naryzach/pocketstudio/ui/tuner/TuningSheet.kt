@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.tuner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.naryzach.pocketstudio.music.CustomTuning
import com.naryzach.pocketstudio.music.Tuning
import com.naryzach.pocketstudio.music.Tunings
import java.util.UUID

/** Every tuning in one place: presets by instrument, the person's own, and an editor to make or change one. */
@Composable
fun TuningSheet(
    selectedId: String,
    custom: List<CustomTuning>,
    onPick: (String) -> Unit,
    onSaveCustom: (CustomTuning) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editing by remember { mutableStateOf<CustomTuning?>(null) }
    val selected = Tunings.find(selectedId, custom)
    var group by remember { mutableStateOf(if (selected.custom) Tunings.CUSTOM_GROUP else selected.group) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        val edit = editing
        if (edit != null) {
            TuningEditor(edit, onSave = onSaveCustom, onCancel = { editing = null })
        } else {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Tuning", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (Tunings.GROUPS + Tunings.CUSTOM_GROUP).forEach { g ->
                        FilterChip(selected = group == g, onClick = { group = g }, label = { Text(if (g == Tunings.CUSTOM_GROUP) "Mine (${custom.size})" else g) })
                    }
                }
                val shown: List<Tuning> = if (group == Tunings.CUSTOM_GROUP) custom.map { it.toTuning() } else Tunings.PRESETS.filter { it.group == group }
                if (shown.isEmpty()) {
                    Text(
                        "You haven't made a tuning yet. Start from the one on the tuner, or from scratch.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                shown.forEach { t ->
                    Surface(
                        Modifier.fillMaxWidth().clickable { onPick(t.id) }, shape = RoundedCornerShape(12.dp),
                        color = if (t.id == selectedId) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(Modifier.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = t.id == selectedId, onClick = { onPick(t.id) })
                            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                Text(t.name, style = MaterialTheme.typography.titleSmall)
                                Text(t.detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (t.custom) {
                                IconButton(onClick = { editing = custom.first { it.id == t.id } }) { Icon(Icons.Filled.Edit, "Edit ${t.name}") }
                                IconButton(onClick = { onDeleteCustom(t.id) }) { Icon(Icons.Filled.Delete, "Delete ${t.name}") }
                            }
                        }
                    }
                }
                Row(Modifier.padding(top = 6.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { editing = CustomTuning(UUID.randomUUID().toString(), "", listOf(40, 45, 50, 55, 59, 64)) }) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("New tuning")
                    }
                    if (!selected.isChromatic) OutlinedButton(onClick = {
                        editing = CustomTuning(UUID.randomUUID().toString(), if (selected.custom) selected.name else "${selected.name} (mine)", selected.notes, selected.flats)
                    }) { Icon(Icons.Filled.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text("Copy ${if (selected.custom) "this" else "current"}") }
                }
            }
        }
    }
}

/** Name, number of strings and the note of each: change a note a semitone or an octave at a time. */
@Composable
private fun TuningEditor(start: CustomTuning, onSave: (CustomTuning) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(start.name) }
    var flats by remember { mutableStateOf(start.flats) }
    val notes = remember { mutableStateListOf<Int>().also { it.addAll(start.notes) } }
    val canSave = name.isNotBlank() && notes.size >= 1

    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (start.name.isBlank()) "New tuning" else "Edit tuning", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(Tunings.describe(notes, flats)) },
        )
        notes.forEachIndexed { i, midi ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("String ${i + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(70.dp))
                IconButton(onClick = { if (midi > Tunings.LOWEST) notes[i] = midi - 1 }) { Icon(Icons.Filled.Remove, "Lower string ${i + 1} a semitone") }
                Text(Tunings.label(midi, flats), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.width(52.dp))
                IconButton(onClick = { if (midi < Tunings.HIGHEST) notes[i] = midi + 1 }) { Icon(Icons.Filled.Add, "Raise string ${i + 1} a semitone") }
                TextButton(onClick = { if (midi - 12 >= Tunings.LOWEST) notes[i] = midi - 12 }) { Text("8vb") }
                TextButton(onClick = { if (midi + 12 <= Tunings.HIGHEST) notes[i] = midi + 12 }) { Text("8va") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(enabled = notes.size < 8, onClick = { notes.add((notes.lastOrNull() ?: 60) + 5) }) { Text("Add a string") }
            OutlinedButton(enabled = notes.size > 1, onClick = { notes.removeAt(notes.lastIndex) }) { Text("Remove one") }
            FilterChip(selected = flats, onClick = { flats = !flats }, label = { Text("Show flats (♭)") })
        }
        Row(Modifier.padding(top = 4.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = canSave, onClick = { onSave(CustomTuning(start.id, name.trim(), notes.toList(), flats)) }) { Text("Save and use") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}
