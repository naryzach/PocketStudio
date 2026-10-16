@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.BuildConfig
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.LatencyTest
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.audio.SoundPreview
import com.naryzach.pocketstudio.data.db.StorageTotals
import com.naryzach.pocketstudio.data.settings.ThemeMode
import com.naryzach.pocketstudio.ui.components.formatSize
import com.naryzach.pocketstudio.ui.rememberContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenBackup: () -> Unit, onOpenTrash: () -> Unit) {
    val container = rememberContainer()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val storage by container.repo.storage().collectAsStateWithLifecycle(initialValue = StorageTotals(0, 0))
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { SoundPreview.stop() } }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Settings") },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Section("Appearance") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ThemeMode.SYSTEM to "Match phone", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark").forEach { (mode, label) ->
                        FilterChip(selected = settings.theme == mode, onClick = { container.settings.update { it.copy(theme = mode) } }, label = { Text(label) })
                    }
                }
            }

            Section("Recording quality") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(44100 to "44.1 kHz", 48000 to "48 kHz").forEach { (rate, label) ->
                        FilterChip(selected = settings.sampleRate == rate, onClick = { container.settings.update { it.copy(sampleRate = rate) } }, label = { Text(label) })
                    }
                }
                val perMinute = settings.sampleRate * 2 * 60L
                Hint(
                    "Saved as uncompressed 16-bit WAV, the best a phone can capture: about ${formatSize(perMinute)} a minute. " +
                        "When you share a take you can pick a much smaller M4A; the original stays untouched.",
                )
            }

            Section("Recording over layers") {
                val context = LocalContext.current
                var measuring by remember { mutableStateOf(false) }
                var outcome by remember { mutableStateOf<String?>(null) }
                val busy = container.recording.session.collectAsStateWithLifecycle().value.phase != RecPhase.IDLE
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    if (!granted) outcome = "Microphone permission is needed to measure."
                }
                Hint(
                    "When you record over a backing, the sound takes a moment to leave the speaker and come back in, so the new layer lands a little late. " +
                        "Measuring that delay lets the app shift each new layer earlier to match.",
                )
                Text(if (settings.latencyMs == 0) "Delay: not measured" else "Delay: ${settings.latencyMs} ms", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = !measuring && !busy,
                        onClick = {
                            val test = LatencyTest(context)
                            if (!test.hasPermission()) { permission.launch(Manifest.permission.RECORD_AUDIO); return@Button }
                            measuring = true
                            outcome = "Listening... keep the phone still and the room quiet."
                            scope.launch {
                                val result = withContext(Dispatchers.Default) { test.measure() }
                                measuring = false
                                result.onSuccess { ms -> container.settings.update { it.copy(latencyMs = ms) }; outcome = "Measured $ms ms." }
                                    .onFailure { outcome = it.message }
                            }
                        },
                    ) { Text(if (measuring) "Measuring..." else "Measure it") }
                    OutlinedButton(onClick = { container.settings.update { it.copy(latencyMs = (it.latencyMs - 5).coerceAtLeast(0)) } }) { Text("-5 ms") }
                    OutlinedButton(onClick = { container.settings.update { it.copy(latencyMs = (it.latencyMs + 5).coerceAtMost(500)) } }) { Text("+5 ms") }
                }
                outcome?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Hint(
                    "To measure: turn the volume up and take off any headphones; the phone plays a click and listens for it. " +
                        "If it can't hear it, adjust by ear instead: record a layer, play the mix in the Studio, and use the timing buttons under the take.",
                )
            }

            Section("Piano & sound") {
                Text("Sound of the keys", style = MaterialTheme.typography.titleSmall)
                Hint("Used by the on-screen piano and when the sheet music is played. Tap one to hear it.")
                KeySound.entries.groupBy { it.group }.forEach { (group, sounds) ->
                    Text(group, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sounds.forEach { sound ->
                            FilterChip(
                                selected = settings.keySound == sound,
                                onClick = { container.settings.update { it.copy(keySound = sound) }; scope.launch { SoundPreview.play(sound) } },
                                label = { Text(sound.label) },
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { container.settings.update { it.copy(showNotesOnKeys = !it.showNotesOnKeys) } }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Light up the notes on the keys", style = MaterialTheme.typography.titleSmall)
                        Hint("Keys glow while the sheet music (violet) or the guitar tab (orange) plays them. A finger on a key is teal.")
                    }
                    Switch(checked = settings.showNotesOnKeys, onCheckedChange = { v -> container.settings.update { it.copy(showNotesOnKeys = v) } })
                }
                Hint(
                    "Playing with three fingers? Some phones take a screenshot with a three-finger swipe. Android does not let an app switch that off, " +
                        "so turn it off in the phone's own settings (search them for \"three-finger\"). The piano does stop the edge Back swipe from firing over the keys.",
                )
            }

            Section("Tuner") {
                Row(Modifier.fillMaxWidth().clickable { container.settings.update { it.copy(tunerMarkTuned = !it.tunerMarkTuned) } }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mark tuned strings", style = MaterialTheme.typography.titleSmall)
                        Hint("A string turns green once it has held in tune, so you can see how far through a tuning you are. It starts again when you leave the tuner or change the tuning.")
                    }
                    Switch(checked = settings.tunerMarkTuned, onCheckedChange = { v -> container.settings.update { it.copy(tunerMarkTuned = v) } })
                }
            }

            Section("Backup & trash") {
                LinkRow(
                    Icons.Filled.CloudUpload, "Backup & restore",
                    if (settings.anyBackupActive) "On · ${listOfNotNull("NAS".takeIf { settings.webDav.isActive }, "Cloud folder".takeIf { settings.folder.isActive }).joinToString(" + ")}" else "Not set up",
                    onOpenBackup,
                )
                LinkRow(Icons.Filled.Delete, "Trash", "Deleted sessions stay for 30 days", onOpenTrash)
            }

            Section("Storage & about") {
                Text(
                    if (storage.count == 0) "Nothing recorded yet." else "${storage.count} recording${if (storage.count == 1) "" else "s"} using ${formatSize(storage.bytes)} on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("Pocket Studio ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                Hint("Everything is stored on this phone. Nothing is sent anywhere unless you set up a backup.")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** A titled group of settings: the title above, the controls in a quiet card. */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A tappable row that opens another screen. */
@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
