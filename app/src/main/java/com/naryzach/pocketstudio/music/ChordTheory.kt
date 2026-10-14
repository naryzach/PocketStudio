package com.naryzach.pocketstudio.music

/** One kind of chord: the symbol written after the root ("m7"), a name to show, and the notes it contains as semitones above the root. */
class QualityDef(val symbol: String, val label: String, val intervals: List<Int>)

object ChordTheory {
    /** The kinds of chord offered when browsing, most common first. */
    val QUALITIES: List<QualityDef> = listOf(
        QualityDef("", "Major", listOf(0, 4, 7)),
        QualityDef("m", "Minor", listOf(0, 3, 7)),
        QualityDef("7", "7", listOf(0, 4, 7, 10)),
        QualityDef("m7", "m7", listOf(0, 3, 7, 10)),
        QualityDef("maj7", "maj7", listOf(0, 4, 7, 11)),
        QualityDef("sus4", "sus4", listOf(0, 5, 7)),
        QualityDef("sus2", "sus2", listOf(0, 2, 7)),
        QualityDef("add9", "add9", listOf(0, 4, 7, 2)),
        QualityDef("6", "6", listOf(0, 4, 7, 9)),
        QualityDef("m6", "m6", listOf(0, 3, 7, 9)),
        QualityDef("9", "9", listOf(0, 4, 7, 10, 2)),
        QualityDef("m9", "m9", listOf(0, 3, 7, 10, 2)),
        QualityDef("maj9", "maj9", listOf(0, 4, 7, 11, 2)),
        QualityDef("7sus4", "7sus4", listOf(0, 5, 7, 10)),
        QualityDef("dim", "dim", listOf(0, 3, 6)),
        QualityDef("dim7", "dim7", listOf(0, 3, 6, 9)),
        QualityDef("m7b5", "m7b5", listOf(0, 3, 6, 10)),
        QualityDef("aug", "aug", listOf(0, 4, 8)),
        QualityDef("5", "Power (5)", listOf(0, 7)),
    )

    /** The twelve roots, in the spelling most guitarists use. */
    val ROOTS = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

    private val SHARPS = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLATS = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    private fun intervalsOf(quality: String): List<Int>? {
        val canonical = ChordShapes.canonicalQuality(quality)
        return QUALITIES.firstOrNull { it.symbol == canonical }?.intervals
    }

    /** The note names in [chord] ("Am7" -> C E G A in that order of the chord's own spelling: A C E G). Empty for a kind of chord not in [QUALITIES]. */
    fun notes(chord: String): List<String> {
        val p = Chords.parseChord(chord) ?: return emptyList()
        val intervals = intervalsOf(p.quality) ?: return emptyList()
        val names = if (p.flat == true) FLATS else SHARPS
        return intervals.map { names[Math.floorMod(p.root + it, 12)] }
    }

    /** Standard guitar tuning as MIDI note numbers, low E to high e. */
    val STANDARD_MIDI = intArrayOf(40, 45, 50, 55, 59, 64)

    /**
     * Names the chord a fingering makes, or null when it isn't a chord the app knows. A fifth may be left out (common on guitar); the
     * lowest note decides the root where there is a choice, and a different bass note is written as a slash chord.
     */
    fun identify(frets: IntArray, tuning: IntArray = STANDARD_MIDI): String? {
        val played = frets.indices.filter { frets[it] >= 0 && it < tuning.size }
        if (played.size < 2) return null
        return nameOf(played.map { Math.floorMod(tuning[it] + frets[it], 12) })
    }

    /** Names the chord made by sounding the MIDI notes [midis] together (in any order), or null when it isn't one the app knows. */
    fun identifyMidi(midis: Collection<Int>): String? {
        if (midis.size < 2) return null
        return nameOf(midis.sorted().map { Math.floorMod(it, 12) })
    }

    /** [notes] are pitch classes 0..11, lowest sounding note first. */
    private fun nameOf(notes: List<Int>): String? {
        val set = notes.toSet()
        val bass = notes.first() // the first played string is the lowest, as the strings run low to high

        var best: Pair<Int, String>? = null // lower score is better
        for (root in set) {
            for ((rank, q) in QUALITIES.withIndex()) {
                val chord = q.intervals.map { Math.floorMod(root + it, 12) }.toSet()
                if (!chord.containsAll(set)) continue
                val missing = chord - set
                val fifth = Math.floorMod(root + 7, 12)
                val onlyFifthMissing = missing.isEmpty() || (missing == setOf(fifth) && chord.size > 2)
                if (!onlyFifthMissing) continue
                val score = (if (root == bass) 0 else 100) + (if (missing.isEmpty()) 0 else 10) + rank
                if (best == null || score < best.first) best = score to (SHARPS[root].let { n -> if (n.contains('#') && root in FLAT_PREFERRED) FLATS[root] else n } + q.symbol + if (root != bass) "/" + SHARPS[bass] else "")
            }
        }
        return best?.second
    }

    /** Roots that read more naturally as flats (Bb, Eb, Ab) when a chord is named. */
    private val FLAT_PREFERRED = setOf(3, 8, 10)
}
