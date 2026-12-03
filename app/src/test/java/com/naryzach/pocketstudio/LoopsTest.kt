package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.Loops
import com.naryzach.pocketstudio.audio.Synth
import com.naryzach.pocketstudio.audio.Yin
import com.naryzach.pocketstudio.audio.midiFrequency
import com.naryzach.pocketstudio.music.ChordVoicing
import com.naryzach.pocketstudio.music.MidiNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

class LoopsTest {
    private val pop = listOf("Am", "F", "C", "G")

    private fun style(id: String) = Loops.style(id)!!

    private fun make(id: String, chords: List<String> = pop, bpm: Int = 120, bars: Int = 4) = Loops.make(style(id), chords, bpm, bars)

    // ---- the chords -----------------------------------------------------------------------------------------

    @Test
    fun aChordKnowsItsRootItsBassAndItsSteps() {
        val am7 = ChordVoicing.parts("Am7")!!
        assertEquals(9, am7.root)
        assertEquals(9, am7.bass)
        assertEquals(listOf(0, 3, 7, 10), am7.intervals)
        val slash = ChordVoicing.parts("C/G")!!
        assertEquals(0, slash.root)
        assertEquals(7, slash.bass)
        assertNull(ChordVoicing.parts("Hello"))
        assertNull(ChordVoicing.parts("[Verse]"))
    }

    @Test
    fun voicingsKeepTheChordsNotesInRangeAndMoveLittle() {
        val chords = pop.mapNotNull(Loops::chordOf)
        val voicings = Loops.voiceLead(chords + chords, 55, 74).takeLast(4)
        for ((i, v) in voicings.withIndex()) {
            assertTrue("in range: $v", v.all { it in 55..74 })
            assertEquals("the chord's own notes: $v", chords[i].pitchClasses.toSet(), v.map { it % 12 }.toSet())
            assertEquals(v.sorted(), v)
            if (i > 0) {
                val moved = v.sumOf { n -> voicings[i - 1].minOf { abs(it - n) } }
                assertTrue("chord $i moved $moved: ${voicings[i - 1]} -> $v", moved <= 8)
            }
        }
    }

    // ---- the drums ------------------------------------------------------------------------------------------

    @Test
    fun everyDrumPatternHasOneCharacterPerStep() {
        for (s in Loops.of(Loops.Kind.DRUMS)) {
            val p = Loops.DRUM_PATTERNS[s.id]
            assertNotNull("${s.id} has a pattern", p)
            for (lane in p!!.lanes) {
                assertEquals("${s.id} lane ${lane.midi}", p.perBar, lane.steps.length)
                assertTrue(lane.steps.all { it == '.' || it in '1'..'9' })
            }
        }
    }

    @Test
    fun aRockBeatSitsWhereARockBeatShould() {
        // 120 BPM: a beat is half a second
        val made = make("rock", bars = 2)
        fun starts(midi: Int) = made.notes.filter { it.midi == midi }.map { it.start }
        assertEquals(listOf(0, 1000, 1250, 2000, 3000, 3250), starts(36))
        assertEquals(listOf(500, 1500, 2500, 3500), starts(38))
        assertEquals(16, starts(42).size)
    }

    @Test
    fun aShuffleHasThreeStepsToABeat() {
        val made = make("shuffle", bars = 1, bpm = 60) // a beat is a second, a step a third of one
        assertEquals(listOf(1000, 3000), made.notes.filter { it.midi == 38 }.map { it.start })
        assertEquals(listOf(0, 2000), made.notes.filter { it.midi == 36 }.map { it.start })
    }

    @Test
    fun swungHatsFallLateOnTheOffSteps() {
        val made = make("hiphop", bars = 1, bpm = 60)
        val hats = made.notes.filter { it.midi == 42 }.map { it.start }
        assertTrue(hats.isNotEmpty())
        // on 16ths at 60 BPM a step is 250 ms; the hats on the odd steps are pushed late
        val late = hats.filter { it % 250 != 0 }
        assertTrue("odd-step hats are off the grid: $hats", late.isNotEmpty())
        assertTrue(late.all { it % 250 in 30..60 })
    }

    @Test
    fun drumLoopsIgnoreTheChords() {
        assertEquals(make("funk", listOf("C")).notes.map { Triple(it.start, it.midi, it.vel) }, make("funk", listOf("F#m", "B")).notes.map { Triple(it.start, it.midi, it.vel) })
    }

    // ---- the pads -------------------------------------------------------------------------------------------

    @Test
    fun aPadMovesWithTheChords() {
        val a = make("warm", listOf("C", "G"), bars = 2)
        val b = make("warm", listOf("A", "E"), bars = 2)
        assertTrue(a.notes.map { it.midi } != b.notes.map { it.midi })
        assertTrue(a.notes.all { it.start < a.lengthMs })
    }

    @Test
    fun aNoteTwoChordsShareIsHeldThroughNotStruckAgain() {
        val made = make("warm", listOf("C", "Am"), bars = 2, bpm = 120) // a bar is two seconds
        // C E G then A C E: the C and the E are held right through both bars
        assertEquals(4, made.notes.size)
        assertTrue(made.notes.count { it.dur > 3900 } >= 2)
    }

    @Test
    fun stabsLandBetweenTheBeats() {
        val made = make("stabs", listOf("C"), bars = 1, bpm = 120)
        assertEquals(setOf(250, 750, 1250, 1750), made.notes.map { it.start }.toSet())
    }

