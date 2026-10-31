@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.studio

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewTimeline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.data.Exported
import com.naryzach.pocketstudio.ui.components.Collapsible
import com.naryzach.pocketstudio.ui.components.EmptyState
import com.naryzach.pocketstudio.ui.containerViewModel
import com.naryzach.pocketstudio.ui.idea.IdeaViewModel
import com.naryzach.pocketstudio.data.NotationKind
import com.naryzach.pocketstudio.music.Chords
import com.naryzach.pocketstudio.music.NotationPlayback
import com.naryzach.pocketstudio.music.Score
import com.naryzach.pocketstudio.music.ScoreCodec
import com.naryzach.pocketstudio.music.TabCodec
import com.naryzach.pocketstudio.music.TabDoc
import com.naryzach.pocketstudio.ui.idea.LyricsPane
import com.naryzach.pocketstudio.ui.idea.MixCard
import com.naryzach.pocketstudio.ui.idea.MixSettings
import com.naryzach.pocketstudio.ui.idea.MusicTab
import com.naryzach.pocketstudio.ui.idea.TakeCard
import com.naryzach.pocketstudio.ui.idea.TakeMode
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio

/**
 * The place to mix and edit a session's recordings: levels, pan, reverb, trimming, practice speed and loops, bringing layers together
 * and sending the result out. The record screen stays just for capturing; none of this is repeated there.
 */
