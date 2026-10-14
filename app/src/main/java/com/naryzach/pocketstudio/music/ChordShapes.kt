package com.naryzach.pocketstudio.music

/**
 * How a chord is fingered. [frets] runs from the low E string to the high e: -1 muted, 0 open, otherwise the fret number (absolute).
 * [baseFret] is the fret the diagram starts at.
 */
class ChordShape(val frets: IntArray, val baseFret: Int) {
    /** Stored form for custom chords: "-1,3,2,0,1,0". */
    fun toText(): String = frets.joinToString(",")

    /** One finger laid across strings [from]..[to] (low to high) at [fret]. */
    class Barre(val fret: Int, val from: Int, val to: Int)

    /**
     * The barre in this shape, if it has one: the lowest fret pressed on strings at least four apart (counting both ends) with nothing open
     * or muted in between, the way F (133211) or Bm (x24432) is played. Null for shapes made of separate fingers, like D (xx0232).
     */
    fun barre(): Barre? {
        val pressed = frets.filter { it > 0 }
        if (pressed.size < 3) return null
        val low = pressed.min()
        val on = frets.indices.filter { frets[it] == low }
        if (on.size < 2) return null
        val from = on.first()
        val to = on.last()
        if (to - from < 3) return null
        if ((from..to).any { frets[it] < low }) return null
        return Barre(low, from, to)
    }

    override fun equals(other: Any?) = other is ChordShape && frets.contentEquals(other.frets)
    override fun hashCode() = frets.contentHashCode()

    companion object {
        /** The diagram starts at fret 1 unless the shape sits high up the neck. */
        fun of(frets: IntArray): ChordShape {
            val played = frets.filter { it > 0 }
            val base = if (played.isEmpty() || played.max() <= 4) 1 else played.min()
            return ChordShape(frets, base)
        }

        fun fromText(text: String): ChordShape? {
            val parts = text.split(',').mapNotNull { it.trim().toIntOrNull() }
            return if (parts.size == 6 && parts.all { it in -1..24 }) of(parts.toIntArray()) else null
        }
    }
}

/** Everything the app knows about fingering a named chord. */
object ChordShapes {
    private val SHARP_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    private val QUALITY_ALIAS = mapOf(
        "maj" to "", "M" to "", "min" to "m", "-" to "m", "min7" to "m7", "-7" to "m7", "M7" to "maj7", "sus" to "sus4", "add2" to "sus2",
        "+" to "aug", "°" to "dim", "°7" to "dim7", "ø" to "m7b5", "ø7" to "m7b5", "M9" to "maj9", "min9" to "m9", "m7-5" to "m7b5",
    )

    fun canonicalQuality(q: String) = QUALITY_ALIAS[q] ?: q

    /** `C`, `F#m7`, `Bb` in one canonical spelling (sharps): the key the open table and custom chords are matched by. */
    fun canonicalName(chord: String, withBass: Boolean = false): String? {
        val p = Chords.parseChord(chord) ?: return null
        val bass = if (withBass) p.bass?.let { "/" + SHARP_NAMES[it] } else null
        return SHARP_NAMES[p.root] + canonicalQuality(p.quality) + (bass ?: "")
    }

    /** True when the chord has an open-position voicing (no barre): the measure the capo suggestion uses. */
    fun isOpen(chord: String): Boolean = ChordVoicings.openShape(chord) != null

    /** The fingering to show first, or null when the app has no diagram for this kind of chord. */
    fun shape(chord: String): ChordShape? = ChordVoicings.of(chord).firstOrNull()
}
