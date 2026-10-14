package com.naryzach.pocketstudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.naryzach.pocketstudio.ui.backup.BackupScreen
import com.naryzach.pocketstudio.ui.idea.IdeaScreen
import com.naryzach.pocketstudio.ui.library.LibraryScreen
import com.naryzach.pocketstudio.ui.record.RecordScreen
import com.naryzach.pocketstudio.ui.settings.SettingsScreen
import com.naryzach.pocketstudio.ui.tuner.TunerScreen

private const val LIBRARY = "library"
private const val IDEA = "idea/{id}"
private const val RECORD = "record?ideaId={ideaId}&auto={auto}"
private const val BACKUP = "backup"
private const val SETTINGS = "settings"
private const val TUNER = "tuner"

private fun recordRoute(ideaId: String?, auto: Boolean) = "record?ideaId=${ideaId.orEmpty()}&auto=$auto"

/** [quickRecordSignal] goes up each time the "Quick record" shortcut or the recording notification is tapped. */
@Composable
fun AppNav(quickRecordSignal: Int) {
    val nav = rememberNavController()

    LaunchedEffect(quickRecordSignal) {
        if (quickRecordSignal > 0) nav.navigate(recordRoute(null, auto = true)) { launchSingleTop = true }
    }

    NavHost(nav, startDestination = LIBRARY) {
        composable(LIBRARY) {
            LibraryScreen(
                onOpenIdea = { nav.navigate("idea/$it") },
                onRecord = { nav.navigate(recordRoute(null, auto = false)) { launchSingleTop = true } },
                onOpenBackup = { nav.navigate(BACKUP) },
                onOpenSettings = { nav.navigate(SETTINGS) },
                onOpenTuner = { nav.navigate(TUNER) },
            )
        }
        composable(IDEA, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            IdeaScreen(
                ideaId = id, onBack = { nav.popBackStack() },
                onRecord = { nav.navigate(recordRoute(it, auto = false)) { launchSingleTop = true } },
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
                    else nav.navigate("idea/${saved.ideaId}") { popUpTo(LIBRARY) }
                },
                onClose = { nav.popBackStack() },
                onTuner = { nav.navigate(TUNER) },
            )
        }
        composable(TUNER) { TunerScreen(onBack = { nav.popBackStack() }) }
        composable(BACKUP) { BackupScreen(onBack = { nav.popBackStack() }) }
        composable(SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }, onOpenBackup = { nav.navigate(BACKUP) }) }
    }
}
