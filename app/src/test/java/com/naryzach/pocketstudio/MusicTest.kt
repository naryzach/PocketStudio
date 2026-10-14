package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.music.ChordShapes
import com.naryzach.pocketstudio.music.Chords
import com.naryzach.pocketstudio.music.LyricLine
import com.naryzach.pocketstudio.music.TabBar
import com.naryzach.pocketstudio.music.TabCodec
import com.naryzach.pocketstudio.music.TabDoc
import com.naryzach.pocketstudio.music.TabInput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordTest {
    @Test
    fun chordNamesAreToldApartFromSectionHeadings() {
        listOf("C", "Am", "F#m7", "Bb", "Dsus4", "Cadd9", "Gmaj7", "E7#9", "A5", "G/B", "Bm7b5", "Ebmaj7").forEach { assertTrue("$it is a chord", Chords.isChord(it)) }
        listOf("Verse", "Chorus", "Bridge", "Intro", "Outro", "Pre-chorus", "Solo", "Coda", "Dim", "Add", "x2", "").forEach { assertFalse("$it is not a chord", Chords.isChord(it)) }
    }

    @Test
    fun transposingMovesTheRootAndTheBassNote() {
        assertEquals("D", Chords.transpose("C", 2))
        assertEquals("Bb", Chords.transpose("A", 1))
        assertEquals("Gm", Chords.transpose("F#m", 1))
        assertEquals("A/C#", Chords.transpose("G/B", 2))
        assertEquals("Am7", Chords.transpose("Am7", 12))
        assertEquals("C", Chords.transpose("D", -2))
        assertEquals("A", Chords.transpose("E", 5))
        assertEquals("Em", Chords.transpose("Ebm", 1))
        assertEquals("Db", Chords.transpose("Bb", 3))
        assertEquals("not a chord", Chords.transpose("not a chord", 3))
    }

    @Test
    fun sharpsAndFlatsKeepTheWritersSpelling() {
        assertEquals("D#m", Chords.transpose("C#m", 2))
        assertEquals("Ab", Chords.transpose("G", 1))
        assertEquals("F#", Chords.transpose("F", 1))
    }

    @Test
    fun aCapoMakesTheShapesLowerButTheSoundTheSame() {
        assertEquals("G", Chords.shapeWithCapo("A", 2))
        assertEquals("Em", Chords.shapeWithCapo("F#m", 2))
        assertEquals("C", Chords.shapeWithCapo("C", 0))
    }

    @Test
    fun transposingALyricSheetOnlyTouchesChords() {
        val sheet = "[Verse]\n[Am]Walking [G]down the road\n[Chorus]\n[F]Sing it [C/E]loud"
        assertEquals("[Verse]\n[Bm]Walking [A]down the road\n[Chorus]\n[G]Sing it [D/F#]loud", Chords.transposeText(sheet, 2))
        assertEquals(sheet, Chords.transposeText(sheet, 0))
    }

    @Test
    fun strippingChordsLeavesWordsAndHeadings() {
        assertEquals("[Verse]\nWalking down", Chords.stripChords("[Verse]\n[Am]Walking [G]down"))
    }

    @Test
    fun chordsAreListedInOrderWithoutRepeats() {
        assertEquals(listOf("Am", "G", "F"), Chords.chordsIn("[Verse]\n[Am]a [G]b [Am]c\n[F]d [G]e"))
    }

    @Test
    fun aLyricLineSplitsIntoChordsOverWords() {
        val line = Chords.parseLine("Before [Am]walking [G]down [Verse]")
        line as LyricLine.Words
        assertEquals(listOf(null, "Am", "G"), line.segments.map { it.chord })
        assertEquals(listOf("Before ", "walking ", "down [Verse]"), line.segments.map { it.text })
        assertTrue(line.hasChords)
    }

    @Test
    fun headingsAndBlankLinesAreRecognised() {
        assertEquals(LyricLine.Heading("Pre-chorus"), Chords.parseLine("  [Pre-chorus] "))
        assertEquals(LyricLine.Blank, Chords.parseLine("   "))
        val chordsOnly = Chords.parseLine("[Am] [G] [C]") as LyricLine.Words
        assertEquals(listOf("Am", "G", "C"), chordsOnly.segments.map { it.chord })
    }

    @Test
    fun theCapoSuggestionPicksTheEasiestShapes() {
        // Bb F Gm Eb are all barre chords; three frets up they are G D Em C, which are all open
        assertEquals(3, Chords.suggestCapo(listOf("Bb", "F", "Gm", "Eb")))
        // already easy: no capo needed
        assertEquals(0, Chords.suggestCapo(listOf("G", "C", "D", "Em")))
        assertEquals(0, Chords.suggestCapo(emptyList()))
    }

    @Test
    fun theKeysOwnChordsComeBackInOrder() {
        assertEquals(listOf("C", "Dm", "Em", "F", "G", "Am"), Chords.keyChords("C"))
        assertEquals(listOf("Am", "C", "Dm", "Em", "F", "G"), Chords.keyChords("Am"))
        assertTrue(Chords.keyChords("nonsense").isEmpty())
    }
}

