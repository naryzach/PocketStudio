@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.BuildConfig
import com.naryzach.pocketstudio.data.settings.ThemeMode
import com.naryzach.pocketstudio.ui.components.formatSize
import com.naryzach.pocketstudio.ui.rememberContainer

@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenBackup: () -> Unit) {
    val container = rememberContainer()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val storage by container.repo.storage().collectAsStateWithLifecycle(initialValue = com.naryzach.pocketstudio.data.db.StorageTotals(0, 0))

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Settings") },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                Text(
                    "Recordings are saved as uncompressed 16-bit WAV, the best quality a phone can capture: about ${formatSize(perMinute)} a minute. " +
                        "When you share a take you can choose a much smaller M4A instead; the original stays untouched.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Section("Storage") {
                Text(
                    if (storage.count == 0) "Nothing recorded yet." else "${storage.count} recording${if (storage.count == 1) "" else "s"} using ${formatSize(storage.bytes)} on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = onOpenBackup) { Text("Backup & restore") }
            }
            Section("About") {
                Text("Pocket Studio ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Everything is stored on this phone. Nothing is sent anywhere unless you set up a backup.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
