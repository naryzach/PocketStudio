package com.naryzach.pocketstudio.music

/** How notes are spelled: with sharps or with flats, and (for a seven-note scale) with each letter used once. */
object Spelling {
    private val SHARP = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLAT = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
    private val LETTERS = listOf('C', 'D', 'E', 'F', 'G', 'A', 'B')
    private val NATURAL = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    fun name(pc: Int, flats: Boolean): String = (if (flats) FLAT else SHARP)[Math.floorMod(pc, 12)]

    /** The twelve roots as they are usually written when picking one. */
    val ROOTS = listOf("C", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

    fun pitchClass(root: String): Int = ROOTS.indexOf(root).takeIf { it >= 0 } ?: SHARP.indexOf(root).takeIf { it >= 0 } ?: FLAT.indexOf(root).coerceAtLeast(0)

    /** A root written with a flat in its name (Db, Eb ...) prefers flats for the rest of its notes. */
    fun prefersFlats(root: String) = root.length > 1 && root[1] == 'b' || root == "F"

    /**
     * The names of notes [pcs] starting on [root], each note on the letter [offsets] steps above the root's (a seven-note scale uses every
     * letter once: D major is D E F# G A B C#). Falls back to plain names when that would need a double accidental.
     */
    fun spell(root: String, pcs: List<Int>, offsets: List<Int>): List<String> {
        val start = LETTERS.indexOf(root[0])
        if (start < 0 || offsets.size != pcs.size) return pcs.map { name(it, prefersFlats(root)) }
        val out = ArrayList<String>()
        for (i in pcs.indices) {
            val letterIndex = (start + offsets[i]) % 7
            val diff = Math.floorMod(pcs[i] - NATURAL[letterIndex] + 6, 12) - 6
            val letter = LETTERS[letterIndex]
            out.add(
                when (diff) {
                    0 -> "$letter"; 1 -> "$letter#"; -1 -> "${letter}b"
                    else -> return pcs.map { name(it, prefersFlats(root)) }
                },
            )
        }
        return out
    }
}

/** A key: a tonic (0..11, C = 0) and major or (natural) minor. */
data class MusicKey(val tonic: Int, val minor: Boolean) {
    /** Keys like F, Bb, Eb, Ab, Db (and Dm, Gm, Cm ...) are written with flats, the others with sharps. */
    val flats: Boolean
        get() = if (minor) tonic in setOf(0, 2, 3, 5, 7, 10) else tonic in setOf(1, 3, 5, 8, 10)

    val tonicName: String get() = Spelling.name(tonic, flats)
    val name: String get() = tonicName + if (minor) "m" else ""

    /** The major key with the same notes (for a minor key) or the key itself. */
    val relativeMajor: MusicKey get() = MusicKey(if (minor) Math.floorMod(tonic + 3, 12) else tonic, false)
    val relativeMinor: MusicKey get() = MusicKey(if (minor) tonic else Math.floorMod(tonic + 9, 12), true)

    val scale: List<Int> get() = (if (minor) Theory.NATURAL_MINOR else Theory.MAJOR).map { Math.floorMod(tonic + it, 12) }

    companion object {
        /** "C", "Am", "F#", "Bbm" ... */
        fun parse(text: String): MusicKey? {
            val t = text.trim()
            if (t.isEmpty()) return null
            val minor = t.endsWith("m")
            val root = if (minor) t.dropLast(1) else t
            val pc = Spelling.ROOTS.indexOf(root).takeIf { it >= 0 } ?: listOf("C#", "D#", "G#", "A#").indexOf(root).takeIf { it >= 0 }?.let { intArrayOf(1, 3, 8, 10)[it] } ?: return null
            return MusicKey(pc, minor)
        }
    }
}

/** One chord of a key: where it stands (a Roman numeral), what it is called, and what it does. */
class DegreeChord(val degree: Int, val roman: String, val name: String, val root: Int, val symbol: String, val role: String)

/** The circle of fifths: twelve major keys round the outside, the minor key sharing each one's notes inside it. */
object Circle {
    /** Clockwise from the top. */
    val MAJOR_LABELS = listOf("C", "G", "D", "A", "E", "B", "F#/Gb", "Db", "Ab", "Eb", "Bb", "F")
    val MINOR_LABELS = listOf("Am", "Em", "Bm", "F#m", "C#m", "G#m", "Ebm", "Bbm", "Fm", "Cm", "Gm", "Dm")

