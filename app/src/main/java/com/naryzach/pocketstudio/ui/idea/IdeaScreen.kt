@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.idea

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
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
import androidx.compose.material.icons.filled.GraphicEq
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
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.naryzach.pocketstudio.data.NotationKind
import com.naryzach.pocketstudio.music.NotationPlayback
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.music.Chords
import com.naryzach.pocketstudio.music.Score
import com.naryzach.pocketstudio.music.ScoreCodec
import com.naryzach.pocketstudio.music.TabCodec
import com.naryzach.pocketstudio.music.TabDoc
import com.naryzach.pocketstudio.music.TabPosition
import com.naryzach.pocketstudio.ui.components.Collapsible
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
fun IdeaScreen(ideaId: String, onBack: () -> Unit, onRecord: (String) -> Unit, onOpenStudio: (String) -> Unit) {
    val vm = containerViewModel<IdeaViewModel>(key = "idea-$ideaId") { IdeaViewModel(it, ideaId) }
    val idea by vm.idea.collectAsStateWithLifecycle()
    val takes by vm.takes.collectAsStateWithLifecycle()
    val markers by vm.markers.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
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
    var score by remember { mutableStateOf<Score?>(null) }
    LaunchedEffect(idea != null) {
        idea?.let {
            if (title == null) title = it.title
            if (lyrics == null) lyrics = TextFieldValue(it.lyrics)
            if (notes == null) notes = TextFieldValue(it.notes)
            if (bpmText == null) bpmText = if (it.bpm > 0) it.bpm.toString() else ""
            if (keyText == null) keyText = it.musicalKey
            if (tabDoc == null) tabDoc = TabCodec.decode(it.tabJson)
            if (score == null) score = ScoreCodec.decode(it.scoreJson)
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
            // tempo, key and tags are not needed often: a small line up here when they're filled in, the fields themselves at the bottom
            val info = listOfNotNull(
                bpmText?.toIntOrNull()?.takeIf { it > 0 }?.let { "$it BPM" },
                keyText?.takeIf { it.isNotBlank() },
                tags.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" },
            ).joinToString("  ·  ")
            if (info.isNotEmpty()) {
                Text(
                    info, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp),
                )
            }
            TabRow(selectedTabIndex = tab) {
                listOf("Takes", "Lyrics", "Music", "Notes").forEachIndexed { i, label ->
                    // the content form of Tab has no side padding, so "Takes (12)" stays on one line even on a narrow phone
                    Tab(selected = tab == i, onClick = { tab = i }, modifier = Modifier.height(48.dp)) {
                        Text(
                            if (i == 0 && takes.isNotEmpty()) "Takes (${takes.size})" else label,
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (tab == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> TakesTab(
                        takes = takes, player = player,
                        onRecord = { onRecord(ideaId) },
                        onImport = { importer.launch(arrayOf("audio/*")) },
                        onOpenStudio = { onOpenStudio(ideaId) },
                        onPlay = vm::togglePlay, onSeek = vm::seekFraction,
                        onRename = vm::renameTake, onNote = vm::setTakeNote, onDelete = vm::deleteTake,
                        onShare = { take, m4a -> vm.exportTake(take, m4a, ::share) },
                        onSaveCopy = { take, m4a -> vm.exportTake(take, m4a) { pendingSave = it; saveLauncher.launch(it.displayName) } },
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
                        sessionChords = remember(idea?.chordSet) { idea?.chordSet.orEmpty().split(' ').filter { it.isNotBlank() } },
                        onSessionChords = vm::setChordSet,
                    )
                    2 -> MusicTab(
                        tabDoc = tabDoc,
                        onTab = { tabDoc = it; vm.onTab(TabCodec.encode(it)) },
                        onShareTabText = { text ->
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                            try { context.startActivity(Intent.createChooser(send, "Share tab")) } catch (_: ActivityNotFoundException) { }
                        },
                        score = score,
                        onScore = { score = it; vm.onScore(ScoreCodec.encode(it)) },
                        onShareScore = { perLine, pdf -> score?.let { vm.exportScore(it, perLine, pdf, ::share) } },
                        playing = { kind -> player.playing && player.takeId == vm.notationPlayerId(kind) },
                        onPlay = vm::playNotation,
                        playhead = score?.let { s ->
                            if (player.takeId == vm.notationPlayerId(NotationKind.SCORE) && (player.playing || player.positionMs > 0)) NotationPlayback.scorePosition(s, vm.tempo(), player.positionMs) else null
                        },
                        tabPlayhead = tabDoc?.let { d ->
                            if (player.takeId == vm.notationPlayerId(NotationKind.TAB) && (player.playing || player.positionMs > 0)) NotationPlayback.tabPosition(d, vm.tempo(), player.positionMs) else null
                        },
                    )
                    else -> TextTab(
                        value = notes, hint = "Gear settings, ideas to try, who to send it to...",
                        onChange = { notes = it; vm.onNotes(it.text) },
                    )
                }
            }
            // out of the way while the keyboard is up, so the lyrics or notes being typed keep the room (unless it's these fields being typed in)
            var detailsFocused by remember { mutableStateOf(false) }
            if (!WindowInsets.isImeVisible || detailsFocused) {
                Collapsible(
                    "Details", Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    summary = info.ifEmpty { "BPM, key, tags" }, stateKey = "details-$ideaId",
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = bpmText ?: "", onValueChange = { v -> bpmText = v.filter(Char::isDigit).take(3); vm.setMeta(bpmText?.toIntOrNull() ?: 0, keyText ?: "") },
                            label = { Text("BPM") }, singleLine = true, modifier = Modifier.weight(1f).onFocusChanged { detailsFocused = it.isFocused },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        OutlinedTextField(
                            value = keyText ?: "", onValueChange = { v -> keyText = v.take(8); vm.setMeta(bpmText?.toIntOrNull() ?: 0, keyText ?: "") },
                            label = { Text("Key") }, singleLine = true, modifier = Modifier.weight(1f).onFocusChanged { detailsFocused = it.isFocused },
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { tag ->
                            InputChip(
                                selected = false, onClick = { vm.removeTag(tag) }, label = { Text("#$tag") },
                                trailingIcon = { Icon(Icons.Filled.Close, "Remove tag $tag", Modifier.width(16.dp)) },
                            )
                        }
                        AssistChip(onClick = { addingTag = true }, label = { Text("Tag") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.width(18.dp)) })
                    }
                }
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

/** The session's recordings: play, name, share. Mixing, looping and trimming live in the Studio tab. */
@Composable
private fun TakesTab(
    takes: List<TakeEntity>,
    player: PlayerState,
    onRecord: () -> Unit,
    onImport: () -> Unit,
    onOpenStudio: () -> Unit,
    onPlay: (TakeEntity) -> Unit,
    onSeek: (TakeEntity, Float) -> Unit,
    onRename: (TakeEntity, String) -> Unit,
    onNote: (TakeEntity, String) -> Unit,
    onDelete: (TakeEntity) -> Unit,
    onShare: (TakeEntity, Boolean) -> Unit,
    onSaveCopy: (TakeEntity, Boolean) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRecord, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.studio.record, contentColor = MaterialTheme.studio.onRecord),
                ) { Icon(Icons.Filled.Mic, null); Spacer(Modifier.width(8.dp)); Text(if (takes.isEmpty()) "Record" else "New take", maxLines = 1) }
                OutlinedButton(onClick = onImport) { Icon(Icons.Filled.Upload, null); Spacer(Modifier.width(6.dp)); Text("Import") }
                OutlinedButton(onClick = onOpenStudio) { Icon(Icons.Filled.GraphicEq, null); Spacer(Modifier.width(6.dp)); Text("Studio") }
            }
        }
        if (takes.isEmpty()) {
            item { Text("No recordings yet. Record one, or import a voice memo or demo you already have.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(takes, key = { it.id }) { take ->
            TakeCard(
                take = take, markers = emptyList(), player = if (player.takeId == take.id) player else null, mode = TakeMode.Basic,
                onPlay = { onPlay(take) }, onSeek = { onSeek(take, it) }, onSeekMs = {},
                onRename = { onRename(take, it) }, onNote = { onNote(take, it) }, onDelete = { onDelete(take) },
                onShare = { onShare(take, it) }, onSaveCopy = { onSaveCopy(take, it) },
            )
        }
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
private fun TabTab(
    doc: TabDoc?,
    onChange: (TabDoc) -> Unit,
    onShareText: (String) -> Unit,
    playhead: TabPosition? = null,
    compactPadding: Boolean = false,
) {
    if (doc == null) {
        EmptyState(
            title = "No tab yet",
            message = "Write down a riff or a lead line as guitar tab. You can follow it while you record.",
            action = { Button(onClick = { onChange(TabDoc.blank()) }) { Text("Start a tab") } },
        )
    } else {
        TabEditor(doc = doc, onChange = onChange, onShareText = onShareText, playhead = playhead, compactPadding = compactPadding)
    }
}

/** The Music tab: guitar tab or piano sheet music, whichever has something in it (guitar when both are empty). */
@Composable
internal fun MusicTab(
    tabDoc: TabDoc?,
    onTab: (TabDoc) -> Unit,
    onShareTabText: (String) -> Unit,
    score: Score?,
    onScore: (Score) -> Unit,
    onShareScore: (Int, Boolean) -> Unit,
    playing: (NotationKind) -> Boolean,
    onPlay: (NotationKind) -> Unit,
    playhead: Pair<Int, Int>?,
    tabPlayhead: TabPosition?,
    compactPadding: Boolean = false,
) {
    var chosen by rememberSaveable { mutableStateOf(-1) }
    val automatic = if (tabDoc != null && !tabDoc.isEmpty) 0 else if (score != null && !score.isEmpty) 1 else 0
    val shown = if (chosen == -1) automatic else chosen
    val hPad = if (compactPadding) 0.dp else 16.dp
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = hPad, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = shown == 0, onClick = { chosen = 0 }, label = { Text("Guitar tab") })
            FilterChip(selected = shown == 1, onClick = { chosen = 1 }, label = { Text("Piano") })
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            // hear what is written, in the corner
            val kind = if (shown == 0) NotationKind.TAB else NotationKind.SCORE
            val written = if (shown == 0) tabDoc?.isEmpty == false else score?.isEmpty == false
            if (written) {
                val on = playing(kind)
                FilledTonalIconButton(onClick = { onPlay(kind) }, modifier = Modifier.size(40.dp)) {
                    Icon(if (on) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (on) "Pause" else if (shown == 0) "Play the tab" else "Play the sheet music")
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (shown == 0) {
                TabTab(doc = tabDoc, onChange = onTab, onShareText = onShareTabText, playhead = tabPlayhead, compactPadding = compactPadding)
            } else if (score == null) {
                EmptyState(
                    title = "No sheet music yet",
                    message = "Write the right and left hand on a grand staff, and share it as a picture or a PDF.",
                    action = { Button(onClick = { onScore(Score.blank()) }) { Text("Start a score") } },
                )
            } else {
                ScoreEditor(score = score, onChange = onScore, onShare = onShareScore, modifier = Modifier.fillMaxSize(), playhead = playhead, compactPadding = compactPadding)
            }
        }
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
