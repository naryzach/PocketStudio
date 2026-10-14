package com.naryzach.pocketstudio.music

/** How a note sounds: a piano, or a plucked guitar string. */
enum class Timbre { PIANO, PLUCK }

/** One note to play: when it starts and how long the key (or string) is held, in seconds, with a loudness of 0..1. A muted note is a short dead thud. */
class NoteEvent(
    val startSec: Double,
    val durSec: Double,
    val midi: Int,
    val velocity: Float = 0.8f,
    val timbre: Timbre = Timbre.PIANO,
    val muted: Boolean = false,
)

/** Where a guitar tab is being played: the part, the bar in it, the step in the bar, and how far through the bar (0..1) the sound is. */
class TabPosition(val section: Int, val bar: Int, val step: Int, val fraction: Float)

/** Turns written music into notes to play. Tempo is in quarter notes a minute, whatever the time signature. */
object NotationPlayback {
    const val DEFAULT_BPM = 100

    private fun clampBpm(bpm: Int) = (if (bpm > 0) bpm else DEFAULT_BPM).coerceIn(30, 300)

    /** Seconds in one sixteenth note. */
    fun sixteenthSec(bpm: Int): Double = 15.0 / clampBpm(bpm)

    // ---- piano score --------------------------------------------------------------------------------------

    fun score(score: Score, bpm: Int): List<NoteEvent> {
        val unit = sixteenthSec(bpm)
        val out = ArrayList<NoteEvent>()
        score.bars.forEachIndexed { bar, b ->
            for (staff in Staff.entries) for (e in b.of(staff)) {
                if (e.isRest) continue
                val start = (bar * score.barLen + e.at) * unit
                for (n in e.notes) out.add(NoteEvent(start, e.len * unit, n.midi(score.fifths), if (staff == Staff.TREBLE) 0.8f else 0.72f, Timbre.PIANO))
            }
        }
        return out
    }

    fun scoreDurationSec(score: Score, bpm: Int): Double = score.bars.size * score.barLen * sixteenthSec(bpm)

    /** The (bar, sixteenth into the bar) being played [ms] into the score, or null before the start or after the end. */
    fun scorePosition(score: Score, bpm: Int, ms: Long): Pair<Int, Int>? {
        if (ms < 0) return null
        val sixteenths = (ms / 1000.0 / sixteenthSec(bpm)).toInt()
        val bar = sixteenths / score.barLen
        return if (bar in score.bars.indices) bar to (sixteenths % score.barLen) else null
    }

    // ---- guitar tab ---------------------------------------------------------------------------------------

    /** MIDI note of each open string, from the high e (row 0) down to the low E (row 5). */
    val OPEN_STRINGS = intArrayOf(64, 59, 55, 50, 45, 40)

    /** A bar is four beats long, split into as many equal steps as the bar has columns. */
    fun tab(doc: TabDoc, bpm: Int): List<NoteEvent> {
        val beat = 60.0 / clampBpm(bpm)
        class Cell(val string: Int, val start: Double, val text: String)

        val cells = ArrayList<Cell>()
        var barStart = 0.0
        for (section in doc.sections) for (bar in section.bars) {
            val step = 4 * beat / bar.steps
            for (s in 0 until TabBar.STRINGS) for (c in 0 until bar.steps) {
                val text = bar.cell(s, c)
                if (text.isNotEmpty()) cells.add(Cell(s, barStart + c * step, text))
            }
            barStart += 4 * beat
        }

        val out = ArrayList<NoteEvent>()
        val perString = cells.groupBy { it.string }
        for ((string, list) in perString) {
            val sorted = list.sortedBy { it.start }
            sorted.forEachIndexed { i, cell ->
                val next = sorted.getOrNull(i + 1)
                val held = ((next?.start ?: (cell.start + 2.5)) - cell.start).coerceIn(0.05, 3.0)
                // a strum: when several strings start together, the low ones go first by a few milliseconds
                val together = cells.count { it.start == cell.start } > 1
                val start = cell.start + if (together) (5 - string) * 0.007 else 0.0
                if (cell.text == "x") {
                    out.add(NoteEvent(start, 0.06, OPEN_STRINGS[string], 0.7f, Timbre.PLUCK, muted = true))
                } else {
                    val fret = TabDoc.fretOf(cell.text) ?: return@forEachIndexed
                    val before = sorted.getOrNull(i - 1)
                    // hammer-ons, pull-offs and slides arrive from the note before them, so they are played softer
                    val legato = before?.text?.lastOrNull()?.let { it in "hp/\\" } == true
                    out.add(NoteEvent(start, held, OPEN_STRINGS[string] + fret, if (legato) 0.5f else 0.85f, Timbre.PLUCK))
                }
            }
        }
        return out.sortedBy { it.startSec }
    }

    /** The part, bar and step of the tab being played [ms] in, or null before the start or after the end. */
    fun tabPosition(doc: TabDoc, bpm: Int, ms: Long): TabPosition? {
        if (ms < 0) return null
        val barMs = 4 * 60_000.0 / clampBpm(bpm)
        var index = (ms / barMs).toInt()
        val within = ((ms - index * barMs) / barMs).coerceIn(0.0, 0.9999)
        for ((s, section) in doc.sections.withIndex()) {
            if (index < section.bars.size) {
                val bar = section.bars[index]
                return TabPosition(s, index, (within * bar.steps).toInt().coerceAtMost(bar.steps - 1), within.toFloat())
            }
            index -= section.bars.size
        }
        return null
    }

    /**
     * The notes sounding [sec] seconds in, for lighting up the keys: each is shown for at least [minShowSec] so a short note can still be seen.
     * Dead (muted) notes make no pitch and are left out.
     */
    fun activeMidi(events: List<NoteEvent>, sec: Double, minShowSec: Double = 0.14): Set<Int> {
        if (sec < 0) return emptySet()
        val out = HashSet<Int>()
        for (e in events) {
            if (e.muted || e.startSec > sec) continue
            if (sec < e.startSec + maxOf(e.durSec, minShowSec)) out.add(e.midi)
        }
        return out
    }

    fun tabDurationSec(doc: TabDoc, bpm: Int): Double = doc.sections.sumOf { s -> s.bars.size } * 4 * 60.0 / clampBpm(bpm)
}