    /** The place (0..11, clockwise from the top) of [key] on the circle; a minor key sits with its relative major. */
    fun positionOf(key: MusicKey): Int = Math.floorMod(key.relativeMajor.tonic * 7, 12)

    fun keyAt(position: Int, minor: Boolean): MusicKey {
        val p = Math.floorMod(position, 12)
        val major = Math.floorMod(p * 7, 12)
        return if (minor) MusicKey(Math.floorMod(major + 9, 12), true) else MusicKey(major, false)
    }

    class Signature(val count: Int, val sharps: Boolean, val notes: List<String>) {
        val text: String
            get() = when (count) {
                0 -> "no sharps or flats"
                else -> "$count ${if (sharps) "sharp" else "flat"}${if (count == 1) "" else "s"}: ${notes.joinToString(" ")}"
            }
    }

    private val SHARP_ORDER = listOf("F#", "C#", "G#", "D#", "A#", "E#", "B#")
    private val FLAT_ORDER = listOf("Bb", "Eb", "Ab", "Db", "Gb", "Cb", "Fb")

    fun signature(position: Int): Signature {
        val p = Math.floorMod(position, 12)
        return if (p <= 6) Signature(p, true, SHARP_ORDER.take(p)) else Signature(12 - p, false, FLAT_ORDER.take(12 - p))
    }

    /** The positions that hold the chords of the key at [position]: the key itself, the one a fifth below (IV) and a fifth above (V). */
    fun neighbors(position: Int): Triple<Int, Int, Int> = Triple(Math.floorMod(position - 1, 12), Math.floorMod(position, 12), Math.floorMod(position + 1, 12))
}

object Theory {
    val MAJOR = listOf(0, 2, 4, 5, 7, 9, 11)
    val NATURAL_MINOR = listOf(0, 2, 3, 5, 7, 8, 10)

    private val MAJOR_ROMAN = listOf("I", "ii", "iii", "IV", "V", "vi", "vii°")
    private val MINOR_ROMAN = listOf("i", "ii°", "III", "iv", "v", "VI", "VII")
    private val MAJOR_TRIAD = listOf("", "m", "m", "", "", "m", "dim")
    private val MINOR_TRIAD = listOf("m", "dim", "", "m", "m", "", "")
    private val MAJOR_SEVENTH = listOf("maj7", "m7", "m7", "maj7", "7", "m7", "m7b5")
    private val MINOR_SEVENTH = listOf("m7", "m7b5", "maj7", "m7", "m7", "maj7", "7")
    private val MAJOR_ROLE = listOf("home", "leads on", "leads on", "away from home", "wants to go home", "the relative minor", "pulls to home")
    private val MINOR_ROLE = listOf("home", "pulls on", "the relative major", "away from home", "gentle tension", "the sixth", "the flat seventh")