class ChordShapeTest {
    private fun frets(chord: String) = ChordShapes.shape(chord)!!.frets.toList()

    @Test
    fun openChordsUseTheirOpenShapes() {
        assertEquals(listOf(-1, 3, 2, 0, 1, 0), frets("C"))
        assertEquals(listOf(3, 2, 0, 0, 0, 3), frets("G"))
        assertEquals(listOf(0, 2, 2, 0, 0, 0), frets("Em"))
        assertEquals(listOf(-1, 2, 1, 2, 0, 2), frets("B7"))
        assertEquals(listOf(-1, 2, 0, 0, 0, 3), frets("G/B"))
    }

    @Test
    fun otherRootsGetABarreShapeFromTheNearestForm() {
        assertEquals(listOf(1, 3, 3, 2, 1, 1), frets("F"))
        assertEquals(listOf(2, 4, 4, 2, 2, 2), frets("F#m"))
        assertEquals(listOf(-1, 2, 4, 4, 3, 2), frets("Bm"))
        assertEquals(listOf(-1, 1, 3, 3, 3, 1), frets("Bb"))
        assertEquals(listOf(-1, 3, 5, 5, 4, 3), frets("Cm"))
        assertEquals(listOf(4, 6, 6, 4, 4, 4), frets("G#m"))
    }

    @Test
    fun theDiagramStartsAtTheFirstFretUnlessTheShapeIsHigh() {
        assertEquals(1, ChordShapes.shape("C")!!.baseFret)
        assertEquals(1, ChordShapes.shape("F")!!.baseFret)
        assertEquals(4, ChordShapes.shape("C#")!!.baseFret) // x46664
    }

    @Test
    fun chordsWithoutAKnownShapeReturnNull() {
        assertNull(ChordShapes.shape("Cdim7"))
        assertNull(ChordShapes.shape("H"))
        assertNotNull(ChordShapes.shape("Asus4"))
    }

    @Test
    fun onlyOpenVoicingsCountAsOpen() {
        assertTrue(ChordShapes.isOpen("G"))
        assertTrue(ChordShapes.isOpen("Am7"))
        assertFalse(ChordShapes.isOpen("F"))
        assertFalse(ChordShapes.isOpen("Bb"))
        // flat and sharp spellings of the same chord are the same chord
        assertTrue(ChordShapes.isOpen("Dmaj7"))
    }
}

class TabTest {
    @Test
    fun aNewTabHasOneEmptyBarOfEightSteps() {
        val doc = TabDoc.blank()
        assertTrue(doc.isEmpty)
        assertEquals(1, doc.sections.single().bars.size)
        assertEquals(8, doc.sections.single().bars.single().steps)
        assertEquals(48, doc.sections.single().bars.single().cells.size)
    }

    @Test
    fun settingACellChangesOnlyThatCell() {
        val doc = TabDoc.blank().setCell(0, 0, string = 2, step = 3, text = "5h")
        val bar = doc.sections[0].bars[0]
        assertEquals("5h", bar.cell(2, 3))
        assertEquals(1, bar.cells.count { it.isNotEmpty() })
        assertFalse(doc.isEmpty)
        // out of range changes nothing
        assertEquals(doc, doc.setCell(0, 0, string = 9, step = 0, text = "1"))
        assertEquals(doc, doc.setCell(0, 0, string = 0, step = 99, text = "1"))
    }

    @Test
    fun barsCanBeAddedDuplicatedAndDeleted() {
        var doc = TabDoc.blank().setCell(0, 0, 0, 0, "3")
        doc = doc.addBar(0, after = 0)
        assertEquals(2, doc.sections[0].bars.size)
        doc = doc.duplicateBar(0, 0)
        assertEquals(3, doc.sections[0].bars.size)
        assertEquals("3", doc.sections[0].bars[1].cell(0, 0))
        assertTrue(doc.sections[0].bars[2].isEmpty)
        doc = doc.deleteBar(0, 0)
        assertEquals(2, doc.sections[0].bars.size)
        // the last bar is emptied rather than removed
        val single = TabDoc.blank().setCell(0, 0, 0, 0, "7").deleteBar(0, 0)
        assertEquals(1, single.sections[0].bars.size)
        assertTrue(single.isEmpty)
    }

    @Test
    fun changingTheStepCountKeepsTheNotesThatFit() {
        var doc = TabDoc.blank().setCell(0, 0, 1, 1, "2").setCell(0, 0, 1, 7, "9")
        doc = doc.setSteps(0, 0, 4)
        val small = doc.sections[0].bars[0]
        assertEquals(4, small.steps)
        assertEquals(24, small.cells.size)
        assertEquals("2", small.cell(1, 1))
        assertEquals(1, small.cells.count { it.isNotEmpty() }) // the note on step 7 no longer fits
        val big = doc.setSteps(0, 0, 16).sections[0].bars[0]
        assertEquals("2", big.cell(1, 1))
        assertEquals(96, big.cells.size)
    }

