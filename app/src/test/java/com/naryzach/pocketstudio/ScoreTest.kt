package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.music.Score
import com.naryzach.pocketstudio.music.ScoreCodec
import com.naryzach.pocketstudio.music.ScoreEvent
import com.naryzach.pocketstudio.music.ScoreLayout
import com.naryzach.pocketstudio.music.ScoreNote
import com.naryzach.pocketstudio.music.Staff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreTest {
    private val c4 = ScoreNote(28)
    private val e4 = ScoreNote(30)
    private val g4 = ScoreNote(32)

    private fun Score.treble(bar: Int = 0) = bars[bar].treble
    private fun List<ScoreEvent>.shape() = map { "${it.at}:${it.len}${if (it.isRest) "r" else ""}" }

    @Test
    fun aBlankBarIsOneWholeRestInFourFour() {
        val s = Score.blank()
        assertEquals(4, s.bars.size)
        assertEquals(listOf("0:16r"), s.treble().shape())
        assertEquals(listOf("0:16r"), s.bars[0].bass.shape())
        assertTrue(s.isEmpty)
    }

    @Test
    fun aNoteGetsRestsAroundItSoTheBarIsAlwaysFull() {
        val s = Score.blank().place(0, Staff.TREBLE, 4, 4, c4)
        assertEquals(listOf("0:4r", "4:4", "8:8r"), s.treble().shape())
        // bars always add up
        for (b in listOf(s.treble(), s.bars[0].bass)) assertEquals(16, b.sumOf { it.len })
        assertTrue(!s.isEmpty)
    }

    @Test
    fun oddGapsAreFilledWithRestsOnTheBeats() {
        val s = Score.blank().place(0, Staff.TREBLE, 6, 2, c4) // an eighth on the "and" of beat two
        assertEquals(listOf("0:4r", "4:2r", "6:2", "8:8r"), s.treble().shape())
    }

    @Test
    fun aLongNoteThatWouldRunPastTheBarIsShortenedToWhatFits() {
        val s = Score.blank().place(0, Staff.TREBLE, 12, 16, c4)
        assertEquals(listOf("0:8r", "8:4r", "12:4"), s.treble().shape())
        val dotted = Score.blank().place(0, Staff.TREBLE, 4, 16, c4)
        assertEquals("4:12", dotted.treble().shape()[1])
    }

    @Test
    fun sameSpotAndLengthMakesAChordAndAgainTakesTheNoteOut() {
        val s = Score.blank().place(0, Staff.TREBLE, 0, 4, c4).place(0, Staff.TREBLE, 0, 4, g4).place(0, Staff.TREBLE, 0, 4, e4)
        assertEquals(listOf(28, 30, 32), s.treble()[0].notes.map { it.step })
        val less = s.place(0, Staff.TREBLE, 0, 4, e4)
        assertEquals(listOf(28, 32), less.treble()[0].notes.map { it.step })
        val gone = less.place(0, Staff.TREBLE, 0, 4, c4).place(0, Staff.TREBLE, 0, 4, g4)
        assertTrue(gone.treble()[0].isRest)
        assertEquals(listOf("0:16r"), gone.treble().shape())
    }

    @Test
    fun theSameLineWithAnotherAccidentalReplacesTheNoteInTheChord() {
        val s = Score.blank().place(0, Staff.TREBLE, 0, 4, c4).place(0, Staff.TREBLE, 0, 4, ScoreNote(28, alter = 1))
        assertEquals(listOf(ScoreNote(28, 1)), s.treble()[0].notes)
    }

    @Test
    fun aNewNoteCutsShortOrReplacesWhatWasThere() {
        val half = Score.blank().place(0, Staff.TREBLE, 0, 8, c4)
        val cut = half.place(0, Staff.TREBLE, 4, 4, e4)
        assertEquals(listOf("0:4", "4:4", "8:8r"), cut.treble().shape())
        assertEquals(28, cut.treble()[0].notes.single().step)
        val over = half.place(0, Staff.TREBLE, 0, 4, e4)
        assertEquals(listOf("0:4", "4:4r", "8:8r"), over.treble().shape())
        assertEquals(30, over.treble()[0].notes.single().step)
    }

    @Test
    fun erasingTurnsANoteIntoARestAndTheHandsAreSeparate() {
        val s = Score.blank().place(0, Staff.TREBLE, 0, 4, c4).place(0, Staff.BASS, 0, 8, ScoreNote(21))
        val e = s.erase(0, Staff.TREBLE, 2) // anywhere inside the note
        assertTrue(e.bars[0].treble.all { it.isRest })
        assertEquals(1, e.bars[0].bass.count { !it.isRest })
        assertEquals(s, s.erase(0, Staff.TREBLE, 12)) // nothing sounds there, so nothing changes
    }

    @Test
    fun changingTheTimeSignatureKeepsWhatStillFits() {
        val s = Score.blank().place(0, Staff.TREBLE, 0, 4, c4).place(0, Staff.TREBLE, 12, 4, e4)
        val three = s.withTime(3, 4)
        assertEquals(12, three.barLen)
        assertEquals(12, three.treble().sumOf { it.len })
        assertEquals(listOf("0:4", "4:4r", "8:4r"), three.treble().shape())
        val six8 = Score.blank(6, 8)
        assertEquals(listOf("0:12r"), six8.treble().shape())
        assertTrue(six8.compound)
    }

    @Test
    fun barsAreAddedAndTheLastOneRemovedButNeverTheOnlyOne() {
        val s = Score.blank(bars = 1)
        assertEquals(2, s.addBar().bars.size)
        assertEquals(1, s.addBar().removeLastBar().bars.size)
        assertEquals(1, s.removeLastBar().bars.size)
    }

    @Test
    fun keySignaturesPutAccidentalsOnTheRightLetters() {
        // G major: F sharp. D major: F and C sharp. F major: B flat. E flat major: B, E, A flat
        assertEquals(1, Score.keyAlter(3, 1)); assertEquals(0, Score.keyAlter(0, 1))
        assertEquals(1, Score.keyAlter(0, 2)); assertEquals(0, Score.keyAlter(4, 2))
        assertEquals(-1, Score.keyAlter(6, -1)); assertEquals(0, Score.keyAlter(2, -1))
        assertEquals(listOf(-1, -1, -1), listOf(6, 2, 5).map { Score.keyAlter(it, -3) })
        assertEquals(7, (0..6).count { Score.keyAlter(it, 7) == 1 })
        assertEquals(7, (0..6).count { Score.keyAlter(it, -7) == -1 })
        assertEquals(listOf(38, 35), Score.keySignatureSteps(2))
        assertEquals(listOf(34, 37), Score.keySignatureSteps(-2))
    }

    @Test
    fun midiNumbersFollowTheKeyAndTheAccidentals() {
        assertEquals(60, ScoreNote(28).midi(0))
        assertEquals(69, ScoreNote(33).midi(0))              // A4
        assertEquals(66, ScoreNote(31).midi(1))              // F4 in G major is F sharp
        assertEquals(65, ScoreNote(31, alter = 0).midi(1))   // natural sign overrides it
        assertEquals(61, ScoreNote(28, alter = 1).midi(0))
        assertEquals(66, ScoreNote(32, alter = -1).midi(0))  // G flat 4
        assertEquals(70, ScoreNote(34).midi(-1))             // B4 in F major is B flat 4
        assertEquals(43, ScoreNote(18).midi(0))               // G2
    }

    @Test
    fun theScoreSurvivesBeingSavedAndOpenedAgain() {
        val s = Score.blank(3, 4, fifths = -2).place(0, Staff.TREBLE, 0, 4, c4).place(1, Staff.BASS, 4, 8, ScoreNote(21, alter = 1))
        val back = ScoreCodec.decode(ScoreCodec.encode(s))
        assertEquals(s, back)
    }

    @Test
    fun garbageAndEmptyTextGiveNoScore() {
        assertNull(ScoreCodec.decode(""))
        assertNull(ScoreCodec.decode("not json"))
        assertNull(ScoreCodec.decode("""{"num":99,"bars":[{}]}"""))
        assertNull(ScoreCodec.decode("""{"num":4,"den":4,"bars":[]}"""))
        // a score with a bar that doesn't add up is repaired on opening
        val repaired = ScoreCodec.decode("""{"bars":[{"treble":[{"at":0,"len":4,"notes":[{"step":28}]}]}]}""")
        assertNotNull(repaired)
        assertEquals(16, repaired!!.treble().sumOf { it.len })
    }

    @Test
    fun tappingWhereANoteIsDrawnGivesBackThatNote() {
        val score = Score.blank(bars = 4)
        val systems = ScoreLayout.systems(score, barsPerLine = 2, width = 400f, g = 10f)
        assertEquals(2, systems.size)
        assertEquals(2, systems[1].firstBar)
        val sys = systems[1]
        for (staff in Staff.entries) for (local in 0 until sys.barCount) for (at in listOf(0, 4, 8, 12)) for (step in staff.bottomStep - 4..staff.bottomStep + 12) {
            val hit = sys.hit(sys.xOf(local, at), sys.yOf(staff, step), grid = 4)
            assertNotNull(hit)
            assertEquals(sys.firstBar + local, hit!!.bar)
            assertEquals(staff, hit.staff)
            assertEquals(at, hit.at)
            assertEquals(step, hit.step)
        }
    }

    @Test
    fun tapsAreSnappedToTheGridAndIgnoredInTheClefArea() {
        val sys = ScoreLayout.systems(Score.blank(), 4, 800f, 10f).single()
        // between two eighth positions, the nearer one wins
        val x = (sys.xOf(0, 2) + sys.xOf(0, 4)) / 2 - 1f
        assertEquals(2, sys.hit(x, sys.yOf(Staff.TREBLE, 34), grid = 2)!!.at)
        // with a quarter-note grid it snaps to a beat
        assertEquals(4, sys.hit(sys.xOf(0, 3), sys.yOf(Staff.TREBLE, 34), grid = 4)!!.at)
        // far right of the last slot still lands on the last one
        assertTrue(sys.hit(sys.endX - 1f, sys.yOf(Staff.TREBLE, 34), grid = 4)!!.at <= 12)
        assertNull(sys.hit(5f, sys.yOf(Staff.TREBLE, 34), grid = 4))
        assertNull(sys.hit(sys.endX + 100f, 20f, grid = 4))
    }

    @Test
    fun theTopHandAndTheBottomHandAreToldApartByHeight() {
        val sys = ScoreLayout.systems(Score.blank(), 2, 400f, 10f).first()
        val mid = (sys.trebleBottom + sys.bassTop) / 2
        assertEquals(Staff.TREBLE, sys.hit(sys.xOf(0, 0), mid - 1f, 4)!!.staff)
        assertEquals(Staff.BASS, sys.hit(sys.xOf(0, 0), mid + 1f, 4)!!.staff)
    }

    @Test
    fun stemsGoUpBelowTheMiddleLineAndDownAbove() {
        assertTrue(ScoreLayout.stemUp(Staff.TREBLE, listOf(c4)))
        assertTrue(!ScoreLayout.stemUp(Staff.TREBLE, listOf(ScoreNote(36))))
        // a chord follows its farthest note
        assertTrue(ScoreLayout.stemUp(Staff.TREBLE, listOf(ScoreNote(28), ScoreNote(35))))
        assertTrue(!ScoreLayout.stemUp(Staff.TREBLE, listOf(ScoreNote(33), ScoreNote(41))))
    }
}
