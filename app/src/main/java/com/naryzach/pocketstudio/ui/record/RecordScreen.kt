@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.record

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.Headphones
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.data.SavedRecording
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.music.TabCodec
import com.naryzach.pocketstudio.ui.idea.ChordLyricsView
import com.naryzach.pocketstudio.ui.idea.TabReadOnly
import kotlinx.coroutines.launch
import com.naryzach.pocketstudio.ui.components.LevelMeter
import com.naryzach.pocketstudio.ui.components.LiveWave
import com.naryzach.pocketstudio.ui.components.Notice
import com.naryzach.pocketstudio.ui.components.formatClock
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
    onTuner: () -> Unit,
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
    val followScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val ideaTakes by produceState(emptyList<TakeEntity>(), ideaId) { value = ideaId?.let { container.repo.takesNow(it) }.orEmpty() }
    // which layers to hear while recording: the ones in the mix, until the person chooses otherwise
    var chosenBacking by remember { mutableStateOf<Set<String>?>(null) }
    val backing = chosenBacking ?: ideaTakes.filter { it.inMix }.map { it.id }.toSet()

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.RECORD_AUDIO] == true) rc.start(ideaId, backing.toList())
    }
    fun begin() {
        scope.launch { followScroll.scrollTo(0) } // the lyrics or tab start from the top for every take
        if (rc.capture.hasPermission()) rc.start(ideaId, backing.toList())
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
                actions = { if (phase == RecPhase.IDLE) TextButton(onClick = onTuner) { Text("Tuner") } },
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
                    RecPhase.PREPARING -> "Preparing the backing track..."
                    RecPhase.COUNT_IN -> "Count-in..."
                    RecPhase.RECORDING -> when {
                        session.backingCount > 0 -> "Recording over ${session.backingCount} layer${if (session.backingCount == 1) "" else "s"}"
                        session.clickOn -> "Recording with click"
                        else -> "Recording"
                    }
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
                            RecPhase.PREPARING, RecPhase.COUNT_IN -> rc.discard()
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
                    RecPhase.PREPARING, RecPhase.COUNT_IN -> "Tap to cancel"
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

            if (phase == RecPhase.IDLE && ideaTakes.isNotEmpty()) {
                PlayAlongCard(
                    takes = ideaTakes, selected = backing, headphones = remember(phase) { Headphones.connected(context) },
                    onToggle = { id -> chosenBacking = if (id in backing) backing - id else backing + id },
                )
            }

            idea?.let { current ->
                if (phase != RecPhase.SAVING) {
                    FollowAlong(
                        idea = current, recording = phase == RecPhase.RECORDING, speed = settings.scrollSpeed,
                        onSpeed = { v -> container.settings.update { it.copy(scrollSpeed = v) } }, scroll = followScroll,
                    )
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

/**
 * The lyrics (with chords) or the tab, to read while recording. While a take is being recorded it scrolls by itself at the chosen
 * speed; touching it pauses the scroll for as long as you are dragging or flinging.
 */
@Composable
private fun FollowAlong(
    idea: IdeaEntity,
    recording: Boolean,
    speed: Int,
    onSpeed: (Int) -> Unit,
    scroll: ScrollState,
) {
    val tab = remember(idea.tabJson) { TabCodec.decode(idea.tabJson)?.takeIf { !it.isEmpty } }
    val hasLyrics = idea.lyrics.isNotBlank()
    if (!hasLyrics && tab == null) return
    var showTab by remember { mutableStateOf(!hasLyrics) }
    val density = LocalDensity.current

    LaunchedEffect(recording, speed) {
        if (!recording || speed <= 0) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = (now - last) / 1_000_000_000f
            last = now
            // one step is about 9 dp a second: a slow ballad at 2, a quick strum at 8
            if (!scroll.isScrollInProgress) scroll.scrollBy(speed * 9f * density.density * dt)
        }
    }

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Follow along", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (hasLyrics && tab != null) {
                    FilterChip(selected = !showTab, onClick = { showTab = false }, label = { Text("Lyrics") })
                    FilterChip(selected = showTab, onClick = { showTab = true }, label = { Text("Tab") })
                }
            }
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(scroll)) {
                if (showTab && tab != null) TabReadOnly(tab)
                else ChordLyricsView(idea.lyrics, idea.capo, Modifier.fillMaxWidth(), textSize = 1.1f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (speed == 0) "Auto-scroll off" else "Auto-scroll $speed", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(110.dp))
                Slider(value = speed.toFloat(), onValueChange = { onSpeed(it.roundToInt()) }, valueRange = 0f..10f, steps = 9, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Pick earlier takes to hear while recording, so the new take is a layer over them. */
@Composable
private fun PlayAlongCard(takes: List<TakeEntity>, selected: Set<String>, headphones: Boolean, onToggle: (String) -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Play along", style = MaterialTheme.typography.titleMedium)
            Text(
                if (selected.isEmpty()) "Tick the takes you want to hear while you record, and the new take becomes a layer over them."
                else "You will hear ${selected.size} take${if (selected.size == 1) "" else "s"} while you record. The new take joins the mix.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            takes.forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = t.id in selected, onCheckedChange = { onToggle(t.id) })
                    Text(t.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(formatClock(t.durationMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (selected.isNotEmpty() && !headphones) {
                Notice(
                    "Plug in headphones first. Through the speaker, the backing would be picked up by the microphone and recorded into the new take.",
                    container = MaterialTheme.studio.recordContainer, content = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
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
