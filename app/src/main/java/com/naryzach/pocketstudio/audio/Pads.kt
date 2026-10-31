package com.naryzach.pocketstudio.audio

import com.naryzach.pocketstudio.music.DegreeChord
import com.naryzach.pocketstudio.music.MidiNote
import com.naryzach.pocketstudio.music.MusicKey
import com.naryzach.pocketstudio.music.ScaleDef
import com.naryzach.pocketstudio.music.Spelling
import com.naryzach.pocketstudio.music.Theory
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The pad grid: sixteen pads in four rows of four, in three banks. Drums are one drum or percussion each. Chords are the chords of the key
 * (or of the song), one tap each. Notes are the notes of a scale, so no pad is a wrong one. A pad is only what it sounds like and how it is
 * painted; the screen does the touching. Everything here is pure, so it is tested.
 */
object Pads {
    const val COLS = 4
    const val ROWS = 4
    const val COUNT = COLS * ROWS

    enum class Bank(val label: String, val blurb: String) {
        DRUMS("Drums", "Kick, snare, hats and percussion"),
        CHORDS("Chords", "One tap, one chord. Hold it to let it ring"),
        NOTES("Notes", "Every pad is in the scale, so none is a wrong one"),
    }

    /** What a pad is painted as, so that pads that do the same job look alike. */
    enum class Tone { KICK, SNARE, HAT, TOM, CYMBAL, CLAP, PERC, HOME, AWAY, TENSION, CHORD, ROOT, NOTE }

    /** One pad: the name on it, a small line under that, the keys it plays together, and how it is painted. */
    class Pad(val label: String, val sub: String, val midis: List<Int>, val tone: Tone)

    // ---- drums ------------------------------------------------------------------------------------------------

    /**
     * The drums, rows from the top: cymbals and percussion above, then the toms, then the kick, snare and hats where the thumbs rest, the way a
     * drum machine lays them out.
     */
    fun drums(): List<Pad?> = listOf(
        49, 51, 56, 54,
        70, 63, 64, 37,
        50, 47, 43, 39,
        36, 38, 42, 46,
    ).map { midi -> DrumKit.padFor(midi)?.let { Pad(if (it.kind == DrumKit.Kind.TAMBOURINE) "Tambo" else it.label, "", listOf(it.midi), toneOf(it.kind)) } }

    private fun toneOf(kind: DrumKit.Kind) = when (kind) {
        DrumKit.Kind.KICK -> Tone.KICK
        DrumKit.Kind.SNARE, DrumKit.Kind.RIM -> Tone.SNARE
        DrumKit.Kind.CLOSED_HAT, DrumKit.Kind.OPEN_HAT -> Tone.HAT
        DrumKit.Kind.TOM, DrumKit.Kind.CONGA -> Tone.TOM
        DrumKit.Kind.CRASH, DrumKit.Kind.RIDE -> Tone.CYMBAL
        DrumKit.Kind.CLAP -> Tone.CLAP
        DrumKit.Kind.COWBELL, DrumKit.Kind.TAMBOURINE, DrumKit.Kind.SHAKER -> Tone.PERC
    }

    // ---- chords -----------------------------------------------------------------------------------------------

    /** The lowest and highest key a chord's upper notes are kept between, so every chord sits in the same place and any two sound well together. */
    private const val CHORD_LOW = 55
    private const val CHORD_HIGH = 71

    /** The bass note of a chord sits in the octave from C2. */
    private const val BASS_LOW = 36

    /**
     * A chord as a pad: a bass note, and the chord close together above it, as near the middle of the range as it fits. [lifted] puts the chord an
     * octave higher. Null when [name] isn't a chord this app knows.
     */
    fun chordPad(name: String, sub: String, tone: Tone, lifted: Boolean = false): Pad? {
        val chord = Loops.chordOf(name) ?: return null
        val shift = if (lifted) 12 else 0
        val upper = Loops.voiceLead(listOf(chord), CHORD_LOW + shift, CHORD_HIGH + shift).first()
        val bass = BASS_LOW + Math.floorMod(chord.bass - BASS_LOW, 12)
        return Pad(name, sub, listOf(bass) + upper, tone)
    }

    /** Home chords rest, the second and fourth step away, the fifth and seventh want to come back. */
    private fun toneOfDegree(degree: Int) = when (degree) { 1, 3, 6 -> Tone.HOME; 2, 4 -> Tone.AWAY; else -> Tone.TENSION }

    /** The chords of [key]: the triads in the top two rows, the four-note chords in the bottom two, and the first chord again an octave up at the end of each. */
    fun keyChords(key: MusicKey): List<Pad?> {
        fun family(chords: List<DegreeChord>): List<Pad?> =
            chords.map { chordPad(it.name, it.roman, toneOfDegree(it.degree)) } + chordPad(chords.first().name, "high", Tone.HOME, lifted = true)
        val triads = family(Theory.diatonic(key, sevenths = false))
        val sevenths = family(Theory.diatonic(key, sevenths = true))
        return triads + sevenths
    }

