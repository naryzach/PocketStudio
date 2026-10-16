package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.ui.chords.previewSound
import org.junit.Assert.assertEquals
import org.junit.Test

class TheorySoundTest {
    @Test
    fun theDrumKitIsHeardAsAPianoInTheTheoryCards() {
        assertEquals(KeySound.GRAND, previewSound(KeySound.DRUMS))
    }

    @Test
    fun everyOtherSoundIsHeardAsChosen() {
        for (sound in KeySound.entries.filter { it != KeySound.DRUMS }) assertEquals(sound, previewSound(sound))
    }
}
