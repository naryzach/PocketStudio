package com.naryzach.pocketstudio.music

/**
 * Generates fingerings for any root and a long list of chord kinds. Open-position voicings come first (they sound best), then the movable
 * barre shapes built on the E and A strings, then the shapes on the D string and the C shape, each sorted up the neck.
 */
object ChordVoicings {
    private const val X = -100

    /** Open-position voicings, which sound better than a barre shape wherever one exists. Keyed by canonical (sharp) name. */
    private val OPEN: Map<String, String> = mapOf(
        // major, minor
        "C" to "x32010", "D" to "xx0232", "E" to "022100", "G" to "320003", "A" to "x02220",
        "Am" to "x02210", "Dm" to "xx0231", "Em" to "022000",
        // sevenths
        "C7" to "x32310", "D7" to "xx0212", "E7" to "020100", "G7" to "320001", "A7" to "x02020", "B7" to "x21202",
        "Am7" to "x02010", "Dm7" to "xx0211", "Em7" to "020000", "Bm7" to "x20202",
        "Cmaj7" to "x32000", "Dmaj7" to "xx0222", "Fmaj7" to "xx3210", "Gmaj7" to "320002", "Amaj7" to "x02120", "Emaj7" to "021100",
        // suspended and added notes
        "Dsus2" to "xx0230", "Dsus4" to "xx0233", "Asus2" to "x02200", "Asus4" to "x02230", "Esus4" to "022200", "Gsus4" to "330013",
        "Csus4" to "x33011", "Esus2" to "024400",
        "Cadd9" to "x32030", "Gadd9" to "320203", "Aadd9" to "x02420", "Eadd9" to "022102",
        // sixths and ninths
        "A6" to "x02222", "C6" to "x32210", "D6" to "xx0202", "E6" to "022120", "G6" to "320000",
        "Am6" to "x02212", "Em6" to "022020", "Dm6" to "xx0201",
        "E9" to "020102", "A9" to "x02423", "Am9" to "x02413", "Em9" to "020002",
        "A7sus4" to "x02030", "D7sus4" to "xx0213", "E7sus4" to "020200", "G7sus4" to "330011",
        // diminished and augmented
        "Adim" to "x0121x", "Ddim" to "xx0131", "Ddim7" to "xx0101", "Adim7" to "x01212",
        "Am7b5" to "x0101x", "Em7b5" to "010030", "Dm7b5" to "xx0111",
        "Caug" to "x32110", "Eaug" to "032110", "Aaug" to "x03221", "Daug" to "xx0332", "Gaug" to "321003",
        // power chords
        "E5" to "022xxx", "A5" to "x022xx", "D5" to "xx023x",
        // slash chords with an easy bass note
        "G/B" to "x20003", "D/F#" to "200232", "C/G" to "332010", "Am/G" to "302210", "C/B" to "x22010", "C/E" to "032010",
        "D/A" to "x00232", "Am/E" to "002210", "E/G#" to "422100", "A/C#" to "x42220", "D/C" to "x30232",
    )

    private class Form(val rootString: Int, val patterns: Map<String, IntArray>)

    private fun p(vararg v: Int) = v

    /** Root on the low E string: the "E shape" family. Offsets from the fret the root sits on. */
    private val E_FORM = Form(
        0,
        mapOf(
            "" to p(0, 2, 2, 1, 0, 0), "m" to p(0, 2, 2, 0, 0, 0), "7" to p(0, 2, 0, 1, 0, 0), "m7" to p(0, 2, 0, 0, 0, 0),
            "maj7" to p(0, 2, 1, 1, 0, 0), "6" to p(0, 2, 2, 1, 2, 0), "m6" to p(0, 2, 2, 0, 2, 0), "9" to p(0, 2, 0, 1, 0, 2),
            "m9" to p(0, 2, 0, 0, 0, 2), "sus4" to p(0, 2, 2, 2, 0, 0), "sus2" to p(0, 2, 4, 4, 0, 0), "7sus4" to p(0, 2, 0, 2, 0, 0),
            "aug" to p(0, 3, 2, 1, 1, 0), "5" to p(0, 2, 2, X, X, X), "add9" to p(0, 2, 2, 1, 0, 2), "maj9" to p(0, 2, 1, 1, 0, 2),
            "m7b5" to p(0, 1, 0, 0, X, X), "dim" to p(0, 1, 2, 0, X, X),
        ),
    )

