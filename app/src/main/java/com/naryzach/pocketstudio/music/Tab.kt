package com.naryzach.pocketstudio.music

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Guitar tab: sections made of bars, each bar a grid of 6 strings by N steps. A cell is a fret number ("0".."24"), "x" for a muted
 * note, or a fret number followed by one technique mark: h hammer-on, p pull-off, / slide up, \ slide down, b bend, ~ vibrato.
 *
 * Rows run from the high e string (0) down to the low E (5), the order tab is written in.
 */
@Serializable
data class TabBar(val steps: Int = DEFAULT_STEPS, val cells: List<String> = List(STRINGS * DEFAULT_STEPS) { "" }) {
    fun cell(string: Int, step: Int): String = cells.getOrElse(string * steps + step) { "" }
    val isEmpty get() = cells.all { it.isEmpty() }

    companion object {
        const val STRINGS = 6
        const val DEFAULT_STEPS = 8
        val STEP_CHOICES = listOf(4, 6, 8, 12, 16)
    }
}

@Serializable
data class TabSection(val name: String, val bars: List<TabBar>)

@Serializable
data class TabDoc(val sections: List<TabSection>) {
    val isEmpty get() = sections.all { s -> s.bars.all { it.isEmpty } }

    fun setCell(section: Int, bar: Int, string: Int, step: Int, text: String): TabDoc = updateBar(section, bar) { b ->
        if (string !in 0 until TabBar.STRINGS || step !in 0 until b.steps) b
        else b.copy(cells = b.cells.toMutableList().also { it[string * b.steps + step] = text })
    }

    fun addBar(section: Int, after: Int): TabDoc = updateBars(section) { bars ->
        val steps = bars.getOrNull(after)?.steps ?: TabBar.DEFAULT_STEPS
        bars.toMutableList().also { it.add((after + 1).coerceIn(0, it.size), TabBar(steps, List(TabBar.STRINGS * steps) { "" })) }
    }

    fun duplicateBar(section: Int, bar: Int): TabDoc = updateBars(section) { bars ->
        val source = bars.getOrNull(bar) ?: return@updateBars bars
        bars.toMutableList().also { it.add(bar + 1, source.copy()) }
    }

    /** Removes a bar, but a section always keeps at least one (it is emptied instead). */
    fun deleteBar(section: Int, bar: Int): TabDoc = updateBars(section) { bars ->
        if (bars.size <= 1) listOf(TabBar()) else bars.toMutableList().also { it.removeAt(bar) }
    }

    /** Changes how many steps a bar has, keeping the notes that still fit. */
    fun setSteps(section: Int, bar: Int, steps: Int): TabDoc = updateBar(section, bar) { b ->
        if (steps == b.steps) b
        else TabBar(steps, List(TabBar.STRINGS * steps) { i -> val s = i / steps; val col = i % steps; if (col < b.steps) b.cell(s, col) else "" })
    }

    fun addSection(name: String): TabDoc = copy(sections = sections + TabSection(name.ifBlank { "Part ${sections.size + 1}" }, listOf(TabBar())))
    fun renameSection(section: Int, name: String): TabDoc = copy(sections = sections.mapIndexed { i, s -> if (i == section) s.copy(name = name.ifBlank { s.name }) else s })
    fun deleteSection(section: Int): TabDoc = if (sections.size <= 1) TabDoc(listOf(TabSection(sections.first().name, listOf(TabBar())))) else copy(sections = sections.filterIndexed { i, _ -> i != section })

    private fun updateBars(section: Int, f: (List<TabBar>) -> List<TabBar>): TabDoc =
        if (section !in sections.indices) this else copy(sections = sections.mapIndexed { i, s -> if (i == section) s.copy(bars = f(s.bars)) else s })

    private fun updateBar(section: Int, bar: Int, f: (TabBar) -> TabBar): TabDoc =
        updateBars(section) { bars -> bars.mapIndexed { i, b -> if (i == bar) f(b) else b } }

    /** The tab as plain text, the way it is written in books and on the web, six lines per row of up to four bars. */
    fun toAscii(barsPerLine: Int = 4): String = buildString {
        for (section in sections) {
            if (section.bars.all { it.isEmpty } && sections.size > 1) continue
            append('[').append(section.name).append("]\n")
            for (chunk in section.bars.chunked(barsPerLine)) {
                for (string in 0 until TabBar.STRINGS) {
                    append(STRING_NAMES[string]).append('|')
                    for (bar in chunk) {
                        for (step in 0 until bar.steps) append(renderCell(bar, string, step, columnWidth(bar, step)))
                        append('|')
                    }
                    append('\n')
                }
                append('\n')
            }
        }
    }.trimEnd() + "\n"

    companion object {
        val STRING_NAMES = listOf("e", "B", "G", "D", "A", "E")
        private val CELL = Regex("^(x|\\d{1,2}[hp/\\\\b~]?)$")

        fun isValidCell(text: String) = text.isEmpty() || CELL.matches(text)

        fun fretOf(cell: String): Int? = cell.takeWhile { it.isDigit() }.toIntOrNull()

        /** Width of a step across all six strings: room for the longest fret number plus a separating dash. */
        private fun columnWidth(bar: TabBar, step: Int): Int =
            maxOf(2, (0 until TabBar.STRINGS).maxOf { s -> bar.cell(s, step).let { c -> if (c == "x") 1 else c.count { it.isDigit() } } } + 1)

        private fun renderCell(bar: TabBar, string: Int, step: Int, width: Int): String {
            // a technique mark takes the place of the dash that would follow the number
            return bar.cell(string, step).padEnd(width, '-')
        }

        fun blank(): TabDoc = TabDoc(listOf(TabSection("Riff", listOf(TabBar()))))
    }
}

/** What a key on the tab pad does to the cell it is typed into. */
object TabInput {
    const val TECHNIQUES = "hp/\\b~"

    /**
     * @param continuing true when the last key went into this same cell a moment ago, so a second digit makes "12" instead of replacing "1".
     */
    fun press(current: String, key: String, continuing: Boolean): String = when {
        key.length == 1 && key[0].isDigit() -> {
            val first = current.takeIf { continuing && it.length == 1 && it[0].isDigit() }
            if (first != null && (first + key).toInt() <= 24) first + key else key
        }
        key == "x" -> "x"
        key.length == 1 && key[0] in TECHNIQUES -> TabDoc.fretOf(current)?.let { current.takeWhile { c -> c.isDigit() } + key } ?: current
        else -> current
    }
}

object TabCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(doc: TabDoc): String = json.encodeToString(TabDoc.serializer(), doc)

    /** Reads stored JSON; null for empty or damaged text. Bars are repaired so that every bar has exactly 6 x steps cells. */
    fun decode(text: String): TabDoc? {
        if (text.isBlank()) return null
        val raw = runCatching { json.decodeFromString(TabDoc.serializer(), text) }.getOrNull() ?: return null
        if (raw.sections.isEmpty()) return null
        return raw.copy(sections = raw.sections.map { s ->
            s.copy(bars = s.bars.ifEmpty { listOf(TabBar()) }.map { b ->
                val steps = b.steps.coerceIn(1, 32)
                TabBar(steps, List(TabBar.STRINGS * steps) { i -> b.cells.getOrElse(i) { "" }.takeIf { TabDoc.isValidCell(it) } ?: "" })
            })
        })
    }
}
