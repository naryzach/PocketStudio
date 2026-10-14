package com.naryzach.pocketstudio

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.ui.AppNav
import com.naryzach.pocketstudio.ui.theme.PocketStudioTheme

class MainActivity : ComponentActivity() {
    private var quickRecord by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // only a fresh launch counts: a rotation or process restore re-delivers the same intent
        if (savedInstanceState == null) handle(intent)
        val container = (application as PocketApp).container
        setContent {
            val settings by container.settings.state.collectAsStateWithLifecycle()
            PocketStudioTheme(settings.theme) { AppNav(quickRecordSignal = quickRecord) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == ACTION_QUICK_RECORD) quickRecord++
    }

    companion object {
        const val ACTION_QUICK_RECORD = "com.naryzach.pocketstudio.QUICK_RECORD"
    }
}