    /** Chords from a list, in order from the top left; a chord this app doesn't know is skipped, and pads left over are empty. Roman numerals are shown when [key] has the chord. */
    fun listChords(names: List<String>, key: MusicKey?): List<Pad?> {
        val known = HashMap<String, DegreeChord>()
        if (key != null) for (sevenths in listOf(false, true)) Theory.diatonic(key, sevenths).forEach { known.putIfAbsent(it.name, it) }
        val pads = names.mapNotNull { n ->
            val d = known[n]
            chordPad(n, d?.roman.orEmpty(), if (d != null) toneOfDegree(d.degree) else Tone.CHORD)
        }.take(COUNT)
        return pads + List(COUNT - pads.size) { null }
    }

    // ---- notes ------------------------------------------------------------------------------------------------

    /** The highest key the notes pads go to. */
    const val TOP_KEY = 108

    /** The first key of the notes pads for [tonic] (0..11) in [octave]: the tonic in that octave, C3 being the C below middle C. */
    fun scaleStart(tonic: Int, octave: Int): Int = 12 * (octave + 1) + Math.floorMod(tonic, 12)

    /** The keys of [scale] going up from [start], one per pad, lowest first. */
    fun scaleKeys(scale: ScaleDef, start: Int, count: Int = COUNT): List<Int> {
        val n = scale.intervals.size
        return List(count) { i -> start + 12 * (i / n) + scale.intervals[i % n] }
    }

    /** The highest octave whose notes all fit under [TOP_KEY]. */
    fun highestOctave(tonic: Int, scale: ScaleDef): Int {
        var octave = 7
        while (octave > 0 && scaleKeys(scale, scaleStart(tonic, octave)).last() > TOP_KEY) octave--
        return octave
    }

    /** The notes of a scale as pads: the lowest at the bottom left, going up along each row and then up a row, so higher is further up. */
    fun notePads(tonic: Int, scale: ScaleDef, octave: Int, flats: Boolean): List<Pad?> {
        val keys = scaleKeys(scale, scaleStart(tonic, octave))
        val pads = keys.map { k ->
            Pad(Spelling.name(k, flats), (Math.floorDiv(k, 12) - 1).toString(), listOf(k), if (Math.floorMod(k - tonic, 12) == 0) Tone.ROOT else Tone.NOTE)
        }
        // the grid is read from the top, and the highest notes are on top
        return (ROWS - 1 downTo 0).flatMap { row -> pads.subList(row * COLS, row * COLS + COLS) }
    }

    // ---- touch and time ---------------------------------------------------------------------------------------

    /** How hard a pad is hit: harder nearer its middle ([fromMiddle] is 0 there and 1 at the edge), or the same every time when [dynamics] is off. */
    fun velocity(fromMiddle: Float, dynamics: Boolean): Float = if (!dynamics) 0.85f else (0.95f - 0.4f * fromMiddle.coerceIn(0f, 1f)).coerceIn(0.5f, 0.95f)

    /** Milliseconds between strikes when a held pad repeats [perBeat] times a beat at [bpm]. */
    fun periodMs(bpm: Int, perBeat: Int): Int = if (perBeat <= 0) 0 else (60000.0 / bpm.coerceAtLeast(1) / perBeat).roundToInt().coerceAtLeast(20)

    /**
     * What was played, tidied for keeping. Keys struck just before the first beat have a start before 0: with [perBeat] above 0 every note is
     * moved onto the grid of that many steps a beat (an early first beat lands on 0), without it a note that ended before 0 is dropped and one
     * that began before it starts at 0, as that is all the recording itself has. The grid is worked out exactly, not in whole milliseconds, so
     * it doesn't drift at a tempo like 97.
     */
    fun settle(notes: List<MidiNote>, bpm: Int, perBeat: Int): List<MidiNote> {
        if (perBeat <= 0) {
            return notes.mapNotNull { n ->
                val end = n.start + n.dur
                when {
                    end <= 0 -> null
                    n.start >= 0 -> n
                    else -> n.copy(start = 0, dur = end)
                }
            }.sortedWith(compareBy({ it.start }, { it.midi }))
        }
        val step = 60000.0 / bpm.coerceAtLeast(1) / perBeat
        fun snap(ms: Int) = (ms / step).roundToInt() * step
        val least = step.roundToInt().coerceAtLeast(1)
        return notes.map { n ->
            val start = snap(n.start).roundToInt().coerceAtLeast(0)
            val end = snap(n.start + n.dur).roundToInt()
            MidiNote(start, max(least, end - start), n.midi, n.vel)
        }.sortedWith(compareBy({ it.start }, { it.midi }))
    }

    /** [spanMs] rounded up to whole bars at [bpm] (4 beats a bar), at least one: a take that is an exact number of bars joins end to end when repeated. */
    fun wholeBarsMs(spanMs: Long, bpm: Int): Long {
        val bar = 4 * 60000.0 / bpm.coerceAtLeast(1)
        return (max(1.0, ceil(spanMs / bar - 1e-9)) * bar).roundToInt().toLong()
    }
}
