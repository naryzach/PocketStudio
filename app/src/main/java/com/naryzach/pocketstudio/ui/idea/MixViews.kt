@file:OptIn(ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.idea

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.unit.sp
import com.naryzach.pocketstudio.audio.PlayerState
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.ui.components.Waveform
import com.naryzach.pocketstudio.ui.components.formatClock
import com.naryzach.pocketstudio.ui.components.formatClockTenths
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.ui.text.style.TextAlign
import com.naryzach.pocketstudio.data.NotationKind
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the finished mix is given on top of its layers: reverb, level and a bass and treble control. */
data class MixSettings(val reverb: Int = 0, val master: Int = 100, val bass: Int = 0, val treble: Int = 0)

/** The playback speed slider: logarithmic from half to double speed, and it clings to the usual speeds so landing on 1x or 1/2x is easy. */
internal object SpeedDial {
    val STOPS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    private const val CLING = 0.035f

    /** 0..1 along the slider: 0 is half speed, 0.5 is normal, 1 is double. */
    fun toPosition(speed: Float): Float = ((ln(speed.coerceIn(0.5f, 2f).toDouble()) / ln(2.0)).toFloat() + 1f) / 2f

    /** The speed for a slider position, snapped to the nearest usual speed when it is close to one. */
    fun fromPosition(position: Float): Float {
        val p = position.coerceIn(0f, 1f)
        val stop = STOPS.minBy { abs(toPosition(it) - p) }
        return if (abs(toPosition(stop) - p) <= CLING) stop else 2f.pow(p * 2f - 1f)
    }

    fun label(speed: Float): String = when {
        abs(speed - 0.5f) < 0.005f -> "½×"
        abs(speed - 0.75f) < 0.005f -> "¾×"
        abs(speed - 1f) < 0.005f -> "1×"
        abs(speed - 1.25f) < 0.005f -> "1¼×"
        abs(speed - 1.5f) < 0.005f -> "1½×"
        abs(speed - 2f) < 0.005f -> "2×"
        else -> "%.2f×".format(speed).replace(Regex("0+×$"), "×").replace(".×", "×")
    }
}

/** A slider with its name on the left and its value on the right, that clings to [rest] (the neutral setting) when it is near it. */
@Composable
private fun OptionSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    rest: Float? = null,
    cling: Float = 0f,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(84.dp))
        Slider(
            value = value,
            onValueChange = { v -> onChange(if (rest != null && abs(v - rest) <= cling) rest else v) },
            onValueChangeFinished = onFinish, valueRange = range,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.18f)),
            modifier = Modifier.weight(1f),
        )
        Text(valueText, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(58.dp), textAlign = TextAlign.End)
    }
}

/** The playback speed slider, with the usual speeds written under it. */
@Composable
private fun SpeedOption(speed: Float, onSpeed: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Speed", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(84.dp))
        Slider(
            value = SpeedDial.toPosition(speed), onValueChange = { onSpeed(SpeedDial.fromPosition(it)) }, valueRange = 0f..1f,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.18f)),
            modifier = Modifier.weight(1f),
        )
        Text(SpeedDial.label(speed), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(58.dp), textAlign = TextAlign.End)
    }
    // where the slider clings, written under it
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 84.dp + 10.dp, end = 58.dp + 10.dp).height(14.dp)) {
        SpeedDial.STOPS.forEach { stop ->
            Text(SpeedDial.label(stop), fontSize = 10.sp, modifier = Modifier.offset(x = maxWidth * SpeedDial.toPosition(stop) - 9.dp))
        }
    }
}

/** A loop of whatever is loaded: tap once for the start, again for the end. */
@Composable
private fun LoopOption(player: PlayerState?, onLoopPoint: () -> Unit, onToggleLoop: () -> Unit, onClearLoop: () -> Unit) {
    val hasLoop = player?.loopStartMs != null && player.loopEndMs != null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
            selected = player?.loopOn == true, enabled = player?.takeId != null,
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
            onClick = { if (hasLoop) onToggleLoop() else onLoopPoint() },
            label = {
                Text(
                    when {
                        player?.takeId == null -> "Loop (play it first)"
                        player.loopStartMs == null -> "Loop from here"
                        player.loopEndMs == null -> "End the loop here"
                        else -> if (player.loopOn) "Loop on" else "Loop off"
                    },
                    maxLines = 1,
                )
            },
            leadingIcon = { Icon(Icons.Filled.Repeat, null, Modifier.size(18.dp)) },
        )
        if (player?.loopStartMs != null) IconButton(onClick = onClearLoop) { Icon(Icons.Filled.Close, "Clear the loop") }
    }
}

