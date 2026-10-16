package com.naryzach.pocketstudio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.naryzach.pocketstudio.ui.AppNav
import com.naryzach.pocketstudio.ui.theme.PocketStudioTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var quickRecord by mutableIntStateOf(0)
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // only a fresh launch counts: a rotation or process restore re-delivers the same intent
        if (savedInstanceState == null) handle(intent)
        val container = (application as PocketApp).container
        // the playing notification needs the notification permission (Android 13 and up): ask once, the first time something plays
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.player.state.map { it.playing }.distinctUntilChanged().filter { it }.collect { offerNotifications() }
            }
        }
        setContent {
            val settings by container.settings.state.collectAsStateWithLifecycle()
            PocketStudioTheme(settings.theme) { AppNav(quickRecordSignal = quickRecord) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun offerNotifications() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("prompts", MODE_PRIVATE)
        if (prefs.getBoolean("asked_notifications", false)) return
        prefs.edit().putBoolean("asked_notifications", true).apply()
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == ACTION_QUICK_RECORD) quickRecord++
    }

    companion object {
        const val ACTION_QUICK_RECORD = "com.naryzach.pocketstudio.QUICK_RECORD"
    }
}
