package com.naryzach.pocketstudio.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The click of a recording and its count-in, worked out one sample at a time on the audio thread, so the click, the start of the recording
 * and the backing all begin on the same sample. [countInBeats] clicks are heard first; the next click is the first beat of the recording
 * (the take starts on it), and the clicks go on at the tempo after that. The first beat of each bar is the accented one.
 */
internal class RecordClock(private val rate: Int, bpm: Int, val countInBeats: Int, private val beatsPerBar: Int = 4) {
    val beatFrames: Double = rate * 60.0 / bpm.coerceIn(MIN_BPM, MAX_BPM)

    private var untilBeat = 0.0
    private var beats = 0

    /** The recording has begun (its first beat has been handed out). */
    val started get() = beats > countInBeats

    /** The count-in as it is shown: 4 from the start until the second click, then 3, 2, 1; 0 once the recording has begun. */
    val countInLeft get() = if (started) 0 else countInBeats - maxOf(beats, 1) + 1

    /** The next sample: [CLICK] when a beat falls on it, with [ACCENT] on the first beat of a bar and [START] on the beat the recording starts on. */
    fun next(): Int {
        var flags = 0
        if (untilBeat <= 0.0) {
            val index = beats++
            untilBeat += beatFrames
            flags = CLICK
            if (Math.floorMod(index - countInBeats, beatsPerBar) == 0) flags = flags or ACCENT
            if (index == countInBeats) flags = flags or START
        }
        untilBeat -= 1.0
        return flags
    }

    /** How many samples from now the recording starts; 0 once it has. */
    fun framesToStart(): Double = if (started) 0.0 else untilBeat + (countInBeats - beats) * beatFrames

    companion object {
        const val CLICK = 1
        const val ACCENT = 2
        const val START = 4
        const val MIN_BPM = 30
        const val MAX_BPM = 300

        /** A short tick: a sine that dies away in a few milliseconds. The accent is higher. */
        fun blip(rate: Int, hz: Double): FloatArray = FloatArray((rate * 0.04).toInt()) { i ->
            val t = i.toDouble() / rate
            (sin(2 * PI * hz * t) * exp(-t / 0.009) * 0.4).toFloat()
        }
    }
}
