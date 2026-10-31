package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.Pads
import com.naryzach.pocketstudio.music.MusicKey
import com.naryzach.pocketstudio.ui.pads.PadPlayer
import com.naryzach.pocketstudio.ui.pads.PadSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PadPlayerTest {
    private val log = ArrayList<String>()
    private val player = PadPlayer({ m, v, r -> log.add("on $m ${(v * 100).toInt()} $r") }, { log.add("off $it") })

    private fun pad(vararg keys: Int) = Pads.Pad("p", "", keys.toList(), Pads.Tone.CHORD)

    @Test
    fun aPadStrikesEveryKeyItHasAndLetsThemGoTogether() {
        val chord = pad(40, 60, 64, 67)
        player.down(chord, 0.8f, 0)
        assertEquals(listOf("on 40 80 0", "on 60 80 0", "on 64 80 0", "on 67 80 0"), log)
        log.clear()
        player.up(chord)
        assertEquals(listOf("off 40", "off 60", "off 64", "off 67"), log)
    }

    @Test
    fun aKeyTwoPadsShareKeepsRingingUntilTheLastOfThemLetsGo() {
        val c = pad(36, 60, 64, 67)
        val am = pad(45, 60, 64, 69)
        player.down(c, 0.8f, 0)
        log.clear()
        player.down(am, 0.8f, 0)
        // the shared keys are struck again (let go of first, so they sound afresh); the new ones are just struck
        assertEquals(listOf("on 45 80 0", "off 60", "on 60 80 0", "off 64", "on 64 80 0", "on 69 80 0"), log)
        log.clear()
        player.up(c)
        // 60 and 64 are still held by the other pad
        assertEquals(listOf("off 36", "off 67"), log)
        log.clear()
        player.up(am)
        assertEquals(listOf("off 45", "off 60", "off 64", "off 69"), log)
    }

    @Test
    fun aRepeatingPadHandsItsRateToEveryKey() {
        player.down(pad(36, 48), 0.5f, 125)
        assertEquals(listOf("on 36 50 125", "on 48 50 125"), log)
    }

    @Test
    fun letGoOfAPadThatIsNotHeldDoesNothing() {
        player.up(pad(60))
        assertTrue(log.isEmpty())
        val p = pad(60)
        player.down(p, 0.8f, 0)
        player.releaseAll()
        log.clear()
        player.up(p)
        assertTrue(log.isEmpty())
    }

    @Test
    fun releaseAllLetsGoOfEverythingOnce() {
        player.down(pad(36, 60), 0.8f, 0)
        player.down(pad(60, 64), 0.8f, 0)
        log.clear()
        player.releaseAll()
        assertEquals(setOf("off 36", "off 60", "off 64"), log.toSet())
        assertEquals(3, log.size)
    }

    // ---- what the pads are ----------------------------------------------------------------------------------

    @Test
    fun theBankChoosesTheSoundAndThePads() {
        val setup = PadSetup(key = MusicKey(0, false))
        assertEquals(KeySound.DRUMS, setup.sound)
        assertEquals("Kick", setup.pads()[12]!!.label)
        val chords = setup.copy(bank = Pads.Bank.CHORDS, chordSound = KeySound.ORGAN)
        assertEquals(KeySound.ORGAN, chords.sound)
        assertEquals("C", chords.pads()[0]!!.label)
        val notes = setup.copy(bank = Pads.Bank.NOTES, noteSound = KeySound.BASS, octave = 2)
        assertEquals(KeySound.BASS, notes.sound)
        assertEquals(36, notes.pads()[12]!!.midis.single())
    }

    @Test
    fun aMinorScaleIsSpelledWithFlatsWhereTheKeyUsesThem() {
        val notes = PadSetup(bank = Pads.Bank.NOTES, tonic = 3, scaleId = "minor", octave = 3).pads().filterNotNull().map { it.label }
        assertTrue(notes.any { it == "Bb" } && notes.none { it.contains('#') })
        val sharp = PadSetup(bank = Pads.Bank.NOTES, tonic = 6, scaleId = "major", octave = 3).pads().filterNotNull().map { it.label }
        assertTrue(sharp.any { it == "F#" } && sharp.none { it.contains('b') })
    }
}
