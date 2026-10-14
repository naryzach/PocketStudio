@file:OptIn(ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.idea

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naryzach.pocketstudio.music.ChordShape
import com.naryzach.pocketstudio.music.ChordShapes
import com.naryzach.pocketstudio.music.Chords
import com.naryzach.pocketstudio.music.LyricLine

/**
 * Lyrics with the chords written above the words they fall on. With a [capo], the chords shown are the shapes to play with the capo on
 * (the music still sounds as written). Tapping a chord calls [onChordClick] with the shape shown.
 */
@Composable
fun ChordLyricsView(
    lyrics: String,
    capo: Int,
    modifier: Modifier = Modifier,
    textSize: Float = 1f,
    onChordClick: ((String) -> Unit)? = null,
) {
    val lines = remember(lyrics) { Chords.parseLyrics(lyrics) }
    val chordColor = MaterialTheme.colorScheme.primary
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (line in lines) {
            when (line) {
                LyricLine.Blank -> Spacer(Modifier.height(10.dp))
                is LyricLine.Heading -> Text(
                    line.name.uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                )
                is LyricLine.Words -> if (!line.hasChords) {
                    Text(line.segments.joinToString("") { it.text }, fontSize = (18 * textSize).sp, lineHeight = (26 * textSize).sp)
                } else {
                    FlowRow(verticalArrangement = Arrangement.Top) {
                        for (seg in line.segments) {
                            val shown = seg.chord?.let { Chords.shapeWithCapo(it, capo) }
                            Column {
                                Text(
                                    shown ?: " ", color = chordColor, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                                    fontSize = (16 * textSize).sp,
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .then(if (shown != null && onChordClick != null) Modifier.clickable { onChordClick(shown) } else Modifier),
                                )
                                Text(seg.text.ifEmpty { " " }, fontSize = (18 * textSize).sp, lineHeight = (24 * textSize).sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Fretboard picture of one chord shape: strings run left (low E) to right (high e), the first five frets from [ChordShape.baseFret]. */
@Composable
fun ChordDiagram(shape: ChordShape, modifier: Modifier = Modifier.size(width = 150.dp, height = 180.dp)) {
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val dot = MaterialTheme.colorScheme.primary
    val label = MaterialTheme.colorScheme.onSurface
    Canvas(modifier) {
        val left = size.width * 0.16f
        val right = size.width * 0.92f
        val top = size.height * 0.2f
        val bottom = size.height * 0.96f
        val stringGap = (right - left) / 5f
        val fretGap = (bottom - top) / 5f
        // strings and frets
        for (s in 0..5) drawLine(line, Offset(left + s * stringGap, top), Offset(left + s * stringGap, bottom), 1.5.dp.toPx())
        for (f in 0..5) drawLine(line, Offset(left, top + f * fretGap), Offset(right, top + f * fretGap), if (f == 0 && shape.baseFret == 1) 4.dp.toPx() else 1.5.dp.toPx())
        // muted and open markers above the nut
        for (s in 0..5) {
            val x = left + s * stringGap
            val y = top - 10.dp.toPx()
            when (shape.frets[s]) {
                -1 -> {
                    val r = 4.dp.toPx()
                    drawLine(label, Offset(x - r, y - r), Offset(x + r, y + r), 1.8.dp.toPx())
                    drawLine(label, Offset(x - r, y + r), Offset(x + r, y - r), 1.8.dp.toPx())
                }
                0 -> drawCircle(label, 4.5.dp.toPx(), Offset(x, y), style = Stroke(1.8.dp.toPx()))
            }
        }
        // fingers
        for (s in 0..5) {
            val fret = shape.frets[s]
            if (fret > 0) drawCircle(dot, 8.dp.toPx(), Offset(left + s * stringGap, top + (fret - shape.baseFret + 0.5f) * fretGap))
        }
    }
}

@Composable
fun ChordDiagramDialog(chord: String, capo: Int, onDismiss: () -> Unit) {
    val shape = remember(chord) { ChordShapes.shape(chord) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(chord) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shape != null) {
                    ChordDiagram(shape)
                    if (shape.baseFret > 1) Text("Starts at fret ${shape.baseFret}", style = MaterialTheme.typography.labelMedium)
                } else {
                    Text("There's no diagram for $chord yet. The name is still fine to keep in your lyrics.", style = MaterialTheme.typography.bodyMedium)
                }
                if (capo > 0) Text("With the capo on fret $capo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private val ROOTS = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
private val QUALITIES = listOf("" to "major", "m" to "minor", "7" to "7", "m7" to "m7", "maj7" to "maj7", "sus4" to "sus4", "sus2" to "sus2", "add9" to "add9", "5" to "power", "dim" to "dim")

/** Pick any chord by root and kind; [onPick] gets a name like `F#m7`. */
@Composable
fun ChordPickerDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var root by remember { mutableStateOf("A") }
    var quality by remember { mutableStateOf("m") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Insert a chord") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(root + quality, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ROOTS.forEach { r -> FilterChip(selected = root == r, onClick = { root = r }, label = { Text(r) }) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QUALITIES.forEach { (q, label) -> FilterChip(selected = quality == q, onClick = { quality = q }, label = { Text(label) }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(root + quality) }) { Text("Insert") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