/**
 * The session's mix: play the layers together (with the sheet music or tab if wanted), and a "Mix options" panel with everything else about
 * how it sounds: level, bass and treble, reverb, speed, a loop, and saving or sharing the result.
 */
@Composable
fun MixCard(
    layers: Int,
    mix: MixSettings,
    ui: IdeaViewModel.MixUi,
    player: PlayerState,
    mixId: String,
    notations: List<NotationKind>,
    notation: NotationKind,
    notationVolume: Float,
    onMix: (MixSettings) -> Unit,
    onPlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSaveAsTake: () -> Unit,
    onShare: (Boolean) -> Unit,
    onSpeed: (Float) -> Unit,
    onLoopPoint: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    onNotation: (NotationKind) -> Unit,
    onNotationVolume: (Float) -> Unit,
) {
    val mixPlayer = player.takeIf { it.takeId == mixId }
    val canPlay = layers > 0 || notation != NotationKind.OFF
    var more by rememberSaveable { mutableStateOf(false) }
    var reverb by remember(mix.reverb) { mutableFloatStateOf(mix.reverb.toFloat()) }
    var master by remember(mix.master) { mutableFloatStateOf(mix.master.toFloat()) }
    var bass by remember(mix.bass) { mutableFloatStateOf(mix.bass.toFloat()) }
    var treble by remember(mix.treble) { mutableFloatStateOf(mix.treble.toFloat()) }
    var written by remember(notationVolume) { mutableFloatStateOf(notationVolume * 100f) }
    fun commit() = onMix(MixSettings(reverb.roundToInt(), master.roundToInt(), bass.roundToInt(), treble.roundToInt()))

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mix", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "$layers layer${if (layers == 1) "" else "s"}" + when (notation) { NotationKind.SCORE -> " + sheet music"; NotationKind.TAB -> " + tab"; else -> "" },
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (!canPlay) {
                Text("Tick \"In mix\" on the takes to hear together. New takes recorded over others join automatically.", style = MaterialTheme.typography.bodySmall)
            } else {
                if (ui.peaks.isNotEmpty()) {
                    Waveform(ui.peaks, progress = if (mixPlayer != null && ui.durationMs > 0) mixPlayer.positionMs.toFloat() / ui.durationMs else 0f, onSeek = onSeek)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledIconButton(onClick = onPlay, enabled = !ui.rendering) {
                        if (ui.rendering) CircularProgressIndicator(Modifier.padding(8.dp), strokeWidth = 2.dp)
                        else Icon(if (mixPlayer?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (mixPlayer?.playing == true) "Pause the mix" else "Play the mix")
                    }
                    Text(
                        if (mixPlayer != null && ui.durationMs > 0) "${formatClock(mixPlayer.positionMs)} / ${formatClock(ui.durationMs)}" + (if (ui.updating) "  ·  updating..." else "")
                        else if (ui.rendering) "Mixing..." else "Play the mix",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            TextButton(onClick = { more = !more }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                Text(if (more) "Fewer options" else "Mix options")
                Icon(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(18.dp))
            }
            if (more) {
                if (notations.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        notations.forEach { kind ->
                            FilterChip(
                                selected = notation == kind, onClick = { onNotation(if (notation == kind) NotationKind.OFF else kind) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                                label = { Text(if (kind == NotationKind.SCORE) "Play the sheet music too" else "Play the tab too") },
                                leadingIcon = { Icon(Icons.Filled.MusicNote, null, Modifier.size(18.dp)) },
                            )
                        }
                    }
                }
                OptionSlider("Level", "${master.roundToInt()}%", master, 0f..150f, { master = it }, ::commit, rest = 100f, cling = 4f)
                OptionSlider("Bass", signed(bass.roundToInt()), bass, -12f..12f, { bass = it }, ::commit, rest = 0f, cling = 0.8f)
                OptionSlider("Treble", signed(treble.roundToInt()), treble, -12f..12f, { treble = it }, ::commit, rest = 0f, cling = 0.8f)
                OptionSlider("Reverb", if (reverb.roundToInt() == 0) "off" else "${reverb.roundToInt()}%", reverb, 0f..100f, { reverb = it }, ::commit)
                if (notation != NotationKind.OFF) {
                    OptionSlider(
                        if (notation == NotationKind.SCORE) "Score" else "Tab", "${written.roundToInt()}%", written, 0f..150f,
                        { written = it }, { onNotationVolume(written / 100f) }, rest = 100f, cling = 4f,
                    )
                }

                SpeedOption(player.speed, onSpeed)
                LoopOption(player, onLoopPoint, onToggleLoop, onClearLoop)

                if (layers > 0 || notation != NotationKind.OFF) {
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

private fun signed(v: Int) = if (v > 0) "+$v dB" else "$v dB"

/**
 * One take's place in the mix: whether it is in, how loud, and under the equalizer button the rest of its own options: where it sits left to
 * right, its bass, treble and reverb, how fast it plays, a loop, and a timing nudge for lining a layer up.
 * Changes are sent when the finger lifts, so dragging a slider doesn't write to the database on every pixel.
 */
@Composable
fun MixControls(
    take: TakeEntity,
    player: PlayerState?,
    speed: Float,
    onChange: (volume: Float, pan: Float, inMix: Boolean, offsetMs: Int) -> Unit,
    onFx: (bass: Int, treble: Int, reverb: Int) -> Unit,
    onSpeed: (Float) -> Unit,
    onLoopPoint: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
) {
    var volume by remember(take.volume) { mutableFloatStateOf(take.volume) }
    var pan by remember(take.pan) { mutableFloatStateOf(take.pan) }
    var bass by remember(take.bass) { mutableFloatStateOf(take.bass.toFloat()) }
    var treble by remember(take.treble) { mutableFloatStateOf(take.treble.toFloat()) }
    var reverb by remember(take.reverb) { mutableFloatStateOf(take.reverb.toFloat()) }
    var more by rememberSaveable(take.id) { mutableStateOf(false) }
    fun fx() = onFx(bass.roundToInt(), treble.roundToInt(), reverb.roundToInt())
    val customized = take.bass != 0 || take.treble != 0 || take.reverb != 0 || take.pan != 0f || take.offsetMs != 0
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = take.inMix, onCheckedChange = { onChange(volume, pan, it, take.offsetMs) })
            Text("In mix", style = MaterialTheme.typography.bodyMedium)
            if (take.inMix) {
                Slider(value = volume, onValueChange = { volume = it }, onValueChangeFinished = { onChange(volume, pan, true, take.offsetMs) }, valueRange = 0f..1.5f, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                Text("${(volume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(40.dp))
            } else Spacer(Modifier.weight(1f))
            // the equalizer button holds this take's own options; it is tinted when any of them has been changed
            IconButton(onClick = { more = !more }) {
                Icon(
                    Icons.Filled.Tune, if (more) "Hide this take's options" else "This take's options",
                    tint = if (more || customized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (more) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OptionSlider("Bass", signed(bass.roundToInt()), bass, -12f..12f, { bass = it }, ::fx, rest = 0f, cling = 0.8f)
                OptionSlider("Treble", signed(treble.roundToInt()), treble, -12f..12f, { treble = it }, ::fx, rest = 0f, cling = 0.8f)
                OptionSlider("Reverb", if (reverb.roundToInt() == 0) "off" else "${reverb.roundToInt()}%", reverb, 0f..100f, { reverb = it }, ::fx)
                if (take.inMix) {
                    OptionSlider(
                        "Pan",
                        when { abs(pan) < 0.05f -> "Center"; pan < 0 -> "L ${(-pan * 100).roundToInt()}"; else -> "R ${(pan * 100).roundToInt()}" },
                        pan, -1f..1f, { pan = if (abs(it) < 0.06f) 0f else it }, { onChange(volume, pan, true, take.offsetMs) },
                    )
                }
                SpeedOption(speed, onSpeed)
                LoopOption(player, onLoopPoint, onToggleLoop, onClearLoop)
                if (take.inMix) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (take.offsetMs == 0) "Timing: as recorded" else "Timing: ${if (take.offsetMs > 0) "+" else ""}${take.offsetMs} ms (minus is earlier)",
                            style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onChange(volume, pan, true, take.offsetMs - 10) }) { Text("-10 ms") }
                        TextButton(onClick = { onChange(volume, pan, true, take.offsetMs + 10) }) { Text("+10 ms") }
                    }
                }
                Text(
                    "Bass, treble and reverb are heard in the mix and when this take plays on its own. Speed and the loop are for listening.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
