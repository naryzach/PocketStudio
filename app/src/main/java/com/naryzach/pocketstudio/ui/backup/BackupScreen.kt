@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.backup

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.data.backup.RemoteFile
import com.naryzach.pocketstudio.data.backup.SyncManager
import com.naryzach.pocketstudio.data.backup.SyncTarget
import com.naryzach.pocketstudio.data.settings.AutoBackup
import com.naryzach.pocketstudio.ui.components.Notice
import com.naryzach.pocketstudio.ui.containerViewModel
import com.naryzach.pocketstudio.ui.theme.studio
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val vm = containerViewModel { BackupViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val tests by vm.tests.collectAsStateWithLifecycle()
    val testing by vm.testing.collectAsStateWithLifecycle()
    val certPrompt by vm.certPrompt.collectAsStateWithLifecycle()
    val restore by vm.restore.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            val label = DocumentFile.fromTreeUri(context, uri)?.name.orEmpty()
            vm.update { it.copy(folder = it.folder.copy(enabled = true, uri = uri.toString(), label = label, lastMessage = "", lastOk = false, lastAt = 0)) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Backup & restore") },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "Your recordings stay on this phone. A backup copies only what's new to your cloud folder and/or your NAS, so the second backup takes seconds, not hours. You can use both at once.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ---- back up now
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val busy = progress != null
                    Button(onClick = vm::backupNow, enabled = settings.anyBackupActive && !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (busy) "Backing up..." else "Back up now")
                    }
                    if (!settings.anyBackupActive) Text("Choose a cloud folder or set up your NAS below first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    progress?.let { p ->
                        Text(p.message, style = MaterialTheme.typography.bodyMedium)
                        if (p.total > 0) LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    if (!busy) {
                        // the outcome of the latest run for each destination that is switched on
                        val results = listOf(
                            Triple(SyncTarget.FOLDER, settings.folder.isActive, settings.folder.let { Triple(it.lastOk, it.lastAt, it.lastMessage) }),
                            Triple(SyncTarget.WEBDAV, settings.webDav.isActive, settings.webDav.let { Triple(it.lastOk, it.lastAt, it.lastMessage) }),
                        )
                        results.forEach { (target, active, last) ->
                            val (ok, at, message) = last
                            if (active && at > 0 && message.isNotBlank()) {
                                if (ok) Text(
                                    "${target.label}, ${formatWhen(at)}: $message",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.studio.good,
                                ) else Notice("${target.label}: $message")
                            }
                        }
                    }
                }
            }

            // ---- cloud folder
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Cloud folder", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (settings.folder.uri.isBlank()) "Google Drive, Dropbox, OneDrive, Nextcloud, or any folder the file picker can reach."
                                else settings.folder.label.ifBlank { "Selected folder" },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (settings.folder.uri.isNotBlank()) Switch(
                            checked = settings.folder.enabled,
                            onCheckedChange = { v -> vm.update { it.copy(folder = it.folder.copy(enabled = v)) } },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { folderPicker.launch(null) }) { Text(if (settings.folder.uri.isBlank()) "Choose folder" else "Change folder") }
                        if (settings.folder.uri.isNotBlank()) {
                            OutlinedButton(onClick = { vm.test(SyncTarget.FOLDER) }, enabled = testing == null) { Text("Test") }
                            TextButton(onClick = { vm.update { it.copy(folder = it.folder.copy(enabled = false, uri = "", label = "")) } }) { Text("Remove") }
                        }
                    }
                    StatusLine(tests[SyncTarget.FOLDER], testing == SyncTarget.FOLDER, settings.folder.lastMessage, settings.folder.lastOk, settings.folder.lastAt)
                }
            }

            // ---- NAS
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                var url by remember { mutableStateOf(settings.webDav.url) }
                var user by remember { mutableStateOf(settings.webDav.user) }
                var folder by remember { mutableStateOf(settings.webDav.folder) }
                var password by remember { mutableStateOf(vm.password()) }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("NAS (WebDAV)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Synology, QNAP, TrueNAS, Unraid, OpenMediaVault and Nextcloud all offer WebDAV. Use the address you'd type in a browser, e.g. https://nas.local:5006",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.webDav.enabled,
                            onCheckedChange = { v -> vm.update { it.copy(webDav = it.webDav.copy(enabled = v)) } },
                            enabled = url.isNotBlank(),
                        )
                    }
                    OutlinedTextField(
                        value = url, onValueChange = { url = it; vm.update(reschedule = false) { s -> s.copy(webDav = s.webDav.copy(url = it.trim())) } },
                        label = { Text("Server address") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    OutlinedTextField(
                        value = user, onValueChange = { user = it; vm.update(reschedule = false) { s -> s.copy(webDav = s.webDav.copy(user = it.trim())) } },
                        label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password, onValueChange = { password = it; vm.setPassword(it) },
                        label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = folder, onValueChange = { folder = it; vm.update(reschedule = false) { s -> s.copy(webDav = s.webDav.copy(folder = it.trim())) } },
                        label = { Text("Folder on the NAS") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("Created if it doesn't exist.") },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.test(SyncTarget.WEBDAV, password) }, enabled = url.isNotBlank() && testing == null) { Text("Test connection") }
                        if (settings.webDav.trustedCertSha256.isNotBlank()) {
                            TextButton(onClick = { vm.update { it.copy(webDav = it.webDav.copy(trustedCertSha256 = "")) } }) { Text("Stop trusting certificate") }
                        }
                    }
                    val test = tests[SyncTarget.WEBDAV]
                    StatusLine(test, testing == SyncTarget.WEBDAV, settings.webDav.lastMessage, settings.webDav.lastOk, settings.webDav.lastAt)
                    if (test?.certificateProblem == true) {
                        OutlinedButton(onClick = vm::reviewCertificate) { Text("Review this server's certificate...") }
                    }
                }
            }

            // ---- schedule
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Automatic backup", style = MaterialTheme.typography.titleMedium)
                    AutoBackup.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.update { it.copy(autoBackup = option) } },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = settings.autoBackup == option, onClick = { vm.update { it.copy(autoBackup = option) } })
                            Text(option.label)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Wi-Fi only", style = MaterialTheme.typography.bodyLarge)
                            Text("Recordings are big. Leave this on to protect your mobile data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.wifiOnly, onCheckedChange = { v -> vm.update { it.copy(wifiOnly = v) } })
                    }
                }
            }

            // ---- restore
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Restore", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "New phone, or lost something? This brings back every idea, take, lyric and note that isn't on this phone. It never overwrites or removes anything already here.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.startRestore(SyncTarget.FOLDER) }, enabled = settings.folder.uri.isNotBlank()) { Text("From cloud folder") }
                        OutlinedButton(onClick = { vm.startRestore(SyncTarget.WEBDAV) }, enabled = settings.webDav.url.isNotBlank()) { Text("From NAS") }
                    }
                }
            }
        }
    }

    certPrompt?.let { fingerprint ->
        AlertDialog(
            onDismissRequest = vm::dismissCertificate,
            title = { Text("Trust this server?") },
            text = {
                Text(
                    "This server uses a certificate that Android doesn't recognise, which is normal for a NAS at home. If its fingerprint matches what your NAS shows for its certificate, trusting it is safe.\n\n$fingerprint",
                )
            },
            confirmButton = { TextButton(onClick = { vm.trustCertificate(fingerprint) }) { Text("Trust it") } },
            dismissButton = { TextButton(onClick = vm::dismissCertificate) { Text("Cancel") } },
        )
    }

    restore?.let { state ->
        when (state) {
            is RestoreUi.Loading -> AlertDialog(
                onDismissRequest = {}, title = { Text("Restoring...") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(progress?.message ?: "Looking for backups...")
                        val p = progress
                        if (p != null && p.total > 0) LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {},
            )
            is RestoreUi.Choose -> AlertDialog(
                onDismissRequest = vm::dismissRestore, title = { Text("Choose a backup") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Newest first. Each one lists the ideas as they were at that time.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.libraries.forEach { lib ->
                            TextButton(onClick = { vm.restoreFrom(state.target, lib) }) { Text(describe(lib)) }
                        }
                    }
                },
                confirmButton = {}, dismissButton = { TextButton(onClick = vm::dismissRestore) { Text("Cancel") } },
            )
            is RestoreUi.Failed -> AlertDialog(
                onDismissRequest = vm::dismissRestore, title = { Text("Couldn't restore") }, text = { Text(state.message) },
                confirmButton = { TextButton(onClick = vm::dismissRestore) { Text("OK") } },
            )
            is RestoreUi.Done -> AlertDialog(
                onDismissRequest = vm::dismissRestore, title = { Text("Restore finished") },
                text = {
                    val r = state.report
                    Text(
                        buildString {
                            append("Added ${r.ideasAdded} idea${if (r.ideasAdded == 1) "" else "s"} and ${r.takesAdded} take${if (r.takesAdded == 1) "" else "s"}. ")
                            append("Downloaded ${r.audioDownloaded} audio file${if (r.audioDownloaded == 1) "" else "s"}.")
                            if (r.audioFailed > 0) append("\n\n${r.audioFailed} file${if (r.audioFailed == 1) "" else "s"} couldn't be downloaded. Run the restore again to retry them.")
                            if (r.ideasAdded == 0 && r.takesAdded == 0 && r.audioDownloaded == 0) append("\n\nEverything in that backup is already on this phone.")
                        },
                    )
                },
                confirmButton = { TextButton(onClick = vm::dismissRestore) { Text("OK") } },
            )
        }
    }
}

