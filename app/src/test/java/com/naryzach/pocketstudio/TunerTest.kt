package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.Notes
import com.naryzach.pocketstudio.audio.Yin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class TunerTest {
    private val rate = 44100

    /** A plucked-string-like tone: the note plus a few harmonics, which is what makes pitch detection hard. */
    private fun tone(hz: Double, frames: Int = 4096, harmonics: Boolean = true): FloatArray = FloatArray(frames) { i ->
        val t = i.toDouble() / rate
        var v = sin(2 * PI * hz * t)
        if (harmonics) v += 0.5 * sin(2 * PI * 2 * hz * t) + 0.3 * sin(2 * PI * 3 * hz * t)
        (v * 0.3).toFloat()
    }

    private fun assertPitch(hz: Double, tolerance: Double = 0.6) {
        val found = Yin.detect(tone(hz), rate)
        assertNotNull("no pitch found for $hz", found)
        assertEquals(hz, found!!.toDouble(), tolerance)
    }

    @Test
    fun everyOpenGuitarStringIsFound() {
        listOf(82.41, 110.0, 146.83, 196.0, 246.94, 329.63).forEach { assertPitch(it) }
    }

    @Test
    fun highAndLowNotesAreFoundToo() {
        assertPitch(65.41, 0.5)   // low C, below a guitar's low E
        assertPitch(440.0, 1.0)
        assertPitch(880.0, 2.0)
    }

    @Test
    fun aPureSineIsFoundAsWell() {
        assertEquals(220.0, Yin.detect(tone(220.0, harmonics = false), rate)!!.toDouble(), 0.5)
    }

    @Test
    fun silenceAndNoiseGiveNoPitch() {
        assertNull(Yin.detect(FloatArray(4096), rate))
        val random = java.util.Random(7)
        val noise = FloatArray(4096) { (random.nextFloat() - 0.5f) * 0.4f }
        assertNull(Yin.detect(noise, rate))
    }

    @Test
    fun aNoteIsNamedWithItsOctaveAndTheCentsAway() {
        val a = Notes.fromFrequency(440f)
        assertEquals("A4", a.label)
        assertEquals(0f, a.cents, 0.5f)
        assertTrue(a.inTune)
        assertEquals("E2", Notes.fromFrequency(82.41f).label)
        assertEquals("E4", Notes.fromFrequency(329.63f).label)
        assertEquals("C4", Notes.fromFrequency(261.63f).label)
        assertEquals("F#3", Notes.fromFrequency(185f).label)
    }

    @Test
    fun centsSaySharpOrFlat() {
        // 447.7 Hz is 30 cents above A4; a little flat is negative
        val sharp = Notes.fromFrequency(447.7f)
        assertEquals("A4", sharp.label)
        assertEquals(30f, sharp.cents, 1f)
        // exactly halfway between two notes rounds to the upper one, reading as 50 cents flat of it
        assertEquals("A#4", Notes.fromFrequency(452.9f).label)
        val flat = Notes.fromFrequency(435f)
        assertEquals("A4", flat.label)
        assertTrue(flat.cents < -10f)
        assertTrue(!flat.inTune)
    }

    @Test
    fun theNearestStringIsChosenByPitch() {
        assertEquals("E", Notes.nearestString(80f).name)
        assertEquals("A", Notes.nearestString(112f).name)
        assertEquals("G", Notes.nearestString(190f).name)
        assertEquals("e", Notes.nearestString(335f).name)
        assertEquals("D", Notes.nearestString(150f).name)
    }
}
