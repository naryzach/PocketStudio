package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.music.ChordShape
import com.naryzach.pocketstudio.music.ChordTheory
import com.naryzach.pocketstudio.music.ChordVoicings
import com.naryzach.pocketstudio.music.Chords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordLibraryTest {
    private fun notesPlayed(shape: ChordShape): Set<Int> =
        shape.frets.indices.filter { shape.frets[it] >= 0 }.map { Math.floorMod(ChordTheory.STANDARD_MIDI[it] + shape.frets[it], 12) }.toSet()

    private val sharpRoots = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    @Test
    fun everyGeneratedFingeringReallyPlaysTheChordItIsNamedAfter() {
        // the strongest check there is: for every root and every kind of chord, work out the notes the frets make and compare with the chord
        var checked = 0
        for ((rootIndex, root) in sharpRoots.withIndex()) {
            for (q in ChordTheory.QUALITIES) {
                val name = root + q.symbol
                val wanted = q.intervals.map { Math.floorMod(rootIndex + it, 12) }.toSet()
                for (shape in ChordVoicings.of(name)) {
                    val played = notesPlayed(shape)
                    assertTrue("$name ${shape.toText()} plays $played, which has notes outside $wanted", wanted.containsAll(played))
                    assertTrue("$name ${shape.toText()} has no root", rootIndex in played)
                    // only the fifth may be left out
                    val missing = wanted - played
                    assertTrue("$name ${shape.toText()} misses $missing", missing.isEmpty() || missing == setOf(Math.floorMod(rootIndex + 7, 12)))
                    checked++
                }
            }
        }
        assertTrue("checked $checked fingerings", checked > 400)
    }

    @Test
    fun commonChordsHaveSeveralFingeringsAndTheOpenOneComesFirst() {
        val c = ChordVoicings.of("C")
        assertTrue(c.size >= 3)
        assertEquals(listOf(-1, 3, 2, 0, 1, 0), c.first().frets.toList())
        // all different
        assertEquals(c.size, c.map { it.toText() }.toSet().size)
        assertTrue(ChordVoicings.of("F").size >= 3)
        assertEquals(listOf(1, 3, 3, 2, 1, 1), ChordVoicings.of("F").first().frets.toList())
    }

    @Test
    fun aMinorSeventhAndASuspendedChordExistOnAnyRoot() {
        for (root in ChordTheory.ROOTS) {
            assertTrue("${root}m7", ChordVoicings.of(root + "m7").isNotEmpty())
            assertTrue("${root}sus4", ChordVoicings.of(root + "sus4").isNotEmpty())
            assertTrue("${root}7", ChordVoicings.of(root + "7").isNotEmpty())
        }
    }

    @Test
    fun kindsOfChordWithoutATemplateGiveNothingInsteadOfAWrongDiagram() {
        assertTrue(ChordVoicings.of("C13").isEmpty())
        assertTrue(ChordVoicings.of("not a chord").isEmpty())
    }

    @Test
    fun spellingsOfTheSameChordFindTheSameFingerings() {
        assertEquals(ChordVoicings.of("Am").map { it.toText() }, ChordVoicings.of("Amin").map { it.toText() })
        assertEquals(ChordVoicings.of("Cmaj7").map { it.toText() }, ChordVoicings.of("CM7").map { it.toText() })
        assertEquals(ChordVoicings.of("A#").map { it.toText() }, ChordVoicings.of("Bb").map { it.toText() })
    }

    @Test
    fun aChordsNotesAreSpelledOut() {
        assertEquals(listOf("C", "E", "G"), ChordTheory.notes("C"))
        assertEquals(listOf("A", "C", "E", "G"), ChordTheory.notes("Am7"))
        assertEquals(listOf("Bb", "D", "F"), ChordTheory.notes("Bb"))
        assertEquals(listOf("F#", "A", "C#"), ChordTheory.notes("F#m"))
        assertTrue(ChordTheory.notes("C13").isEmpty())
    }

    @Test
    fun aFingeringIsNamedFromWhereTheFingersAre() {
        fun name(text: String) = ChordTheory.identify(ChordShape.fromText(text)!!.frets)
        assertEquals("C", name("-1,3,2,0,1,0"))
        assertEquals("G", name("3,2,0,0,0,3"))
        assertEquals("Em", name("0,2,2,0,0,0"))
        assertEquals("Am", name("-1,0,2,2,1,0"))
        assertEquals("F", name("1,3,3,2,1,1"))
        assertEquals("Am7", name("-1,0,2,0,1,0"))
        assertEquals("C7", name("-1,3,2,3,1,0"))
        assertEquals("D", name("-1,-1,0,2,3,2"))
        assertEquals("E5", name("0,2,2,-1,-1,-1"))
        assertEquals("Bb", name("-1,1,3,3,3,1"))
    }

    @Test
    fun aDifferentBassNoteMakesItASlashChord() {
        assertEquals("G/B", ChordTheory.identify(ChordShape.fromText("-1,2,0,0,0,3")!!.frets))
        assertEquals("C/E", ChordTheory.identify(ChordShape.fromText("0,3,2,0,1,0")!!.frets))
    }

    @Test
    fun aFingeringThatIsNotAKnownChordIsLeftUnnamed() {
        assertNull(ChordTheory.identify(ChordShape.fromText("-1,-1,-1,-1,-1,-1")!!.frets))
        assertNull(ChordTheory.identify(ChordShape.fromText("-1,-1,-1,-1,-1,3")!!.frets)) // one note is not a chord
        assertNull(ChordTheory.identify(ChordShape.fromText("1,1,1,1,1,1")!!.frets.let { intArrayOf(1, 2, 3, 4, 5, 6) }))
    }

    @Test
    fun customChordTextRoundTripsAndRejectsGarbage() {
        val shape = ChordShape.of(intArrayOf(-1, 3, 2, 0, 1, 0))
        assertEquals("-1,3,2,0,1,0", shape.toText())
        assertEquals(shape, ChordShape.fromText(shape.toText()))
        assertNull(ChordShape.fromText("1,2,3"))
        assertNull(ChordShape.fromText("a,b,c,d,e,f"))
        assertNull(ChordShape.fromText("0,0,0,0,0,99"))
        assertFalse(ChordShape.fromText("0,0,0,0,0,0") == null)
        assertNotNull(ChordShape.fromText("-1,-1,-1,-1,-1,-1"))
    }

    @Test
    fun aBarreIsFoundOnlyWhereOneFingerLiesAcrossFourOrMoreStrings() {
        fun barre(text: String) = ChordShape.fromText(text)!!.barre()
        val f = barre("1,3,3,2,1,1")!!
        assertEquals(1, f.fret); assertEquals(0, f.from); assertEquals(5, f.to)
        val bm = barre("-1,2,4,4,3,2")!!
        assertEquals(2, bm.fret); assertEquals(1, bm.from); assertEquals(5, bm.to)
        assertNull(barre("-1,0,2,2,2,0"))   // A: three fingers side by side, not a bar
        assertNull(barre("-1,3,2,0,1,0"))   // open C
        assertNull(barre("3,2,0,0,0,3"))    // open G
        assertNull(barre("0,2,2,0,0,0"))    // Em: two strings at fret 2 is not a barre
        assertNull(barre("-1,-1,0,2,3,2"))  // D
        assertNull(barre("1,3,3,0,1,1"))    // an open string under the bar breaks it
    }

    @Test
    fun everyGeneratedBarreChordHasABarreOnlyWhenItNeedsOne() {
        // F major as the generator makes it has one, and so does every E-shape barre chord up the neck
        assertTrue(ChordVoicings.of("F").first().barre() != null)
        assertTrue(ChordVoicings.of("G").any { it.barre() != null })
        assertNull(ChordVoicings.of("C").first().barre())
    }

    @Test
    fun bassNoteSpellingIsKeptWhenReadingChordNames() {
        assertTrue(Chords.isChord("G/B"))
        assertEquals("G", ChordTheory.notes("G/B").first())
    }
}
