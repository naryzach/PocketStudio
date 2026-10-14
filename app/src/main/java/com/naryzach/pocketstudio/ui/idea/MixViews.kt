@file:OptIn(ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.idea

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.naryzach.pocketstudio.audio.PlayerState
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.ui.components.Waveform
import com.naryzach.pocketstudio.ui.components.formatClock
import com.naryzach.pocketstudio.ui.components.formatClockTenths
import kotlin.math.abs
import kotlin.math.roundToInt

/** The idea's mix: play the layers together, add reverb, keep the result as a take or send it out. */
@Composable
fun MixCard(
    layers: Int,
    reverb: Int,
    ui: IdeaViewModel.MixUi,
    player: PlayerState?,
    onReverb: (Int) -> Unit,
    onPlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSaveAsTake: () -> Unit,
    onShare: (Boolean) -> Unit,
) {
    var reverbDraft by remember(reverb) { mutableFloatStateOf(reverb.toFloat()) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Mix", style = MaterialTheme.typography.titleMedium)
            if (layers == 0) {
                Text("Tick \"In mix\" on the takes to hear together. New takes recorded over others join automatically.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("$layers layer${if (layers == 1) "" else "s"} playing together", style = MaterialTheme.typography.bodySmall)
                if (ui.peaks.isNotEmpty()) {
                    Waveform(ui.peaks, progress = if (player != null && ui.durationMs > 0) player.positionMs.toFloat() / ui.durationMs else 0f, onSeek = onSeek)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledIconButton(onClick = onPlay, enabled = !ui.rendering) {
                        if (ui.rendering) CircularProgressIndicator(Modifier.padding(8.dp), strokeWidth = 2.dp)
                        else Icon(if (player?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (player?.playing == true) "Pause the mix" else "Play the mix")
                    }
                    Text(
                        if (player != null && ui.durationMs > 0) "${formatClock(player.positionMs)} / ${formatClock(ui.durationMs)}" else if (ui.rendering) "Mixing..." else "Play the mix",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                var more by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { more = !more }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                    Text(if (more) "Less" else "Reverb, save & share")
                    Icon(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(18.dp))
                }
                if (more) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (reverbDraft.roundToInt() == 0) "Reverb off" else "Reverb ${reverbDraft.roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(96.dp))
                        Slider(
                            value = reverbDraft, onValueChange = { reverbDraft = it }, onValueChangeFinished = { onReverb(reverbDraft.roundToInt()) }, valueRange = 0f..100f,
                            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.18f)),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSaveAsTake) { Text("Save as a take") }
                        OutlinedButton(onClick = { onShare(true) }) { Text("Share M4A") }
                        OutlinedButton(onClick = { onShare(false) }) { Text("Share WAV") }
                    }
                }
            }
        }
    }
}

/**
 * One take's place in the mix: whether it is in, how loud, where it sits left to right, and a timing nudge for lining a layer up.
 * Changes are sent when the finger lifts, so dragging a slider doesn't write to the database on every pixel.
 */
@Composable
fun MixControls(take: TakeEntity, onChange: (volume: Float, pan: Float, inMix: Boolean, offsetMs: Int) -> Unit) {
    var volume by remember(take.volume) { mutableFloatStateOf(take.volume) }
    var pan by remember(take.pan) { mutableFloatStateOf(take.pan) }
    var more by rememberSaveable(take.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = take.inMix, onCheckedChange = { onChange(volume, pan, it, take.offsetMs) })
            Text("In mix", style = MaterialTheme.typography.bodyMedium)
            if (take.inMix) {
                Slider(value = volume, onValueChange = { volume = it }, onValueChangeFinished = { onChange(volume, pan, true, take.offsetMs) }, valueRange = 0f..1.5f, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                Text("${(volume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(40.dp))
                IconButton(onClick = { more = !more }) { Icon(Icons.Filled.Tune, if (more) "Hide pan and timing" else "Pan and timing", tint = if (more) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (take.inMix && more) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when { abs(pan) < 0.05f -> "Centre"; pan < 0 -> "Left ${(-pan * 100).roundToInt()}"; else -> "Right ${(pan * 100).roundToInt()}" },
                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(96.dp),
                )
                Slider(
                    value = pan, onValueChange = { pan = if (abs(it) < 0.06f) 0f else it },
                    onValueChangeFinished = { onChange(volume, pan, true, take.offsetMs) }, valueRange = -1f..1f, modifier = Modifier.weight(1f),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (take.offsetMs == 0) "Timing: as recorded" else "Timing: ${if (take.offsetMs > 0) "+" else ""}${take.offsetMs} ms (minus is earlier)",
                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onChange(volume, pan, true, take.offsetMs - 10) }) { Text("-10 ms") }
                TextButton(onClick = { onChange(volume, pan, true, take.offsetMs + 10) }) { Text("+10 ms") }
            }
        }
    }
}

/** Choose the fades for a trimmed copy of the part between the loop points. */
@Composable
fun TrimDialog(startMs: Long, endMs: Long, onConfirm: (fadeInMs: Int, fadeOutMs: Int) -> Unit, onDismiss: () -> Unit) {
    var fadeIn by remember { mutableStateOf(20) }
    var fadeOut by remember { mutableStateOf(200) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trim to the loop") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Keeps ${formatClockTenths(startMs)} to ${formatClockTenths(endMs)} (${formatClockTenths(endMs - startMs)}) as a new take. The original stays as it is.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("Fade in", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "None", 20 to "Short", 200 to "Medium", 1000 to "Long").forEach { (ms, label) ->
                        FilterChip(selected = fadeIn == ms, onClick = { fadeIn = ms }, label = { Text(label) })
                    }
                }
                Text("Fade out", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "None", 200 to "Short", 1000 to "Medium", 3000 to "Long").forEach { (ms, label) ->
                        FilterChip(selected = fadeOut == ms, onClick = { fadeOut = ms }, label = { Text(label) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(fadeIn, fadeOut) }) { Text("Save trimmed copy") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