    /** The seven chords built on the notes of [key], as triads or (with [sevenths]) four-note chords. */
    fun diatonic(key: MusicKey, sevenths: Boolean = false): List<DegreeChord> {
        val roman = if (key.minor) MINOR_ROMAN else MAJOR_ROMAN
        val triads = if (key.minor) MINOR_TRIAD else MAJOR_TRIAD
        val fours = if (key.minor) MINOR_SEVENTH else MAJOR_SEVENTH
        val roles = if (key.minor) MINOR_ROLE else MAJOR_ROLE
        val scale = key.scale
        return scale.mapIndexed { i, root ->
            val symbol = if (sevenths) fours[i] else triads[i]
            val numeral = if (sevenths) when (symbol) {
                "7", "m7" -> roman[i] + "7"
                "maj7" -> roman[i] + "maj7"
                "m7b5" -> roman[i].replace("°", "") + "ø7"
                else -> roman[i]
            } else roman[i]
            DegreeChord(i + 1, numeral, Spelling.name(root, key.flats) + symbol, root, symbol, roles[i])
        }
    }

    // ---- progressions written as Roman numerals ---------------------------------------------------------------

    class Progression(val name: String, val minor: Boolean, val steps: List<String>, val blurb: String)

    val PROGRESSIONS = listOf(
        Progression("Pop", false, listOf("I", "V", "vi", "IV"), "The four chords behind a huge number of songs"),
        Progression("Fifties", false, listOf("I", "vi", "IV", "V"), "Doo-wop: home, relative minor, away, tension"),
        Progression("Sad pop", false, listOf("vi", "IV", "I", "V"), "The pop loop starting on the minor"),
        Progression("Folk", false, listOf("I", "IV", "V", "I"), "Three chords and home again"),
        Progression("Canon", false, listOf("I", "V", "vi", "iii", "IV", "I", "IV", "V"), "Pachelbel's walk down and back up"),
        Progression("Jazz ii-V-I", false, listOf("ii7", "V7", "Imaj7"), "The cadence jazz is built on"),
        Progression("12-bar blues", false, listOf("I7", "I7", "I7", "I7", "IV7", "IV7", "I7", "I7", "V7", "IV7", "I7", "V7"), "The shape of the blues"),
        Progression("Minor pop", true, listOf("i", "VI", "III", "VII"), "A minor key loop that lifts"),
        Progression("Andalusian", true, listOf("i", "VII", "VI", "V"), "Flamenco's falling line"),
        Progression("Minor blues", true, listOf("i7", "i7", "i7", "i7", "iv7", "iv7", "i7", "i7", "VI", "V7", "i7", "V7"), "Twelve bars in the minor"),
    )

    /**
     * Turns a Roman numeral ("V", "vi", "IV7", "Imaj7", "ii7", "bVII") into a chord name in [key]. The numeral counts steps of the key's own scale;
     * capitals are major chords, small letters minor, and a ° or "dim" a diminished one. Null for something that isn't a numeral.
     */
    fun resolve(key: MusicKey, token: String): String? {
        val m = Regex("^([b#]?)([ivIV]+)(.*)$").matchEntire(token.trim()) ?: return null
        val accidental = when (m.groupValues[1]) { "b" -> -1; "#" -> 1; else -> 0 }
        val numeral = m.groupValues[2]
        val degree = listOf("i", "ii", "iii", "iv", "v", "vi", "vii").indexOf(numeral.lowercase()).takeIf { it >= 0 } ?: return null
        val upper = numeral[0].isUpperCase()
        val suffix = m.groupValues[3]
        val root = Math.floorMod((if (key.minor) NATURAL_MINOR else MAJOR)[degree] + key.tonic + accidental, 12)
        val symbol = when {
            suffix.contains("ø") || suffix.contains("m7b5") -> "m7b5"
            suffix.contains("°") || suffix.contains("dim") -> if (suffix.contains("7")) "dim7" else "dim"
            suffix.contains("maj7") -> "maj7"
            suffix.contains("7") -> if (upper) "7" else "m7"
            else -> if (upper) "" else "m"
        }
        val flats = if (accidental < 0) true else if (accidental > 0) false else key.flats
        return Spelling.name(root, flats) + symbol
    }

