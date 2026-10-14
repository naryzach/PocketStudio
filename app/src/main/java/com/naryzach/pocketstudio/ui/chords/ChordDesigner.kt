@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.chords

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naryzach.pocketstudio.music.ChordShape
import com.naryzach.pocketstudio.music.ChordTheory
import com.naryzach.pocketstudio.music.Tunings
import kotlin.math.roundToInt

private const val FRETS_SHOWN = 5
private const val TOP_FRET = 15

/** Design a fingering: tap the neck to put a finger down or lift it, tap above a string to mute or open it, move the neck window up and down. */
@Composable
fun ChordDesigner(target: DesignTarget, onSave: (String, ChordShape) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val frets = remember { mutableStateListOf<Int>().also { l -> l.addAll(target.shape?.frets?.toList() ?: List(6) { -1 }) } }
    var window by remember { mutableIntStateOf(target.shape?.baseFret ?: 1) }
    var name by remember { mutableStateOf(target.name) }
    val array = frets.toIntArray()
    val guess = remember(array.toList()) { ChordTheory.identify(array) }
    val played = frets.count { it >= 0 }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(if (target.customId != null) "Edit chord" else "Design a chord", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(24) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(guess ?: "e.g. Am7") },
            )
            if (guess != null && guess != name) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("This sounds like", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(start = 8.dp)) { AssistChip(onClick = { name = guess }, label = { Text(guess) }) }
                }
            }
            Fretboard(
                frets = array, window = window,
                onHeader = { s -> frets[s] = if (frets[s] == -1) 0 else -1 },
                onCell = { s, fret -> frets[s] = if (frets[s] == fret) 0 else fret },
            )
            // move the whole shape along the neck: the window and every pressed string go together
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Neck position", style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = {
                    val pressed = frets.filter { it > 0 }
                    if (window > 1 && pressed.all { it > 1 }) { window--; for (i in frets.indices) if (frets[i] > 0) frets[i] = frets[i] - 1 }
                }) { Icon(Icons.Filled.Remove, "Move the shape down the neck") }
                Text(if (window == 1) "nut" else "fret $window", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 4.dp))
                IconButton(onClick = {
                    val pressed = frets.filter { it > 0 }
                    if (window + FRETS_SHOWN - 1 < TOP_FRET && pressed.all { it < TOP_FRET }) { window++; for (i in frets.indices) if (frets[i] > 0) frets[i] = frets[i] + 1 }
                }) { Icon(Icons.Filled.Add, "Move the shape up the neck") }
            }
            Text(
                "Tap a fret to press a string, tap it again to lift it. Tap above a string to switch between open and muted.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(enabled = name.isNotBlank() && played >= 2, onClick = { onSave(name.trim(), ChordShape.of(array)) }) { Text("Save") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete") }
            }
        }
    }
}

/**
 * A fretboard to draw on. [frets] are absolute (-1 muted, 0 open); five fret rows are shown starting at [window]. Strings run left (low E) to
 * right (high e), with the note each one plays written underneath.
 */
@Composable
private fun Fretboard(frets: IntArray, window: Int, onHeader: (Int) -> Unit, onCell: (Int, Int) -> Unit) {
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val dot = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    Canvas(
        Modifier.fillMaxWidth().height(300.dp).pointerInput(window) {
            detectTapGestures { p ->
                val left = size.width * 0.14f
                val right = size.width * 0.94f
                val top = 44.dp.toPx()
                val bottom = size.height - 40.dp.toPx()
                val gap = (right - left) / 5f
                val s = ((p.x - left) / gap).roundToInt().coerceIn(0, 5)
                if (p.y < top) onHeader(s)
                else if (p.y <= bottom) {
                    val row = ((p.y - top) / ((bottom - top) / FRETS_SHOWN)).toInt().coerceIn(0, FRETS_SHOWN - 1)
                    onCell(s, window + row)
                }
            }
        },
    ) {
        val left = size.width * 0.14f
        val right = size.width * 0.94f
        val top = 44.dp.toPx()
        val bottom = size.height - 40.dp.toPx()
        val gap = (right - left) / 5f
        val fretGap = (bottom - top) / FRETS_SHOWN
        for (f in 0..FRETS_SHOWN) drawLine(if (f == 0 && window == 1) ink else line, Offset(left, top + f * fretGap), Offset(right, top + f * fretGap), if (f == 0 && window == 1) 5.dp.toPx() else 1.5.dp.toPx())
        for (s in 0..5) drawLine(line, Offset(left + s * gap, top), Offset(left + s * gap, bottom), (1 + (5 - s) * 0.12f).dp.toPx())
        // fret numbers down the left side
        for (r in 0 until FRETS_SHOWN) {
            val t = measurer.measure("${window + r}", TextStyle(fontSize = 12.sp, color = line))
            drawText(t, topLeft = Offset(left - 12.dp.toPx() - t.size.width, top + (r + 0.5f) * fretGap - t.size.height / 2f))
        }
        for (s in 0..5) {
            val x = left + s * gap
            val f = frets.getOrElse(s) { -1 }
            val markerY = top - 18.dp.toPx()
            when {
                f == -1 -> {
                    val m = 6.dp.toPx()
                    drawLine(ink, Offset(x - m, markerY - m), Offset(x + m, markerY + m), 2.2.dp.toPx())
                    drawLine(ink, Offset(x - m, markerY + m), Offset(x + m, markerY - m), 2.2.dp.toPx())
                }
                f == 0 -> drawCircle(ink, 7.dp.toPx(), Offset(x, markerY), style = Stroke(2.2.dp.toPx()))
                f in window until window + FRETS_SHOWN -> drawCircle(dot, minOf(15.dp.toPx(), gap * 0.4f), Offset(x, top + (f - window + 0.5f) * fretGap))
            }
            // the note this string makes
            val label = if (f < 0) "" else Tunings.noteName(ChordTheory.STANDARD_MIDI[s] + f)
            if (label.isNotEmpty()) {
                val t = measurer.measure(label, TextStyle(fontSize = 15.sp, color = ink))
                drawText(t, topLeft = Offset(x - t.size.width / 2f, bottom + 10.dp.toPx()))
            }
        }
    }
}
