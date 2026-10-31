package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.DrumKit
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.Pads
import com.naryzach.pocketstudio.audio.RecordClock
import com.naryzach.pocketstudio.music.ChordVoicing
import com.naryzach.pocketstudio.music.MidiNote
import com.naryzach.pocketstudio.music.MusicKey
import com.naryzach.pocketstudio.music.Scales
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PadsTest {
    private val rate = 48000

    private fun names(pads: List<Pads.Pad?>) = pads.map { it?.label }

    // ---- drums ----------------------------------------------------------------------------------------------

    @Test
    fun theDrumBankIsSixteenDifferentDrumsWithTheKickAtTheBottomLeft() {
        val pads = Pads.drums()
        assertEquals(Pads.COUNT, pads.size)
        assertTrue(pads.all { it != null })
        assertEquals(16, pads.map { it!!.midis.single() }.toSet().size)
        assertEquals("Kick", pads[12]!!.label)
        assertEquals("Snare", pads[13]!!.label)
        assertEquals(listOf("Closed hat", "Open hat"), names(pads).subList(14, 16))
    }

    private fun hit(midi: Int, velocity: Float = 0.8f): FloatArray {
        val v = KeySound.DRUMS.voice(midi, velocity, rate)
        val out = ArrayList<Float>()
        var guard = 0
        while (!v.done && guard++ < rate * 3) out.add(v.next())
        return out.toFloatArray()
    }

    @Test
    fun everyDrumOnThePadsMakesAnAudibleSoundThatEnds() {
        val bad = ArrayList<String>()
        for (pad in Pads.drums().filterNotNull()) {
            val samples = hit(pad.midis.single())
            val peak = samples.maxOf { abs(it) }
            println("${pad.label}: peak %.2f, %d ms".format(peak, samples.size * 1000 / rate))
            if (samples.size <= rate / 20 || peak !in 0.2f..0.95f || !samples.all { it.isFinite() }) bad.add("${pad.label} peak $peak, ${samples.size * 1000 / rate} ms")
        }
        assertTrue(bad.toString(), bad.isEmpty())
    }

    @Test
    fun theNewPercussionSoundsLikeWhatItIsCalled() {
        fun crossings(a: FloatArray, from: Int, to: Int): Int { var c = 0; for (i in from + 1 until minOf(to, a.size)) if ((a[i - 1] < 0) != (a[i] < 0)) c++; return c }
        // the high conga rings higher than the low one
        assertTrue(crossings(hit(63), 0, 9600) > crossings(hit(64), 0, 9600))
        // a rim shot is short, a shaker shorter than a tambourine, and both are nothing but noise: far higher than any drum
        assertTrue(hit(37).size < rate / 5)
        assertTrue(hit(70).size < hit(54).size)
        assertTrue(crossings(hit(70), 0, 4800) > 4 * crossings(hit(36), 0, 4800))
        // the cowbell has two notes in it: it is not the same as the tambourine
        assertTrue(hit(56).size > hit(37).size)
        // a General MIDI cowbell used to be a ride; the editor and the pads now agree on what each key is
        assertEquals(DrumKit.Kind.COWBELL, DrumKit.kindOf(56))
        assertEquals(DrumKit.Kind.RIM, DrumKit.kindOf(37))
        assertEquals(DrumKit.Kind.SNARE, DrumKit.kindOf(38))
        assertEquals("Cowbell", DrumKit.padFor(56)!!.label)
        assertEquals(10, DrumKit.PADS.size)
        assertEquals(16, DrumKit.ALL.map { it.midi }.toSet().size)
    }

    // ---- chords ---------------------------------------------------------------------------------------------

    @Test
    fun theChordsOfCMajorFillTheGridInOrder() {
        val pads = Pads.keyChords(MusicKey(0, false))
        assertEquals(Pads.COUNT, pads.size)
        assertEquals(listOf("C", "Dm", "Em", "F", "G", "Am", "Bdim", "C"), names(pads).take(8))
        assertEquals(listOf("Cmaj7", "Dm7", "Em7", "Fmaj7", "G7", "Am7", "Bm7b5", "Cmaj7"), names(pads).drop(8))
        assertEquals(listOf("I", "ii", "iii", "IV", "V", "vi", "vii°", "high"), pads.take(8).map { it!!.sub })
        // home chords, chords that step away, chords that want to come back
        assertEquals(listOf(Pads.Tone.HOME, Pads.Tone.AWAY, Pads.Tone.HOME, Pads.Tone.AWAY, Pads.Tone.TENSION, Pads.Tone.HOME, Pads.Tone.TENSION, Pads.Tone.HOME), pads.take(8).map { it!!.tone })
    }

    @Test
    fun aMinorKeyGivesItsOwnChords() {
        val pads = Pads.keyChords(MusicKey(9, true))
        assertEquals(listOf("Am", "Bdim", "C", "Dm", "Em", "F", "G", "Am"), names(pads).take(8))
        assertTrue(pads.all { it != null })
    }

    @Test
    fun everyKeyHasAPlayableChordOnEveryPad() {
        for (tonic in 0..11) for (minor in listOf(false, true)) {
            val pads = Pads.keyChords(MusicKey(tonic, minor))
            assertTrue("$tonic $minor", pads.all { it != null && it.midis.size >= 4 })
        }
    }

    @Test
    fun aChordPadIsABassNoteUnderTheChordKeptInOnePlace() {
        for (name in listOf("C", "Am", "G7", "Bdim", "Dm7", "F#m", "Bbmaj7", "Esus4")) {
            val pad = Pads.chordPad(name, "", Pads.Tone.CHORD)!!
            val parts = ChordVoicing.parts(name)!!
            val bass = pad.midis.first()
            val upper = pad.midis.drop(1)
            assertTrue("$name bass $bass", bass in 36..47 && Math.floorMod(bass, 12) == parts.bass)
            assertTrue("$name upper $upper", upper.all { it in 55..71 })
            assertEquals("$name is sorted", upper.sorted(), upper)
            // every note of the chord is there, and nothing else
            assertEquals(name, parts.intervals.map { Math.floorMod(parts.root + it, 12) }.toSet(), upper.map { Math.floorMod(it, 12) }.toSet())
        }
    }

    @Test
    fun aLiftedChordIsAnOctaveUpAndASlashChordPutsItsOwnNoteInTheBass() {
        val low = Pads.chordPad("Am", "", Pads.Tone.CHORD)!!
        val high = Pads.chordPad("Am", "", Pads.Tone.CHORD, lifted = true)!!
        assertEquals(low.midis.drop(1).map { Math.floorMod(it, 12) }.toSet(), high.midis.drop(1).map { Math.floorMod(it, 12) }.toSet())
        assertTrue(high.midis.drop(1).average() > low.midis.drop(1).average() + 8)
        assertEquals(4, Math.floorMod(Pads.chordPad("C/E", "", Pads.Tone.CHORD)!!.midis.first(), 12))
        assertNull(Pads.chordPad("Hmm", "", Pads.Tone.CHORD))
    }

    @Test
    fun aListOfChordsStartsAtTheTopLeftAndSkipsWhatIsNotAChord() {
        val pads = Pads.listChords(listOf("Am", "F", "Nope", "C", "G"), MusicKey(0, false))
        assertEquals(Pads.COUNT, pads.size)
        assertEquals(listOf("Am", "F", "C", "G"), names(pads).take(4))
        assertTrue(pads.drop(4).all { it == null })
        // those that are in the key say where
        assertEquals(listOf("vi", "IV", "I", "V"), pads.take(4).map { it!!.sub })
        // one that is not says nothing
        val borrowed = Pads.listChords(listOf("Bb"), MusicKey(0, false)).first()!!
        assertEquals("", borrowed.sub)
        assertEquals(Pads.Tone.CHORD, borrowed.tone)
        assertEquals(Pads.COUNT, Pads.listChords(List(30) { "C" }, null).count { it != null })
    }

    // ---- notes ----------------------------------------------------------------------------------------------

    @Test
    fun theNotesRiseFromTheBottomLeftAndTheHighestAreOnTop() {
        val scale = Scales.find("major")
        val pads = Pads.notePads(0, scale, 3, flats = false)
        assertEquals(Pads.COUNT, pads.size)
        val bottomRow = pads.subList(12, 16).map { it!!.midis.single() }
        assertEquals(listOf(48, 50, 52, 53), bottomRow)
        val topRow = pads.subList(0, 4).map { it!!.midis.single() }
        assertEquals(listOf(69, 71, 72, 74), topRow)
        val all = pads.map { it!!.midis.single() }
        assertEquals(all.sortedDescending().chunked(4).flatMap { it.sorted() }, all)
        assertEquals("C", pads[12]!!.label)
        assertEquals("3", pads[12]!!.sub)
    }

    @Test
    fun theTonicIsMarkedAndNoteNamesFollowTheSpelling() {
        val pads = Pads.notePads(3, Scales.find("minpent"), 3, flats = true)
        val roots = pads.filter { it!!.tone == Pads.Tone.ROOT }.map { it!!.label }
        assertTrue(roots.isNotEmpty() && roots.all { it == "Eb" })
        assertTrue(pads.any { it!!.label == "Gb" || it.label == "Ab" || it.label == "Bb" })
        assertTrue(pads.none { it!!.label.contains('#') })
        // every key is in the scale
        val inScale = Scales.pitchClasses(3, Scales.find("minpent")).toSet()
        assertTrue(pads.all { Math.floorMod(it!!.midis.single(), 12) in inScale })
    }

    @Test
    fun theHighestOctaveKeepsEveryPadInRange() {
        for (tonic in 0..11) for (scale in Scales.ALL) {
            val octave = Pads.highestOctave(tonic, scale)
            assertTrue(Pads.scaleKeys(scale, Pads.scaleStart(tonic, octave)).last() <= Pads.TOP_KEY)
            if (octave < 7) assertTrue(Pads.scaleKeys(scale, Pads.scaleStart(tonic, octave + 1)).last() > Pads.TOP_KEY)
            assertTrue("octave $octave for $tonic ${scale.id}", octave >= 3)
        }
    }

    // ---- touch and time -------------------------------------------------------------------------------------

    @Test
    fun aHarderHitIsNearerTheMiddleOfAPad() {
        assertTrue(Pads.velocity(0f, true) > Pads.velocity(1f, true))
        assertEquals(0.95f, Pads.velocity(0f, true), 0.001f)
        assertEquals(0.55f, Pads.velocity(1f, true), 0.001f)
        assertEquals(Pads.velocity(0f, false), Pads.velocity(1f, false), 0f)
        assertEquals(0.55f, Pads.velocity(3f, true), 0.001f)
    }

    @Test
    fun aRepeatFallsOnTheGridOfTheTempo() {
        assertEquals(125, Pads.periodMs(120, 4))
        assertEquals(250, Pads.periodMs(120, 2))
        assertEquals(63, Pads.periodMs(120, 8))
        assertEquals(0, Pads.periodMs(120, 0))
    }

    @Test
    fun snappingPutsEveryNoteOnTheGridAndTheEarlyFirstBeatOnZero() {
        // 100 BPM, sixteenths: a step is 150 ms
        val played = listOf(MidiNote(-30, 30, 36, 100), MidiNote(140, 30, 38, 90), MidiNote(310, 200, 42, 80), MidiNote(470, 30, 36, 100))
        val settled = Pads.settle(played, 100, 4)
        assertEquals(listOf(0, 150, 300, 450), settled.map { it.start })
        assertTrue(settled.all { it.dur >= 150 })
        assertEquals(listOf(36, 38, 42, 36), settled.map { it.midi })
        assertEquals(listOf(100, 90, 80, 100), settled.map { it.vel })
    }

    @Test
    fun theGridDoesNotDriftAtATempoThatIsNotAWholeNumberOfMilliseconds() {
        // 97 BPM, sixteenths: a step is 154.64 ms, and the hundredth is at 15464 (a grid of 155 would put it at 15500)
        val settled = Pads.settle(listOf(MidiNote(15470, 30, 36, 100)), 97, 4)
        assertEquals(15464, settled.single().start)
    }

    @Test
    fun withoutSnappingOnlyWhatIsBeforeTheStartIsTidied() {
        val played = listOf(MidiNote(-30, 30, 36), MidiNote(-30, 100, 38), MidiNote(50, 20, 42))
        val settled = Pads.settle(played, 100, 0)
        assertEquals(2, settled.size)
        assertEquals(MidiNote(0, 70, 38), settled[0])
        assertEquals(MidiNote(50, 20, 42), settled[1])
    }

    @Test
    fun aTakeIsRoundedUpToWholeBars() {
        assertEquals(2000L, Pads.wholeBarsMs(1L, 120))
        assertEquals(2000L, Pads.wholeBarsMs(2000L, 120))
        assertEquals(4000L, Pads.wholeBarsMs(2001L, 120))
        assertEquals(Math.round(4 * 60000.0 / 97 * 3), Pads.wholeBarsMs((4 * 60000.0 / 97 * 2.2).toLong(), 97))
    }

    // ---- the click ------------------------------------------------------------------------------------------

    private class Beat(val frame: Int, val flags: Int, val left: Int)

    private fun beatsOf(clock: RecordClock, seconds: Double): List<Beat> {
        val out = ArrayList<Beat>()
        for (i in 0 until (seconds * rate).toInt()) {
            val f = clock.next()
            if (f and RecordClock.CLICK != 0) out.add(Beat(i, f, clock.countInLeft))
        }
        return out
    }

    @Test
    fun theClickFallsOnTheBeatsOfTheTempoWithoutDrifting() {
        val beats = beatsOf(RecordClock(rate, 97, 0), 59.5)
        val each = rate * 60.0 / 97
        assertEquals(97, beats.size)
        beats.forEachIndexed { k, b -> assertTrue("beat $k at ${b.frame}", abs(b.frame - k * each) <= 1.0) }
    }

    @Test
    fun theRecordingStartsOnTheFirstBeatAfterTheCountIn() {
        val clock = RecordClock(rate, 120, 4)
        assertEquals(24000.0, clock.beatFrames, 0.0)
        val beats = beatsOf(clock, 5.0)
        // four clicks of count-in, then the fifth is the start; the first of each bar is the accent
        assertEquals(listOf(0, 24000, 48000, 72000, 96000, 120000, 144000, 168000, 192000, 216000), beats.map { it.frame })
        assertEquals(listOf(RecordClock.START), beats.map { it.flags and RecordClock.START }.filter { it != 0 }.distinct())
        assertEquals(1, beats.count { it.flags and RecordClock.START != 0 })
        assertEquals(96000, beats.first { it.flags and RecordClock.START != 0 }.frame)
        assertEquals(listOf(0, 96000, 192000), beats.filter { it.flags and RecordClock.ACCENT != 0 }.map { it.frame })
        // the count-in is shown as 4, 3, 2, 1 and then nothing
        assertEquals(listOf(4, 3, 2, 1, 0, 0), beats.take(6).map { it.left })
    }

    @Test
    fun withoutACountInTheRecordingStartsAtOnceOnAnAccent() {
        val beats = beatsOf(RecordClock(rate, 120, 0), 1.0)
        assertEquals(RecordClock.CLICK or RecordClock.ACCENT or RecordClock.START, beats.first().flags)
        assertEquals(0, beats.first().frame)
        assertEquals(0, beats.first().left)
    }

    @Test
    fun theClockSaysHowLongIsLeftBeforeTheStart() {
        val clock = RecordClock(rate, 100, 4)
        var started = -1
        val toStart = ArrayList<Pair<Int, Double>>()
        for (i in 0 until rate * 4) {
            toStart.add(i to clock.framesToStart())
            if (clock.next() and RecordClock.START != 0) started = i
        }
        assertTrue(started > 0)
        for ((i, left) in toStart) if (i <= started) assertEquals("at $i", (started - i).toDouble(), left, 1.0)
        assertEquals(0.0, clock.framesToStart(), 0.0)
        assertTrue(clock.started)
    }

    @Test
    fun aTickIsShortAndBounded() {
        val tick = RecordClock.blip(rate, 1760.0)
        assertEquals(1920, tick.size)
        assertTrue(tick.maxOf { abs(it) } in 0.2f..0.45f)
        assertTrue(abs(tick.last()) < 0.01f)
        assertNotNull(tick)
    }
}
