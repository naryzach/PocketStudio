@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.naryzach.pocketstudio.ui.idea

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.PlayerState
import com.naryzach.pocketstudio.audio.Peaks
import com.naryzach.pocketstudio.data.Exported
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.music.Chords
import com.naryzach.pocketstudio.music.TabCodec
import com.naryzach.pocketstudio.music.TabDoc
import com.naryzach.pocketstudio.ui.components.EmptyState
import com.naryzach.pocketstudio.ui.components.Waveform
import com.naryzach.pocketstudio.ui.components.formatClock
import com.naryzach.pocketstudio.ui.components.formatDuration
import com.naryzach.pocketstudio.ui.components.formatPosition
import com.naryzach.pocketstudio.ui.components.formatDate
import com.naryzach.pocketstudio.ui.components.formatSize
import com.naryzach.pocketstudio.ui.containerViewModel
import com.naryzach.pocketstudio.ui.theme.studio

@Composable
fun IdeaScreen(ideaId: String, onBack: () -> Unit, onRecord: (String) -> Unit) {
    val vm = containerViewModel<IdeaViewModel>(key = "idea-$ideaId") { IdeaViewModel(it, ideaId) }
    val idea by vm.idea.collectAsStateWithLifecycle()
    val takes by vm.takes.collectAsStateWithLifecycle()
    val markers by vm.markers.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val mixUi by vm.mixUi.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    var tab by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var addingTag by remember { mutableStateOf(false) }

    // Text fields keep their own copy while typing, seeded once from the database.
    var title by remember { mutableStateOf<String?>(null) }
    var lyrics by remember { mutableStateOf<TextFieldValue?>(null) }
    var notes by remember { mutableStateOf<TextFieldValue?>(null) }
    var bpmText by remember { mutableStateOf<String?>(null) }
    var keyText by remember { mutableStateOf<String?>(null) }
    var tabDoc by remember { mutableStateOf<TabDoc?>(null) }
    LaunchedEffect(idea != null) {
        idea?.let {
            if (title == null) title = it.title
            if (lyrics == null) lyrics = TextFieldValue(it.lyrics)
            if (notes == null) notes = TextFieldValue(it.notes)
            if (bpmText == null) bpmText = if (it.bpm > 0) it.bpm.toString() else ""
            if (keyText == null) keyText = it.musicalKey
            if (tabDoc == null) tabDoc = TabCodec.decode(it.tabJson)
        }
    }
    val latestTitle by rememberUpdatedState(title)
    DisposableEffect(Unit) {
        onDispose {
            vm.stopPlayback()
            latestTitle?.let { vm.setTitle(it) }
        }
    }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }

    // sharing and "save a copy" both start from a prepared file
    var pendingSave by remember { mutableStateOf<Exported?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val file = pendingSave
        pendingSave = null
        if (uri != null && file != null) vm.saveCopy(file, uri)
    }
    fun share(e: Exported) {
        try { context.startActivity(vm.shareIntent(e)) } catch (_: ActivityNotFoundException) { }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importAudio(uris)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    TextField(
                        value = title ?: "", onValueChange = { title = it }, singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) title?.let(vm::setTitle) },
                    )
                },
                actions = {
                    IconButton(onClick = vm::toggleFavorite) {
                        val fav = idea?.favorite == true
                        Icon(if (fav) Icons.Filled.Star else Icons.Filled.StarBorder, if (fav) "Remove from favorites" else "Add to favorites",
                            tint = if (fav) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Export idea (zip with all takes and lyrics)") }, onClick = { menu = false; vm.exportIdea(::share) })
                        DropdownMenuItem(text = { Text("Move to trash") }, onClick = { menu = false; vm.trash(onBack) })
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding().fillMaxSize()) {
            if (busy != null) {
                Text(busy!!, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
            }
            // tempo, key and tags
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = bpmText ?: "", onValueChange = { v -> bpmText = v.filter(Char::isDigit).take(3); vm.setMeta(bpmText?.toIntOrNull() ?: 0, keyText ?: "") },
                    label = { Text("BPM") }, singleLine = true, modifier = Modifier.width(96.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = keyText ?: "", onValueChange = { v -> keyText = v.take(8); vm.setMeta(bpmText?.toIntOrNull() ?: 0, keyText ?: "") },
                    label = { Text("Key") }, singleLine = true, modifier = Modifier.width(96.dp),
                )
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(tags, key = { it }) { tag ->
                    InputChip(
                        selected = false, onClick = { vm.removeTag(tag) }, label = { Text("#$tag") },
                        trailingIcon = { Icon(Icons.Filled.Close, "Remove tag $tag", Modifier.width(16.dp)) },
                    )
                }
                item { AssistChip(onClick = { addingTag = true }, label = { Text("Tag") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.width(18.dp)) }) }
            }
            TabRow(selectedTabIndex = tab) {
                listOf("Takes", "Lyrics", "Tab", "Notes").forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(if (i == 0 && takes.isNotEmpty()) "Takes (${takes.size})" else label) })
                }
            }
            when (tab) {
                0 -> TakesTab(
                    takes = takes, markers = markers, player = player,
                    onRecord = { onRecord(ideaId) },
                    onImport = { importer.launch(arrayOf("audio/*")) },
                    onPlay = vm::togglePlay, onSeek = vm::seekFraction, onSeekMs = vm::seekTo,
                    onSpeed = vm::setSpeed, onLoopPoint = vm::markLoopPoint, onToggleLoop = vm::toggleLoop, onClearLoop = vm::clearLoop,
                    onAddMarker = vm::addMarker, onDeleteMarker = vm::deleteMarker, onRenameMarker = vm::renameMarker,
                    onRename = vm::renameTake, onNote = vm::setTakeNote, onDelete = vm::deleteTake,
                    onShare = { take, m4a -> vm.exportTake(take, m4a, ::share) },
                    onSaveCopy = { take, m4a -> vm.exportTake(take, m4a) { pendingSave = it; saveLauncher.launch(it.displayName) } },
                    mixLayers = takes.count { it.inMix }, reverb = idea?.reverb ?: 0, mixUi = mixUi,
                    mixPlayer = player.takeIf { it.takeId == vm.mixPlayerId },
                    onReverb = vm::setReverb, onPlayMix = vm::playMix, onSeekMix = vm::seekMix, onSaveMix = vm::saveMixAsTake,
                    onShareMix = { m4a -> vm.exportMix(m4a, ::share) },
                    onMix = vm::setTakeMix, onTrim = vm::trimTake,
                    onNeedLoop = { vm.tell("Mark a loop on the waveform first (Loop from here, then To here), then trim to it.") },
                )
                1 -> LyricsPane(
                    value = lyrics, onChange = { lyrics = it; vm.onLyrics(it.text) },
                    capo = idea?.capo ?: 0, onCapo = vm::setCapo, musicalKey = keyText.orEmpty(),
                    onTranspose = { semitones ->
                        lyrics?.let { cur ->
                            val moved = TextFieldValue(Chords.transposeText(cur.text, semitones), cur.selection)
                            lyrics = moved
                            vm.onLyrics(moved.text)
                        }
                        // the key moves with the song (a key written as a chord name, like Am, is transposed too)
                        keyText = keyText?.let { Chords.transpose(it, semitones) }
                        vm.setMeta(bpmText?.toIntOrNull() ?: 0, keyText.orEmpty())
                    },
                )
                2 -> TabTab(
                    doc = tabDoc,
                    onChange = { tabDoc = it; vm.onTab(TabCodec.encode(it)) },
                    onShareText = { text ->
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        try { context.startActivity(Intent.createChooser(send, "Share tab")) } catch (_: ActivityNotFoundException) { }
                    },
                )
                else -> TextTab(
                    value = notes, hint = "Gear settings, ideas to try, who to send it to...",
                    onChange = { notes = it; vm.onNotes(it.text) },
                )
            }
        }
    }

    if (addingTag) {
        TextPromptDialog(
            title = "Add a tag", label = "Tag", initial = "", confirm = "Add",
            onConfirm = { vm.addTag(it); addingTag = false }, onDismiss = { addingTag = false },
        )
    }
}

