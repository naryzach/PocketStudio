@file:OptIn(ExperimentalFoundationApi::class)

package com.naryzach.pocketstudio.ui.idea

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naryzach.pocketstudio.audio.Peaks
import com.naryzach.pocketstudio.audio.PlayerState
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.ui.components.Waveform
import com.naryzach.pocketstudio.ui.components.formatClock
import com.naryzach.pocketstudio.ui.components.formatDate
import com.naryzach.pocketstudio.ui.components.formatDuration
import com.naryzach.pocketstudio.ui.components.formatPosition
import com.naryzach.pocketstudio.ui.components.formatSize
import com.naryzach.pocketstudio.ui.theme.studio

/** What a take can do. The session's Takes tab uses [Basic]; the Studio uses [Full], which adds practice tools, mixing and trimming. */
enum class TakeMode { Basic, Full }

/**
 * One recording: its name, waveform and a play button. In [TakeMode.Full] it also has speed and loop for practising, markers,
 * the take's place in the mix and a trim-to-loop option.
 */
@Composable
fun TakeCard(
    take: TakeEntity,
    markers: List<MarkerEntity>,
    player: PlayerState?,
    mode: TakeMode,
    onPlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekMs: (Long) -> Unit,
    onRename: (String) -> Unit,
    onNote: (String) -> Unit,
    onDelete: () -> Unit,
    onShare: (Boolean) -> Unit,
    onSaveCopy: (Boolean) -> Unit,
    onSpeed: (Float) -> Unit = {},
    onLoopPoint: () -> Unit = {},
    onToggleLoop: () -> Unit = {},
    onClearLoop: () -> Unit = {},
    onAddMarker: (String) -> Unit = {},
    onDeleteMarker: (MarkerEntity) -> Unit = {},
    onRenameMarker: (MarkerEntity, String) -> Unit = { _, _ -> },
    onMix: (Float, Float, Boolean, Int) -> Unit = { _, _, _, _ -> },
    onTrim: (Long, Long, Int, Int) -> Unit = { _, _, _, _ -> },
    onNeedLoop: () -> Unit = {},
) {
    val full = mode == TakeMode.Full
    var trimming by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var noting by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var markerDialog by remember { mutableStateOf(false) }
    var editingMarker by remember { mutableStateOf<MarkerEntity?>(null) }
    val peaks = remember(take.peaks) { Peaks.heights(take.peaks) }
    val active = player != null
    val duration = (player?.durationMs?.takeIf { it > 0 } ?: take.durationMs).coerceAtLeast(1)
    val position = player?.positionMs ?: 0L
    val isWav = take.fileName.endsWith(".wav", ignoreCase = true)

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(take.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(formatDuration(take.durationMs), formatSize(take.sizeBytes), formatDate(take.createdAt)).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (take.clipped) Text("Clipped", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.studio.warn, modifier = Modifier.padding(end = 4.dp))
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Take options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text(if (take.note.isBlank()) "Add a note" else "Edit note") }, onClick = { menu = false; noting = true })
                    DropdownMenuItem(text = { Text(if (isWav) "Share as WAV (full quality)" else "Share") }, onClick = { menu = false; onShare(false) })
                    if (isWav) DropdownMenuItem(text = { Text("Share as M4A (small)") }, onClick = { menu = false; onShare(true) })
                    DropdownMenuItem(text = { Text(if (isWav) "Save a WAV copy..." else "Save a copy...") }, onClick = { menu = false; onSaveCopy(false) })
                    if (isWav) DropdownMenuItem(text = { Text("Save an M4A copy...") }, onClick = { menu = false; onSaveCopy(true) })
                    if (full) DropdownMenuItem(text = { Text("Trim to the loop...") }, onClick = {
                        menu = false
                        if (player?.loopStartMs != null && player.loopEndMs != null) trimming = true else onNeedLoop()
                    })
                    DropdownMenuItem(text = { Text("Delete take") }, onClick = { menu = false; confirmDelete = true })
                }
            }
            if (take.note.isNotBlank()) Text(take.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Waveform(
                heights = peaks, progress = if (active) position.toFloat() / duration else 0f, height = if (full) 64.dp else 48.dp,
                loopStart = if (full) player?.loopStartMs?.let { it.toFloat() / duration } else null,
                loopEnd = if (full) player?.loopEndMs?.let { it.toFloat() / duration } else null,
                markers = if (full) markers.map { it.positionMs.toFloat() / take.durationMs.coerceAtLeast(1) } else emptyList(),
                onSeek = onSeek,
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledIconButton(onClick = onPlay) {
                    Icon(if (player?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (player?.playing == true) "Pause" else "Play")
                }
                Text(
                    "${formatPosition(position, take.durationMs)} / ${formatDuration(take.durationMs)}",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                )
                if (full && active) {
                    TextButton(onClick = { markerDialog = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Icon(Icons.Filled.Flag, null, Modifier.width(18.dp)); Spacer(Modifier.width(4.dp)); Text("Marker")
                    }
                }
            }
            if (full && player != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(0.5f to "½×", 0.75f to "¾×", 1f to "1×").forEach { (speed, label) ->
                        FilterChip(selected = player.speed == speed, onClick = { onSpeed(speed) }, label = { Text(label, maxLines = 1) })
                    }
                    Spacer(Modifier.weight(1f))
                    // tap once to mark where the loop starts, again for where it ends, then it toggles on and off
                    val loopLabel = when {
                        player.loopStartMs == null -> "Loop from here"
                        player.loopEndMs == null -> "To here"
                        else -> if (player.loopOn) "Loop on" else "Loop off"
                    }
                    FilterChip(
                        selected = player.loopOn,
                        onClick = { if (player.loopStartMs != null && player.loopEndMs != null) onToggleLoop() else onLoopPoint() },
                        label = { Text(loopLabel, maxLines = 1) }, leadingIcon = { Icon(Icons.Filled.Repeat, null, Modifier.width(18.dp)) },
                    )
                    if (player.loopStartMs != null) IconButton(onClick = onClearLoop) { Icon(Icons.Filled.Close, "Clear loop") }
                }
            }
            if (full && markers.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(markers, key = { it.id }) { m ->
                        // tap to jump there, long-press to rename, x to remove
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(
                                Modifier.combinedClickable(onClick = { onSeekMs(m.positionMs) }, onLongClick = { editingMarker = m }).padding(start = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${m.label}  ${formatClock(m.positionMs)}", style = MaterialTheme.typography.labelLarge)
                                IconButton(onClick = { onDeleteMarker(m) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Filled.Close, "Delete marker ${m.label}", Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (full) MixControls(take, onChange = onMix)
        }
    }

    if (trimming && player?.loopStartMs != null && player.loopEndMs != null) {
        TrimDialog(
            startMs = player.loopStartMs, endMs = player.loopEndMs,
            onConfirm = { fadeIn, fadeOut -> trimming = false; onTrim(player.loopStartMs, player.loopEndMs, fadeIn, fadeOut) },
            onDismiss = { trimming = false },
        )
    }
    if (renaming) TextPromptDialog("Rename take", "Name", take.label, "Save", { onRename(it); renaming = false }, { renaming = false })
    if (noting) TextPromptDialog("Note for this take", "Note", take.note, "Save", { onNote(it); noting = false }, { noting = false }, allowEmpty = true, singleLine = false)
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this take?") },
            text = { Text("\"${take.label}\" and its audio file will be removed from this phone. A backup copy, if you made one, is not touched.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    if (markerDialog) {
        TextPromptDialog(
            "Name this spot", "Marker", "Mark ${markers.size + 1}", "Add",
            { onAddMarker(it); markerDialog = false }, { markerDialog = false },
        )
    }
    editingMarker?.let { m ->
        TextPromptDialog("Rename marker", "Name", m.label, "Save", { onRenameMarker(m, it); editingMarker = null }, { editingMarker = null })
    }
}
