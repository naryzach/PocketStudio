package com.naryzach.pocketstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.naryzach.pocketstudio.ui.theme.studio

/** The four places the bar leads to, two each side of the record circle. */
enum class Dest(val route: String, val label: String, val icon: ImageVector) {
    SESSIONS("library", "Sessions", Icons.Filled.LibraryMusic),
    TUNER("tuner", "Tuner", Icons.Filled.Tune),
    CHORDS("chords", "Chords", Icons.Filled.MusicNote),
    STUDIO("studio", "Studio", Icons.Filled.GraphicEq),
}

/** How far the record circle rises above the bar, so the screens know how much room to leave at the bottom. */
val RecordOverhang = 26.dp

private val BarHeight = 68.dp
private val CircleSize = 64.dp

/**
 * Sessions, Tuner, a gap, Chords, Studio. The gap is for [RecordButton], which is drawn on top of the screen (not inside this bar) so that
 * the whole circle, including the part above the bar, can be tapped.
 */
@Composable
fun StudioBottomBar(current: Dest?, onGo: (Dest) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().height(BarHeight - 1.dp), verticalAlignment = Alignment.CenterVertically) {
                BarItem(Dest.SESSIONS, current, onGo, Modifier.weight(1f))
                BarItem(Dest.TUNER, current, onGo, Modifier.weight(1f))
                Spacer(Modifier.width(CircleSize + 20.dp))
                BarItem(Dest.CHORDS, current, onGo, Modifier.weight(1f))
                BarItem(Dest.STUDIO, current, onGo, Modifier.weight(1f))
            }
        }
    }
}

/**
 * The big red circle that sits half above the bar. While a recording is running it shows a stop square and takes you back to
 * the recording. Place it at the bottom center of the screen, over the bar.
 */
@Composable
fun RecordButton(recording: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val red = MaterialTheme.studio.record
    val ring = MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier.navigationBarsPadding().padding(bottom = 14.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (recording) "Recording in progress. Go back to it" else "Record" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(CircleSize)
                .drawBehind {
                    // a soft shadow so the circle lifts off the bar
                    val r = size.width * 0.78f
                    val c = Offset(size.width / 2f, size.height / 2f + 5.dp.toPx())
                    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent), center = c, radius = r), radius = r, center = c)
                }
                .background(ring, CircleShape).padding(5.dp)
                .clip(CircleShape).background(red),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (recording) Icons.Filled.Stop else Icons.Filled.Mic, null, tint = MaterialTheme.studio.onRecord, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(
            if (recording) "Recording" else "Record", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (recording) red else MaterialTheme.colorScheme.onSurface, maxLines = 1,
        )
    }
}

@Composable
private fun BarItem(dest: Dest, current: Dest?, onGo: (Dest) -> Unit, modifier: Modifier) {
    val selected = dest == current
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.fillMaxHeight().clickable(role = Role.Tab) { onGo(dest) },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.height(28.dp).fillMaxWidth(0.62f).clip(CircleShape).background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Icon(dest.icon, null, tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else tint, modifier = Modifier.size(22.dp)) }
        Text(dest.label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}
