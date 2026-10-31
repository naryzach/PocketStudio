package com.naryzach.pocketstudio.audio

import com.naryzach.pocketstudio.music.ChordVoicing
import com.naryzach.pocketstudio.music.MidiNote
import com.naryzach.pocketstudio.music.MidiTools
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Ready-made loops: drum beats, bass lines and synth pads, made on the spot to fit a session's tempo and chords (nothing is sampled).
 * A loop is a list of notes plus the sound that plays them, so it is kept like a piano take: the notes can be opened in the note editor.
 * Everything here is pure, so it is tested; the screen only picks a style and asks for it.
 */
object Loops {
    const val BEATS = 4
    const val MIN_BPM = 40
    const val MAX_BPM = 240
    const val MAX_BARS = 32

    /** How long a drum hit is written to last; the drums ring out on their own, this is only how long the note looks in the editor. */
    private const val DRUM_HIT_MS = 120

    /** How long what is still ringing at the end of the loop is given to fade, folded back onto the start so the loop joins up. */
    private const val TAIL_SEC = 1.5

    /** The kinds of loop, and how loud the loudest moment of one is made when it is added to a mix (pads sit behind drums). */
    enum class Kind(val label: String, val targetPeak: Float) {
        PAD("Pads", 0.35f), DRUMS("Drums", 0.55f), BASS("Bass", 0.5f),
    }

    class Style(val id: String, val kind: Kind, val label: String, val blurb: String, val sound: KeySound)

    val STYLES = listOf(
        Style("warm", Kind.PAD, "Warm pad", "Slow, soft chords that glide from one to the next", KeySound.PAD),
        Style("shimmer", Kind.PAD, "High shimmer", "The chords an octave up, thin and airy", KeySound.PAD),
        Style("organ", Kind.PAD, "Organ", "Steady organ chords, one a bar", KeySound.ORGAN),
        Style("stabs", Kind.PAD, "Offbeat stabs", "Short, bright chords between the beats", KeySound.LEAD),
        Style("arp", Kind.PAD, "Arpeggio", "The notes of each chord rippling up and down", KeySound.LEAD),

        Style("rock", Kind.DRUMS, "Rock", "Kick on 1 and 3, snare on 2 and 4, steady hats", KeySound.DRUMS),
        Style("pop", Kind.DRUMS, "Pop", "Light and clean, with a clap on the backbeat", KeySound.DRUMS),
        Style("hiphop", Kind.DRUMS, "Hip-hop", "Laid-back boom-bap with swung hats", KeySound.DRUMS),
        Style("funk", Kind.DRUMS, "Funk", "Busy sixteenth hats and ghost notes on the snare", KeySound.DRUMS),
        Style("house", Kind.DRUMS, "Four on the floor", "Kick on every beat, open hat in between", KeySound.DRUMS),
        Style("shuffle", Kind.DRUMS, "Shuffle", "A swinging triplet feel, like the blues", KeySound.DRUMS),
        Style("ballad", Kind.DRUMS, "Ballad", "Slow half-time: one big snare in the middle of the bar", KeySound.DRUMS),

        Style("long", Kind.BASS, "Long roots", "One low note a bar, holding the chord down", KeySound.BASS),
        Style("fifths", Kind.BASS, "Root and fifth", "The root, then the fifth halfway through", KeySound.BASS),
        Style("eighths", Kind.BASS, "Driving eighths", "Eight pumping notes a bar", KeySound.BASS),
        Style("sync", Kind.BASS, "Syncopated", "Off-beat hits with octave jumps", KeySound.BASS),
        Style("walk", Kind.BASS, "Walking", "Four steps a bar, leading into the next chord", KeySound.BASS),
    )

    fun style(id: String): Style? = STYLES.firstOrNull { it.id == id }
    fun of(kind: Kind): List<Style> = STYLES.filter { it.kind == kind }

    /** What the layer is called in the session: "Rock beat", "Walking bass", "Warm pad". */
    fun takeName(style: Style): String = when (style.kind) {
        Kind.DRUMS -> "${style.label} beat"
        Kind.BASS -> "${style.label} bass"
        Kind.PAD -> style.label
    }