    /** The chord names of a list of numerals in [key] (an unreadable numeral is skipped). */
    fun resolveAll(key: MusicKey, tokens: List<String>): List<String> = tokens.mapNotNull { resolve(key, it) }
}

/** The notes of a chord as MIDI numbers for playing it: a bass note, then the chord close together above it. */
object ChordVoicing {
    /** What a chord is made of: its root (0..11), the note under it (the root, unless written over another, "C/G"), and the steps above the root. */
    class Parts(val root: Int, val bass: Int, val intervals: List<Int>)

    private fun intervalsOf(p: Chords.Parsed): List<Int>? {
        val quality = ChordShapes.canonicalQuality(p.quality)
        return ChordTheory.QUALITIES.firstOrNull { it.symbol == quality }?.intervals ?: if (quality == "dim7") listOf(0, 3, 6, 9) else null
    }

    /** The parts of [chord], or null when it isn't a chord this app knows. */
    fun parts(chord: String): Parts? {
        val p = Chords.parseChord(chord) ?: return null
        return Parts(p.root, p.bass ?: p.root, intervalsOf(p) ?: return null)
    }

    fun midis(chord: String): List<Int> {
        val p = Chords.parseChord(chord) ?: return emptyList()
        val intervals = intervalsOf(p) ?: return emptyList()
        val base = 48 + p.root
        // a note written below the one before it (the 9th of an add9) is the same note an octave up
        var previous = -1
        val upper = intervals.map { step ->
            val v = if (step < previous) step + 12 else step
            previous = v
            base + v
        }
        return listOf(36 + p.root) + upper
    }
}

/** The scales on offer: a name, the semitone steps from the root, and a line about how it sounds. */
class ScaleDef(val id: String, val name: String, val intervals: List<Int>, val blurb: String, val letters: List<Int> = intervals.indices.toList())

object Scales {
    val ALL = listOf(
        ScaleDef("major", "Major", listOf(0, 2, 4, 5, 7, 9, 11), "Bright and settled"),
        ScaleDef("minor", "Natural minor", listOf(0, 2, 3, 5, 7, 8, 10), "Dark and serious"),
        ScaleDef("majpent", "Major pentatonic", listOf(0, 2, 4, 7, 9), "Five happy notes that never clash", letters = listOf(0, 1, 2, 4, 5)),
        ScaleDef("minpent", "Minor pentatonic", listOf(0, 3, 5, 7, 10), "The rock and blues workhorse", letters = listOf(0, 2, 3, 4, 6)),
        ScaleDef("blues", "Blues", listOf(0, 3, 5, 6, 7, 10), "Minor pentatonic plus the blue note", letters = listOf(0, 2, 3, 4, 4, 6)),
        ScaleDef("dorian", "Dorian", listOf(0, 2, 3, 5, 7, 9, 10), "Minor with a lift"),
        ScaleDef("phrygian", "Phrygian", listOf(0, 1, 3, 5, 7, 8, 10), "Minor with a Spanish edge"),
        ScaleDef("lydian", "Lydian", listOf(0, 2, 4, 6, 7, 9, 11), "Major with a dreamy raised fourth"),
        ScaleDef("mixolydian", "Mixolydian", listOf(0, 2, 4, 5, 7, 9, 10), "Major with a bluesy flat seventh"),
        ScaleDef("harmminor", "Harmonic minor", listOf(0, 2, 3, 5, 7, 8, 11), "Minor with a pull up to the root"),
        ScaleDef("melminor", "Melodic minor", listOf(0, 2, 3, 5, 7, 9, 11), "Jazz minor"),
        ScaleDef("wholetone", "Whole tone", listOf(0, 2, 4, 6, 8, 10), "Floating, no home note", letters = listOf(0, 1, 2, 3, 4, 5)),
    )

    fun find(id: String): ScaleDef = ALL.firstOrNull { it.id == id } ?: ALL.first()

    fun pitchClasses(root: Int, scale: ScaleDef): List<Int> = scale.intervals.map { Math.floorMod(root + it, 12) }