    @Test
    fun sectionsCanBeAddedRenamedAndRemoved() {
        var doc = TabDoc.blank().addSection("Solo")
        assertEquals(listOf("Riff", "Solo"), doc.sections.map { it.name })
        doc = doc.renameSection(1, "Outro riff")
        assertEquals("Outro riff", doc.sections[1].name)
        doc = doc.deleteSection(0)
        assertEquals(listOf("Outro riff"), doc.sections.map { it.name })
        assertEquals(1, doc.deleteSection(0).sections.size) // never ends up with none
    }

    @Test
    fun cellsAreValidatedAsFretsWithOptionalTechniques() {
        listOf("", "0", "12", "24", "5h", "7p", "3/", "3\\", "5b", "5~", "x").forEach { assertTrue("$it", TabDoc.isValidCell(it)) }
        listOf("h", "123", "5hh", "a", "-", "5 ").forEach { assertFalse("'$it'", TabDoc.isValidCell(it)) }
        assertEquals(12, TabDoc.fretOf("12h"))
        assertNull(TabDoc.fretOf("x"))
    }

    @Test
    fun theAsciiTabLinesUpWithTechniquesInsteadOfDashes() {
        var doc = TabDoc.blank()
        doc = doc.setCell(0, 0, 4, 0, "5h").setCell(0, 0, 4, 1, "7").setCell(0, 0, 3, 2, "10")
        val lines = doc.toAscii().lines()
        assertEquals("[Riff]", lines[0])
        assertEquals(6, lines.drop(1).take(6).size)
        val e = lines[1]; val a = lines[5]; val d = lines[4]
        assertTrue(e.startsWith("e|") && lines[6].startsWith("E|"))
        // "5h" then "7": the hammer-on mark sits where the dash would be, so it reads 5h7
        assertTrue("A string was: $a", a.startsWith("A|5h7-"))
        // a two-digit fret widens the whole column, so every string still lines up
        assertEquals(e.length, a.length)
        assertEquals(e.length, d.length)
        assertTrue("D string was: $d", d.contains("10-"))
    }

    @Test
    fun aTabSurvivesStorageAndDamagedTextIsRejected() {
        val doc = TabDoc.blank().setCell(0, 0, 0, 0, "3").addSection("Solo").setCell(1, 0, 5, 7, "0")
        val back = TabCodec.decode(TabCodec.encode(doc))
        assertEquals(doc, back)
        assertNull(TabCodec.decode(""))
        assertNull(TabCodec.decode("{not json"))
        assertNull(TabCodec.decode("""{"sections":[]}"""))
    }

    @Test
    fun aBarWithTheWrongNumberOfCellsIsRepairedOnLoad() {
        val broken = """{"sections":[{"name":"A","bars":[{"steps":4,"cells":["1","2","zzz"]}]}]}"""
        val bar = TabCodec.decode(broken)!!.sections[0].bars[0]
        assertEquals(24, bar.cells.size)
        assertEquals("1", bar.cell(0, 0))
        assertEquals("", bar.cell(0, 2)) // an invalid cell is dropped
        assertEquals(TabBar.STRINGS * 4, bar.cells.size)
    }

    @Test
    fun typingDigitsBuildsFretNumbersUpToTwentyFour() {
        assertEquals("1", TabInput.press("", "1", continuing = false))
        assertEquals("12", TabInput.press("1", "2", continuing = true))
        assertEquals("15", TabInput.press("1", "5", continuing = true))
        assertEquals("5", TabInput.press("2", "5", continuing = true)) // 25 is not a fret
        assertEquals("2", TabInput.press("1", "2", continuing = false)) // a pause starts a new number
        assertEquals("3", TabInput.press("12", "3", continuing = true)) // already two digits
    }

    @Test
    fun techniquesAttachToAFretAndReplaceEachOther() {
        assertEquals("5h", TabInput.press("5", "h", continuing = false))
        assertEquals("5p", TabInput.press("5h", "p", continuing = false))
        assertEquals("12/", TabInput.press("12", "/", continuing = false))
        assertEquals("", TabInput.press("", "h", continuing = false))
        assertEquals("x", TabInput.press("x", "~", continuing = false))
        assertEquals("x", TabInput.press("7", "x", continuing = false))
        assertEquals("3", TabInput.press("5h", "3", continuing = true))
    }

    @Test
    fun stepChoicesIncludeTheDefault() {
        assertTrue(TabBar.DEFAULT_STEPS in TabBar.STEP_CHOICES)
        assertArrayEquals(arrayOf("e", "B", "G", "D", "A", "E"), TabDoc.STRING_NAMES.toTypedArray())
    }
}
