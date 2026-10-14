package com.naryzach.pocketstudio.music

/** A piece of a lyric line: the chord that starts it (if any) and the words sung over it. */
data class LyricSegment(val chord: String?, val text: String)

sealed interface LyricLine {
    data object Blank : LyricLine
    data class Heading(val name: String) : LyricLine
    data class Words(val segments: List<LyricSegment>) : LyricLine {
        val hasChords get() = segments.any { it.chord != null }
    }
}

/**
 * Chords live in the lyrics as `[Am]` (the ChordPro convention): `[Am]Walking down the [G]road`. A bracket that holds a chord name is a
 * chord; any other bracket (`[Verse]`, `[Chorus]`) is a section heading, so the two never get confused.
 */
object Chords {
    private val SHARPS = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLATS = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    /** For a chord written without a sharp or flat, the spelling most guitarists expect (A# is Bb, D# is Eb, but F# stays F#). */
    private val COMMON = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
    private val NATURAL = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)

    private val CHORD = Regex("^([A-G])([#b]?)((?:maj|min|dim|aug|sus|add|m|M|[0-9]|[#b+°ø()-])*)(?:/([A-G])([#b]?))?$")
    private val BRACKET = Regex("\\[([^\\]]*)]")

    class Parsed(val root: Int, val flat: Boolean?, val quality: String, val bass: Int?, val bassFlat: Boolean?)

    fun parseChord(token: String): Parsed? {
        val m = CHORD.matchEntire(token.trim()) ?: return null
        val (letter, accidental, quality, bassLetter, bassAccidental) = m.destructured
        fun index(l: String, a: String) = Math.floorMod(NATURAL.getValue(l[0]) + when (a) { "#" -> 1; "b" -> -1; else -> 0 }, 12)
        fun style(a: String): Boolean? = when (a) { "#" -> false; "b" -> true; else -> null }
        return Parsed(
            root = index(letter, accidental), flat = style(accidental), quality = quality,
            bass = bassLetter.takeIf { it.isNotEmpty() }?.let { index(it, bassAccidental) },
            bassFlat = style(bassAccidental),
        )
    }

    fun isChord(token: String) = parseChord(token) != null

    private fun noteName(index: Int, flat: Boolean?): String = when (flat) {
        true -> FLATS[index]
        false -> SHARPS[index]
        null -> COMMON[index]
    }

    /** Moves a chord up (or down, when negative) by [semitones]: `transpose("G/B", 2)` is `A/C#`. Anything that isn't a chord is returned as is. */
    fun transpose(chord: String, semitones: Int): String {
        val p = parseChord(chord) ?: return chord
        val sb = StringBuilder(noteName(Math.floorMod(p.root + semitones, 12), p.flat)).append(p.quality)
        p.bass?.let { sb.append('/').append(noteName(Math.floorMod(it + semitones, 12), p.bassFlat ?: p.flat)) }
        return sb.toString()
    }

    /** The shape to finger with a capo on [capo]: the chords sound as written, so the hand plays them [capo] semitones lower. */
    fun shapeWithCapo(chord: String, capo: Int): String = if (capo <= 0) chord else transpose(chord, -capo)

    /** Rewrites every chord in [lyrics] by [semitones]; headings and words are untouched. */
    fun transposeText(lyrics: String, semitones: Int): String =
        if (semitones == 0) lyrics
        else BRACKET.replace(lyrics) { m -> if (isChord(m.groupValues[1])) "[" + transpose(m.groupValues[1], semitones) + "]" else m.value }

    /** The lyrics with the chords taken out (headings stay): for list previews and word counts. */
    fun stripChords(lyrics: String): String =
        BRACKET.replace(lyrics) { m -> if (isChord(m.groupValues[1])) "" else m.value }

    /** Every distinct chord in [lyrics], in the order they first appear. */
    fun chordsIn(lyrics: String): List<String> =
        BRACKET.findAll(lyrics).map { it.groupValues[1].trim() }.filter { isChord(it) }.distinct().toList()

    fun parseLine(line: String): LyricLine {
        if (line.isBlank()) return LyricLine.Blank
        val trimmed = line.trim()
        if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.count { it == '[' } == 1) {
            val inner = trimmed.substring(1, trimmed.length - 1)
            if (!isChord(inner)) return LyricLine.Heading(inner.trim())
        }
        val segments = ArrayList<LyricSegment>()
        var chord: String? = null
        val text = StringBuilder()
        var last = 0
        fun flush() { if (chord != null || text.isNotEmpty()) segments.add(LyricSegment(chord, text.toString())); text.clear() }
        for (m in BRACKET.findAll(line)) {
            text.append(line, last, m.range.first)
            last = m.range.last + 1
            val inner = m.groupValues[1].trim()
            if (isChord(inner)) { flush(); chord = inner } else text.append(m.value)
        }
        text.append(line, last, line.length)
        flush()
        return LyricLine.Words(segments)
    }

    fun parseLyrics(lyrics: String): List<LyricLine> = lyrics.lines().map(::parseLine)

    /**
     * Which capo position (0..7) leaves the most chords as open-position shapes, so the song is easiest to play. Ties go to the lower capo.
     */
    fun suggestCapo(chords: List<String>): Int {
        if (chords.isEmpty()) return 0
        var best = 0
        var bestScore = -1
        for (capo in 0..7) {
            val score = chords.count { ChordShapes.isOpen(shapeWithCapo(it, capo)) }
            if (score > bestScore) { bestScore = score; best = capo }
        }
        return best
    }

    /** The diatonic chords of a major or minor key, for quick insertion: `C` gives C Dm Em F G Am. */
    fun keyChords(key: String): List<String> {
        val p = parseChord(key) ?: return emptyList()
        val minor = p.quality.startsWith("m") && !p.quality.startsWith("maj")
        val offsets = if (minor) listOf(0 to "m", 3 to "", 5 to "m", 7 to "m", 8 to "", 10 to "") else listOf(0 to "", 2 to "m", 4 to "m", 5 to "", 7 to "", 9 to "m")
        return offsets.map { (o, q) -> noteName(Math.floorMod(p.root + o, 12), p.flat) + q }
    }
}

