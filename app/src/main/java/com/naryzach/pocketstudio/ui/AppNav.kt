package com.naryzach.pocketstudio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.ui.backup.BackupScreen
import com.naryzach.pocketstudio.ui.chords.ChordsScreen
import com.naryzach.pocketstudio.ui.chords.TheoryScreen
import com.naryzach.pocketstudio.ui.idea.IdeaScreen
import com.naryzach.pocketstudio.ui.library.LibraryScreen
import com.naryzach.pocketstudio.ui.library.TrashScreen
import com.naryzach.pocketstudio.ui.midi.MidiEditorScreen
import com.naryzach.pocketstudio.ui.loops.LoopsScreen
import com.naryzach.pocketstudio.ui.pads.PadsScreen
import com.naryzach.pocketstudio.ui.piano.PianoScreen
import com.naryzach.pocketstudio.ui.record.RecordScreen
import com.naryzach.pocketstudio.ui.settings.SettingsScreen
import com.naryzach.pocketstudio.ui.studio.StudioScreen
import com.naryzach.pocketstudio.ui.tuner.TunerScreen

private const val IDEA = "idea/{id}"
private const val STUDIO = "studio"
private const val RECORD = "record?ideaId={ideaId}&auto={auto}"
private const val BACKUP = "backup"
private const val SETTINGS = "settings"
private const val TRASH = "trash"

private fun recordRoute(ideaId: String?, auto: Boolean) = "record?ideaId=${ideaId.orEmpty()}&auto=$auto"

private fun NavHostController.goTo(dest: Dest) {
    navigate(dest.route) {
        popUpTo(Dest.SESSIONS.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** [quickRecordSignal] goes up each time the "Quick record" shortcut or the recording notification is tapped. */
@Composable
fun AppNav(quickRecordSignal: Int) {
    val nav = rememberNavController()
    val container = rememberContainer()
    val session by container.recording.session.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val here = Dest.entries.firstOrNull { it.route == entry?.destination?.route }

    LaunchedEffect(quickRecordSignal) {
        if (quickRecordSignal > 0) nav.navigate(recordRoute(null, auto = true)) { launchSingleTop = true }
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        bottomBar = { if (here != null) StudioBottomBar(current = here, onGo = { if (it != here) nav.goTo(it) }) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { pad ->
        NavHost(nav, startDestination = Dest.SESSIONS.route, modifier = Modifier.padding(pad).consumeWindowInsets(pad).padding(bottom = if (here != null) RecordOverhang - 10.dp else 0.dp)) {
            composable(Dest.SESSIONS.route) {
                LibraryScreen(
                    onOpenIdea = { nav.navigate("idea/$it") },
                    onOpenRecording = { nav.navigate(recordRoute(null, auto = false)) { launchSingleTop = true } },
                    onOpenSettings = { nav.navigate(SETTINGS) },
                )
            }
            composable(Dest.TUNER.route) { TunerScreen() }
            composable(Dest.CHORDS.route) { ChordsScreen() }
            composable(Dest.THEORY.route) {
                TheoryScreen(
                    onShowChord = { chord ->
                        container.requestedChord.value = chord
                        nav.goTo(Dest.CHORDS)
                    },
                    onOpenIdea = { nav.navigate("idea/$it") },
                )
            }
            composable(STUDIO) {
                StudioScreen(
                    onBack = { nav.popBackStack() },
                    onRecordLayer = { nav.navigate(recordRoute(it, auto = false)) { launchSingleTop = true } },
                    onOpenPiano = { nav.navigate("piano/$it") },
                    onOpenLoops = { nav.navigate("loops/$it") },
                    onOpenPads = { nav.navigate("pads/$it") },
                    onEditNotes = { nav.navigate("midi/$it") },
                )
            }
            composable(IDEA, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("id") ?: return@composable
                LaunchedEffect(id) { container.studioIdea.value = id }
                IdeaScreen(
                    ideaId = id, onBack = { nav.popBackStack() },
                    onRecord = { nav.navigate(recordRoute(it, auto = false)) { launchSingleTop = true } },
                    onOpenStudio = { container.studioIdea.value = it; nav.navigate(STUDIO) { launchSingleTop = true } },
                )
            }
            composable(
                RECORD,
                arguments = listOf(
                    navArgument("ideaId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("auto") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val ideaId = entry.arguments?.getString("ideaId")?.ifEmpty { null }
                val auto = entry.arguments?.getBoolean("auto") ?: false
                RecordScreen(
                    ideaId = ideaId, autoStart = auto,
                    onSaved = { saved ->
                        if (ideaId != null) nav.popBackStack()
                        else nav.navigate("idea/${saved.ideaId}") { popUpTo(Dest.SESSIONS.route) }
                    },
                    onClose = { nav.popBackStack() },
                    onImported = { imported ->
                        if (ideaId != null) nav.popBackStack()
                        else nav.navigate("idea/$imported") { popUpTo(Dest.SESSIONS.route) }
                    },
                )
            }
            composable("piano/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("id") ?: return@composable
                PianoScreen(ideaId = id, onBack = { nav.popBackStack() })
            }
            composable("loops/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("id") ?: return@composable
                LoopsScreen(ideaId = id, onBack = { nav.popBackStack() })
            }
            composable("pads/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("id") ?: return@composable
                PadsScreen(ideaId = id, onBack = { nav.popBackStack() })
            }
            composable("midi/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("id") ?: return@composable
                MidiEditorScreen(takeId = id, onBack = { nav.popBackStack() })
            }
            composable(BACKUP) { BackupScreen(onBack = { nav.popBackStack() }) }
            composable(TRASH) { TrashScreen(onBack = { nav.popBackStack() }) }
            composable(SETTINGS) {
                SettingsScreen(onBack = { nav.popBackStack() }, onOpenBackup = { nav.navigate(BACKUP) }, onOpenTrash = { nav.navigate(TRASH) })
            }
        }
    }
    if (here != null) {
        RecordButton(
            recording = session.phase != RecPhase.IDLE,
            onClick = { nav.navigate(recordRoute(null, auto = false)) { launchSingleTop = true } },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    }
}