    /** How many bars a loop of [chordCount] chords is first set to: a whole round of the chords, in a length that suits drums too. */
    fun defaultBars(chordCount: Int): Int = when {
        chordCount <= 4 -> 4
        chordCount <= 8 -> 8
        chordCount == 12 -> 12
        else -> chordCount.coerceAtMost(MAX_BARS).let { if (it <= 16) 16 else it }
    }

    /** A finished loop: its notes (milliseconds from the start), the sound, and exactly how long it lasts, a whole number of bars. */
    class Made(val style: Style, val notes: List<MidiNote>, val lengthMs: Int, val bpm: Int, val bars: Int) {
        val sound: KeySound get() = style.sound
    }

    /**
     * Makes [style] at [bpm] for [bars] bars of 4/4. The chords are used one a bar, round and round (a drum loop ignores them). A chord that
     * is not one is skipped; with none left the loop is in C.
     */
    fun make(style: Style, chordNames: List<String>, bpm: Int, bars: Int): Made {
        val tempo = bpm.coerceIn(MIN_BPM, MAX_BPM)
        val n = bars.coerceIn(1, MAX_BARS)
        val chords = chordNames.mapNotNull(::chordOf).ifEmpty { listOfNotNull(chordOf("C")) }
        val perBar = (0 until n).map { chords[it % chords.size] }
        val notes = when (style.kind) {
            Kind.PAD -> pad(style, perBar, tempo)
            Kind.DRUMS -> drums(style, n, tempo)
            Kind.BASS -> bass(style, perBar, tempo)
        }
        return Made(style, notes.sortedWith(compareBy({ it.start }, { it.midi })), ms(n * BEATS.toDouble(), tempo), tempo, n)
    }

    /**
     * The loop as sound, mono at the app's rate, exactly as long as the loop. What is still ringing at the end (a cymbal, a pad letting go)
     * is added to the beginning, so going round again has no gap and no click.
     */
    fun render(made: Made): ShortArray {
        val total = ceil(made.lengthMs / 1000.0 * Synth.RATE).toInt()
        val long = Synth.render(MidiTools.toEvents(made.notes), Synth.RATE, tailSec = TAIL_SEC, sound = made.sound, liveGain = MidiRender.LIVE_GAIN)
        val sum = IntArray(total)
        for (i in long.indices) sum[i % total] += long[i]
        return ShortArray(total) { sum[it].coerceIn(-32768, 32767).toShort() }
    }

    fun peak(pcm: ShortArray): Float = (pcm.maxOfOrNull { abs(it.toInt()) } ?: 0) / 32768f

    /** The level to give the layer in a mix so its loudest moment lands where this kind of loop belongs. */
    fun mixVolume(pcm: ShortArray, kind: Kind): Float {
        val p = peak(pcm)
        return if (p < 0.001f) 1f else (kind.targetPeak / p).coerceIn(0.2f, 1.5f)
    }

    fun scaled(pcm: ShortArray, volume: Float): ShortArray = ShortArray(pcm.size) { (pcm[it] * volume).roundToInt().coerceIn(-32768, 32767).toShort() }

    // ---- chords ---------------------------------------------------------------------------------------------------

    internal class Chord(val root: Int, val bass: Int, val intervals: List<Int>) {
        val pitchClasses: List<Int> = intervals.map { Math.floorMod(root + it, 12) }.distinct()
    }

    internal fun chordOf(name: String): Chord? = ChordVoicing.parts(name)?.let { Chord(it.root, it.bass, it.intervals) }

    /** The chord tones as MIDI numbers, lowest first, for each chord in turn, kept inside [low]..[high] and moving as little as possible from one chord to the next. */
    internal fun voiceLead(chords: List<Chord>, low: Int, high: Int): List<List<Int>> {
        val centre = (low + high) / 2.0
        val out = ArrayList<List<Int>>()
        var previous: List<Int>? = null
        for (c in chords) {
            val choices = c.pitchClasses.map { pc -> (low..high).filter { it % 12 == pc } }
            var best: List<Int> = emptyList()
            var bestScore = Double.MAX_VALUE
            fun search(i: Int, picked: IntArray) {
                if (i == choices.size) {
                    val v = picked.sorted()
                    val span = (v.last() - v.first()).toDouble()
                    val prev = previous
                    val score = if (prev == null) abs(v.average() - centre) + 0.3 * span
                    else v.sumOf { n -> prev.minOf { abs(it - n) } }.toDouble() + 0.4 * span
                    if (score < bestScore) { bestScore = score; best = v }
                    return
                }
                for (n in choices[i]) { picked[i] = n; search(i + 1, picked) }
            }
            search(0, IntArray(choices.size))
            out.add(best)
            previous = best
        }
        return out
    }

