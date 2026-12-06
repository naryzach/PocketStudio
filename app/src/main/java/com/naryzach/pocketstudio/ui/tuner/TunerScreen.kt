@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.tuner

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.music.TuneStreak
import com.naryzach.pocketstudio.music.Tunings
import com.naryzach.pocketstudio.ui.components.Notice
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio
import kotlin.math.abs

@Composable
fun TunerScreen() {
    val container = rememberContainer()
    val tuner = container.tuner
    val reading by tuner.reading.collectAsStateWithLifecycle()
    val session by container.recording.session.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val recording = session.phase != RecPhase.IDLE
    var error by remember { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf(false) }

    val tuning = Tunings.find(settings.tuningId, settings.customTunings)
    // tapping a string holds the tuner on it; tapping it again, or changing tuning, goes back to following the sound
    var locked by remember(tuning.id) { mutableStateOf<Int?>(null) }
    // strings that have been in tune during this visit; leaving the tuner or changing the tuning starts again
    val tunedMarks = remember(tuning.id) { mutableStateListOf<Int>() }
    val streak = remember(tuning.id) { TuneStreak() }
    val tunerOwner = remember { Any() }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        error = if (granted) tuner.start(tunerOwner) else "Microphone permission is needed to tune."
    }
    // listen only while this screen is up, and never while a recording owns the microphone
    DisposableEffect(recording) {
        if (!recording) {
            if (tuner.hasPermission()) error = tuner.start(tunerOwner) else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
        onDispose { tuner.stop(tunerOwner) }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Tuner") }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // the one clean button; everything about tunings is inside it
            Surface(
                Modifier.fillMaxWidth().clickable { choosing = true }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (tuning.isChromatic) tuning.name else "${tuning.group.takeIf { !tuning.custom } ?: "Mine"} · ${tuning.name}",
                            style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(tuning.summary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.ArrowDropDown, "Change the tuning")
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // just say what note is being played, with no strings to tune to
                FilterChip(
                    selected = tuning.isChromatic,
                    onClick = {
                        container.settings.update { s ->
                            if (tuning.isChromatic) s.copy(tuningId = s.lastStringTuningId.takeIf { it != Tunings.CHROMATIC.id } ?: Tunings.DEFAULT_ID)
                            else s.copy(tuningId = Tunings.CHROMATIC.id, lastStringTuningId = tuning.id)
                        }
                    },
                    label = { Text("Any note") },
                )
                // with no strings to tune to (Any note) there is nothing to mark, so the switch is not shown
                if (!tuning.isChromatic) FilterChip(
                    selected = settings.tunerMarkTuned,
                    onClick = { container.settings.update { it.copy(tunerMarkTuned = !it.tunerMarkTuned) } },
                    label = { Text("Mark tuned strings") },
                    leadingIcon = if (settings.tunerMarkTuned) { { Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) } } else null,
                )
            }

            if (recording) Notice("A recording is in progress. Finish it before tuning.")
            error?.let { Notice(it) }

            val r = reading
            val targetIndex = if (tuning.isChromatic) null else locked ?: r?.let { Tunings.nearestString(tuning, it.frequency) }
            val targetMidi = targetIndex?.let { tuning.notes[it] }
            val cents = r?.let { if (targetMidi != null) Tunings.cents(it.frequency, targetMidi) else it.cents }
            val tuned = cents != null && abs(cents) <= 5f
            // a string counts as tuned once it has held in tune for a few readings, not just passed through on its way
            LaunchedEffect(r) {
                val index = targetIndex
                if (streak.hear(index, tuned) && settings.tunerMarkTuned && index != null && index !in tunedMarks) tunedMarks.add(index)
            }

            Text(
                when {
                    targetMidi != null -> Tunings.noteName(targetMidi, tuning.flats)
                    r != null -> r.name
                    else -> "-"
                },
                fontSize = 104.sp, fontWeight = FontWeight.Light,
                color = if (tuned) MaterialTheme.studio.good else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                when {
                    cents == null -> if (targetMidi != null && locked != null) "Play the ${Tunings.label(targetMidi, tuning.flats)} string" else "Play a string"
                    tuned -> "In tune"
                    abs(cents) > 50f -> if (cents > 0) "Well above it. Tune down." else "Well below it. Tune up."
                    cents > 0 -> "A little sharp. Tune down."
                    else -> "A little flat. Tune up."
                },
                style = MaterialTheme.typography.titleMedium, color = if (tuned) MaterialTheme.studio.good else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CentsMeter(cents = cents, active = r != null)
            Text(
                if (r == null || cents == null) " " else "%.1f Hz  ·  %s  ·  %+.0f cents".format(
                    r.frequency, if (targetMidi != null) Tunings.label(targetMidi, tuning.flats) else r.label, cents,
                ),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!tuning.isChromatic) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tuning.notes.forEachIndexed { i, midi ->
                        val on = targetIndex == i
                        val done = settings.tunerMarkTuned && i in tunedMarks
                        Column(
                            Modifier.weight(1f)
                                .background(
                                    when {
                                        done -> MaterialTheme.studio.good.copy(alpha = 0.30f)
                                        on -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable { locked = if (locked == i) null else i }
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(Tunings.noteName(midi, tuning.flats), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(
                                (if (locked == i) "held" else if (done) "tuned" else Tunings.label(midi, tuning.flats).last().toString()),
                                style = MaterialTheme.typography.labelSmall, color = if (done) MaterialTheme.studio.good else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (settings.tunerMarkTuned && tunedMarks.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (tunedMarks.size >= tuning.notes.size) "All ${tuning.notes.size} strings tuned" else "${tunedMarks.size} of ${tuning.notes.size} tuned",
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.studio.good,
                        )
                        TextButton(onClick = { tunedMarks.clear() }) { Text("Start over") }
                    }
                }
                Text(
                    if (locked != null) "Holding one string. Tap it again to follow the sound." else "Follows the string you play. Tap a string to hold it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    "Shows whatever note you play, for any instrument. Pick a tuning above to tune to its strings instead.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
        }
    }

    if (choosing) {
        TuningSheet(
            selectedId = tuning.id, custom = settings.customTunings,
            onPick = { picked -> container.settings.update { s -> s.copy(tuningId = picked, lastStringTuningId = if (picked != Tunings.CHROMATIC.id) picked else s.lastStringTuningId) }; choosing = false },
            onSaveCustom = { c -> container.settings.update { s -> s.copy(customTunings = s.customTunings.filterNot { it.id == c.id } + c, tuningId = c.id, lastStringTuningId = c.id) }; choosing = false },
            onDeleteCustom = { id ->
                container.settings.update { s -> s.copy(customTunings = s.customTunings.filterNot { it.id == id }, tuningId = if (s.tuningId == id) Tunings.DEFAULT_ID else s.tuningId) }
            },
            onDismiss = { choosing = false },
        )
    }
}

/** A needle on a -50..+50 cent scale: centered is in tune. */
@Composable
private fun CentsMeter(cents: Float?, active: Boolean) {
    val shown by animateFloatAsState(targetValue = (cents ?: 0f).coerceIn(-50f, 50f), label = "needle")
    val good = MaterialTheme.studio.good
    val warn = MaterialTheme.studio.record
    val track = MaterialTheme.colorScheme.surfaceVariant
    val tick = MaterialTheme.colorScheme.outline
    Box(Modifier.fillMaxWidth().height(64.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2
            drawRoundRect(track, Offset(0f, cy - 6.dp.toPx()), Size(size.width, 12.dp.toPx()), CornerRadius(6.dp.toPx()))
            // the "in tune" zone
            drawRoundRect(good.copy(alpha = 0.35f), Offset(size.width * 0.45f, cy - 6.dp.toPx()), Size(size.width * 0.10f, 12.dp.toPx()), CornerRadius(6.dp.toPx()))
            for (c in -50..50 step 10) {
                val x = size.width * (c + 50) / 100f
                drawLine(tick, Offset(x, cy + 12.dp.toPx()), Offset(x, cy + (if (c == 0) 24 else 18).dp.toPx()), if (c == 0) 2.dp.toPx() else 1.dp.toPx())
            }
            if (active) {
                val x = size.width * (shown + 50) / 100f
                drawLine(if (abs(shown) <= 5f) good else warn, Offset(x, cy - 26.dp.toPx()), Offset(x, cy + 26.dp.toPx()), 5.dp.toPx())
            }
        }
    }
}