    /** The notes of [scale] from [root] (a name from [Spelling.ROOTS]), spelled the way a musician would. */
    fun names(root: String, scale: ScaleDef): List<String> =
        Spelling.spell(root, pitchClasses(Spelling.pitchClass(root), scale), scale.letters)

    /** The frets (0..[frets]) on each string where a note of the scale falls, for strings tuned to [tuning] (MIDI, low to high). */
    fun fretboard(root: Int, scale: ScaleDef, tuning: List<Int>, frets: Int = 12): List<List<Int>> {
        val set = pitchClasses(root, scale).toSet()
        return tuning.map { open -> (0..frets).filter { Math.floorMod(open + it, 12) in set } }
    }

    /** The pitch classes to play for a run of the scale: up from the root to the octave, and, with [down], back down again. */
    fun run(root: Int, scale: ScaleDef, down: Boolean): List<Int> {
        val up = pitchClasses(root, scale) + Math.floorMod(root, 12)
        return if (down) up + up.dropLast(1).reversed() else up
    }

    /** The MIDI notes of the run, starting at the first [root] pitch class at or above [low]. */
    fun runMidis(root: Int, scale: ScaleDef, low: Int, down: Boolean): List<Int> {
        val start = low + Math.floorMod(root - low, 12)
        val steps = scale.intervals + 12
        val up = steps.map { start + it }
        return if (down) up + up.dropLast(1).reversed() else up
    }
}

/**
 * Follows a player through a scale: told what pitch class is being heard (null for silence), it says whether it is the next note, a wrong note,
 * or nothing yet. A note counts once it has been heard [needed] times in a row, and only once until it changes or there is silence.
 */
class ScalePractice(val targets: List<Int>, private val needed: Int = 3) {
    enum class Verdict { NONE, RIGHT, WRONG }

    var index = 0
        private set
    var lastWrong: Int? = null
        private set
    val done get() = index >= targets.size
    val next: Int? get() = targets.getOrNull(index)

    private var heard = -1
    private var count = 0
    private var spent = false

    fun hear(pc: Int?): Verdict {
        if (done) return Verdict.NONE
        if (pc == null) { heard = -1; count = 0; spent = false; return Verdict.NONE }
        val p = Math.floorMod(pc, 12)
        if (p != heard) { heard = p; count = 1; spent = false } else count++
        if (spent || count < needed) return Verdict.NONE
        spent = true
        return if (p == targets[index]) { index++; lastWrong = null; Verdict.RIGHT } else { lastWrong = p; Verdict.WRONG }
    }
}

/** Turns chords and scales into notes to play, for hearing them. */
object TheoryPlayback {
    fun barSec(bpm: Int, beatsPerBar: Int = 4): Double = beatsPerBar * 60.0 / bpm.coerceIn(30, 300)

    /** One chord: a bass note then the chord above it, strummed a few milliseconds apart. */
    fun chord(name: String, startSec: Double = 0.0, durSec: Double = 1.6, velocity: Float = 0.7f): List<NoteEvent> =
        ChordVoicing.midis(name).mapIndexed { i, midi ->
            NoteEvent(startSec + i * 0.012, durSec, midi, if (i == 0) velocity + 0.1f else velocity, Timbre.PIANO)
        }

    /** The chords one after another, a bar each. */
    fun progression(chords: List<String>, bpm: Int, beatsPerBar: Int = 4): List<NoteEvent> {
        val bar = barSec(bpm, beatsPerBar)
        return chords.flatMapIndexed { i, c -> chord(c, i * bar, maxOf(bar - 0.1, bar * 0.85)) }
    }

    /** A run of notes, one after another. */
    fun run(midis: List<Int>, noteSec: Double = 0.4): List<NoteEvent> =
        midis.mapIndexed { i, m -> NoteEvent(i * noteSec, noteSec * 0.95, m, 0.75f, Timbre.PIANO) }
}