// ---- takes --------------------------------------------------------------------------------------------------

@Composable
private fun TakesTab(
    takes: List<TakeEntity>,
    markers: List<MarkerEntity>,
    player: PlayerState,
    onRecord: () -> Unit,
    onImport: () -> Unit,
    onPlay: (TakeEntity) -> Unit,
    onSeek: (TakeEntity, Float) -> Unit,
    onSeekMs: (TakeEntity, Long) -> Unit,
    onSpeed: (Float) -> Unit,
    onLoopPoint: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    onAddMarker: (TakeEntity, String) -> Unit,
    onDeleteMarker: (MarkerEntity) -> Unit,
    onRenameMarker: (MarkerEntity, String) -> Unit,
    onRename: (TakeEntity, String) -> Unit,
    onNote: (TakeEntity, String) -> Unit,
    onDelete: (TakeEntity) -> Unit,
    onShare: (TakeEntity, Boolean) -> Unit,
    onSaveCopy: (TakeEntity, Boolean) -> Unit,
    mixLayers: Int,
    reverb: Int,
    mixUi: IdeaViewModel.MixUi,
    mixPlayer: PlayerState?,
    onReverb: (Int) -> Unit,
    onPlayMix: () -> Unit,
    onSeekMix: (Float) -> Unit,
    onSaveMix: () -> Unit,
    onShareMix: (Boolean) -> Unit,
    onMix: (TakeEntity, Float, Float, Boolean, Int) -> Unit,
    onTrim: (TakeEntity, Long, Long, Int, Int) -> Unit,
    onNeedLoop: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRecord, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.studio.record, contentColor = MaterialTheme.studio.onRecord),
                ) { Icon(Icons.Filled.Mic, null); Spacer(Modifier.width(8.dp)); Text(if (takes.isEmpty()) "Record" else "New take", maxLines = 1) }
                OutlinedButton(onClick = onImport) { Icon(Icons.Filled.Upload, null); Spacer(Modifier.width(8.dp)); Text("Import") }
            }
        }
        if (takes.isEmpty()) {
            item { Text("No recordings yet. Record one, or import a voice memo or demo you already have.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            item {
                MixCard(
                    layers = mixLayers, reverb = reverb, ui = mixUi, player = mixPlayer,
                    onReverb = onReverb, onPlay = onPlayMix, onSeek = onSeekMix, onSaveAsTake = onSaveMix, onShare = onShareMix,
                )
            }
        }
        items(takes, key = { it.id }) { take ->
            TakeCard(
                take = take, markers = markers.filter { it.takeId == take.id },
                player = if (player.takeId == take.id) player else null,
                onPlay = { onPlay(take) }, onSeek = { onSeek(take, it) }, onSeekMs = { onSeekMs(take, it) },
                onSpeed = onSpeed, onLoopPoint = onLoopPoint, onToggleLoop = onToggleLoop, onClearLoop = onClearLoop,
                onAddMarker = { onAddMarker(take, it) }, onDeleteMarker = onDeleteMarker, onRenameMarker = onRenameMarker,
                onRename = { onRename(take, it) }, onNote = { onNote(take, it) }, onDelete = { onDelete(take) },
                onShare = { onShare(take, it) }, onSaveCopy = { onSaveCopy(take, it) },
                onMix = { v, p, m, o -> onMix(take, v, p, m, o) },
                onTrim = { s, e, fi, fo -> onTrim(take, s, e, fi, fo) },
                onNeedLoop = onNeedLoop,
            )
        }
    }
}

