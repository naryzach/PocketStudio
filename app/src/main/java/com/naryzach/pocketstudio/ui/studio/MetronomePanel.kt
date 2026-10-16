package com.naryzach.pocketstudio.ui.studio

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.ui.rememberContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Tap-tempo maths: the tempo that fits taps made at [times] (ms), or null with fewer than two taps. */
internal fun tapTempo(times: List<Long>): Int? {
    if (times.size < 2) return null
    val avg = (times.last() - times.first()).toDouble() / (times.size - 1)
    if (avg <= 0) return null
    return (60000.0 / avg).roundToInt().coerceIn(30, 300)
}

/** A click to practice with. It shares the tempo that the recording screen's count-in uses. */
@Composable
fun MetronomePanel() {
    val container = rememberContainer()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val running by container.click.running.collectAsStateWithLifecycle()
    val beat by container.click.beat.collectAsStateWithLifecycle()
    val session by container.recording.session.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var perBar by rememberSaveable { mutableStateOf(4) }
    val taps = remember { mutableListOf<Long>() }
    val bpm = settings.bpm

    fun setBpm(v: Int) = container.settings.update { it.copy(bpm = v.coerceIn(30, 300)) }

    // a change of tempo or bar length while the click is going takes effect straight away; the sound is started off the main thread
    LaunchedEffect(bpm, perBar, settings.clickSyncMs) {
        if (container.click.running.value) {
            delay(120)
            withContext(Dispatchers.Default) { container.click.start(bpm, perBar, settings.clickSyncMs) }
        }
    }
    // a recording needs the speaker and microphone to itself, and leaving the tab ends the click
    LaunchedEffect(session.phase) { if (session.phase != RecPhase.IDLE && running) launch(Dispatchers.Default) { container.click.stop() } }
    DisposableEffect(Unit) { onDispose { container.scope.launch(Dispatchers.Default) { container.click.stop() } } }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { setBpm(bpm - 1) }) { Icon(Icons.Filled.Remove, "Slower") }
            Text("$bpm", fontSize = 44.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center, modifier = Modifier.width(96.dp))
            IconButton(onClick = { setBpm(bpm + 1) }) { Icon(Icons.Filled.Add, "Faster") }
            FilledIconButton(
                onClick = {
                    if (running) scope.launch(Dispatchers.Default) { container.click.stop() }
                    else if (session.phase == RecPhase.IDLE) scope.launch(Dispatchers.Default) { container.click.start(bpm, perBar, settings.clickSyncMs) }
                },
            ) { Icon(if (running) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (running) "Stop the click" else "Start the click") }
        }
        Text("BPM", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = bpm.toFloat(), onValueChange = { setBpm(it.roundToInt()) }, valueRange = 40f..220f, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 1..perBar) {
                val on = running && beat == i - 1
                Box(
                    Modifier.size(if (i == 1) 22.dp else 16.dp).clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Beats", style = MaterialTheme.typography.labelLarge)
            listOf(2, 3, 4, 5, 6, 7).forEach { n -> FilterChip(selected = perBar == n, onClick = { perBar = n }, label = { Text("$n") }) }
        }
        // if the circles run ahead of the sound (wireless headphones delay it), nudge them later
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Lights", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = { container.settings.update { it.copy(clickSyncMs = (it.clickSyncMs - 20).coerceIn(-200, 500)) } }) { Icon(Icons.Filled.Remove, "Show the lights earlier") }
            Text(
                if (settings.clickSyncMs == 0) "in sync" else "${if (settings.clickSyncMs > 0) "+" else ""}${settings.clickSyncMs} ms",
                style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.width(64.dp),
            )
            IconButton(onClick = { container.settings.update { it.copy(clickSyncMs = (it.clickSyncMs + 20).coerceIn(-200, 500)) } }) { Icon(Icons.Filled.Add, "Show the lights later") }
        }
        OutlinedButton(
            onClick = {
                val now = SystemClock.elapsedRealtime()
                if (taps.isNotEmpty() && now - taps.last() > 2000) taps.clear() // a long pause starts a new count
                taps.add(now)
                if (taps.size > 6) taps.removeAt(0)
                tapTempo(taps)?.let(::setBpm)
            },
        ) { Text("Tap tempo") }
    }
}