@Composable
fun StudioScreen(
    onBack: () -> Unit = {},
    onRecordLayer: (String) -> Unit,
    onOpenPiano: (String) -> Unit,
    onOpenLoops: (String) -> Unit = {},
    onOpenPads: (String) -> Unit = {},
    onEditNotes: (String) -> Unit = {},
) {
    val container = rememberContainer()
    val rowsFlow = remember { container.repo.rows("", false) }
    val rows by rowsFlow.collectAsStateWithLifecycle(initialValue = null)
    val chosen by container.studioIdea.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var picking by remember { mutableStateOf(false) }

    val list = rows.orEmpty()
    val current = chosen?.let { id -> list.firstOrNull { it.id == id } } ?: list.firstOrNull { it.takeCount > 0 } ?: list.firstOrNull()

    // the song builder (layers along a timeline) is another view of the same session
    var builder by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    val sideways = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                    Text(if (builder && current != null) (if (sideways) "Song builder · ${current.title}" else "Song builder") else "Studio", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    if (current != null) {
                        TextButton(onClick = { builder = !builder }) {
                            Icon(if (builder) Icons.Filled.Tune else Icons.Filled.ViewTimeline, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (builder) "Mixer" else "Song builder", maxLines = 1)
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (builder && current != null) {
            Column(Modifier.padding(padding).fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // sideways there is no height to spare: the title is in the bar above, and the picker is a rotation away
                if (LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE) {
                    SessionPicker(current.title, picking, onOpen = { picking = true }, onDismiss = { picking = false }, list = list.map { Triple(it.id, it.title, it.takeCount) }) { container.studioIdea.value = it }
                }
                SongBuilder(current.id, snackbar, Modifier.weight(1f))
            }
            return@Scaffold
        }
        Column(
            Modifier.padding(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (rows == null) return@Column
            if (current == null) {
                EmptyState(
                    "Nothing to mix yet", "Record something in a session first, then open Studio to mix and edit it.",
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
            } else {
                SessionPicker(current.title, picking, onOpen = { picking = true }, onDismiss = { picking = false }, list = list.map { Triple(it.id, it.title, it.takeCount) }) { container.studioIdea.value = it }
                SessionPanel(current.id, snackbar, onRecordLayer, onOpenPiano, onOpenLoops, onOpenPads, onEditNotes)
            }
            Collapsible("Metronome", summary = "Practice to a click", stateKey = "studio-metronome") { MetronomePanel() }
        }
    }
}

/** "Working on": the session being mixed or arranged, tap to pick another. */
@Composable
private fun SessionPicker(
    title: String, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit, list: List<Triple<String, String, Int>>, onPick: (String) -> Unit,
) {
    Box {
        Surface(
            Modifier.fillMaxWidth().clickable(onClick = onOpen), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Working on", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Filled.ArrowDropDown, "Choose another session")
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
            list.forEach { (id, name, count) ->
                DropdownMenuItem(
                    text = { Text("$name  ·  $count take${if (count == 1) "" else "s"}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = { onDismiss(); onPick(id) },
                )
            }
        }
    }
}

@Composable
private fun SessionPanel(ideaId: String, snackbar: SnackbarHostState, onRecordLayer: (String) -> Unit, onOpenPiano: (String) -> Unit, onOpenLoops: (String) -> Unit, onOpenPads: (String) -> Unit, onEditNotes: (String) -> Unit) {
    val vm = containerViewModel<IdeaViewModel>(key = "studio-$ideaId") { IdeaViewModel(it, ideaId) }
    val idea by vm.idea.collectAsStateWithLifecycle()
    val takes by vm.takes.collectAsStateWithLifecycle()
    val markers by vm.markers.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val mixUi by vm.mixUi.collectAsStateWithLifecycle()
    val notationChoice by vm.notationChoice.collectAsStateWithLifecycle()
    val notationVolume by vm.notationVolume.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var lyrics by remember(ideaId) { mutableStateOf<TextFieldValue?>(null) }
    var tabDoc by remember(ideaId) { mutableStateOf<TabDoc?>(null) }
    var score by remember(ideaId) { mutableStateOf<Score?>(null) }
    LaunchedEffect(idea != null, ideaId) {
        idea?.let {
            if (lyrics == null) lyrics = TextFieldValue(it.lyrics)
            if (tabDoc == null) tabDoc = TabCodec.decode(it.tabJson)
            if (score == null) score = ScoreCodec.decode(it.scoreJson)
        }
    }

    // which written music this session has, to offer playing along with
    val notations = remember(idea?.scoreJson, idea?.tabJson, score, tabDoc) {
        buildList {
            if ((score ?: ScoreCodec.decode(idea?.scoreJson.orEmpty()))?.isEmpty == false) add(NotationKind.SCORE)
            if ((tabDoc ?: TabCodec.decode(idea?.tabJson.orEmpty()))?.isEmpty == false) add(NotationKind.TAB)
        }
    }
    val chosenNotation = if (notationChoice in notations) notationChoice else NotationKind.OFF

    DisposableEffect(ideaId) { onDispose { vm.stopPlayback() } }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.consumeMessage() } }

    var pendingSave by remember { mutableStateOf<Exported?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val file = pendingSave
        pendingSave = null
        if (uri != null && file != null) vm.saveCopy(file, uri)
    }
    fun share(e: Exported) {
        try { context.startActivity(vm.shareIntent(e)) } catch (_: ActivityNotFoundException) { }
    }

    // on a narrow phone the three instrument buttons give up their icons so that "Add" keeps its name
    BoxWithConstraints {
        val narrow = maxWidth < 356.dp
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { onRecordLayer(ideaId) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.studio.record, contentColor = MaterialTheme.studio.onRecord),
            ) { Icon(Icons.Filled.Mic, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(if (takes.isEmpty()) "Record" else "Add", maxLines = 1) }
            @Composable
            fun tool(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
                OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = if (narrow) 10.dp else 12.dp)) {
                    if (!narrow) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
                    Text(label, maxLines = 1)
                }
            }
            tool(Icons.Filled.Piano, "Piano") { onOpenPiano(ideaId) }
            tool(Icons.Filled.GridView, "Pads") { onOpenPads(ideaId) }
            tool(Icons.Filled.Loop, "Loops") { onOpenLoops(ideaId) }
        }
    }
    busy?.let {
        Text(it, style = MaterialTheme.typography.labelMedium)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (takes.isEmpty() && notations.isEmpty()) {
        Text("This session has no recordings yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        MixCard(
            layers = takes.count { it.inMix },
            mix = MixSettings(idea?.reverb ?: 0, idea?.mixMaster ?: 100, idea?.mixBass ?: 0, idea?.mixTreble ?: 0),
            ui = mixUi, player = player, mixId = vm.mixPlayerId,
            notations = notations, notation = chosenNotation, notationVolume = notationVolume,
            onMix = { m -> vm.setReverb(m.reverb); vm.setMixTone(m.master, m.bass, m.treble) },
            onPlay = vm::playMix, onSeek = vm::seekMix, onSaveAsTake = vm::saveMixAsTake, onShare = { m4a -> vm.exportMix(m4a, ::share) },
            onSpeed = vm::setSpeed, onLoopPoint = vm::markLoopPoint, onToggleLoop = vm::toggleLoop, onClearLoop = vm::clearLoop,
            onNotation = vm::setNotation, onNotationVolume = vm::setNotationVolume,
        )
        takes.forEach { take ->
            TakeCard(
                take = take, markers = markers.filter { it.takeId == take.id }, player = if (player.takeId == take.id) player else null, mode = TakeMode.Full,
                onPlay = { vm.togglePlay(take) }, onSeek = { vm.seekFraction(take, it) }, onSeekMs = { vm.seekTo(take, it) },
                onRename = { vm.renameTake(take, it) }, onNote = { vm.setTakeNote(take, it) }, onDelete = { vm.deleteTake(take) },
                onShare = { m4a -> vm.exportTake(take, m4a, ::share) },
                onSaveCopy = { m4a -> vm.exportTake(take, m4a) { pendingSave = it; saveLauncher.launch(it.displayName) } },
                onAddMarker = { vm.addMarker(take, it) }, onDeleteMarker = vm::deleteMarker, onRenameMarker = vm::renameMarker,
                onMix = { v, p, m, o -> vm.setTakeMix(take, v, p, m, o) },
                onFx = { b, t, r -> vm.setTakeFx(take, b, t, r) },
                onEditNotes = if (take.notesJson.isNotBlank()) ({ onEditNotes(take.id) }) else null,
                speed = player.speed, onSpeed = vm::setSpeed, onLoopPoint = vm::markLoopPoint, onToggleLoop = vm::toggleLoop, onClearLoop = vm::clearLoop,
                onTrim = { s, e, fi, fo -> vm.trimTake(take, s, e, fi, fo) },
                onNeedLoop = { vm.tell("Mark a loop first: play the take, then use Mix options > Loop to set where it starts and ends. Then trim to it.") },
            )
        }
    }

    val lyricsLineCount = lyrics?.text?.lines()?.count { it.isNotBlank() } ?: 0
    Collapsible(
        "Lyrics",
        summary = if (lyricsLineCount == 0) "Write lyrics & chords" else "$lyricsLineCount line${if (lyricsLineCount == 1) "" else "s"}",
        stateKey = "studio-lyrics-$ideaId",
    ) {
        Box(Modifier.fillMaxWidth().height(340.dp)) {
            LyricsPane(
                value = lyrics,
                onChange = { lyrics = it; vm.onLyrics(it.text) },
                capo = idea?.capo ?: 0,
                onCapo = vm::setCapo,
                musicalKey = idea?.musicalKey.orEmpty(),
                onTranspose = { semitones ->
                    lyrics?.let { cur ->
                        val moved = TextFieldValue(Chords.transposeText(cur.text, semitones), cur.selection)
                        lyrics = moved
                        vm.onLyrics(moved.text)
                    }
                    val newKey = idea?.musicalKey?.let { Chords.transpose(it, semitones) }.orEmpty()
                    vm.setMeta(idea?.bpm ?: 0, newKey)
                },
                sessionChords = remember(idea?.chordSet) { idea?.chordSet.orEmpty().split(' ').filter { it.isNotBlank() } },
                onSessionChords = vm::setChordSet,
            )
        }
    }

    val musicSummary = when {
        notations.size == 2 -> "Tab & sheet music"
        NotationKind.TAB in notations -> "Guitar tab"
        NotationKind.SCORE in notations -> "Sheet music"
        else -> "Write tab or sheet music"
    }
    Collapsible(
        "Music",
        summary = musicSummary,
        stateKey = "studio-music-$ideaId",
    ) {
        Box(Modifier.fillMaxWidth().height(640.dp)) {
            MusicTab(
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
                compactPadding = true,
            )
        }
    }
}