@Composable
private fun StatusLine(test: TestOutcome?, testing: Boolean, lastMessage: String, lastOk: Boolean, lastAt: Long) {
    when {
        testing -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
            Text("Testing...", style = MaterialTheme.typography.bodySmall)
        }
        test != null -> Text(
            test.message, style = MaterialTheme.typography.bodySmall,
            color = if (test.ok) MaterialTheme.studio.good else MaterialTheme.colorScheme.error,
        )
        lastAt > 0 && lastMessage.isNotBlank() -> Text(
            "${if (lastOk) "Last backup" else "Last attempt failed"} ${formatWhen(lastAt)}: $lastMessage", style = MaterialTheme.typography.bodySmall,
            color = if (lastOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
    }
}

private fun describe(lib: RemoteFile): String {
    val stamp = lib.name.removePrefix("library-").removeSuffix(".json")
    val label = runCatching {
        java.time.LocalDateTime.parse(stamp, DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")).format(DateTimeFormatter.ofPattern("MMM d, yyyy  h:mm a"))
    }.getOrDefault(lib.name)
    return if (lib.size > 0) "$label  (${SyncManager.formatSize(lib.size)})" else label
}

private fun formatWhen(epochMs: Long): String =
    DateTimeFormatter.ofPattern("MMM d, h:mm a").format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
