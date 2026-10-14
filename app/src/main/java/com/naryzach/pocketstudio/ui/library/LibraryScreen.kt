@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.naryzach.pocketstudio.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.Peaks
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.data.db.IdeaRow
import com.naryzach.pocketstudio.ui.components.EmptyState
import com.naryzach.pocketstudio.ui.components.MiniWave
import com.naryzach.pocketstudio.ui.components.formatClock
import com.naryzach.pocketstudio.ui.components.formatDate
import com.naryzach.pocketstudio.ui.components.formatDuration
import com.naryzach.pocketstudio.ui.components.formatSize
import com.naryzach.pocketstudio.ui.containerViewModel
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    onOpenIdea: (String) -> Unit,
    onRecord: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTuner: () -> Unit,
) {
    val vm = containerViewModel { LibraryViewModel(it) }
    val container = rememberContainer()
    val rows by vm.rows.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val tagFilter by vm.tagFilter.collectAsStateWithLifecycle()
    val favoritesOnly by vm.favoritesOnly.collectAsStateWithLifecycle()
    val trash by vm.showTrash.collectAsStateWithLifecycle()
    val session by container.recording.session.collectAsStateWithLifecycle()

    var searching by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch { snackbar.showSnackbar("Importing ${uris.size} file${if (uris.size == 1) "" else "s"}...", duration = androidx.compose.material3.SnackbarDuration.Short) }
        vm.import(uris) { ok, failed ->
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                when {
                    ok.size == 1 && failed == 0 -> onOpenIdea(ok.first())
                    else -> snackbar.showSnackbar(
                        (if (ok.isNotEmpty()) "Imported ${ok.size}. " else "") + (if (failed > 0) "$failed couldn't be read as audio." else ""),
                    )
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (trash || searching) IconButton(onClick = { if (trash) vm.showTrash.value = false else { searching = false; vm.query.value = "" } }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                title = {
                    if (searching && !trash) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        TextField(
                            value = query, onValueChange = { vm.query.value = it }, singleLine = true,
                            placeholder = { Text("Search titles, lyrics, notes, tags") },
                            colors = TextFieldDefaults.colors(focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            keyboardOptions = KeyboardOptions.Default,
                        )
                    } else Text(if (trash) "Trash" else "Pocket Studio")
                },
                actions = {
                    if (!trash) {
                        if (!searching) IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, "Search") }
                        else if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Filled.Close, "Clear") }
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Import audio...") }, onClick = { menu = false; picker.launch(arrayOf("audio/*")) })
                            DropdownMenuItem(text = { Text("Tuner") }, onClick = { menu = false; onOpenTuner() })
                            DropdownMenuItem(text = { Text("Backup & restore") }, onClick = { menu = false; onOpenBackup() })
                            DropdownMenuItem(text = { Text("Trash") }, onClick = { menu = false; vm.showTrash.value = true })
                            DropdownMenuItem(text = { Text("Settings") }, onClick = { menu = false; onOpenSettings() })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!trash) ExtendedFloatingActionButton(
                onClick = onRecord,
                containerColor = MaterialTheme.studio.record, contentColor = MaterialTheme.studio.onRecord,
                icon = { Icon(Icons.Filled.Mic, null) },
                text = { Text(if (session.phase != RecPhase.IDLE) "Recording..." else "Record") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (!trash && session.phase != RecPhase.IDLE) {
                Card(
                    onClick = onRecord, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.studio.recordContainer),
                ) { Text("A recording is in progress. Tap to go back to it.", Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium) }
            }
            if (!trash && (tags.isNotEmpty() || rows?.any { it.favorite } == true || favoritesOnly)) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = favoritesOnly, onClick = { vm.favoritesOnly.value = !favoritesOnly },
                            label = { Text("Favorites") }, leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.padding(0.dp)) },
                        )
                    }
                    items(tags, key = { it.tag }) { t ->
                        FilterChip(
                            selected = tagFilter == t.tag, onClick = { vm.tagFilter.value = if (tagFilter == t.tag) null else t.tag },
                            label = { Text("#${t.tag}  ${t.count}") },
                        )
                    }
                }
            }
            val list = rows
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyState(
                    title = when {
                        trash -> "Trash is empty"
                        query.isNotBlank() || tagFilter != null || favoritesOnly -> "Nothing matches"
                        else -> "No ideas yet"
                    },
                    message = when {
                        trash -> "Ideas you delete stay here for 30 days."
                        query.isNotBlank() || tagFilter != null || favoritesOnly -> "Try a different search or clear the filters."
                        else -> "Tap Record and sing or play. Everything you record is saved on this phone, and you can back it up to your NAS or cloud."
                    },
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.id }) { row ->
                        IdeaCard(
                            row = row, trash = trash,
                            onOpen = { if (!trash) onOpenIdea(row.id) },
                            onFavorite = { vm.toggleFavorite(row) },
                            onTrash = {
                                vm.trash(row)
                                scope.launch {
                                    val r = snackbar.showSnackbar("Moved to trash", actionLabel = "Undo")
                                    if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.restore(row)
                                }
                            },
                            onRestore = { vm.restore(row) },
                            onDeleteForever = { vm.deleteForever(row) },
                        )
                    }
                    item {
                        if (!trash && storage.count > 0) Text(
                            "${storage.count} recording${if (storage.count == 1) "" else "s"} · ${formatSize(storage.bytes)} on this phone",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IdeaCard(
    row: IdeaRow,
    trash: Boolean,
    onOpen: () -> Unit,
    onFavorite: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { menu = true }),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(row.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(meta(row), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (trash) {
                    IconButton(onClick = onRestore) { Icon(Icons.Filled.Restore, "Restore") }
                    IconButton(onClick = onDeleteForever) { Icon(Icons.Filled.DeleteForever, "Delete forever") }
                } else {
                    IconButton(onClick = onFavorite) {
                        Icon(
                            if (row.favorite) Icons.Filled.Star else Icons.Filled.StarBorder, if (row.favorite) "Remove from favorites" else "Add to favorites",
                            tint = if (row.favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (!row.latestPeaks.isNullOrEmpty()) MiniWave(Peaks.heights(row.latestPeaks), Modifier.padding(end = 8.dp))
            val preview = com.naryzach.pocketstudio.music.Chords.stripChords(row.lyricsPreview).replace('\n', ' ').trim()
            if (preview.isNotBlank()) {
                Text(
                    preview, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            if (!row.tagsCsv.isNullOrEmpty()) {
                Text(
                    row.tagsCsv.split(',').sorted().joinToString("  ") { "#$it" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (trash) {
                DropdownMenuItem(text = { Text("Restore") }, onClick = { menu = false; onRestore() })
                DropdownMenuItem(text = { Text("Delete forever") }, onClick = { menu = false; onDeleteForever() })
            } else {
                DropdownMenuItem(text = { Text(if (row.favorite) "Remove from favorites" else "Add to favorites") }, onClick = { menu = false; onFavorite() })
                DropdownMenuItem(text = { Text("Move to trash") }, onClick = { menu = false; onTrash() })
            }
        }
    }
}

private fun meta(row: IdeaRow): String = buildList {
    add(if (row.takeCount == 0) "No recordings" else "${row.takeCount} take${if (row.takeCount == 1) "" else "s"} · ${formatDuration(row.totalMs)}")
    if (row.bpm > 0) add("${row.bpm} BPM")
    if (row.musicalKey.isNotBlank()) add(row.musicalKey)
    add(formatDate(row.updatedAt))
}.joinToString(" · ")
