package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.music.ChordTheory
import com.naryzach.pocketstudio.music.ChordVoicing
import com.naryzach.pocketstudio.music.Circle
import com.naryzach.pocketstudio.music.MusicKey
import com.naryzach.pocketstudio.music.ScalePractice
import com.naryzach.pocketstudio.music.Scales
import com.naryzach.pocketstudio.music.Spelling
import com.naryzach.pocketstudio.music.Theory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TheoryTest {
    private fun key(text: String) = MusicKey.parse(text)!!

    // ---- the circle of fifths ------------------------------------------------------------------------------

    @Test
    fun theCircleGoesUpInFifthsAndHoldsEachKeysRelativeMinor() {
        val majors = (0 until 12).map { Circle.keyAt(it, false).name }
        assertEquals(listOf("C", "G", "D", "A", "E", "B", "F#", "Db", "Ab", "Eb", "Bb", "F"), majors)
        val minors = (0 until 12).map { Circle.keyAt(it, true).name }
        assertEquals(listOf("Am", "Em", "Bm", "F#m", "C#m", "G#m", "Ebm", "Bbm", "Fm", "Cm", "Gm", "Dm"), minors)
        // a minor key sits with its relative major
        assertEquals(Circle.positionOf(key("C")), Circle.positionOf(key("Am")))
        assertEquals(1, Circle.positionOf(key("G")))
        assertEquals(1, Circle.positionOf(key("Em")))
        assertEquals(11, Circle.positionOf(key("F")))
        assertEquals(11, Circle.positionOf(key("Dm")))
    }

    @Test
    fun theKeySignatureIsCountedOffTheCircle() {
        assertEquals("no sharps or flats", Circle.signature(0).text)
        assertEquals("1 sharp: F#", Circle.signature(1).text)
        assertEquals("2 sharps: F# C#", Circle.signature(2).text)
        assertEquals("1 flat: Bb", Circle.signature(11).text)
        assertEquals("3 flats: Bb Eb Ab", Circle.signature(9).text)
        assertEquals(6, Circle.signature(6).count)
        assertEquals(5, Circle.signature(7).count)
        // every key's signature agrees with its scale: D major has F# and C#, nothing else
        val d = key("D").scale.map { Spelling.name(it, false) }
        assertTrue("F#" in d && "C#" in d && "G#" !in d)
    }

    @Test
    fun theChordsOfAKeySitNextToItOnTheCircle() {
        // C major: F and G beside it, with Dm, Em and Am in the minor ring around the same three places
        val (left, home, right) = Circle.neighbors(Circle.positionOf(key("C")))
        assertEquals("F", Circle.keyAt(left, false).name)
        assertEquals("C", Circle.keyAt(home, false).name)
        assertEquals("G", Circle.keyAt(right, false).name)
        assertEquals("Dm", Circle.keyAt(left, true).name)
        assertEquals("Am", Circle.keyAt(home, true).name)
        assertEquals("Em", Circle.keyAt(right, true).name)
        // and those six are exactly the major key's I, IV, V, ii, iii, vi
        val inKey = Theory.diatonic(key("C")).map { it.name }.toSet()
        assertEquals(setOf("C", "F", "G", "Dm", "Am", "Em"), inKey - "Bdim")
    }

    // ---- chords in a key -----------------------------------------------------------------------------------

    @Test
    fun theChordsOfCMajor() {
        val chords = Theory.diatonic(key("C"))
        assertEquals(listOf("C", "Dm", "Em", "F", "G", "Am", "Bdim"), chords.map { it.name })
        assertEquals(listOf("I", "ii", "iii", "IV", "V", "vi", "vii°"), chords.map { it.roman })
        assertEquals(listOf("Cmaj7", "Dm7", "Em7", "Fmaj7", "G7", "Am7", "Bm7b5"), Theory.diatonic(key("C"), sevenths = true).map { it.name })
        assertEquals("V7", Theory.diatonic(key("C"), true)[4].roman)
    }

    @Test
    fun theChordsOfAMinorAndOfKeysWithFlats() {
        assertEquals(listOf("Am", "Bdim", "C", "Dm", "Em", "F", "G"), Theory.diatonic(key("Am")).map { it.name })
        assertEquals(listOf("Bb", "Cm", "Dm", "Eb", "F", "Gm", "Adim"), Theory.diatonic(key("Bb")).map { it.name })
        assertEquals(listOf("D", "Em", "F#m", "G", "A", "Bm", "C#dim"), Theory.diatonic(key("D")).map { it.name })
        assertEquals(listOf("Dm", "Edim", "F", "Gm", "Am", "Bb", "C"), Theory.diatonic(key("Dm")).map { it.name })
    }

    @Test
    fun everyChordOfEveryKeyIsOneTheAppKnows() {
        for (p in 0 until 12) for (minor in listOf(false, true)) for (sevenths in listOf(false, true)) {
            for (c in Theory.diatonic(Circle.keyAt(p, minor), sevenths)) {
                assertTrue("${c.name} has notes", ChordTheory.notes(c.name).isNotEmpty())
            }
        }
    }

    // ---- progressions ---------------------------------------------------------------------------------------

    @Test
    fun numeralsBecomeChordsInAnyKey() {
        assertEquals(listOf("C", "G", "Am", "F"), Theory.resolveAll(key("C"), listOf("I", "V", "vi", "IV")))
        assertEquals(listOf("G", "D", "Em", "C"), Theory.resolveAll(key("G"), listOf("I", "V", "vi", "IV")))
        assertEquals(listOf("Dm7", "G7", "Cmaj7"), Theory.resolveAll(key("C"), listOf("ii7", "V7", "Imaj7")))
        assertEquals(listOf("A", "D", "E"), Theory.resolveAll(key("A"), listOf("I", "IV", "V")))
        assertEquals("A7", Theory.resolve(key("A"), "I7"))
        assertEquals("Bb", Theory.resolve(key("C"), "bVII"))
        assertEquals("Bdim", Theory.resolve(key("C"), "vii°"))
        assertEquals("Bm7b5", Theory.resolve(key("C"), "viiø7"))
        assertNull(Theory.resolve(key("C"), "banana"))
    }

    @Test
    fun minorProgressionsFollowTheMinorScale() {
        assertEquals(listOf("Am", "F", "C", "G"), Theory.resolveAll(key("Am"), listOf("i", "VI", "III", "VII")))
        assertEquals(listOf("Am", "G", "F", "E"), Theory.resolveAll(key("Am"), listOf("i", "VII", "VI", "V")))
        assertEquals(listOf("Em", "C", "G", "D"), Theory.resolveAll(key("Em"), listOf("i", "VI", "III", "VII")))
    }

    @Test
    fun everyPresetProgressionResolvesInEveryKeyItIsOfferedFor() {
        for (prog in Theory.PROGRESSIONS) for (p in 0 until 12) {
            val k = Circle.keyAt(p, prog.minor)
            val chords = Theory.resolveAll(k, prog.steps)
            assertEquals("${prog.name} in ${k.name}", prog.steps.size, chords.size)
            for (c in chords) assertTrue("$c from ${prog.name} in ${k.name}", ChordTheory.notes(c).isNotEmpty())
        }
        assertEquals(12, Theory.PROGRESSIONS.first { it.name == "12-bar blues" }.steps.size)
    }

    @Test
    fun aChordIsPlayedAsABassNoteAndTheChordAboveIt() {
        assertEquals(listOf(36 + 0, 48, 52, 55), ChordVoicing.midis("C"))
        assertEquals(listOf(36 + 9, 57, 60, 64, 67), ChordVoicing.midis("Am7"))
        // the 9th of an add9 is the same note an octave up, not a clash right next to the root
        assertEquals(listOf(36, 48, 52, 55, 62), ChordVoicing.midis("Cadd9"))
        assertTrue(ChordVoicing.midis("nonsense").isEmpty())
    }

    // ---- scales ---------------------------------------------------------------------------------------------

    @Test
    fun scaleNotesAreSpelledSoEachLetterIsUsedOnce() {
        fun names(root: String, id: String) = Scales.names(root, Scales.find(id))
        assertEquals(listOf("C", "D", "E", "F", "G", "A", "B"), names("C", "major"))
        assertEquals(listOf("D", "E", "F#", "G", "A", "B", "C#"), names("D", "major"))
        assertEquals(listOf("F", "G", "A", "Bb", "C", "D", "E"), names("F", "major"))
        assertEquals(listOf("Eb", "F", "G", "Ab", "Bb", "C", "D"), names("Eb", "major"))
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "G"), names("A", "minor"))
        assertEquals(listOf("A", "C", "D", "E", "G"), names("A", "minpent"))
        assertEquals(listOf("Bb", "Db", "Eb", "F", "Ab"), names("Bb", "minpent"))
        assertEquals(listOf("A", "C", "D", "Eb", "E", "G"), names("A", "blues"))
        assertEquals(listOf("E", "G", "A", "Bb", "B", "D"), names("E", "blues"))
        assertEquals(listOf("C", "D", "E", "G", "A"), names("C", "majpent"))
        assertEquals(listOf("C", "D", "E", "F#", "G#", "A#"), names("C", "wholetone"))
        assertEquals(listOf("D", "E", "F", "G", "A", "B", "C"), names("D", "dorian"))
        assertEquals(listOf("G", "A", "B", "C", "D", "E", "F"), names("G", "mixolydian"))
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "G#"), names("A", "harmminor"))
        assertEquals(6, names("C", "wholetone").size)
    }

    @Test
    fun everyScaleInEveryKeyHasANameForEachNote() {
        for (root in Spelling.ROOTS) for (s in Scales.ALL) {
            val n = Scales.names(root, s)
            assertEquals("$root ${s.name}", s.intervals.size, n.size)
            assertEquals(n.size, n.toSet().size)
        }
    }

    @Test
    fun theFretboardShowsWhereTheScaleLies() {
        val standard = listOf(40, 45, 50, 55, 59, 64)
        val board = Scales.fretboard(Spelling.pitchClass("A"), Scales.find("minpent"), standard, frets = 12)
        // A minor pentatonic: the low E string has E (0), G (3), A (5), C (8), D (10), E (12)
        assertEquals(listOf(0, 3, 5, 8, 10, 12), board[0])
        // the A string: A (0), C (3), D (5), E (7), G (10), A (12)
        assertEquals(listOf(0, 3, 5, 7, 10, 12), board[1])
        assertEquals(6, board.size)
        assertTrue(board.all { it.all { f -> f in 0..12 } })
        // every fret listed really is a note of the scale
        val pcs = Scales.pitchClasses(9, Scales.find("minpent")).toSet()
        board.forEachIndexed { s, frets -> frets.forEach { assertTrue((standard[s] + it) % 12 in pcs) } }
    }

    @Test
    fun aRunGoesUpToTheOctaveAndOptionallyBack() {
        val c = Spelling.pitchClass("C")
        assertEquals(listOf(0, 2, 4, 5, 7, 9, 11, 0), Scales.run(c, Scales.find("major"), down = false))
        assertEquals(listOf(0, 2, 4, 5, 7, 9, 11, 0, 11, 9, 7, 5, 4, 2, 0), Scales.run(c, Scales.find("major"), down = true))
        assertEquals(listOf(60, 62, 64, 65, 67, 69, 71, 72), Scales.runMidis(c, Scales.find("major"), 60, down = false))
        // starting the run above the root lands on the next one up
        assertEquals(72, Scales.runMidis(c, Scales.find("major"), 61, down = false).first())
        assertEquals(60, Scales.runMidis(c, Scales.find("major"), 60, down = false).first())
    }

    // ---- practising a scale by listening ----------------------------------------------------------------------

    @Test
    fun theNextNoteCountsOnceItHasBeenHeldAFewReadings() {
        val p = ScalePractice(listOf(0, 2, 4), needed = 3)
        assertEquals(ScalePractice.Verdict.NONE, p.hear(0))
        assertEquals(ScalePractice.Verdict.NONE, p.hear(0))
        assertEquals(0, p.index)
        assertEquals(ScalePractice.Verdict.RIGHT, p.hear(0))
        assertEquals(1, p.index)
        // holding the same note longer does not count again
        assertEquals(ScalePractice.Verdict.NONE, p.hear(0))
        assertEquals(1, p.index)
    }

    @Test
    fun aWrongNoteIsReportedOnceAndDoesNotMoveOn() {
        val p = ScalePractice(listOf(0, 2, 4), needed = 2)
        p.hear(0); p.hear(0)
        p.hear(3)
        assertEquals(ScalePractice.Verdict.WRONG, p.hear(3))
        assertEquals(3, p.lastWrong)
        assertEquals(ScalePractice.Verdict.NONE, p.hear(3))
        assertEquals(1, p.index)
        // then the right one carries on
        p.hear(2)
        assertEquals(ScalePractice.Verdict.RIGHT, p.hear(2))
        assertEquals(2, p.index)
        assertNull(p.lastWrong)
    }

    @Test
    fun silenceLetsTheSameNoteBePlayedAgainAndAScaleEnds() {
        val p = ScalePractice(listOf(7, 7), needed = 2)
        p.hear(7); assertEquals(ScalePractice.Verdict.RIGHT, p.hear(7))
        // the same pitch again only counts after a gap
        p.hear(7); p.hear(7)
        assertEquals(1, p.index)
        p.hear(null)
        p.hear(7)
        assertEquals(ScalePractice.Verdict.RIGHT, p.hear(7))
        assertTrue(p.done)
        assertNull(p.next)
        assertEquals(ScalePractice.Verdict.NONE, p.hear(7))
    }

    @Test
    fun aProgressionIsPlayedAsABarForEachChord() {
        // 120 a minute: a bar of four beats is two seconds
        val events = com.naryzach.pocketstudio.music.TheoryPlayback.progression(listOf("C", "G"), 120)
        val starts = events.map { it.startSec }.sorted()
        assertEquals(0.0, starts.first(), 1e-9)
        assertTrue(events.filter { it.startSec >= 2.0 }.all { it.startSec < 2.1 })
        // each chord lasts as long as its bar, and the bass note sounds with it
        assertTrue(events.all { it.durSec in 1.8..2.0 })
        assertEquals(setOf(36, 48, 52, 55, 43, 59, 62), events.map { it.midi }.toSet())
        assertEquals(2.0, com.naryzach.pocketstudio.music.TheoryPlayback.barSec(120), 1e-9)
        assertEquals(listOf(0.0, 0.4, 0.8), com.naryzach.pocketstudio.music.TheoryPlayback.run(listOf(60, 62, 64)).map { it.startSec }.map { Math.round(it * 10) / 10.0 })
    }
}
