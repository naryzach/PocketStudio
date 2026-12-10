package com.naryzach.pocketstudio.music

import kotlin.math.abs

/** What the keys are called: a white key by its letter (the Cs with their octave, C4 being middle C), a black key by its sharp and its flat. */
object KeyNames {
    private val WHITE = mapOf(0 to "C", 2 to "D", 4 to "E", 5 to "F", 7 to "G", 9 to "A", 11 to "B")
    private val SHARP = mapOf(1 to "C#", 3 to "D#", 6 to "F#", 8 to "G#", 10 to "A#")
    private val FLAT = mapOf(1 to "Db", 3 to "Eb", 6 to "Gb", 8 to "Ab", 10 to "Bb")

    fun isC(midi: Int) = Math.floorMod(midi, 12) == 0

    /** "C4" for the Cs, the plain letter for the other white keys, and "" for a black key. */
    fun white(midi: Int): String {
        val letter = WHITE[Math.floorMod(midi, 12)] ?: return ""
        return if (isC(midi)) letter + (midi / 12 - 1) else letter
    }

    fun sharp(midi: Int): String = SHARP[Math.floorMod(midi, 12)].orEmpty()
    fun flat(midi: Int): String = FLAT[Math.floorMod(midi, 12)].orEmpty()
}

/**
 * An on-screen keyboard: [octaves] octaves of keys starting at the C [lowMidi], plus the C on top, in a box [width] by [height].
 * Which keys there are, where they sit, and which one a touch lands on (black keys sit on top of the white ones).
 */
class KeyboardGeometry(val lowMidi: Int, val octaves: Int, val width: Float, val height: Float) {
    class Black(val midi: Int, val centerX: Float)

    val topMidi = lowMidi + 12 * octaves

    /** MIDI note of each white key, left to right. */
    val whites: List<Int> = (lowMidi..topMidi).filter { !isBlack(it) }
    val keyWidth = width / whites.size
    val blackWidth = keyWidth * 0.6f
    val blackHeight = height * 0.62f

    val blacks: List<Black> = (lowMidi..topMidi).filter { isBlack(it) }.map { m ->
        val leftWhite = whites.indexOf(m - 1)
        // real black keys are not all centered on the line between two white keys
        val nudge = when (Math.floorMod(m, 12)) { 1 -> -0.08f; 3 -> 0.08f; 6 -> -0.1f; 10 -> 0.1f; else -> 0f }
        Black(m, (leftWhite + 1 + nudge) * keyWidth)
    }

    fun whiteLeft(index: Int) = index * keyWidth

    /** The key under ([x], [y]), or null off the keyboard. */
    fun keyAt(x: Float, y: Float): Int? {
        if (x < 0f || x >= width || y < 0f || y > height) return null
        if (y <= blackHeight) blacks.firstOrNull { abs(x - it.centerX) <= blackWidth / 2 }?.let { return it.midi }
        return whites[(x / keyWidth).toInt().coerceIn(0, whites.size - 1)]
    }

    /** Touching nearer the front of a key plays it harder. */
    fun velocityAt(y: Float): Float = (0.4f + 0.55f * (y / height)).coerceIn(0.35f, 0.95f)

    companion object {
        fun isBlack(midi: Int) = Math.floorMod(midi, 12) in intArrayOf(1, 3, 6, 8, 10)

        const val LOWEST_C = 24   // C1
        const val HIGHEST = 108   // C8

        /** The lowest C that still leaves room for [octaves] octaves and the top key. */
        fun clampLow(low: Int, octaves: Int): Int {
            val c = low - Math.floorMod(low, 12)
            return c.coerceIn(LOWEST_C, HIGHEST - 12 * octaves)
        }

        /** How many octaves fit across [widthDp], with each white key at least [minKeyDp] wide. */
        fun octavesFor(widthDp: Float, minKeyDp: Float = 34f): Int = if (widthDp >= minKeyDp * 22) 3 else 2
    }
}
