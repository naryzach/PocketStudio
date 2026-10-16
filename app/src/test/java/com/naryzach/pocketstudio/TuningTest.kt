package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.music.CustomTuning
import com.naryzach.pocketstudio.music.Tunings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TuningTest {
    @Test
    fun notesAreNamedAndReadBack() {
        assertEquals("E2", Tunings.label(40))
        assertEquals("C4", Tunings.label(60))
        assertEquals("A4", Tunings.label(69))
        assertEquals("Eb3", Tunings.label(51, flats = true))
        assertEquals("D#3", Tunings.label(51))
        assertEquals(40, Tunings.parseNote("E2"))
        assertEquals(46, Tunings.parseNote("A#2"))
        assertEquals(46, Tunings.parseNote("bb2"))
        assertEquals(23, Tunings.parseNote("B0"))
        assertNull(Tunings.parseNote("H2"))
        assertNull(Tunings.parseNote("E"))
    }

    @Test
    fun frequenciesFollowEqualTemperament() {
        assertEquals(440f, Tunings.frequency(69), 0.01f)
        assertEquals(82.41f, Tunings.frequency(40), 0.01f)
        assertEquals(261.63f, Tunings.frequency(60), 0.01f)
        assertEquals(41.20f, Tunings.frequency(28), 0.01f) // the 4-string bass's low E
    }

    @Test
    fun everyPresetIsSortedOutAndHasANameAndStrings() {
        val ids = Tunings.PRESETS.map { it.id }
        assertEquals("ids are unique", ids.size, ids.toSet().size)
        for (t in Tunings.PRESETS) {
            if (t.isChromatic) continue
            assertTrue("${t.id} has strings", t.notes.size in 3..7)
            assertTrue("${t.id} is within the range", t.notes.all { it in Tunings.LOWEST..Tunings.HIGHEST })
        }
        assertEquals("E A D G B E", Tunings.find("guitar-standard", emptyList()).summary)
        assertEquals("D A D G B E", Tunings.find("guitar-drop-d", emptyList()).summary)
        assertEquals("Eb Ab Db Gb Bb Eb", Tunings.find("guitar-half-down", emptyList()).summary)
        assertEquals("G C E A", Tunings.find("uke-standard", emptyList()).summary)
        assertEquals("E A D G", Tunings.find("bass-4", emptyList()).summary)
        assertEquals("G D A E", Tunings.find("violin", emptyList()).summary)
    }

    @Test
    fun theBestKnownTuningsHaveTheRightNotes() {
        fun notes(id: String) = Tunings.find(id, emptyList()).notes.map { Tunings.label(it) }
        assertEquals(listOf("E2", "A2", "D3", "G3", "B3", "E4"), notes("guitar-standard"))
        assertEquals(listOf("D2", "A2", "D3", "G3", "A3", "D4"), notes("guitar-dadgad"))
        assertEquals(listOf("D2", "G2", "D3", "G3", "B3", "D4"), notes("guitar-open-g"))
        assertEquals(listOf("B1", "E2", "A2", "D3", "G3", "B3", "E4"), notes("guitar-7"))
        assertEquals(listOf("B0", "E1", "A1", "D2", "G2"), notes("bass-5"))
        assertEquals(listOf("G4", "C4", "E4", "A4"), notes("uke-standard"))
        assertEquals(listOf("G3", "D4", "A4", "E5"), notes("violin"))
        assertEquals(listOf("C2", "G2", "D3", "A3"), notes("cello"))
        // half step down is every string one semitone below standard
        assertEquals(Tunings.find("guitar-standard", emptyList()).notes.map { it - 1 }, Tunings.find("guitar-half-down", emptyList()).notes)
        assertEquals(Tunings.find("guitar-standard", emptyList()).notes.map { it - 2 }, Tunings.find("guitar-full-down", emptyList()).notes)
        assertEquals(Tunings.find("guitar-standard", emptyList()).notes.map { it - 4 }, Tunings.find("guitar-c", emptyList()).notes)
    }

    @Test
    fun theNearestStringIsChosenByPitchWhateverTheTuning() {
        val standard = Tunings.find("guitar-standard", emptyList())
        assertEquals(0, Tunings.nearestString(standard, 80f))
        assertEquals(1, Tunings.nearestString(standard, 112f))
        assertEquals(3, Tunings.nearestString(standard, 190f))
        assertEquals(5, Tunings.nearestString(standard, 335f))
        // in drop D the low string is a whole tone lower, so 74 Hz is that string, not the E above
        val dropD = Tunings.find("guitar-drop-d", emptyList())
        assertEquals(0, Tunings.nearestString(dropD, 74f))
        // the ukulele's G is the 440-ish A's neighbour, not the lowest string
        val uke = Tunings.find("uke-standard", emptyList())
        assertEquals(0, Tunings.nearestString(uke, 392f))
        assertEquals(1, Tunings.nearestString(uke, 262f))
        assertEquals(3, Tunings.nearestString(uke, 440f))
    }

    @Test
    fun centsAreRelativeToTheStringBeingTuned() {
        assertEquals(0f, Tunings.cents(82.41f, 40), 0.5f)
        assertEquals(100f, Tunings.cents(87.31f, 40), 1f)   // F2 is a semitone sharp of E2
        assertEquals(-100f, Tunings.cents(77.78f, 40), 1f)
        assertEquals(30f, Tunings.cents(447.7f, 69), 1f)
        // a string tuned down: 73.42 Hz is D2, exactly on target in drop D
        assertEquals(0f, Tunings.cents(73.42f, 38), 0.5f)
    }

    @Test
    fun aCustomTuningIsFoundByIdAndAnUnknownIdFallsBackToStandard() {
        val mine = CustomTuning("c1", "My open thing", listOf(38, 45, 50, 54, 57, 62))
        val found = Tunings.find("c1", listOf(mine))
        assertEquals("My open thing", found.name)
        assertTrue(found.custom)
        assertEquals("D A D F# A D", found.summary)
        assertEquals("Standard", Tunings.find("gone", listOf(mine)).name)
    }

    @Test
    fun aStringIsTunedOnlyOnceItHasHeldInTune() {
        val streak = com.naryzach.pocketstudio.music.TuneStreak(needed = 4)
        // passing through the right pitch on the way up does not count
        assertEquals(false, streak.hear(2, true)); assertEquals(false, streak.hear(2, true))
        assertEquals(false, streak.hear(2, false))
        // holding it does
        assertEquals(false, streak.hear(2, true)); assertEquals(false, streak.hear(2, true)); assertEquals(false, streak.hear(2, true))
        assertEquals(true, streak.hear(2, true))
        // another string starts counting from the beginning, and silence resets it
        assertEquals(false, streak.hear(3, true))
        assertEquals(false, streak.hear(null, false))
        assertEquals(false, streak.hear(3, true))
    }
}