    @Test
    fun anArpeggioRipplesThroughTheChord() {
        val made = make("arp", listOf("C"), bars = 1, bpm = 120)
        assertEquals(8, made.notes.size)
        assertEquals(listOf(0, 250, 500, 750, 1000, 1250, 1500, 1750), made.notes.map { it.start })
        assertEquals(3, made.notes.map { it.midi % 12 }.toSet().size)
    }

    // ---- the bass -------------------------------------------------------------------------------------------

    @Test
    fun bassNotesStayLow() {
        for (s in Loops.of(Loops.Kind.BASS)) for (n in make(s.id, bars = 8).notes) assertTrue("${s.id} ${n.midi}", n.midi in 27..52)
    }

    @Test
    fun longRootsPlayTheRootOfEachChordInTurn() {
        // A1, F1, C2, G1
        assertEquals(listOf(33, 29, 36, 31), make("long").notes.map { it.midi })
        assertEquals(listOf(0, 2000, 4000, 6000), make("long").notes.map { it.start })
    }

    @Test
    fun aChordOverAnotherNoteHasThatNoteInTheBass() {
        assertEquals(listOf(31), make("long", listOf("C/G"), bars = 1).notes.map { it.midi })
    }

    @Test
    fun theWalkingBassStepsIntoTheNextChord() {
        val notes = make("walk").notes
        assertEquals(16, notes.size)
        val roots = listOf(33, 29, 36, 31)
        for (bar in 0 until 4) {
            val mine = notes.filter { it.start in bar * 2000 until (bar + 1) * 2000 }
            assertEquals(roots[bar], mine.first().midi)
            val next = roots[(bar + 1) % 4]
            assertEquals("bar $bar leads to $next", 1, abs(mine.last().midi - next))
        }
    }

    // ---- as sound -------------------------------------------------------------------------------------------

    @Test
    fun everyStyleMakesPlayableNotesInAWholeNumberOfBars() {
        for (s in Loops.STYLES) for (bpm in listOf(73, 90, 120, 168)) {
            val made = Loops.make(s, pop, bpm, 4)
            assertTrue("${s.id} has notes", made.notes.isNotEmpty())
            assertEquals("${s.id} @$bpm", (16 * 60000.0 / bpm).roundToInt(), made.lengthMs)
            assertTrue(made.notes.all { it.start in 0 until made.lengthMs && it.dur > 0 && it.midi in 0..127 && it.vel in 1..127 })
            assertEquals(made.notes.sortedBy { it.start }.map { it.start }, made.notes.map { it.start })
        }
    }

    @Test
    fun aLoopIsExactlyAsLongAsItsBars() {
        for (id in listOf("rock", "warm", "walk")) {
            val made = make(id)
            assertEquals(ceil(made.lengthMs / 1000.0 * Synth.RATE).toInt(), Loops.render(made).size)
        }
    }

    @Test
    fun everyStyleIsAudibleAndEvenedOutWhenAdded() {
        for (s in Loops.STYLES) {
            val pcm = Loops.render(Loops.make(s, pop, 100, 4))
            val p = Loops.peak(pcm)
            assertTrue("${s.id} peak $p", p > 0.15f)
            val v = Loops.mixVolume(pcm, s.kind)
            assertTrue("${s.id} volume $v", v in 0.2f..1.5f)
            if (v > 0.2f && v < 1.5f) assertEquals("${s.id} lands on its target", s.kind.targetPeak.toDouble(), (p * v).toDouble(), 0.02)
        }
    }

    @Test
    fun theBassIsAtThePitchOfTheRoot() {
        val pcm = Loops.render(make("long", listOf("A"), bars = 1))
        val window = FloatArray(4096) { pcm[4800 + it] / 32768f }
        val hz = Yin.detect(window, Synth.RATE, minHz = 30f, maxHz = 400f)!!.toDouble()
        assertEquals(midiFrequency(33), hz, midiFrequency(33) * 0.02) // A1, 55 Hz
    }

    @Test
    fun whatRingsPastTheEndComesRoundToTheStart() {
        // a crash struck just before the end of a two-second loop is still ringing when it goes round again
        val made = Loops.Made(style("rock"), listOf(MidiNote(1900, 100, 49, 127)), 2000, 120, 1)
        val pcm = Loops.render(made)
        var sum = 0.0
        for (i in 0 until 14400) sum += (pcm[i] / 32768.0).let { it * it }
        assertTrue("the start rings: ${Math.sqrt(sum / 14400)}", Math.sqrt(sum / 14400) > 0.01)
    }

    @Test
    fun theBassSoundIsPartOfTheKeys() {
        assertEquals(KeySound.BASS, KeySound.byName("BASS"))
        assertEquals(KeySound.BASS, style("long").sound)
    }

    // ---- the settings ---------------------------------------------------------------------------------------

    @Test
    fun theLengthSuitsTheChords() {
        val expected = mapOf(1 to 4, 3 to 4, 4 to 4, 5 to 8, 8 to 8, 10 to 16, 12 to 12, 16 to 16)
        for ((chords, bars) in expected) assertEquals("$chords chords", bars, Loops.defaultBars(chords))
    }

    @Test
    fun loopsAreNamedForWhatTheyAre() {
        assertEquals("Rock beat", Loops.takeName(style("rock")))
        assertEquals("Walking bass", Loops.takeName(style("walk")))
        assertEquals("Warm pad", Loops.takeName(style("warm")))
    }
}