    /** Root on the A string: the "A shape" family. */
    private val A_FORM = Form(
        1,
        mapOf(
            "" to p(X, 0, 2, 2, 2, 0), "m" to p(X, 0, 2, 2, 1, 0), "7" to p(X, 0, 2, 0, 2, 0), "m7" to p(X, 0, 2, 0, 1, 0),
            "maj7" to p(X, 0, 2, 1, 2, 0), "6" to p(X, 0, 2, 2, 2, 2), "m6" to p(X, 0, 2, 2, 1, 2), "9" to p(X, 0, 2, 4, 2, 3),
            "m9" to p(X, 0, 2, 4, 1, 3), "maj9" to p(X, 0, -1, 1, 0, 0), "add9" to p(X, 0, 2, 4, 2, 0), "sus4" to p(X, 0, 2, 2, 3, 0),
            "sus2" to p(X, 0, 2, 2, 0, 0), "7sus4" to p(X, 0, 2, 0, 3, 0), "dim" to p(X, 0, 1, 2, 1, X), "dim7" to p(X, 0, 1, 2, 1, 2),
            "m7b5" to p(X, 0, 1, 0, 1, X), "aug" to p(X, 0, 3, 2, 2, 1), "5" to p(X, 0, 2, 2, X, X),
        ),
    )

    /** Root on the D string, four strings: the "D shape" family, bright and high. */
    private val D_FORM = Form(
        2,
        mapOf(
            "" to p(X, X, 0, 2, 3, 2), "m" to p(X, X, 0, 2, 3, 1), "7" to p(X, X, 0, 2, 1, 2), "m7" to p(X, X, 0, 2, 1, 1),
            "maj7" to p(X, X, 0, 2, 2, 2), "6" to p(X, X, 0, 2, 0, 2), "m6" to p(X, X, 0, 2, 0, 1),
            "sus4" to p(X, X, 0, 2, 3, 3), "sus2" to p(X, X, 0, 2, 3, 0), "dim" to p(X, X, 0, 1, 3, 1), "aug" to p(X, X, 0, 3, 3, 2),
            "m7b5" to p(X, X, 0, 1, 1, 1), "5" to p(X, X, 0, 2, 3, X),
        ),
    )

    /** The C shape, moved up the neck (its root is on the A string, three frets above the shape's start). */
    private val C_FORM = Form(
        3,
        mapOf(
            "" to p(X, 3, 2, 0, 1, 0), "7" to p(X, 3, 2, 3, 1, 0), "maj7" to p(X, 3, 2, 0, 0, 0), "add9" to p(X, 3, 2, 0, 3, 0),
        ),
    )

    private val PRIMARY = listOf(E_FORM, A_FORM)
    private val ALTERNATE = listOf(D_FORM, C_FORM)

    private fun parseOpen(text: String): ChordShape {
        val clean = text.replace(" ", "")
        return ChordShape.of(IntArray(6) { if (clean[it] == 'x') -1 else clean[it] - '0' })
    }

    /** The open-position voicing of [chord], if it has one (a slash chord is looked up as written, then without its bass note). */
    fun openShape(chord: String): ChordShape? {
        val withBass = ChordShapes.canonicalName(chord, withBass = true) ?: return null
        val plain = ChordShapes.canonicalName(chord) ?: return null
        return (OPEN[withBass] ?: OPEN[plain])?.let(::parseOpen)
    }

    /** The fret a form must be played at so that its root is [root], or -1 when it would not fit within the first 15 frets. */
    private fun fretFor(form: Form, root: Int): Int {
        val raw = when (form.rootString) {
            0 -> Math.floorMod(root - 4, 12)
            1 -> Math.floorMod(root - 9, 12)
            2 -> Math.floorMod(root - 2, 12)
            else -> { val f = Math.floorMod(root - 9, 12) - 3; if (f < 0) f + 12 else f } // C shape: the root is 3 frets above its start
        }
        return raw
    }

    private fun build(pattern: IntArray, fret: Int): ChordShape? {
        val frets = IntArray(6) { if (pattern[it] == X) -1 else pattern[it] + fret }
        val played = frets.filterIndexed { i, _ -> pattern[i] != X }
        return if (played.max() > 15 || played.min() < 0) null else ChordShape.of(frets)
    }

    /** Every fingering the app can make for [chord], best first. Empty when the kind of chord has no template. */
    fun of(chord: String): List<ChordShape> {
        val parsed = Chords.parseChord(chord) ?: return emptyList()
        val quality = ChordShapes.canonicalQuality(parsed.quality)
        val result = ArrayList<ChordShape>()
        openShape(chord)?.let(result::add)
        for (group in listOf(PRIMARY, ALTERNATE)) {
            val found = ArrayList<Pair<Int, ChordShape>>()
            for (form in group) {
                val pattern = form.patterns[quality] ?: continue
                val fret = fretFor(form, parsed.root)
                build(pattern, fret)?.let { found.add(fret to it) }
            }
            found.sortedBy { it.first }.forEach { result.add(it.second) }
        }
        return result.distinct()
    }
}
