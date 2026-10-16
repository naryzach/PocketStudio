@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.studio

import android.content.ActivityNotFoundException
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewTimeline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import com.naryzach.pocketstudio.music.ScoreCodec
import com.naryzach.pocketstudio.music.TabCodec
import com.naryzach.pocketstudio.ui.idea.MixCard
import com.naryzach.pocketstudio.ui.idea.MixSettings
import com.naryzach.pocketstudio.ui.idea.TakeCard
import com.naryzach.pocketstudio.ui.idea.TakeMode
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio

/**
 * The place to mix and edit a session's recordings: levels, pan, reverb, trimming, practice speed and loops, bringing layers together
 * and sending the result out. The record screen stays just for capturing; none of this is repeated there.
 */
@Composable
fun StudioScreen(onRecordLayer: (String) -> Unit, onOpenSession: (String) -> Unit, onOpenPiano: (String) -> Unit, onEditNotes: (String) -> Unit = {}) {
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
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (rows == null) return@Column
            if (current == null) {
                EmptyState(
                    "Nothing to mix yet", "Record something with the red circle, then come back here to mix and edit it.",
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
            } else {
                SessionPicker(current.title, picking, onOpen = { picking = true }, onDismiss = { picking = false }, list = list.map { Triple(it.id, it.title, it.takeCount) }) { container.studioIdea.value = it }
                SessionPanel(current.id, snackbar, onRecordLayer, onOpenSession, onOpenPiano, onEditNotes)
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
private fun SessionPanel(ideaId: String, snackbar: SnackbarHostState, onRecordLayer: (String) -> Unit, onOpenSession: (String) -> Unit, onOpenPiano: (String) -> Unit, onEditNotes: (String) -> Unit) {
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
    // which written music this session has, to offer playing along with
    val notations = remember(idea?.scoreJson, idea?.tabJson) {
        buildList {
            if (ScoreCodec.decode(idea?.scoreJson.orEmpty())?.isEmpty == false) add(NotationKind.SCORE)
            if (TabCodec.decode(idea?.tabJson.orEmpty())?.isEmpty == false) add(NotationKind.TAB)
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

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { onRecordLayer(ideaId) }, modifier = Modifier.weight(1f),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.studio.record, contentColor = MaterialTheme.studio.onRecord),
        ) { Icon(Icons.Filled.Mic, null); Spacer(Modifier.width(8.dp)); Text(if (takes.isEmpty()) "Record" else "Add", maxLines = 1) }
        OutlinedButton(onClick = { onOpenPiano(ideaId) }, contentPadding = PaddingValues(horizontal = 14.dp)) {
            Icon(Icons.Filled.Piano, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Piano", maxLines = 1)
        }
        OutlinedButton(onClick = { onOpenSession(ideaId) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Session", maxLines = 1) }
    }
    busy?.let {
        Text(it, style = MaterialTheme.typography.labelMedium)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (takes.isEmpty() && notations.isEmpty()) {
        Text("This session has no recordings yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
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