    /** The root of [pitchClass] in the range of a bass guitar's lowest octave (E1 to D#2). */
    internal fun lowRoot(pitchClass: Int): Int = 28 + Math.floorMod(pitchClass - 28, 12)

    // ---- time -----------------------------------------------------------------------------------------------------

    private fun ms(beats: Double, bpm: Int): Int = (beats * 60000.0 / bpm).roundToInt()

    private fun note(startBeats: Double, durBeats: Double, midi: Int, velocity: Float, bpm: Int): MidiNote {
        val start = ms(startBeats, bpm)
        val end = ms(startBeats + durBeats, bpm)
        return MidiNote(start, (end - start).coerceAtLeast(MidiTools.MIN_DUR_MS), midi, (velocity * 127).roundToInt().coerceIn(1, 127))
    }

    // ---- pads -----------------------------------------------------------------------------------------------------

    private fun pad(style: Style, perBar: List<Chord>, bpm: Int): List<MidiNote> {
        val (low, high) = when (style.id) {
            "shimmer" -> 67 to 86
            "arp" -> 60 to 83
            else -> 55 to 74
        }
        // the chords are taken round twice and the second time kept, so the first chord is led to from the last one and the loop joins up
        val voicings = voiceLead(perBar + perBar, low, high).takeLast(perBar.size)
        return when (style.id) {
            "stabs" -> voicings.flatMapIndexed { bar, v ->
                (0 until BEATS).flatMap { beat -> v.map { note(bar * 4.0 + beat + 0.5, 0.3, it, 0.75f, bpm) } }
            }
            "arp" -> voicings.flatMapIndexed { bar, v ->
                val up = v + (v.first() + 12)
                val cycle = up + up.drop(1).dropLast(1).reversed()
                (0 until 8).map { i -> note(bar * 4.0 + i * 0.5, 0.45, cycle[i % cycle.size], if (i % 2 == 0) 0.8f else 0.6f, bpm) }
            }
            "shimmer" -> held(voicings, bpm, 0.55f)
            else -> held(voicings, bpm, 0.7f)
        }
    }

    /** One chord a bar, held for the whole bar; a note two chords in a row share is held through instead of struck again, which is what makes a pad glide. */
    private fun held(voicings: List<List<Int>>, bpm: Int, velocity: Float): List<MidiNote> {
        class Open(val midi: Int, val startBeat: Double, var endBeat: Double)
        val finished = ArrayList<Open>()
        val open = HashMap<Int, Open>()
        for ((bar, v) in voicings.withIndex()) {
            val start = bar * 4.0
            for (m in open.keys.filter { it !in v }) finished.add(open.remove(m)!!)
            for (m in v) {
                val o = open[m]
                if (o != null) o.endBeat = start + 4.0 else open[m] = Open(m, start, start + 4.0)
            }
        }
        finished.addAll(open.values)
        return finished.map { note(it.startBeat, it.endBeat - it.startBeat, it.midi, velocity, bpm) }
    }

    // ---- drums ----------------------------------------------------------------------------------------------------

    /** One drum's hits across a bar: a character a step, '.' for none or a digit 1-9 for how hard. */
    internal class Lane(val midi: Int, val steps: String)

    /** [perBar] steps to a bar (16 sixteenths, or 12 triplet eighths for a shuffle); [swing] pushes every second step later, as a fraction of a step. */
    internal class DrumPattern(val perBar: Int, val swing: Double, val lanes: List<Lane>)

    private const val KICK = 36
    private const val SNARE = 38
    private const val CLAP = 39
    private const val HAT = 42
    private const val OPEN_HAT = 46

