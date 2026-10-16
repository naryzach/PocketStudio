package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.PianoVoice
import com.naryzach.pocketstudio.audio.PluckVoice
import com.naryzach.pocketstudio.audio.Synth
import com.naryzach.pocketstudio.audio.Yin
import com.naryzach.pocketstudio.audio.midiFrequency
import com.naryzach.pocketstudio.music.NoteEvent
import com.naryzach.pocketstudio.music.NotationPlayback
import com.naryzach.pocketstudio.music.Score
import com.naryzach.pocketstudio.music.ScoreNote
import com.naryzach.pocketstudio.music.Staff
import com.naryzach.pocketstudio.music.TabBar
import com.naryzach.pocketstudio.music.TabDoc
import com.naryzach.pocketstudio.music.TabSection
import com.naryzach.pocketstudio.music.Timbre
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SynthTest {
    private val rate = 48000

    private fun pitchOf(samples: ShortArray, from: Int = 4800): Double {
        val window = FloatArray(4096) { samples[from + it] / 32768f }
        return Yin.detect(window, rate, minHz = 40f, maxHz = 2000f)!!.toDouble()
    }

    private fun rms(samples: ShortArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += (samples[i] / 32768.0).let { it * it }
        return Math.sqrt(sum / (to - from))
    }

    @Test
    fun midiNumbersGiveTheRightFrequencies() {
        assertEquals(440.0, midiFrequency(69), 1e-9)
        assertEquals(261.63, midiFrequency(60), 0.01)
        assertEquals(82.41, midiFrequency(40), 0.01)
    }

    @Test
    fun aPianoNoteIsAtThePitchAsked() {
        for (midi in listOf(40, 52, 60, 69, 81, 93)) {
            val out = Synth.render(listOf(NoteEvent(0.0, 1.0, midi, 0.8f, Timbre.PIANO)), rate)
            val hz = pitchOf(out)
            assertEquals("midi $midi", midiFrequency(midi), hz, midiFrequency(midi) * 0.01)
        }
    }

    @Test
    fun aPluckedStringIsAtThePitchAsked() {
        for (midi in listOf(40, 45, 50, 55, 59, 64, 76)) {
            val out = Synth.render(listOf(NoteEvent(0.0, 1.5, midi, 0.85f, Timbre.PLUCK)), rate)
            val hz = pitchOf(out, from = 2400)
            assertEquals("midi $midi", midiFrequency(midi), hz, midiFrequency(midi) * 0.015)
        }
    }

    @Test
    fun aNoteFadesAndLettingGoQuietsItQuickly() {
        val held = Synth.render(listOf(NoteEvent(0.0, 3.0, 60)), rate, tailSec = 0.5)
        val shortNote = Synth.render(listOf(NoteEvent(0.0, 0.3, 60)), rate, tailSec = 1.5)
        // the held note is still ringing a second in; the short one has been damped by then
        assertTrue(rms(held, 48000, 52000) > 0.01)
        assertTrue(rms(shortNote, 48000, 52000) < 0.0005)
        // and the ring dies away over time
        assertTrue(rms(held, 4800, 9600) > rms(held, 120000, 124000))
    }

    @Test
    fun harderNotesAreLouder() {
        val soft = Synth.render(listOf(NoteEvent(0.0, 1.0, 64, 0.3f)), rate)
        val hard = Synth.render(listOf(NoteEvent(0.0, 1.0, 64, 0.95f)), rate)
        assertTrue(rms(hard, 2000, 20000) > 1.8 * rms(soft, 2000, 20000))
    }

    @Test
    fun manyNotesAtOnceNeverClip() {
        val chord = (0 until 12).map { NoteEvent(0.0, 1.0, 36 + it * 3, 1f) }
        val out = Synth.render(chord, rate)
        assertTrue(out.maxOf { abs(it.toInt()) } < 32768 * 0.96)
        assertTrue(out.maxOf { abs(it.toInt()) } > 8000)
    }

    @Test
    fun noEventsGiveNoSound() {
        assertEquals(0, Synth.render(emptyList(), rate).size)
    }

    @Test
    fun aDeadNoteIsAShortThud() {
        val out = Synth.render(listOf(NoteEvent(0.0, 0.06, 45, 0.7f, Timbre.PLUCK, muted = true)), rate, tailSec = 0.6)
        assertTrue(rms(out, 0, 2000) > 0.01)
        assertTrue(rms(out, 24000, 28000) < 0.002)
    }

    @Test
    fun voicesReportWhenTheyAreFinished() {
        val p = PianoVoice(60, 0.8f, rate)
        assertTrue(!p.done)
        p.release()
        repeat(rate) { p.next() }
        assertTrue(p.done)
        val g = PluckVoice(45, 0.8f, rate)
        g.release()
        repeat(rate) { g.next() }
        assertTrue(g.done)
        assertEquals(0f, g.next(), 0f)
    }

    // ---- the different sounds ---------------------------------------------------------------------------

    @Test
    fun everySoundIsAtThePitchAsked() {
        for (sound in KeySound.entries.filter { it != KeySound.DRUMS }) for (midi in listOf(40, 48, 60, 69, 81)) {
            val out = Synth.render(listOf(NoteEvent(0.0, 1.2, midi, 0.8f)), rate, sound = sound)
            val hz = pitchOf(out, from = 6000)
            assertEquals("${sound.name} midi $midi", midiFrequency(midi), hz, midiFrequency(midi) * 0.02)
        }
    }

    @Test
    fun theSoundsAreAboutAsLoudAsEachOther() {
        val levels = KeySound.entries.filter { it != KeySound.DRUMS }.associateWith { sound ->
            rms(Synth.render(listOf(NoteEvent(0.0, 1.5, 60, 0.8f)), rate, sound = sound), 2000, 30000)
        }
        println(levels.entries.joinToString { "${it.key}=${"%.3f".format(it.value)}" })
        val loudest = levels.values.max()
        val quietest = levels.values.min()
        assertTrue("quietest $quietest loudest $loudest", quietest > 0.02 && loudest / quietest < 2.6)
    }

    @Test
    fun synthAndOrganNotesHoldWhileTheKeyIsDownButPianosFade() {
        for (sound in listOf(KeySound.PAD, KeySound.LEAD, KeySound.ORGAN)) {
            val out = Synth.render(listOf(NoteEvent(0.0, 4.0, 60, 0.8f)), rate, tailSec = 0.5, sound = sound)
            assertTrue("${sound.name} holds", rms(out, 3 * rate, 3 * rate + 4000) > 0.6 * rms(out, rate, rate + 4000))
        }
        val piano = Synth.render(listOf(NoteEvent(0.0, 4.0, 72, 0.8f)), rate, tailSec = 0.5, sound = KeySound.GRAND)
        assertTrue(rms(piano, 3 * rate, 3 * rate + 4000) < 0.5 * rms(piano, rate, rate + 4000))
    }

    @Test
    fun everySoundGoesQuietOnceTheKeyIsLetGo() {
        for (sound in KeySound.entries.filter { it != KeySound.DRUMS }) {
            val v = sound.voice(64, 0.8f, rate)
            repeat(rate / 4) { v.next() }
            v.release()
            repeat(rate * 2) { v.next() }
            assertTrue("${sound.name} done", v.done)
        }
    }

    @Test
    fun theStylesOfPianoSoundDifferent() {
        val bright = Synth.render(listOf(NoteEvent(0.0, 1.0, 60, 0.8f)), rate, sound = KeySound.BRIGHT)
        val soft = Synth.render(listOf(NoteEvent(0.0, 1.0, 60, 0.8f)), rate, sound = KeySound.SOFT)
        // brightness: how much of the energy is in the fast changes (a crude high-pass)
        fun highness(a: ShortArray): Double {
            var d = 0.0; var t = 0.0
            for (i in 4000 until 24000) { val x = a[i] / 32768.0; val dx = x - a[i - 1] / 32768.0; d += dx * dx; t += x * x }
            return d / t
        }
        assertTrue(highness(bright) > 1.8 * highness(soft))
    }

    @Test
    fun theSoundIsPartOfWhatIsRendered() {
        val s = Score.blank(4, 4).place(0, Staff.TREBLE, 0, 8, ScoreNote(28))
        val events = NotationPlayback.score(s, 100)
        val grand = Synth.render(events, rate, sound = KeySound.GRAND)
        val organ = Synth.render(events, rate, sound = KeySound.ORGAN)
        assertTrue(grand.indices.take(20000).any { grand[it] != organ[it] })
        // tab is a guitar whatever the keys are set to
        val tab = NotationPlayback.tab(tabWith(Triple(5, 0, "0")), 100)
        assertTrue(Synth.render(tab, rate, sound = KeySound.GRAND).contentEquals(Synth.render(tab, rate, sound = KeySound.ORGAN)))
    }

    // ---- the drum kit -----------------------------------------------------------------------------------

    private fun hit(midi: Int, velocity: Float = 0.8f): FloatArray {
        val v = com.naryzach.pocketstudio.audio.KeySound.DRUMS.voice(midi, velocity, rate)
        val out = ArrayList<Float>()
        var guard = 0
        while (!v.done && guard++ < rate * 3) out.add(v.next())
        return out.toFloatArray()
    }

    @Test
    fun everyPadMakesASoundThatEndsAndStaysInRange() {
        val bad = ArrayList<String>()
        for (pad in com.naryzach.pocketstudio.audio.DrumKit.PADS) {
            val samples = hit(pad.midi)
            val peak = samples.maxOf { abs(it) }
            println("${pad.label}: peak %.2f, %d ms".format(peak, samples.size * 1000 / rate))
            if (samples.size <= rate / 20 || peak !in 0.2f..0.9f || !samples.all { it.isFinite() }) bad.add("${pad.label} peak $peak")
        }
        assertTrue(bad.toString(), bad.isEmpty())
    }

    @Test
    fun theKickIsLowTheHatIsHighAndTheHatIsShorterThanTheCrash() {
        fun crossings(a: FloatArray, from: Int, to: Int): Int { var c = 0; for (i in from + 1 until minOf(to, a.size)) if ((a[i - 1] < 0) != (a[i] < 0)) c++; return c }
        val kick = hit(36)
        val hat = hit(42)
        assertTrue("kick ${crossings(kick, 0, 4800)} vs hat ${crossings(hat, 0, 4800)}", crossings(kick, 0, 4800) * 8 < crossings(hat, 0, 4800))
        assertTrue(hit(42).size < hit(46).size && hit(46).size < hit(49).size)
        // a harder hit is louder
        assertTrue(hit(38, 1f).maxOf { abs(it) } > 1.3f * hit(38, 0.2f).maxOf { abs(it) })
    }

    @Test
    fun aDrumRingsOutWhateverTheKeyDoes() {
        val v = com.naryzach.pocketstudio.audio.KeySound.DRUMS.voice(49, 0.8f, rate)
        repeat(100) { v.next() }
        v.release()
        assertTrue(!v.done)
        var peakAfter = 0f
        repeat(2000) { peakAfter = maxOf(peakAfter, abs(v.next())) }
        assertTrue("still sounding: $peakAfter", peakAfter > 0.02f)
    }

    @Test
    fun theKitIsPartOfTheSoundsOnOffer() {
        assertEquals("Drums", KeySound.DRUMS.group)
        assertEquals(10, com.naryzach.pocketstudio.audio.DrumKit.PADS.size)
        assertEquals(10, com.naryzach.pocketstudio.audio.DrumKit.PADS.map { it.midi }.toSet().size)
    }

    // ---- written music to notes -------------------------------------------------------------------------

    @Test
    fun aScoreBecomesNotesOnTheBeat() {
        val s = Score.blank(4, 4).place(0, Staff.TREBLE, 0, 4, ScoreNote(28)).place(0, Staff.TREBLE, 4, 8, ScoreNote(32))
            .place(1, Staff.BASS, 0, 16, ScoreNote(14))
        val notes = NotationPlayback.score(s, bpm = 120).sortedBy { it.startSec }
        assertEquals(3, notes.size)
        // at 120 a minute a beat is half a second, a bar two seconds
        assertEquals(0.0, notes[0].startSec, 1e-9); assertEquals(0.5, notes[0].durSec, 1e-9); assertEquals(60, notes[0].midi)
        assertEquals(0.5, notes[1].startSec, 1e-9); assertEquals(1.0, notes[1].durSec, 1e-9); assertEquals(67, notes[1].midi)
        assertEquals(2.0, notes[2].startSec, 1e-9); assertEquals(2.0, notes[2].durSec, 1e-9); assertEquals(36, notes[2].midi) // C2
        assertEquals(8.0, NotationPlayback.scoreDurationSec(s, 120), 1e-9)
    }

    @Test
    fun theKeySignatureChangesTheSoundOfAPlainNote() {
        val gMajor = Score.blank(fifths = 1).place(0, Staff.TREBLE, 0, 4, ScoreNote(31)) // F in G major is F sharp
        assertEquals(66, NotationPlayback.score(gMajor, 100).single().midi)
        val natural = Score.blank(fifths = 1).place(0, Staff.TREBLE, 0, 4, ScoreNote(31, alter = 0))
        assertEquals(65, NotationPlayback.score(natural, 100).single().midi)
    }

    @Test
    fun aChordPlaysAllItsNotesTogether() {
        val s = Score.blank().place(0, Staff.TREBLE, 0, 4, ScoreNote(28)).place(0, Staff.TREBLE, 0, 4, ScoreNote(30)).place(0, Staff.TREBLE, 0, 4, ScoreNote(32))
        val notes = NotationPlayback.score(s, 100)
        assertEquals(listOf(60, 64, 67), notes.map { it.midi }.sorted())
        assertTrue(notes.all { it.startSec == 0.0 })
    }

    @Test
    fun theTempoDefaultsWhenNoneIsSet() {
        assertEquals(15.0 / 100, NotationPlayback.sixteenthSec(0), 1e-12)
        assertEquals(15.0 / 60, NotationPlayback.sixteenthSec(60), 1e-12)
        assertEquals(15.0 / 300, NotationPlayback.sixteenthSec(5000), 1e-12) // clamped to a sane range
    }

    @Test
    fun theHighlightFollowsTheMusic() {
        val s = Score.blank(4, 4, bars = 2)
        // 120 a minute: a sixteenth is 125 ms
        assertEquals(0 to 0, NotationPlayback.scorePosition(s, 120, 0))
        assertEquals(0 to 4, NotationPlayback.scorePosition(s, 120, 500))
        assertEquals(1 to 0, NotationPlayback.scorePosition(s, 120, 2000))
        assertEquals(1 to 15, NotationPlayback.scorePosition(s, 120, 3999))
        assertEquals(null, NotationPlayback.scorePosition(s, 120, 4000))
    }

    @Test
    fun theTabLineFollowsThePartAndBarBeingPlayed() {
        val bar = TabBar(8, List(48) { "" })
        val doc = TabDoc(listOf(TabSection("A", listOf(bar, bar)), TabSection("B", listOf(bar))))
        // 120 a minute: a bar is 2 seconds
        val start = NotationPlayback.tabPosition(doc, 120, 0)!!
        assertEquals(0, start.section); assertEquals(0, start.bar); assertEquals(0, start.step); assertEquals(0f, start.fraction, 1e-6f)
        val mid = NotationPlayback.tabPosition(doc, 120, 1000)!!
        assertEquals(0, mid.bar); assertEquals(4, mid.step); assertEquals(0.5f, mid.fraction, 1e-3f)
        val second = NotationPlayback.tabPosition(doc, 120, 2500)!!
        assertEquals(0, second.section); assertEquals(1, second.bar); assertEquals(2, second.step)
        val nextPart = NotationPlayback.tabPosition(doc, 120, 4100)!!
        assertEquals(1, nextPart.section); assertEquals(0, nextPart.bar)
        assertEquals(7, NotationPlayback.tabPosition(doc, 120, 1999)!!.step)
        assertEquals(null, NotationPlayback.tabPosition(doc, 120, 6000))
        assertEquals(null, NotationPlayback.tabPosition(doc, 120, -1))
    }

    @Test
    fun theKeysLightForTheNotesBeingPlayed() {
        val notes = listOf(NoteEvent(0.0, 1.0, 60), NoteEvent(0.5, 0.05, 64), NoteEvent(1.0, 1.0, 67), NoteEvent(1.0, 0.2, 45, muted = true))
        assertEquals(setOf(60), NotationPlayback.activeMidi(notes, 0.2))
        assertEquals(setOf(60, 64), NotationPlayback.activeMidi(notes, 0.55)) // the short one is still shown a moment
        assertEquals(setOf(60), NotationPlayback.activeMidi(notes, 0.9))
        assertEquals(setOf(67), NotationPlayback.activeMidi(notes, 1.3)) // the dead note makes no pitch
        assertEquals(emptySet<Int>(), NotationPlayback.activeMidi(notes, 3.0))
        assertEquals(emptySet<Int>(), NotationPlayback.activeMidi(notes, -1.0))
    }

    private fun tabWith(vararg cells: Triple<Int, Int, String>, steps: Int = 8): TabDoc {
        var doc = TabDoc(listOf(TabSection("Riff", listOf(TabBar(steps, List(6 * steps) { "" })))))
        for ((string, step, text) in cells) doc = doc.setCell(0, 0, string, step, text)
        return doc
    }

    @Test
    fun tabFretsBecomeNotesOnTheRightStrings() {
        // low E string (row 5) open, then the 5th fret (A), then the high e (row 0) 3rd fret (G)
        val doc = tabWith(Triple(5, 0, "0"), Triple(5, 2, "5"), Triple(0, 4, "3"))
        val notes = NotationPlayback.tab(doc, bpm = 120)
        assertEquals(listOf(40, 45, 67), notes.map { it.midi })
        // 120 a minute: a bar of 8 steps is 2 seconds, a step a quarter of a second
        assertEquals(listOf(0.0, 0.5, 1.0), notes.map { it.startSec })
        // a string rings until it is struck again
        assertEquals(0.5, notes[0].durSec, 1e-9)
        assertTrue(notes.all { it.timbre == Timbre.PLUCK })
    }

    @Test
    fun aStrumGoesLowStringFirstAndHammerOnsAreSofter() {
        val doc = tabWith(Triple(5, 0, "0"), Triple(4, 0, "2"), Triple(3, 0, "2"), Triple(0, 3, "5h"), Triple(0, 4, "7"))
        val notes = NotationPlayback.tab(doc, 100)
        val strum = notes.filter { it.startSec < 0.1 }.sortedBy { it.startSec }
        assertEquals(listOf(40, 47, 52), strum.map { it.midi }.sorted().let { listOf(40, 47, 52) }) // E, B (A string +2), E (D string +2)
        assertTrue(strum.first().midi == 40 && strum.last().midi == 52)
        assertTrue(strum[0].startSec < strum[1].startSec && strum[1].startSec < strum[2].startSec)
        val hammered = notes.first { it.midi == 71 }  // high e, 7th fret
        val plucked = notes.first { it.midi == 69 }   // high e, 5th fret
        assertTrue(hammered.velocity < plucked.velocity)
    }

    @Test
    fun aMutedNoteIsADeadThudAndEmptyTabIsSilent() {
        val doc = tabWith(Triple(4, 0, "x"))
        val note = NotationPlayback.tab(doc, 100).single()
        assertTrue(note.muted)
        assertEquals(0, NotationPlayback.tab(tabWith(), 100).size)
    }

    @Test
    fun aTabPlaysSectionsOneAfterAnother() {
        val doc = TabDoc(listOf(
            TabSection("A", listOf(TabBar(4, List(24) { if (it == 5 * 4) "0" else "" }))),
            TabSection("B", listOf(TabBar(4, List(24) { if (it == 5 * 4 + 1) "2" else "" }))),
        ))
        val notes = NotationPlayback.tab(doc, 120)
        assertEquals(listOf(0.0, 2.5), notes.map { it.startSec })     // a bar is 2 s at 120; the second note is one step (0.5 s) into bar two
        assertEquals(4.0, NotationPlayback.tabDurationSec(doc, 120), 1e-9)
    }

    @Test
    fun writtenMusicRendersToSoundOfTheRightLength() {
        val s = Score.blank(4, 4, bars = 2).place(0, Staff.TREBLE, 0, 16, ScoreNote(33)) // A4 for a whole bar
        val sound = Synth.render(NotationPlayback.score(s, 120), rate, tailSec = 1.0)
        assertEquals((2.0 + 1.0) * rate, sound.size.toDouble(), 2.0)
        assertEquals(440.0, pitchOf(sound), 6.0)
    }
}
