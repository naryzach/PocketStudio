package com.naryzach.pocketstudio.music

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** One note played on the on-screen piano or drum kit: when it started and how long it was held (milliseconds from the start of the take), the key, and how hard (1..127). */
@Serializable
data class MidiNote(val start: Int, val dur: Int, val midi: Int, val vel: Int = 100)

/** A key going down or up while a take was being recorded, [frame] samples into it. */
class KeyMark(val on: Boolean, val midi: Int, val velocity: Float, val frame: Long)

/** Keeping the notes of a take as text. */
object MidiCodec {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(MidiNote.serializer())

    fun encode(notes: List<MidiNote>): String = json.encodeToString(serializer, notes)

    /** The notes in [text]; none when it is empty or cannot be read. */
    fun decode(text: String): List<MidiNote> = if (text.isBlank()) emptyList() else runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyList())
}

/** What can be done with the notes of a take. All pure, so it is tested. */
object MidiTools {
    const val MIN_DUR_MS = 30

    /** Pairs each key going down with the key coming up and gives the notes, in the order they started. A key still down at the end is held to the end. */
    fun fromKeyMarks(marks: List<KeyMark>, totalFrames: Long, rate: Int): List<MidiNote> {
        val open = HashMap<Int, KeyMark>()
        val out = ArrayList<MidiNote>()
        fun ms(frame: Long) = (frame * 1000.0 / rate).roundToInt()
        fun close(on: KeyMark, atFrame: Long) {
            val start = ms(on.frame)
            out.add(MidiNote(start, (ms(atFrame) - start).coerceAtLeast(MIN_DUR_MS), on.midi, (on.velocity * 127).roundToInt().coerceIn(1, 127)))
        }
        for (m in marks) {
            if (m.on) { open.remove(m.midi)?.let { close(it, m.frame) }; open[m.midi] = m }
            else open.remove(m.midi)?.let { close(it, m.frame) }
        }
        for (on in open.values) close(on, totalFrames)
        return out.sortedWith(compareBy({ it.start }, { it.midi }))
    }

    fun lengthMs(notes: List<MidiNote>): Int = notes.maxOfOrNull { it.start + it.dur } ?: 0

    /** The notes as sound to play: [speed] 2 plays twice as fast (and the notes keep their pitch, which is the point), [transpose] shifts every note by semitones. */
    fun toEvents(notes: List<MidiNote>, speed: Double = 1.0, transpose: Int = 0): List<NoteEvent> =
        notes.map { n ->
            NoteEvent(n.start / 1000.0 / speed, (n.dur / 1000.0 / speed).coerceAtLeast(0.03), (n.midi + transpose).coerceIn(0, 127), n.vel / 127f, Timbre.PIANO)
        }

    /** The same notes played at [speed] (twice as fast: half as long), written into the notes themselves. */
    fun stretched(notes: List<MidiNote>, speed: Double): List<MidiNote> =
        notes.map { MidiNote((it.start / speed).roundToInt(), (it.dur / speed).roundToInt().coerceAtLeast(MIN_DUR_MS), it.midi, it.vel) }

    fun transposed(notes: List<MidiNote>, semitones: Int): List<MidiNote> = notes.map { it.copy(midi = (it.midi + semitones).coerceIn(0, 127)) }

    /** [ms] moved to the nearest multiple of [grid] (a grid of 0 or less leaves it alone). */
    fun snap(ms: Int, grid: Int): Int = if (grid <= 0) ms else (ms.toDouble() / grid).roundToInt() * grid

    /** Every note starting on the grid; held notes keep their length (at least one grid step). */
    fun quantized(notes: List<MidiNote>, grid: Int): List<MidiNote> =
        notes.map { it.copy(start = snap(it.start, grid), dur = if (grid > 0) maxOf(grid, snap(it.dur, grid)) else it.dur) }
}
