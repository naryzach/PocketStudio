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
