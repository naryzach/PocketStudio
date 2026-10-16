package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.Synth
import com.naryzach.pocketstudio.music.ChordMatcher
import com.naryzach.pocketstudio.music.ChordVoicing
import com.naryzach.pocketstudio.music.ChromaAnalyzer
import com.naryzach.pocketstudio.music.Fft
import com.naryzach.pocketstudio.music.NoteEvent
import com.naryzach.pocketstudio.music.Timbre
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ChordEarTest {
    private val rate = 44100

    /** Plays [midis] together for a second and a half and hands back the middle of it as floats, as the microphone would. */
    private fun heard(midis: List<Int>, timbre: Timbre = Timbre.PIANO, sound: KeySound = KeySound.GRAND, strum: Double = 0.0, noise: Double = 0.0): FloatArray {
        val events = midis.mapIndexed { i, m -> NoteEvent(i * strum, 1.5, m, 0.8f, timbre) }
        val pcm = Synth.render(events, Synth.RATE, tailSec = 0.2, sound = sound)
        val from = (0.35 * Synth.RATE).toInt()
        val out = FloatArray(16384) { pcm[(from + it).coerceAtMost(pcm.size - 1)] / 32768f }
        if (noise > 0) { val rnd = Random(7); for (i in out.indices) out[i] += (rnd.nextGaussian() * noise).toFloat() }
        return out
    }

    private fun listen(samples: FloatArray, sampleRate: Int = Synth.RATE): ChordMatcher.Candidate? {
        val a = ChromaAnalyzer(sampleRate)
        val chroma = a.analyze(samples)
        return ChordMatcher.rank(chroma, a.bass, 1).firstOrNull()
    }

    @Test
    fun theFftFindsASineWhereItIs() {
        val n = 4096
        val re = DoubleArray(n) { sin(2 * PI * 440.0 * it / 44100.0) }
        val im = DoubleArray(n)
        Fft.transform(re, im)
        val mag = DoubleArray(n / 2) { Math.hypot(re[it], im[it]) }
        val peak = mag.indices.maxBy { mag[it] }
        assertEquals(440.0, peak * 44100.0 / n, 44100.0 / n)
    }

    @Test
    fun silenceAndRoomHissAreNotAChord() {
        val a = ChromaAnalyzer(rate)
        assertTrue(a.analyze(FloatArray(16384)).all { it == 0.0 })
        val rnd = Random(1)
        val hiss = FloatArray(16384) { (rnd.nextGaussian() * 0.001).toFloat() }
        assertTrue(a.analyze(hiss).all { it == 0.0 })
        assertTrue(ChordMatcher.rank(DoubleArray(12)).isEmpty())
    }

    @Test
    fun aSingleNoteIsReadAsThatPitchClass() {
        for (midi in listOf(40, 48, 57, 60, 69, 76)) {
            val a = ChromaAnalyzer(Synth.RATE)
            val chroma = a.analyze(heard(listOf(midi)))
            assertEquals("midi $midi", midi % 12, chroma.indices.maxBy { chroma[it] })
        }
    }

    private val kinds = listOf("", "m", "7", "m7", "maj7", "sus4", "sus2", "dim", "5")

    @Test
    fun everyKindOfChordOnEveryRootIsNamedFromAPiano() {
        var right = 0
        var total = 0
        val misses = ArrayList<String>()
        for (root in 0 until 12) for (kind in kinds) {
            val name = com.naryzach.pocketstudio.music.Spelling.name(root, root in setOf(3, 8, 10)) + kind
            val got = listen(heard(ChordVoicing.midis(name)))
            total++
            if (got != null && got.root == root && got.symbol == kind) right++ else misses.add("$name heard as ${got?.name}")
        }
        println("piano: $right / $total  misses: $misses")
        assertTrue("$right of $total right; $misses", right >= total * 0.9)
    }

    @Test
    fun majorAndMinorAreNeverMixedUp() {
        for (root in 0 until 12) {
            val major = listen(heard(ChordVoicing.midis(com.naryzach.pocketstudio.music.Spelling.name(root, root in setOf(3, 8, 10)))))!!
            val minor = listen(heard(ChordVoicing.midis(com.naryzach.pocketstudio.music.Spelling.name(root, root in setOf(3, 8, 10)) + "m")))!!
            assertEquals("major on $root", "", major.symbol)
            assertEquals("minor on $root", "m", minor.symbol)
            assertEquals(root, major.root); assertEquals(root, minor.root)
        }
    }

    @Test
    fun aStrummedGuitarIsNamedToo() {
        // open chords as a guitar plays them (low string first), with a strum and a little room noise
        val shapes = mapOf(
            "C" to listOf(48, 52, 55, 60, 64), "G" to listOf(43, 47, 50, 55, 59, 67), "D" to listOf(50, 57, 62, 66),
            "A" to listOf(45, 52, 57, 61, 64), "E" to listOf(40, 47, 52, 56, 59, 64), "Am" to listOf(45, 52, 57, 60, 64),
            "Em" to listOf(40, 47, 52, 55, 59, 64), "Dm" to listOf(50, 57, 62, 65), "F" to listOf(41, 48, 53, 57, 60, 65),
        )
        var right = 0
        val misses = ArrayList<String>()
        for ((name, notes) in shapes) {
            val got = listen(heard(notes, Timbre.PLUCK, strum = 0.015, noise = 0.003))
            if (got?.name == name) right++ else misses.add("$name heard as ${got?.name}")
        }
        println("guitar: $right / ${shapes.size} misses: $misses")
        assertTrue("$right of ${shapes.size}; $misses", right >= shapes.size - 1)
    }

    @Test
    fun theBassNoteSaysWhichRootAChordWithSharedNotesHas() {
        // Am7 and C6 are the same four notes; whichever is lowest is the root
        val am7 = listen(heard(listOf(45, 57, 60, 64, 67)))
        assertTrue("got ${am7?.name}", am7?.root == 9 && am7.symbol == "m7")
        val c6 = listen(heard(listOf(48, 55, 57, 64, 72)))
        assertTrue("got ${c6?.name}", c6?.root == 0 && c6.symbol == "6")
    }

    @Test
    fun thePitchOfARecordingMayBeAFewCentsOff() {
        // 20 cents flat all the way across (a guitar a little out of tune, a different A reference)
        val flat = 2.0.let { Math.pow(2.0, -20.0 / 1200.0) }
        val pcm = heard(ChordVoicing.midis("G"))
        val resampled = FloatArray(pcm.size) { i -> val pos = i * flat; val i0 = pos.toInt(); if (i0 + 1 < pcm.size) pcm[i0] + (pcm[i0 + 1] - pcm[i0]) * (pos - i0).toFloat() else 0f }
        val got = listen(resampled)
        assertTrue("got ${got?.name}", got?.root == 7 && got.symbol == "")
        assertTrue(abs(got!!.score) <= 1.1)
    }
}