@Composable
private fun TakeCard(
    take: TakeEntity,
    markers: List<MarkerEntity>,
    player: PlayerState?,
    onPlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekMs: (Long) -> Unit,
    onSpeed: (Float) -> Unit,
    onLoopPoint: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    onAddMarker: (String) -> Unit,
    onDeleteMarker: (MarkerEntity) -> Unit,
    onRenameMarker: (MarkerEntity, String) -> Unit,
    onRename: (String) -> Unit,
    onNote: (String) -> Unit,
    onDelete: () -> Unit,
    onShare: (Boolean) -> Unit,
    onSaveCopy: (Boolean) -> Unit,
    onMix: (Float, Float, Boolean, Int) -> Unit,
    onTrim: (Long, Long, Int, Int) -> Unit,
    onNeedLoop: () -> Unit,
) {
    var trimming by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var noting by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var markerDialog by remember { mutableStateOf(false) }
    var editingMarker by remember { mutableStateOf<MarkerEntity?>(null) }
    val peaks = remember(take.peaks) { Peaks.heights(take.peaks) }
    val active = player != null
    val duration = (player?.durationMs?.takeIf { it > 0 } ?: take.durationMs).coerceAtLeast(1)
    val position = player?.positionMs ?: 0L
    val isWav = take.fileName.endsWith(".wav", ignoreCase = true)

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(take.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(formatDuration(take.durationMs), formatSize(take.sizeBytes), formatDate(take.createdAt)).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (take.clipped) Text("Clipped", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.studio.warn, modifier = Modifier.padding(end = 4.dp))
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Take options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text(if (take.note.isBlank()) "Add a note" else "Edit note") }, onClick = { menu = false; noting = true })
                    DropdownMenuItem(text = { Text(if (isWav) "Share as WAV (full quality)" else "Share") }, onClick = { menu = false; onShare(false) })
                    if (isWav) DropdownMenuItem(text = { Text("Share as M4A (small)") }, onClick = { menu = false; onShare(true) })
                    DropdownMenuItem(text = { Text(if (isWav) "Save a WAV copy..." else "Save a copy...") }, onClick = { menu = false; onSaveCopy(false) })
                    if (isWav) DropdownMenuItem(text = { Text("Save an M4A copy...") }, onClick = { menu = false; onSaveCopy(true) })
                    DropdownMenuItem(text = { Text("Trim to the loop...") }, onClick = {
                        menu = false
                        if (player?.loopStartMs != null && player.loopEndMs != null) trimming = true else onNeedLoop()
                    })
                    DropdownMenuItem(text = { Text("Delete take") }, onClick = { menu = false; confirmDelete = true })
                }
            }
            if (take.note.isNotBlank()) Text(take.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Waveform(
                heights = peaks, progress = if (active) position.toFloat() / duration else 0f, height = 64.dp,
                loopStart = player?.loopStartMs?.let { it.toFloat() / duration }, loopEnd = player?.loopEndMs?.let { it.toFloat() / duration },
                markers = markers.map { it.positionMs.toFloat() / take.durationMs.coerceAtLeast(1) },
                onSeek = onSeek,
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledIconButton(onClick = onPlay) {
                    Icon(if (player?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (player?.playing == true) "Pause" else "Play")
                }
                Text(
                    "${formatPosition(position, take.durationMs)} / ${formatDuration(take.durationMs)}",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                )
                if (active) {
                    TextButton(onClick = { markerDialog = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Icon(Icons.Filled.Flag, null, Modifier.width(18.dp)); Spacer(Modifier.width(4.dp)); Text("Marker")
                    }
                }
            }
            if (player != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(0.5f to "½×", 0.75f to "¾×", 1f to "1×").forEach { (speed, label) ->
                        FilterChip(selected = player.speed == speed, onClick = { onSpeed(speed) }, label = { Text(label, maxLines = 1) })
                    }
                    Spacer(Modifier.weight(1f))
                    // tap once to mark where the loop starts, again for where it ends, then it toggles on and off
                    val loopLabel = when {
                        player.loopStartMs == null -> "Loop from here"
                        player.loopEndMs == null -> "To here"
                        else -> if (player.loopOn) "Loop on" else "Loop off"
                    }
                    FilterChip(
                        selected = player.loopOn,
                        onClick = { if (player.loopStartMs != null && player.loopEndMs != null) onToggleLoop() else onLoopPoint() },
                        label = { Text(loopLabel, maxLines = 1) }, leadingIcon = { Icon(Icons.Filled.Repeat, null, Modifier.width(18.dp)) },
                    )
                    if (player.loopStartMs != null) IconButton(onClick = onClearLoop) { Icon(Icons.Filled.Close, "Clear loop") }
                }
            }
            if (markers.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(markers, key = { it.id }) { m ->
                        // tap to jump there, long-press to rename, x to remove
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(
                                Modifier.combinedClickable(onClick = { onSeekMs(m.positionMs) }, onLongClick = { editingMarker = m }).padding(start = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${m.label}  ${formatClock(m.positionMs)}", style = MaterialTheme.typography.labelLarge)
                                IconButton(onClick = { onDeleteMarker(m) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Filled.Close, "Delete marker ${m.label}", Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
            MixControls(take, onChange = onMix)
        }
    }

    if (trimming && player?.loopStartMs != null && player.loopEndMs != null) {
        TrimDialog(
            startMs = player.loopStartMs, endMs = player.loopEndMs,
            onConfirm = { fadeIn, fadeOut -> trimming = false; onTrim(player.loopStartMs, player.loopEndMs, fadeIn, fadeOut) },
            onDismiss = { trimming = false },
        )
    }
    if (renaming) TextPromptDialog("Rename take", "Name", take.label, "Save", { onRename(it); renaming = false }, { renaming = false })
    if (noting) TextPromptDialog("Note for this take", "Note", take.note, "Save", { onNote(it); noting = false }, { noting = false }, allowEmpty = true, singleLine = false)
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this take?") },
            text = { Text("\"${take.label}\" and its audio file will be removed from this phone. A backup copy, if you made one, is not touched.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    if (markerDialog) {
        TextPromptDialog(
            "Name this spot", "Marker", "Mark ${markers.size + 1}", "Add",
            { onAddMarker(it); markerDialog = false }, { markerDialog = false },
        )
    }
    if (editingMarker != null) {
        val m = editingMarker!!
        TextPromptDialog("Rename marker", "Name", m.label, "Save", { onRenameMarker(m, it); editingMarker = null }, { editingMarker = null })
    }
}

// ---- lyrics and notes --------------------------------------------------------------------------------------

@Composable
private fun TextTab(value: TextFieldValue?, hint: String, onChange: (TextFieldValue) -> Unit) {
    if (value == null) return
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value, onValueChange = onChange, placeholder = { Text(hint) },
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
        val words = value.text.split(Regex("\\s+")).count { it.isNotBlank() }
        val lines = if (value.text.isBlank()) 0 else value.text.lines().count { it.isNotBlank() }
        Text("$words words · $lines lines", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The Tab tab: a button to start one, or the editor. */
@Composable
private fun TabTab(doc: TabDoc?, onChange: (TabDoc) -> Unit, onShareText: (String) -> Unit) {
    if (doc == null) {
        EmptyState(
            title = "No tab yet",
            message = "Write down a riff or a lead line as guitar tab. You can follow it while you record.",
            action = { Button(onClick = { onChange(TabDoc.blank()) }) { Text("Start a tab") } },
        )
    } else {
        TabEditor(doc = doc, onChange = onChange, onShareText = onShareText)
    }
}

// ---- small shared pieces -----------------------------------------------------------------------------------

@Composable
fun TextPromptDialog(
    title: String,
    label: String,
    initial: String,
    confirm: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    allowEmpty: Boolean = false,
    singleLine: Boolean = true,
) {
    // starts with the existing text selected, so renaming is just typing over it
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val canConfirm = allowEmpty || field.text.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = field, onValueChange = { field = it }, label = { Text(label) }, singleLine = singleLine,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Done else ImeAction.Default),
                keyboardActions = KeyboardActions(onDone = { if (canConfirm) onConfirm(field.text.trim()) }),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(field.text.trim()) }, enabled = canConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
