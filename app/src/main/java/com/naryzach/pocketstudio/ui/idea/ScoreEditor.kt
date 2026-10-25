@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.naryzach.pocketstudio.ui.idea

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.naryzach.pocketstudio.music.Score
import com.naryzach.pocketstudio.music.ScoreHit
import com.naryzach.pocketstudio.music.ScoreLayout
import com.naryzach.pocketstudio.music.ScoreNote
import com.naryzach.pocketstudio.music.Staff

private val TIME_SIGNATURES = listOf(2 to 4, 3 to 4, 4 to 4, 5 to 4, 6 to 4, 2 to 2, 3 to 8, 6 to 8, 9 to 8, 12 to 8)

/** What to do to the music when the staff is tapped. */
private enum class Tool { Note, Erase }

/**
 * Sheet music for piano: a grand staff to tap notes onto. Pick how long the next note is, tap where it goes (top staff for the right hand,
 * bottom for the left), tap the same spot again with the same length to build a chord. Everything changes through [onChange].
 */
@Composable
fun ScoreEditor(
    score: Score,
    onChange: (Score) -> Unit,
    onShare: (barsPerLine: Int, pdf: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** The (bar, sixteenth) being played right now, to light up while the music plays. */
    playhead: Pair<Int, Int>? = null,
    compactPadding: Boolean = false,
) {
    var base by rememberSaveable { mutableStateOf(4) }       // the length of the next note, in sixteenths, without a dot
    var dotted by rememberSaveable { mutableStateOf(false) }
    var tool by rememberSaveable { mutableStateOf(Tool.Note) }
    var alter by rememberSaveable { mutableStateOf(2) }       // 2 = leave it to the key signature
    var perLine by rememberSaveable { mutableStateOf(2) }
    var menu by remember { mutableStateOf(false) }
    var mark by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val undo = remember { mutableStateListOf<Score>() }
    val redo = remember { mutableStateListOf<Score>() }
    val hPad = if (compactPadding) 0.dp else 12.dp
    val sysPad = if (compactPadding) 0.dp else 8.dp

    fun commit(next: Score) {
        if (next == score) return
        undo.add(score); if (undo.size > 60) undo.removeAt(0)
        redo.clear()
        onChange(next)
    }

    val len = if (dotted && base >= 2) base * 3 / 2 else base
    val grid = if (tool == Tool.Erase) 1 else minOf(base, 4)
    fun tap(hit: ScoreHit) {
        mark = hit.bar to hit.at
        commit(
            if (tool == Tool.Erase) score.erase(hit.bar, hit.staff, hit.at)
            else score.place(hit.bar, hit.staff, hit.at, len, ScoreNote(hit.step, if (alter == 2) null else alter)),
        )
    }

    // taps are handled by lists that were composed earlier, so they read the latest values through these instead of capturing them
    val onTap by rememberUpdatedState({ hit: ScoreHit -> tap(hit) })
    val gridNow by rememberUpdatedState(grid)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // line one: how long the next note is
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = hPad), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(16, 8, 4, 2, 1).forEach { l ->
                NoteLengthButton(l, selected = base == l, onClick = { base = l })
            }
            FilterChip(selected = dotted, onClick = { dotted = !dotted }, label = { Text("Dotted") })
            FilterChip(selected = tool == Tool.Erase, onClick = { tool = if (tool == Tool.Erase) Tool.Note else Tool.Erase }, label = { Text("Erase") })
        }
        // line two: accidentals, undo, and the rest of the settings in one menu
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = hPad), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(1 to "♯", -1 to "♭", 0 to "♮").forEach { (a, label) ->
                FilterChip(selected = alter == a, onClick = { alter = if (alter == a) 2 else a }, label = { Text(label) })
            }
            IconButton(onClick = { val last = undo.removeAt(undo.lastIndex); redo.add(score); onChange(last) }, enabled = undo.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
            IconButton(onClick = { val next = redo.removeAt(redo.lastIndex); undo.add(score); onChange(next) }, enabled = redo.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
            androidx.compose.foundation.layout.Box {
                AssistChip(
                    onClick = { menu = true },
                    label = { Text("${score.num}/${score.den} · ${Score.keyName(score.fifths).removeSuffix(" major")}") },
                    trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    ScoreSettings(
                        score = score, perLine = perLine,
                        onTime = { n, d -> commit(score.withTime(n, d)) }, onKey = { commit(score.copy(fifths = it)) },
                        onPerLine = { perLine = it },
                        onAddBar = { commit(score.addBar()) }, onRemoveBar = { commit(score.removeLastBar()) }, onClear = { commit(score.clear()); menu = false },
                        onShare = { pdf -> menu = false; onShare(perLine, pdf) },
                    )
                }
            }
        }

        val ink = MaterialTheme.colorScheme.onSurface
        val paper = MaterialTheme.colorScheme.surface
        val markColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        val playColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.28f)
        val listState = rememberLazyListState()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val density = LocalDensity.current
            val widthPx = with(density) { (maxWidth - sysPad * 2).toPx() }
            val g = with(density) { (if (perLine == 1) 12.dp else 10.dp).toPx() }
            val systems = remember(score.bars.size, score.num, score.den, score.fifths, perLine, widthPx, g) { ScoreLayout.systems(score, perLine, widthPx, g) }
            // keep the line being played in view
            LaunchedEffect(playhead?.first, perLine) {
                val bar = playhead?.first ?: return@LaunchedEffect
                val line = bar / perLine
                if (listState.layoutInfo.visibleItemsInfo.none { it.index == line }) listState.animateScrollToItem(line)
            }
            LazyColumn(Modifier.fillMaxWidth(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = sysPad, vertical = 4.dp)) {
                itemsIndexed(systems) { _, sys ->
                    Canvas(
                        Modifier.fillMaxWidth().height(with(density) { sys.height.toDp() })
                            .pointerInput(sys) { detectTapGestures { p -> sys.hit(p.x, p.y, gridNow)?.let { onTap(it) } } },
                    ) { drawSystem(score, sys, ink, paper, playhead ?: mark, if (playhead != null) playColor else markColor) }
                }
                item {
                    Text(
                        "Tap the top staff for your right hand and the bottom one for your left. Tap the same spot again to build a chord." +
                            if (base == 1 && perLine > 1) " For sixteenths, choose 1 bar per line in the settings." else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = sysPad, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** One note length as a little picture of that note, so it can be told apart at a glance. */
@Composable
private fun NoteLengthButton(len: Int, selected: Boolean, onClick: () -> Unit) {
    val ink = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val paper = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    Surface(
        Modifier.size(width = 44.dp, height = 40.dp).clickable(onClick = onClick), shape = RoundedCornerShape(10.dp),
        color = paper, border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
    ) {
        Canvas(Modifier.padding(6.dp)) {
            val s = size.height
            val g = s / 6.2f
            val hx = size.width * 0.42f
            val hy = s * 0.82f
            val whole = len == 16
            if (whole) {
                drawNoteHead(hx, hy - g * 1.2f, g * 1.15f, ink, paper, open = true, whole = true)
            } else {
                drawNoteHead(hx, hy, g, ink, paper, open = len >= 8, whole = false)
                val stemX = hx + g * 0.65f
                drawLine(ink, Offset(stemX, hy - g * 0.1f), Offset(stemX, hy - 4.2f * g), 1.6f)
                if (len <= 2) drawFlags(stemX, hy - 4.2f * g, up = true, count = if (len == 1) 2 else 1, g = g * 0.8f, ink = ink)
            }
        }
    }
}

@Composable
private fun ScoreSettings(
    score: Score,
    perLine: Int,
    onTime: (Int, Int) -> Unit,
    onKey: (Int) -> Unit,
    onPerLine: (Int) -> Unit,
    onAddBar: () -> Unit,
    onRemoveBar: () -> Unit,
    onClear: () -> Unit,
    onShare: (Boolean) -> Unit,
) {
    // a dropdown menu already scrolls its content, so this must not scroll as well
    Column(Modifier.widthIn(max = 320.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Time signature", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TIME_SIGNATURES.forEach { (n, d) -> FilterChip(selected = score.num == n && score.den == d, onClick = { onTime(n, d) }, label = { Text("$n/$d") }) }
        }
        Text("Key", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (-7..7).forEach { f ->
                val name = Score.keyName(f).removeSuffix(" major")
                FilterChip(selected = score.fifths == f, onClick = { onKey(f) }, label = { Text(if (f > 0) "$name ${f}♯" else if (f < 0) "$name ${-f}♭" else name) })
            }
        }
        Text("Bars per line", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..4).forEach { n -> FilterChip(selected = perLine == n, onClick = { onPerLine(n) }, label = { Text("$n") }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onAddBar) { Text("Add bar") }
            OutlinedButton(onClick = onRemoveBar, enabled = score.bars.size > 1) { Text("Remove last") }
            IconButton(onClick = onClear) { Icon(Icons.Filled.Delete, "Clear all the notes") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { onShare(false) }) { Text("Share image") }
            OutlinedButton(onClick = { onShare(true) }) { Text("Share PDF") }
        }
    }
}
