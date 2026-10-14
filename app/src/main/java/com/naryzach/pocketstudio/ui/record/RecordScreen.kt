@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.record

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.Headphones
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.data.SavedRecording
import com.naryzach.pocketstudio.ui.components.LevelMeter
import com.naryzach.pocketstudio.ui.components.LiveWave
import com.naryzach.pocketstudio.ui.components.Notice
import com.naryzach.pocketstudio.ui.components.formatClockTenths
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio
import kotlin.math.roundToInt

@Composable
fun RecordScreen(
    ideaId: String?,
    autoStart: Boolean,
    onSaved: (SavedRecording) -> Unit,
    onClose: () -> Unit,
) {
    val container = rememberContainer()
    val rc = container.recording
    val context = LocalContext.current
    val session by rc.session.collectAsStateWithLifecycle()
    val level by rc.capture.level.collectAsStateWithLifecycle()
    val elapsed by rc.capture.elapsedMs.collectAsStateWithLifecycle()
    val clipped by rc.capture.clipped.collectAsStateWithLifecycle()
    val recent by rc.capture.recent.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val studio = MaterialTheme.studio
    val phase = session.phase
    var confirmLeave by remember { mutableStateOf(false) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.RECORD_AUDIO] == true) rc.start(ideaId)
    }
    fun begin() {
        if (rc.capture.hasPermission()) rc.start(ideaId)
        else permissions.launch(
            if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
            else arrayOf(Manifest.permission.RECORD_AUDIO),
        )
    }

    // "Quick record" starts straight away; otherwise it waits for the big button
    LaunchedEffect(Unit) { if (autoStart && rc.session.value.phase == RecPhase.IDLE) begin() }
    LaunchedEffect(session.saved) { session.saved?.let { onSaved(it); rc.consumeSaved() } }

    val view = LocalView.current
    DisposableEffect(phase) {
        view.keepScreenOn = phase != RecPhase.IDLE
        onDispose { view.keepScreenOn = false }
    }

    val idea by produceState<com.naryzach.pocketstudio.data.db.IdeaEntity?>(null, ideaId) { value = ideaId?.let { container.repo.ideaNow(it) } }

    fun leave() { if (phase == RecPhase.IDLE) onClose() else confirmLeave = true }
    BackHandler { leave() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = ::leave) { Icon(Icons.Filled.Close, "Close") } },
                title = { Text(idea?.title?.let { "Take for $it" } ?: "New idea", maxLines = 1) },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            session.error?.let { Notice(it) }

            // the clock
            Text(
                text = when (phase) {
                    RecPhase.COUNT_IN -> "${session.countInBeat.coerceAtLeast(1)}"
                    else -> formatClockTenths(elapsed)
                },
                fontSize = 56.sp, fontWeight = FontWeight.Light,
                color = if (phase == RecPhase.RECORDING) studio.record else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                when (phase) {
                    RecPhase.IDLE -> "Ready"
                    RecPhase.COUNT_IN -> "Count-in..."
                    RecPhase.RECORDING -> if (session.clickOn) "Recording with click" else "Recording"
                    RecPhase.SAVING -> "Saving..."
                },
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            LiveWave(recent, color = if (phase == RecPhase.RECORDING) studio.record else studio.wave)
            LevelMeter(level)
            if (clipped) Notice(
                "The sound got too loud and distorted. Move back from the microphone or turn the instrument down, then record again.",
                container = studio.recordContainer, content = MaterialTheme.colorScheme.onSurface,
            )

            // the big button
            Box(
                Modifier.size(104.dp).clip(CircleShape).background(studio.record)
                    .clickable(enabled = phase != RecPhase.SAVING) {
                        when (phase) {
                            RecPhase.IDLE -> begin()
                            RecPhase.COUNT_IN -> rc.discard()
                            RecPhase.RECORDING -> rc.stopAndSave()
                            RecPhase.SAVING -> Unit
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (phase == RecPhase.IDLE) Icons.Filled.Mic else Icons.Filled.Stop,
                    contentDescription = if (phase == RecPhase.IDLE) "Start recording" else "Stop and save",
                    tint = studio.onRecord, modifier = Modifier.size(48.dp),
                )
            }
            Text(
                when (phase) {
                    RecPhase.IDLE -> "Tap to record"
                    RecPhase.COUNT_IN -> "Tap to cancel"
                    RecPhase.RECORDING -> "Tap to stop and save"
                    RecPhase.SAVING -> ""
                },
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (phase == RecPhase.RECORDING) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = rc::mark) {
                        Icon(Icons.Filled.Flag, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(if (session.markCount == 0) "Mark this spot" else "Mark (${session.markCount})")
                    }
                    TextButton(onClick = { confirmLeave = true }) { Text("Discard") }
                }
            }

            if (phase == RecPhase.IDLE) {
                MetronomeCard(
                    on = settings.metronome, bpm = settings.bpm, countIn = settings.countInBeats, click = settings.clickWhileRecording,
                    headphones = remember(phase) { Headphones.connected(context) },
                    onToggle = { v -> container.settings.update { it.copy(metronome = v) } },
                    onBpm = { v -> container.settings.update { it.copy(bpm = v.coerceIn(30, 300)) } },
                    onCountIn = { v -> container.settings.update { it.copy(countInBeats = v) } },
                    onClick = { v -> container.settings.update { it.copy(clickWhileRecording = v) } },
                )
            }

            val lyrics = idea?.lyrics.orEmpty()
            if (lyrics.isNotBlank() && phase != RecPhase.SAVING) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Lyrics", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                            Text(lyrics, style = MaterialTheme.typography.titleMedium, lineHeight = 28.sp, textAlign = TextAlign.Start)
                        }
                    }
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Recording in progress") },
            text = { Text("Do you want to keep what you've recorded so far, or throw it away?") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; rc.stopAndSave() }) { Text("Stop and save") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmLeave = false }) { Text("Keep recording") }
                    TextButton(onClick = { confirmLeave = false; rc.discard(); onClose() }) { Text("Discard") }
                }
            },
        )
    }
}

@Composable
private fun MetronomeCard(
    on: Boolean,
    bpm: Int,
    countIn: Int,
    click: Boolean,
    headphones: Boolean,
    onToggle: (Boolean) -> Unit,
    onBpm: (Int) -> Unit,
    onCountIn: (Int) -> Unit,
    onClick: (Boolean) -> Unit,
) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Metronome", style = MaterialTheme.typography.titleMedium)
                    Text("A count-in before you start, so the take lines up with the beat.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = on, onCheckedChange = onToggle)
            }
            if (on) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = { onBpm(bpm - 1) }) { Icon(Icons.Filled.Remove, "Slower") }
                    Text("$bpm BPM", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(84.dp), textAlign = TextAlign.Center)
                    IconButton(onClick = { onBpm(bpm + 1) }) { Icon(Icons.Filled.Add, "Faster") }
                    Slider(value = bpm.toFloat(), onValueChange = { onBpm(it.roundToInt()) }, valueRange = 40f..220f, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Count-in", style = MaterialTheme.typography.labelLarge)
                    listOf(0 to "None", 4 to "1 bar", 8 to "2 bars").forEach { (beats, label) ->
                        FilterChip(selected = countIn == beats, onClick = { onCountIn(beats) }, label = { Text(label) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Keep clicking while I record", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (headphones) "Headphones are connected, so the click won't leak into the take."
                            else "Needs headphones: through the speaker the click would be recorded. The count-in still plays.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = click, onCheckedChange = onClick)
                }
            }
        }
    }
}