/** How a chord is fingered. [frets] runs from the low E string to the high e: -1 muted, 0 open. */
class ChordShape(val frets: IntArray, val baseFret: Int)

object ChordShapes {
    private const val X = -100

    /** Open-position voicings, which sound better than a barre shape wherever one exists. */
    private val OPEN: Map<String, String> = mapOf(
        "C" to "x32010", "D" to "xx0232", "E" to "022100", "G" to "320003", "A" to "x02220",
        "Am" to "x02210", "Dm" to "xx0231", "Em" to "022000",
        "C7" to "x32310", "D7" to "xx0212", "E7" to "020100", "G7" to "320001", "A7" to "x02020", "B7" to "x21202",
        "Am7" to "x02010", "Dm7" to "xx0211", "Em7" to "020000",
        "Cmaj7" to "x32000", "Dmaj7" to "xx0222", "Fmaj7" to "xx3210", "Gmaj7" to "320002", "Amaj7" to "x02120", "Emaj7" to "021100",
        "Dsus2" to "xx0230", "Dsus4" to "xx0233", "Asus2" to "x02200", "Asus4" to "x02230", "Esus4" to "022200", "Gsus4" to "330013",
        "Cadd9" to "x32030", "Gadd9" to "320203",
        "G/B" to "x20003", "D/F#" to "200232", "C/G" to "332010", "Am/G" to "302210", "C/B" to "x22010",
    )

    private val E_SHAPES = mapOf(
        "" to intArrayOf(0, 2, 2, 1, 0, 0), "m" to intArrayOf(0, 2, 2, 0, 0, 0), "7" to intArrayOf(0, 2, 0, 1, 0, 0),
        "m7" to intArrayOf(0, 2, 0, 0, 0, 0), "maj7" to intArrayOf(0, 2, 1, 1, 0, 0), "5" to intArrayOf(0, 2, 2, X, X, X),
        "sus4" to intArrayOf(0, 2, 2, 2, 0, 0),
    )
    private val A_SHAPES = mapOf(
        "" to intArrayOf(X, 0, 2, 2, 2, 0), "m" to intArrayOf(X, 0, 2, 2, 1, 0), "7" to intArrayOf(X, 0, 2, 0, 2, 0),
        "m7" to intArrayOf(X, 0, 2, 0, 1, 0), "maj7" to intArrayOf(X, 0, 2, 1, 2, 0), "5" to intArrayOf(X, 0, 2, 2, X, X),
        "sus4" to intArrayOf(X, 0, 2, 2, 3, 0), "sus2" to intArrayOf(X, 0, 2, 2, 0, 0),
    )

    private val QUALITY_ALIAS = mapOf(
        "maj" to "", "M" to "", "min" to "m", "-" to "m", "min7" to "m7", "-7" to "m7", "M7" to "maj7", "sus" to "sus4", "add2" to "sus2",
    )

    private fun canonicalQuality(q: String) = QUALITY_ALIAS[q] ?: q

    /** `C`, `F#m7`, `Bb` in one canonical spelling (sharps), which is how the open table is keyed. */
    private fun key(chord: String, withBass: Boolean): String? {
        val p = Chords.parseChord(chord) ?: return null
        val root = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")[p.root]
        val bass = if (withBass) p.bass?.let { "/" + listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")[it] } else null
        return root + canonicalQuality(p.quality) + (bass ?: "")
    }

    /** True when the chord has an open-position voicing (no barre): the measure the capo suggestion uses. */
    fun isOpen(chord: String): Boolean {
        val withBass = key(chord, withBass = true) ?: return false
        val plain = key(chord, withBass = false) ?: return false
        return OPEN.containsKey(withBass) || OPEN.containsKey(plain)
    }

    fun shape(chord: String): ChordShape? {
        val p = Chords.parseChord(chord) ?: return null
        val full = key(chord, withBass = true)!!
        val plain = key(chord, withBass = false)!!
        OPEN[full]?.let { return fromText(it) }
        OPEN[plain]?.let { return fromText(it) }
        val quality = canonicalQuality(p.quality)
        val eFret = Math.floorMod(p.root - 4, 12)
        val aFret = Math.floorMod(p.root - 9, 12)
        val e = E_SHAPES[quality]
        val a = A_SHAPES[quality]
        val useE = when {
            e == null && a == null -> return null
            a == null -> true
            e == null -> false
            else -> eFret <= aFret
        }
        val (pattern, fret) = if (useE) e!! to eFret else a!! to aFret
        return build(IntArray(6) { if (pattern[it] == X) -1 else pattern[it] + fret })
    }

    private fun fromText(text: String): ChordShape = build(IntArray(6) { if (text[it] == 'x') -1 else text[it] - '0' })

    private fun build(frets: IntArray): ChordShape {
        val played = frets.filter { it > 0 }
        val base = if (played.isEmpty() || played.max() <= 4) 1 else played.min()
        return ChordShape(frets, base)
    }
}