    internal val DRUM_PATTERNS: Map<String, DrumPattern> = mapOf(
        "rock" to DrumPattern(16, 0.0, listOf(Lane(KICK, "9.......9.7....."), Lane(SNARE, "....9.......9..."), Lane(HAT, "7.5.6.5.7.5.6.5."))),
        "pop" to DrumPattern(16, 0.0, listOf(Lane(KICK, "9.....5.9.5....."), Lane(SNARE, "....9.......9..."), Lane(CLAP, "....5.......5..."), Lane(HAT, "7.5.7.5.7.5.7.5."))),
        "hiphop" to DrumPattern(16, 0.18, listOf(Lane(KICK, "9.....6..9.6...."), Lane(SNARE, "....9.......9..."), Lane(HAT, "7.3.7.3.7.3.7.35"))),
        "funk" to DrumPattern(16, 0.0, listOf(Lane(KICK, "9..5..6...9.5..."), Lane(SNARE, "....9..3.3..9..3"), Lane(HAT, "7353735373537353"))),
        "house" to DrumPattern(16, 0.0, listOf(Lane(KICK, "9...9...9...9..."), Lane(CLAP, "....7.......7..."), Lane(OPEN_HAT, "..8...8...8...8."), Lane(HAT, ".3.3.3.3.3.3.3.3"))),
        "shuffle" to DrumPattern(12, 0.0, listOf(Lane(KICK, "9.....7....."), Lane(SNARE, "...9.....9.."), Lane(HAT, "7.57.57.57.5"))),
        "ballad" to DrumPattern(16, 0.0, listOf(Lane(KICK, "9.....5.....5..."), Lane(SNARE, "........8......."), Lane(HAT, "4.3.4.3.4.3.4.3."))),
    )

    private fun drums(style: Style, bars: Int, bpm: Int): List<MidiNote> {
        val p = DRUM_PATTERNS[style.id] ?: return emptyList()
        val step = BEATS.toDouble() / p.perBar
        val out = ArrayList<MidiNote>()
        for (bar in 0 until bars) for (lane in p.lanes) for ((i, c) in lane.steps.withIndex()) {
            val strength = c.digitToIntOrNull() ?: continue
            val at = bar * 4.0 + i * step + if (i % 2 == 1) p.swing * step else 0.0
            val start = ms(at, bpm)
            out.add(MidiNote(start, DRUM_HIT_MS, lane.midi, (strength / 9f * 127).roundToInt().coerceIn(1, 127)))
        }
        return out
    }

    // ---- bass -----------------------------------------------------------------------------------------------------

    /** The sixteenth steps of a bar the syncopated bass plays on, how hard, and which of them jump an octave. */
    private val SYNC_STEPS = intArrayOf(0, 3, 6, 8, 11, 14)
    private val SYNC_STRENGTH = floatArrayOf(0.95f, 0.7f, 0.8f, 0.9f, 0.7f, 0.8f)
    private val SYNC_OCTAVE = intArrayOf(0, 0, 12, 0, 0, 12)

    private fun bass(style: Style, perBar: List<Chord>, bpm: Int): List<MidiNote> {
        val out = ArrayList<MidiNote>()
        for ((bar, c) in perBar.withIndex()) {
            val b = bar * 4.0
            val root = lowRoot(c.bass)
            val next = lowRoot(perBar[(bar + 1) % perBar.size].bass)
            fun add(beat: Double, dur: Double, midi: Int, velocity: Float) { out.add(note(b + beat, dur, midi, velocity, bpm)) }
            when (style.id) {
                "long" -> add(0.0, 3.92, root, 0.85f)
                "fifths" -> { add(0.0, 1.9, root, 0.9f); add(2.0, 1.9, root + 7, 0.75f) }
                "eighths" -> for (i in 0 until 8) add(i * 0.5, 0.45, root, if (i % 2 == 0) 0.9f else 0.65f)
                "sync" -> for (i in SYNC_STEPS.indices) add(SYNC_STEPS[i] * 0.25, 0.4, root + SYNC_OCTAVE[i], SYNC_STRENGTH[i])
                "walk" -> {
                    // root, third, fifth, and a step from the side the next chord's root is on
                    val third = root + c.intervals.getOrElse(1) { 4 }
                    val fifth = root + c.intervals.getOrElse(2) { 7 }
                    val approach = if (next > root) next - 1 else if (next < root) next + 1 else next - 1
                    add(0.0, 0.95, root, 0.9f); add(1.0, 0.95, third, 0.7f); add(2.0, 0.95, fifth, 0.75f); add(3.0, 0.95, approach, 0.7f)
                }
            }
        }
        return out
    }
}
