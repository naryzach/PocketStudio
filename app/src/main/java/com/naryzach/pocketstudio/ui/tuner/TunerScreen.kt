@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.tuner

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.Notes
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.ui.components.Notice
import com.naryzach.pocketstudio.ui.rememberContainer
import com.naryzach.pocketstudio.ui.theme.studio
import kotlin.math.abs

@Composable
fun TunerScreen(onBack: () -> Unit) {
    val container = rememberContainer()
    val tuner = container.tuner
    val reading by tuner.reading.collectAsStateWithLifecycle()
    val session by container.recording.session.collectAsStateWithLifecycle()
    val recording = session.phase != RecPhase.IDLE
    var error by remember { mutableStateOf<String?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        error = if (granted) tuner.start() else "Microphone permission is needed to tune."
    }
    // listen only while this screen is up, and never while a recording owns the microphone
    DisposableEffect(recording) {
        if (!recording) {
            if (tuner.hasPermission()) error = tuner.start() else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
        onDispose { tuner.stop() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Tuner") },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (recording) Notice("A recording is in progress. Finish it before tuning.")
            error?.let { Notice(it) }

            val r = reading
            val tuned = r?.inTune == true
            Text(
                r?.name ?: "-", fontSize = 110.sp, fontWeight = FontWeight.Light,
                color = if (tuned) MaterialTheme.studio.good else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                when {
                    r == null -> "Play a string"
                    tuned -> "In tune"
                    r.cents > 0 -> "A little sharp. Tune down."
                    else -> "A little flat. Tune up."
                },
                style = MaterialTheme.typography.titleMedium, color = if (tuned) MaterialTheme.studio.good else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CentsMeter(cents = r?.cents, active = r != null)
            Text(
                if (r == null) " " else "%.1f Hz  ·  %s  ·  %+.0f cents".format(r.frequency, r.label, r.cents),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // the six strings
            val nearest = r?.let { Notes.nearestString(it.frequency) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Notes.STANDARD.forEach { s ->
                    val on = nearest == s
                    Column(
                        Modifier.weight(1f).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp)).padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(s.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("%.0f".format(s.frequency), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(
                "Standard tuning, low to high: E A D G B e. Works for any instrument; the note name is shown whatever you play.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
    }
}

/** A needle on a -50..+50 cent scale: centered is in tune. */
@Composable
private fun CentsMeter(cents: Float?, active: Boolean) {
    val shown by animateFloatAsState(targetValue = (cents ?: 0f).coerceIn(-50f, 50f), label = "needle")
    val good = MaterialTheme.studio.good
    val warn = MaterialTheme.studio.record
    val track = MaterialTheme.colorScheme.surfaceVariant
    val tick = MaterialTheme.colorScheme.outline
    Box(Modifier.fillMaxWidth().height(72.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2
            drawRoundRect(track, Offset(0f, cy - 6.dp.toPx()), Size(size.width, 12.dp.toPx()), CornerRadius(6.dp.toPx()))
            // the "in tune" zone
            drawRoundRect(good.copy(alpha = 0.35f), Offset(size.width * 0.45f, cy - 6.dp.toPx()), Size(size.width * 0.10f, 12.dp.toPx()), CornerRadius(6.dp.toPx()))
            for (c in -50..50 step 10) {
                val x = size.width * (c + 50) / 100f
                drawLine(tick, Offset(x, cy + 12.dp.toPx()), Offset(x, cy + (if (c == 0) 24 else 18).dp.toPx()), if (c == 0) 2.dp.toPx() else 1.dp.toPx())
            }
            if (active) {
                val x = size.width * (shown + 50) / 100f
                drawLine(if (abs(shown) <= 5f) good else warn, Offset(x, cy - 26.dp.toPx()), Offset(x, cy + 26.dp.toPx()), 5.dp.toPx())
            }
        }
    }
}
