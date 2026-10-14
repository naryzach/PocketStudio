package com.naryzach.pocketstudio.music

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A note on the staff: [step] counts the lines and spaces (C4, middle C, is 28; D4 is 29, C5 is 35), and [alter] is its accidental:
 * null means "as the key signature says", 0 a natural, 1 a sharp, -1 a flat.
 */
@Serializable
data class ScoreNote(val step: Int, val alter: Int? = null) {
    val letter get() = Math.floorMod(step, 7)   // C = 0 ... B = 6
    val octave get() = Math.floorDiv(step, 7)

    /** The semitone number of the note given the key (MIDI, middle C = 60). */
    fun midi(fifths: Int): Int = (octave + 1) * 12 + SEMITONES[letter] + (alter ?: Score.keyAlter(letter, fifths))

    companion object {
        private val SEMITONES = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    }
}

/** Something that sounds, or a rest (no notes), starting [at] sixteenths into the bar and lasting [len] sixteenths. */
@Serializable
data class ScoreEvent(val at: Int, val len: Int, val notes: List<ScoreNote> = emptyList()) {
    val isRest get() = notes.isEmpty()
    val end get() = at + len
}

/** One bar of a grand staff: the right hand (treble clef) and the left (bass clef). */
@Serializable
data class ScoreBar(val treble: List<ScoreEvent> = emptyList(), val bass: List<ScoreEvent> = emptyList()) {
    fun of(staff: Staff) = if (staff == Staff.TREBLE) treble else bass
    fun with(staff: Staff, events: List<ScoreEvent>) = if (staff == Staff.TREBLE) copy(treble = events) else copy(bass = events)
}

enum class Staff(val bottomStep: Int, val middleStep: Int) {
    TREBLE(30, 34),  // lines E4 G4 B4 D5 F5
    BASS(18, 22),    // lines G2 B2 D3 F3 A3
}

/** A piece of piano music: a time signature, a key signature (number of sharps, or flats as negative) and bars. */
@Serializable
data class Score(val num: Int = 4, val den: Int = 4, val fifths: Int = 0, val bars: List<ScoreBar> = emptyList()) {
    /** Sixteenths in a bar: 16 for 4/4, 12 for 6/8. */
    val barLen get() = num * 16 / den
    val compound get() = den == 8 && num >= 6 && num % 3 == 0

    /** How many sixteenths go under one beam. */
    val beamSpan get() = if (compound) 6 else 4

    val isEmpty get() = bars.all { b -> b.treble.all { it.isRest } && b.bass.all { it.isRest } }

    companion object {
        private val SHARP_LETTERS = intArrayOf(3, 0, 4, 1, 5, 2, 6)  // F C G D A E B
        private val FLAT_LETTERS = intArrayOf(6, 2, 5, 1, 4, 0, 3)   // B E A D G C F

        /** The accidental the key signature puts on [letter] (C = 0 ... B = 6): 1, -1 or 0. */
        fun keyAlter(letter: Int, fifths: Int): Int = when {
            fifths > 0 -> if (SHARP_LETTERS.take(fifths.coerceAtMost(7)).contains(letter)) 1 else 0
            fifths < 0 -> if (FLAT_LETTERS.take((-fifths).coerceAtMost(7)).contains(letter)) -1 else 0
            else -> 0
        }

        /** Where the sharps (or flats) of a key signature sit in the treble clef, in order, as steps. Subtract 14 for the bass clef. */
        fun keySignatureSteps(fifths: Int): List<Int> =
            if (fifths > 0) listOf(38, 35, 39, 36, 33, 37, 34).take(fifths.coerceAtMost(7))
            else listOf(34, 37, 33, 36, 32, 35, 31).take((-fifths).coerceAtMost(7))

        /** The note lengths that can be written as one note (in sixteenths): sixteenth to whole, with dotted versions. */
        val LENGTHS = intArrayOf(1, 2, 3, 4, 6, 8, 12, 16, 24)

        fun representableAtMost(n: Int): Int = LENGTHS.lastOrNull { it <= n } ?: 0

        fun blank(num: Int = 4, den: Int = 4, fifths: Int = 0, bars: Int = 4): Score =
            Score(num, den, fifths, List(bars) { ScoreBar() }).normalized()

        /** Names like "C major" / "A minor" are not tracked; this is the key's tonic name for the menu. */
        fun keyName(fifths: Int): String = when {
            fifths == 0 -> "C major"
            fifths > 0 -> listOf("G", "D", "A", "E", "B", "F#", "C#")[fifths - 1] + " major"
            else -> listOf("F", "Bb", "Eb", "Ab", "Db", "Gb", "Cb")[-fifths - 1] + " major"
        }
    }

