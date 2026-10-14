package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.music.KeyNames
import com.naryzach.pocketstudio.music.KeyboardGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PianoKeysTest {
    private val three = KeyboardGeometry(lowMidi = 48, octaves = 3, width = 880f, height = 300f) // C3 up to C6

    @Test
    fun threeOctavesAndTheTopKeyHaveTheRightNumberOfKeys() {
        assertEquals(22, three.whites.size)            // 3 x 7 white keys and the top C
        assertEquals(15, three.blacks.size)            // 3 x 5
        assertEquals(48, three.whites.first())
        assertEquals(84, three.whites.last())
        assertEquals(40.0f, three.keyWidth, 0.001f)
        val two = KeyboardGeometry(60, 2, 600f, 300f)
        assertEquals(15, two.whites.size)
        assertEquals(10, two.blacks.size)
    }

    @Test
    fun aTouchLandsOnTheKeyUnderTheFinger() {
        // low on the keys: white ones, 40 wide, starting at C3
        assertEquals(48, three.keyAt(10f, 250f))   // C
        assertEquals(50, three.keyAt(50f, 250f))   // D
        assertEquals(52, three.keyAt(90f, 250f))   // E
        assertEquals(53, three.keyAt(130f, 250f))  // F
        assertEquals(84, three.keyAt(879f, 250f))  // the top C
    }

    @Test
    fun blackKeysSitOnTopAtTheBackOfTheKeys() {
        val csharp = three.blacks.first { it.midi == 49 }
        assertEquals(49, three.keyAt(csharp.centerX, 50f))
        // the same spot lower down is the white key under it
        assertEquals(48, three.keyAt(csharp.centerX - 5f, 250f))
        // between C# and D# at the back is the white D key
        val dsharp = three.blacks.first { it.midi == 51 }
        val gap = (csharp.centerX + dsharp.centerX) / 2
        assertEquals(50, three.keyAt(gap, 50f))
        // no black key between E and F
        assertTrue(three.blacks.none { Math.floorMod(it.midi, 12) == 4 || Math.floorMod(it.midi, 12) == 11 }) // none between E and F, or B and C
        assertTrue(three.blacks.map { it.midi }.containsAll(listOf(49, 51, 54, 56, 58)))
    }

    @Test
    fun outsideTheKeyboardIsNothing() {
        assertNull(three.keyAt(-1f, 100f))
        assertNull(three.keyAt(880f, 100f))
        assertNull(three.keyAt(100f, 301f))
        assertNull(three.keyAt(100f, -2f))
    }

    @Test
    fun everyBlackKeyIsBetweenItsTwoWhiteNeighbours() {
        for (b in three.blacks) {
            val left = three.whites.indexOf(b.midi - 1)
            assertTrue("midi ${b.midi}", b.centerX > three.whiteLeft(left) && b.centerX < three.whiteLeft(left + 2))
        }
    }

    @Test
    fun touchingNearerTheFrontPlaysHarder() {
        assertTrue(three.velocityAt(280f) > three.velocityAt(150f))
        assertTrue(three.velocityAt(150f) > three.velocityAt(20f))
        assertTrue(three.velocityAt(0f) >= 0.35f && three.velocityAt(300f) <= 0.95f)
    }

    @Test
    fun theKeyboardStaysWithinThePianoAndOnAC() {
        assertEquals(24, KeyboardGeometry.clampLow(0, 3))
        assertEquals(72, KeyboardGeometry.clampLow(100, 3))   // C5 up to C8 is the highest three-octave window
        assertEquals(84, KeyboardGeometry.clampLow(100, 2))
        assertEquals(48, KeyboardGeometry.clampLow(50, 3))    // always lands on a C
        assertEquals(3, KeyboardGeometry.octavesFor(900f))
        assertEquals(2, KeyboardGeometry.octavesFor(700f))
    }

    @Test
    fun blackKeysAreWhereThePitchClassesSay() {
        assertTrue(KeyboardGeometry.isBlack(61) && KeyboardGeometry.isBlack(70) && KeyboardGeometry.isBlack(58))
        assertTrue(!KeyboardGeometry.isBlack(60) && !KeyboardGeometry.isBlack(64) && !KeyboardGeometry.isBlack(65))
    }

    @Test
    fun everyKeyHasAName() {
        // white keys: letters, the Cs with their octave (middle C is C4)
        assertEquals("C4", KeyNames.white(60)); assertEquals("D", KeyNames.white(62)); assertEquals("E", KeyNames.white(64))
        assertEquals("F", KeyNames.white(65)); assertEquals("G", KeyNames.white(67)); assertEquals("A", KeyNames.white(69))
        assertEquals("B", KeyNames.white(71)); assertEquals("C5", KeyNames.white(72)); assertEquals("C3", KeyNames.white(48))
        assertTrue(KeyNames.isC(48) && KeyNames.isC(60) && !KeyNames.isC(61))
        // black keys: a sharp and a flat
        assertEquals("C#", KeyNames.sharp(61)); assertEquals("Db", KeyNames.flat(61))
        assertEquals("F#", KeyNames.sharp(66)); assertEquals("Gb", KeyNames.flat(66))
        assertEquals("A#", KeyNames.sharp(70)); assertEquals("Bb", KeyNames.flat(70))
        assertEquals("", KeyNames.sharp(60)); assertEquals("", KeyNames.white(61))
        // every key on a three-octave keyboard is named one way or the other
        val geo = KeyboardGeometry(48, 3, 1000f, 300f)
        assertTrue(geo.whites.all { KeyNames.white(it).isNotEmpty() })
        assertTrue(geo.blacks.all { KeyNames.sharp(it.midi).isNotEmpty() && KeyNames.flat(it.midi).isNotEmpty() })
    }
}
