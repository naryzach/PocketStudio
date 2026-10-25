@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.chords

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.data.Voicing
import com.naryzach.pocketstudio.music.ChordShape
import com.naryzach.pocketstudio.music.ChordTheory
import com.naryzach.pocketstudio.ui.components.Collapsible
import com.naryzach.pocketstudio.ui.idea.ChordDiagram
import com.naryzach.pocketstudio.ui.rememberContainer
import kotlinx.coroutines.launch

/** What the designer opens with: a fingering to start from (null for a blank neck), the name, and the saved chord it replaces (null for a new one). */
class DesignTarget(val shape: ChordShape?, val name: String, val customId: String?)

/**
 * The chord manager: pick a root and a kind of chord to see ways of playing it (yours first, then the open shape and shapes up the neck),
 * keep your own fingerings, or design one from scratch on a fretboard.
 */
@Composable
fun ChordsScreen() {
    val container = rememberContainer()
    val book = container.chords
    val custom by book.custom.collectAsStateWithLifecycle()
    val requestedChord by container.requestedChord.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var root by rememberSaveable { mutableStateOf("C") }
    var quality by rememberSaveable { mutableStateOf("") }
    var rootMenu by remember { mutableStateOf(false) }
    var qualityMenu by remember { mutableStateOf(false) }
    val name = root + quality
    val voicings = remember(name, custom) { book.voicings(name) }
    val notes = remember(name) { ChordTheory.notes(name) }
    var designing by remember { mutableStateOf<DesignTarget?>(null) }
    val scroll = rememberScrollState()
    var looking by remember { mutableStateOf<Voicing?>(null) }

    LaunchedEffect(requestedChord) {
        val chord = requestedChord ?: return@LaunchedEffect
        container.requestedChord.value = null
        com.naryzach.pocketstudio.music.Chords.parseChord(chord)?.let { p ->
            root = ChordTheory.ROOTS[p.root]
            quality = com.naryzach.pocketstudio.music.ChordShapes.canonicalQuality(p.quality)
            scroll.animateScrollTo(0)
        }
    }

    val currentQualityLabel = ChordTheory.QUALITIES.firstOrNull { it.symbol == quality }?.label ?: "Major"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chords") },
                actions = { TextButton(onClick = { designing = DesignTarget(null, "", null) }) { Icon(Icons.Filled.Add, null); Text("Design") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(scroll).padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    Surface(
                        Modifier.fillMaxWidth().clickable { rootMenu = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Root", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(root, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Icon(Icons.Filled.ArrowDropDown, "Choose root note")
                        }
                    }
                    DropdownMenu(expanded = rootMenu, onDismissRequest = { rootMenu = false }) {
                        ChordTheory.ROOTS.forEach { r ->
                            DropdownMenuItem(
                                text = { Text(r, fontWeight = if (r == root) FontWeight.Bold else FontWeight.Normal) },
                                onClick = { root = r; rootMenu = false },
                            )
                        }
                    }
                }
                Box(Modifier.weight(1.4f)) {
                    Surface(
                        Modifier.fillMaxWidth().clickable { qualityMenu = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Type", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(currentQualityLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Filled.ArrowDropDown, "Choose chord type")
                        }
                    }
                    DropdownMenu(expanded = qualityMenu, onDismissRequest = { qualityMenu = false }) {
                        ChordTheory.QUALITIES.forEach { q ->
                            DropdownMenuItem(
                                text = { Text(q.label, fontWeight = if (q.symbol == quality) FontWeight.Bold else FontWeight.Normal) },
                                onClick = { quality = q.symbol; qualityMenu = false },
                            )
                        }
                    }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (notes.isNotEmpty()) Text(notes.joinToString("  "), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            }
            if (voicings.isEmpty()) {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "No ready-made fingering for $name. You can design one yourself.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { designing = DesignTarget(null, name, null) }) { Text("Design $name") }
                }
            } else {
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(voicings) { v -> VoicingCard(v, onClick = { looking = v }) }
                }
            }
            Collapsible(
                "My chords", Modifier.padding(horizontal = 16.dp),
                summary = if (custom.isEmpty()) "None yet" else "${custom.size} saved", stateKey = "my-chords",
            ) {
                if (custom.isEmpty()) {
                    Text("Chords you design are kept here, and used for their name wherever it shows in your lyrics.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        custom.forEach { c ->
                            val shape = ChordShape.fromText(c.frets)?.let { ChordShape(it.frets, c.baseFret.coerceIn(1, 15)) } ?: return@forEach
                            VoicingCard(Voicing(shape, c.id, c.name), onClick = { designing = DesignTarget(shape, c.name, c.id) }, small = true)
                        }
                    }
                }
            }
        }
    }

    looking?.let { v ->
        AlertDialog(
            onDismissRequest = { looking = null },
            title = { Text(name) },
            text = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChordDiagram(v.shape)
                    Text(label(v), style = MaterialTheme.typography.labelLarge)
                    Text(
                        v.shape.frets.joinToString(" ") { if (it < 0) "x" else it.toString() },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Row {
                    if (v.customId != null) TextButton(onClick = { looking = null; designing = DesignTarget(v.shape, v.name, v.customId) }) { Text("Edit") }
                    TextButton(onClick = { looking = null; designing = DesignTarget(v.shape, name, null) }) { Text(if (v.customId != null) "Copy" else "Edit a copy") }
                }
            },
            dismissButton = {
                Row {
                    if (v.customId != null) TextButton(onClick = { looking = null; scope.launch { book.delete(v.customId) } }) { Text("Delete") }
                    TextButton(onClick = { looking = null }) { Text("Close") }
                }
            },
        )
    }

    designing?.let { target ->
        ChordDesigner(
            target = target,
            onSave = { chordName, shape ->
                scope.launch { book.save(chordName, shape, target.customId) }
                designing = null
            },
            onDelete = target.customId?.let { id -> { scope.launch { book.delete(id) }; designing = null } },
            onDismiss = { designing = null },
        )
    }
}

private fun label(v: Voicing): String {
    val barre = v.shape.barre()
    return when {
        v.customId != null -> "Yours"
        barre != null -> "Barre at fret ${barre.fret}"
        v.shape.frets.any { it == 0 } || v.shape.baseFret == 1 -> "Open"
        else -> "Up the neck, fret ${v.shape.baseFret}"
    }
}

@Composable
private fun VoicingCard(v: Voicing, onClick: () -> Unit, small: Boolean = false) {
    Surface(Modifier.clickable(onClick = onClick), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (small) Text(v.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            ChordDiagram(v.shape, if (small) Modifier.size(width = 92.dp, height = 110.dp) else Modifier.size(width = 124.dp, height = 148.dp))
            if (!small) Text(label(v), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