    /** Every bar with its gaps filled in by rests and anything that doesn't fit cut off. */
    fun normalized(): Score {
        val fixed = bars.map { b ->
            ScoreBar(fill(b.treble, barLen, compound), fill(b.bass, barLen, compound))
        }
        return copy(bars = fixed)
    }

    /**
     * Put [note] on the staff at [at] for [len] sixteenths. Whatever was sounding there is cut short or replaced; putting the same
     * length on the same spot again adds the note to a chord, or takes it away if it was already in it.
     */
    fun place(bar: Int, staff: Staff, at: Int, len: Int, note: ScoreNote): Score {
        if (bar !in bars.indices || at !in 0 until barLen) return this
        val use = representableAtMost(minOf(len, barLen - at))
        if (use == 0) return this
        val existing = bars[bar].of(staff).filter { !it.isRest }

        val same = existing.firstOrNull { it.at == at && it.len == use }
        val next: List<ScoreEvent> = if (same != null) {
            val sameStep = same.notes.firstOrNull { it.step == note.step }
            val notes = when {
                sameStep == null -> (same.notes + note).sortedBy { it.step }
                sameStep == note -> same.notes - sameStep                    // tapped again: take it out of the chord
                else -> same.notes.map { if (it.step == note.step) note else it } // a different accidental on the same line or space
            }
            existing.filter { it !== same } + (if (notes.isEmpty()) emptyList() else listOf(same.copy(notes = notes)))
        } else {
            val kept = ArrayList<ScoreEvent>()
            for (e in existing) {
                when {
                    e.end <= at || e.at >= at + use -> kept.add(e)
                    e.at < at -> representableAtMost(at - e.at).takeIf { it > 0 }?.let { kept.add(e.copy(len = it)) }
                    // an event that starts inside the new one is replaced by it, and the rest of it becomes a rest
                }
            }
            kept + ScoreEvent(at, use, listOf(note))
        }
        return withStaff(bar, staff, next)
    }

    /** Remove whatever sounds at [at] on the staff. */
    fun erase(bar: Int, staff: Staff, at: Int): Score {
        if (bar !in bars.indices) return this
        val left = bars[bar].of(staff).filter { !it.isRest && !(at >= it.at && at < it.end) }
        return withStaff(bar, staff, left)
    }

    fun addBar(): Score = copy(bars = bars + ScoreBar()).normalized()
    fun removeLastBar(): Score = if (bars.size <= 1) this else copy(bars = bars.dropLast(1))
    fun clear(): Score = copy(bars = bars.map { ScoreBar() }).normalized()

    /** A different time signature: bars keep what still fits. */
    fun withTime(num: Int, den: Int): Score = copy(num = num, den = den).normalized()

    private fun withStaff(bar: Int, staff: Staff, events: List<ScoreEvent>): Score {
        val updated = bars.toMutableList()
        updated[bar] = bars[bar].with(staff, fill(events, barLen, compound))
        return copy(bars = updated)
    }
}

/** The notes of [events] kept inside the bar, with a rest wherever nothing sounds. */
internal fun fill(events: List<ScoreEvent>, barLen: Int, compound: Boolean): List<ScoreEvent> {
    val out = ArrayList<ScoreEvent>()
    var pos = 0
    for (e in events.filter { !it.isRest }.sortedBy { it.at }) {
        if (e.at < pos || e.at >= barLen) continue
        val len = Score.representableAtMost(minOf(e.len, barLen - e.at))
        if (len == 0) continue
        restsBetween(pos, e.at, compound).forEach(out::add)
        out.add(e.copy(len = len))
        pos = e.at + len
    }
    restsBetween(pos, barLen, compound).forEach(out::add)
    return out
}

/** Rests that fill [from, to): the biggest one that starts on a multiple of its own length, so the beats stay readable. */
internal fun restsBetween(from: Int, to: Int, compound: Boolean): List<ScoreEvent> {
    val out = ArrayList<ScoreEvent>()
    var p = from
    while (p < to) {
        val room = to - p
        val d = (if (compound) intArrayOf(12, 6, 8, 4, 2, 1) else intArrayOf(16, 8, 4, 2, 1)).first { size ->
            size <= room && p % (if (size == 12) 6 else if (size == 6) 6 else size) == 0
        }
        out.add(ScoreEvent(p, d))
        p += d
    }
    return out
}

object ScoreCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun encode(score: Score): String = json.encodeToString(Score.serializer(), score)

    /** The score in [text], or null when there isn't one (empty, or from something that isn't this app). */
    fun decode(text: String): Score? {
        if (text.isBlank()) return null
        val s = runCatching { json.decodeFromString(Score.serializer(), text) }.getOrNull() ?: return null
        if (s.bars.isEmpty() || s.num !in 1..16 || s.den !in intArrayOf(2, 4, 8, 16) || s.fifths !in -7..7) return null
        return s.normalized()
    }
}
