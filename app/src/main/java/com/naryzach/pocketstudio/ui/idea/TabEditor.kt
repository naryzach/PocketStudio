@file:OptIn(ExperimentalFoundationApi::class)

package com.naryzach.pocketstudio.ui.idea

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naryzach.pocketstudio.music.TabBar
import com.naryzach.pocketstudio.music.TabDoc
import com.naryzach.pocketstudio.music.TabInput
import com.naryzach.pocketstudio.music.TabPosition
import kotlinx.coroutines.launch

private data class TabSel(val section: Int, val bar: Int, val string: Int, val step: Int)

private val MIN_CELL_W = 30.dp
private val MAX_CELL_W = 46.dp
private val CELL_H = 34.dp

/** One bar as six string lines. Pass [selected] (string, step) and [onSelect] to make it editable, or neither to just show it. */
@Composable
fun TabBarGrid(
    bar: TabBar,
    modifier: Modifier = Modifier,
    selected: Pair<Int, Int>? = null,
    onSelect: ((string: Int, step: Int) -> Unit)? = null,
    base: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    /** The (step, how far through the bar 0..1) being played right now, drawn as a shaded column with a line moving across it. */
    playing: Pair<Int, Float>? = null,
) {
    val line = MaterialTheme.colorScheme.outline
    val selectedBg = MaterialTheme.colorScheme.primaryContainer
    val beatBg = MaterialTheme.colorScheme.surfaceContainerLow
    val playBg = MaterialTheme.colorScheme.tertiaryContainer
    val playLine = MaterialTheme.colorScheme.tertiary
    // the steps share the width the bar has, within reason: a bar of 16 steps scrolls sideways instead of getting tiny
    BoxWithConstraints(modifier.fillMaxWidth()) {
    val cellW = ((maxWidth - 24.dp) / bar.steps).coerceIn(MIN_CELL_W, MAX_CELL_W)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        Column {
            for (s in 0 until TabBar.STRINGS) {
                Text(
                    TabDoc.STRING_NAMES[s], modifier = Modifier.size(width = 20.dp, height = CELL_H).padding(top = 7.dp),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box {
        Column {
            for (s in 0 until TabBar.STRINGS) {
                Row {
                    for (step in 0 until bar.steps) {
                        val isSelected = selected == (s to step)
                        val bg = when {
                            isSelected -> selectedBg
                            playing?.first == step -> playBg
                            (step / 2) % 2 == 0 -> beatBg
                            else -> base
                        }
                        Box(
                            Modifier
                                .size(width = cellW, height = CELL_H)
                                .background(bg)
                                .then(if (onSelect != null) Modifier.clickable { onSelect(s, step) } else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(Modifier.matchParentSize()) { drawLine(line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx()) }
                            val text = bar.cell(s, step)
                            if (text.isNotEmpty()) {
                                Text(
                                    text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                    modifier = Modifier.background(bg).padding(horizontal = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (playing != null) {
            Canvas(Modifier.matchParentSize()) {
                val x = (playing.second * bar.steps * cellW.toPx()).coerceIn(0f, size.width)
                drawLine(playLine, Offset(x, 0f), Offset(x, size.height), 2.5.dp.toPx())
            }
        }
        }
        // closing bar line
        Box(Modifier.size(width = 2.dp, height = CELL_H * TabBar.STRINGS).background(line))
    }
    }
}

/** A tab with no editing, for following along while recording. */
@Composable
fun TabReadOnly(doc: TabDoc, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        doc.sections.forEach { section ->
            if (section.bars.all { it.isEmpty } && doc.sections.size > 1) return@forEach
            Text(section.name.uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
            section.bars.forEach { bar ->
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) { TabBarGrid(bar, Modifier.padding(vertical = 6.dp)) }
            }
        }
    }
}

@Composable
fun TabEditor(
    doc: TabDoc,
    onChange: (TabDoc) -> Unit,
    onShareText: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Where the tab is being played, if it is: the editor shows that part and bar and moves the line along. */
    playhead: TabPosition? = null,
    compactPadding: Boolean = false,
) {
    var section by remember { mutableStateOf(0) }
    var sel by remember { mutableStateOf<TabSel?>(null) }
    var lastKeyCell by remember { mutableStateOf<TabSel?>(null) }
    var lastKeyAt by remember { mutableLongStateOf(0L) }
    var sectionMenu by remember { mutableStateOf(false) }
    var addingSection by remember { mutableStateOf(false) }
    var renamingSection by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val hPad = if (compactPadding) 0.dp else 16.dp

    val current = section.coerceIn(0, doc.sections.lastIndex)
    val bars = doc.sections[current].bars

    // follow the music: show the part being played, and bring its bar into view
    LaunchedEffect(playhead?.section, playhead?.bar) {
        val p = playhead ?: return@LaunchedEffect
        if (p.section in doc.sections.indices) {
            if (section != p.section) { section = p.section; sel = null }
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == p.bar }
            if (!visible) listState.animateScrollToItem(p.bar)
        }
    }

    // keep the bar being edited on screen when the arrows carry the selection into the next one
    LaunchedEffect(sel?.bar) {
        val bar = sel?.bar ?: return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == bar }
        if (!visible) listState.animateScrollToItem(bar)
    }

    fun move(dx: Int, dy: Int) {
        val s = sel ?: return
        val list = doc.sections[s.section].bars
        var bar = s.bar
        var step = s.step + dx
        val string = (s.string + dy).coerceIn(0, TabBar.STRINGS - 1)
        if (step < 0) { if (bar > 0) { bar--; step = list[bar].steps - 1 } else step = 0 }
        else if (step >= list[bar].steps) { if (bar < list.lastIndex) { bar++; step = 0 } else step = list[bar].steps - 1 }
        sel = TabSel(s.section, bar, string, step)
    }

    fun press(key: String) {
        val s = sel ?: return
        val bar = doc.sections[s.section].bars[s.bar]
        val now = System.currentTimeMillis()
        val continuing = lastKeyCell == s && now - lastKeyAt < 1200
        val before = bar.cell(s.string, s.step)
        val after = if (key == "clear") "" else TabInput.press(before, key, continuing)
        lastKeyCell = s
        lastKeyAt = now
        if (after != before) onChange(doc.setCell(s.section, s.bar, s.string, s.step, after))
    }

    Column(modifier.fillMaxSize()) {
        // sections
        Row(Modifier.fillMaxWidth().padding(start = hPad), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                itemsIndexed(doc.sections) { i, s ->
                    FilterChip(selected = i == current, onClick = { section = i; sel = null }, label = { Text(s.name) })
                }
                item {
                    AssistChip(onClick = { addingSection = true }, label = { Text("Part") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) })
                }
            }
            IconButton(onClick = { sectionMenu = true }) { Icon(Icons.Filled.MoreVert, "Tab options") }
            DropdownMenu(expanded = sectionMenu, onDismissRequest = { sectionMenu = false }) {
                DropdownMenuItem(text = { Text("Rename this part") }, onClick = { sectionMenu = false; renamingSection = true })
                DropdownMenuItem(
                    text = { Text("Delete this part") },
                    onClick = { sectionMenu = false; sel = null; section = 0; onChange(doc.deleteSection(current)) },
                )
                DropdownMenuItem(text = { Text("Share tab as text") }, onClick = { sectionMenu = false; onShareText(doc.toAscii()) })
            }
        }

        // bars
        LazyColumn(
            Modifier.weight(1f), state = listState,
            contentPadding = PaddingValues(horizontal = hPad, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(bars) { index, bar ->
                BarCard(
                    number = index + 1, bar = bar,
                    selected = sel?.takeIf { it.section == current && it.bar == index }?.let { it.string to it.step },
                    playing = playhead?.takeIf { it.section == current && it.bar == index }?.let { it.step to it.fraction },
                    onSelect = { string, step -> sel = TabSel(current, index, string, step) },
                    onInsertAfter = { onChange(doc.addBar(current, index)) },
                    onDuplicate = { onChange(doc.duplicateBar(current, index)) },
                    onDelete = { sel = null; onChange(doc.deleteBar(current, index)) },
                    onSteps = { n -> onChange(doc.setSteps(current, index, n)) },
                )
            }
            item { OutlinedButton(onClick = { onChange(doc.addBar(current, bars.lastIndex)) }) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Add a bar") } }
        }

        // pad: it opens when a spot is picked. Inside a page that scrolls (the Studio) it can be below the screen, so when it opens it asks to be brought into view
        val padInView = remember { BringIntoViewRequester() }
        val padScope = rememberCoroutineScope()
        Surface(
            modifier = Modifier.bringIntoViewRequester(padInView).onSizeChanged { if (sel != null) padScope.launch { padInView.bringIntoView() } },
            tonalElevation = 3.dp, shape = RoundedCornerShape(8.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (sel == null) {
                    Text(
                        "Tap a spot on the tab, then type the fret.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                } else {
                    PadRow(listOf("0", "1", "2", "3", "4", "5", "6", "7"), true, ::press)
                    PadRow(listOf("8", "9", "x", "h", "p", "/", "\\", "~"), true, ::press)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PadKey("b", true, Modifier.weight(1f)) { press("b") }
                        PadKey("⌫", true, Modifier.weight(1f)) { press("clear") }
                        PadKey("◀", true, Modifier.weight(1f)) { move(-1, 0) }
                        PadKey("▶", true, Modifier.weight(1f)) { move(1, 0) }
                        PadKey("▲", true, Modifier.weight(1f)) { move(0, -1) }
                        PadKey("▼", true, Modifier.weight(1f)) { move(0, 1) }
                        PadKey("Done", true, Modifier.weight(2f)) { sel = null }
                    }
                }
            }
        }
    }

    if (addingSection) {
        TextPromptDialog("New part", "Name (Intro, Solo, Verse riff...)", "", "Add", { addingSection = false; section = doc.sections.size; sel = null; onChange(doc.addSection(it)) }, { addingSection = false })
    }
    if (renamingSection) {
        TextPromptDialog("Rename part", "Name", doc.sections[current].name, "Save", { renamingSection = false; onChange(doc.renameSection(current, it)) }, { renamingSection = false })
    }
}

@Composable
private fun BarCard(
    number: Int,
    bar: TabBar,
    selected: Pair<Int, Int>?,
    playing: Pair<Int, Float>?,
    onSelect: (Int, Int) -> Unit,
    onInsertAfter: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onSteps: (Int) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bar $number", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton(onClick = { menu = true }) { Text("${bar.steps} steps") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                TabBar.STEP_CHOICES.forEach { n -> DropdownMenuItem(text = { Text("$n steps in this bar") }, onClick = { menu = false; onSteps(n) }) }
                DropdownMenuItem(text = { Text("Insert a bar after") }, onClick = { menu = false; onInsertAfter() })
                DropdownMenuItem(text = { Text("Duplicate this bar") }, onClick = { menu = false; onDuplicate() })
                DropdownMenuItem(text = { Text("Delete this bar") }, onClick = { menu = false; onDelete() })
            }
        }
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            TabBarGrid(bar, Modifier.padding(vertical = 6.dp), selected, onSelect, playing = playing)
        }
    }
}

@Composable
private fun PadRow(keys: List<String>, enabled: Boolean, onKey: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        keys.forEach { k -> PadKey(k, enabled, Modifier.weight(1f)) { onKey(k) } }
    }
}

@Composable
private fun PadKey(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, modifier = modifier.height(38.dp), contentPadding = PaddingValues(0.dp),
        shape = RoundedCornerShape(8.dp),
    ) { Text(label, fontSize = if (label.length > 1) 13.sp else 16.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace) }
}
