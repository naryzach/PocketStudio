package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.Synth
import com.naryzach.pocketstudio.audio.Yin
import com.naryzach.pocketstudio.audio.midiFrequency
import com.naryzach.pocketstudio.data.backup.ManifestCodec
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.music.KeyMark
import com.naryzach.pocketstudio.music.MidiCodec
import com.naryzach.pocketstudio.music.MidiNote
import com.naryzach.pocketstudio.music.MidiTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MidiTakeTest {
    private val rate = 48000

    @Test
    fun keysGoingDownAndUpBecomeNotes() {
        val marks = listOf(
            KeyMark(true, 60, 0.8f, 0), KeyMark(true, 64, 0.5f, 24_000), KeyMark(false, 60, 0f, 48_000),
            KeyMark(false, 64, 0f, 72_000), KeyMark(true, 67, 1f, 96_000),
        )
        val notes = MidiTools.fromKeyMarks(marks, totalFrames = 144_000, rate = rate)
        assertEquals(3, notes.size)
        assertEquals(MidiNote(0, 1000, 60, 102), notes[0])
        assertEquals(MidiNote(500, 1000, 64, 64), notes[1])
        // a key still down when the recording ended is held to the end
        assertEquals(MidiNote(2000, 1000, 67, 127), notes[2])
    }

    @Test
    fun aKeyHitAgainWhileDownEndsTheFirstNoteAndAQuickTapIsStillANote() {
        val marks = listOf(KeyMark(true, 60, 0.8f, 0), KeyMark(true, 60, 0.8f, 24_000), KeyMark(false, 60, 0f, 24_100))
        val notes = MidiTools.fromKeyMarks(marks, 48_000, rate)
        assertEquals(listOf(0, 500), notes.map { it.start })
        assertEquals(500, notes[0].dur)
        assertEquals(MidiTools.MIN_DUR_MS, notes[1].dur) // about 2 ms held: still long enough to be a note
        assertTrue(MidiTools.fromKeyMarks(emptyList(), 1000, rate).isEmpty())
    }

    @Test
    fun notesAreKeptAsTextAndABrokenOneGivesNone() {
        val notes = listOf(MidiNote(0, 500, 60, 100), MidiNote(500, 250, 64, 80))
        assertEquals(notes, MidiCodec.decode(MidiCodec.encode(notes)))
        assertTrue(MidiCodec.decode("").isEmpty())
        assertTrue(MidiCodec.decode("not json").isEmpty())
    }

    @Test
    fun playingTheNotesFasterKeepsThePitchAndShortensTheTake() {
        val notes = listOf(MidiNote(0, 1000, 69, 100), MidiNote(1000, 1000, 72, 100))
        assertEquals(2000, MidiTools.lengthMs(notes))
        val fast = MidiTools.stretched(notes, 2.0)
        assertEquals(listOf(0, 500), fast.map { it.start })
        assertEquals(1000, MidiTools.lengthMs(fast))
        assertEquals(notes.map { it.midi }, fast.map { it.midi })
        // and what is rendered really is the same note, just sooner
        val slowSound = Synth.render(MidiTools.toEvents(notes), rate, tailSec = 0.2, sound = KeySound.GRAND)
        val fastSound = Synth.render(MidiTools.toEvents(notes, speed = 2.0), rate, tailSec = 0.2, sound = KeySound.GRAND)
        assertTrue(fastSound.size < slowSound.size * 0.65)
        val window = FloatArray(4096) { fastSound[4800 + it] / 32768f }
        assertEquals(440.0, Yin.detect(window, rate, 100f, 1000f)!!.toDouble(), 6.0)
    }

    @Test
    fun movingTheNotesUpOrDownIsExactToTheSemitone() {
        val notes = listOf(MidiNote(0, 1000, 60, 100))
        assertEquals(67, MidiTools.transposed(notes, 7).single().midi)
        assertEquals(48, MidiTools.transposed(notes, -12).single().midi)
        assertEquals(127, MidiTools.transposed(listOf(MidiNote(0, 100, 125, 90)), 10).single().midi)
        val sound = Synth.render(MidiTools.toEvents(notes, transpose = 7), rate, tailSec = 0.2, sound = KeySound.GRAND)
        val window = FloatArray(4096) { sound[4800 + it] / 32768f }
        assertEquals(midiFrequency(67), Yin.detect(window, rate, 100f, 1000f)!!.toDouble(), 6.0)
    }

    @Test
    fun quantizingPutsNotesOnTheGrid() {
        val notes = listOf(MidiNote(110, 240, 60, 100), MidiNote(260, 90, 62, 100), MidiNote(498, 10, 64, 100))
        val q = MidiTools.quantized(notes, 125)
        assertEquals(listOf(125, 250, 500), q.map { it.start })
        assertTrue(q.all { it.dur >= 125 })
        assertEquals(notes, MidiTools.quantized(notes, 0))
        assertEquals(375, MidiTools.snap(380, 125))
    }

    @Test
    fun theNotesAreBackedUpWithTheTake() {
        val idea = IdeaEntity("i", "Song", "", "", 0, "", false, 1, 2, null)
        val json = MidiCodec.encode(listOf(MidiNote(0, 500, 60, 100)))
        val take = TakeEntity("t", "i", "t.wav", "Piano 1", "", 500, 100, 48000, 1, "", false, 5).copy(notesJson = json, noteSound = "GRAND")
        val back = ManifestCodec.decode(ManifestCodec.encode(ManifestCodec.build(listOf(idea), listOf(take), emptyList(), emptyMap(), now = 1)))
        assertEquals(json, back.ideas.single().takes.single().notes)
        assertEquals("GRAND", back.ideas.single().takes.single().noteSound)
        val old = ManifestCodec.decode("""{"format":3,"exportedAt":1,"ideas":[{"id":"x","title":"T","createdAt":1,"updatedAt":2,"takes":[{"id":"t","fileName":"a.wav","durationMs":1,"sizeBytes":1,"sampleRate":48000,"channels":1,"createdAt":1}]}]}""")
        assertEquals("", old.ideas.single().takes.single().notes)
    }
}
