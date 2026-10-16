package com.naryzach.pocketstudio.audio

import com.naryzach.pocketstudio.music.MidiNote
import com.naryzach.pocketstudio.music.MidiTools
import java.io.File

/** Plays the notes of a piano or drum take into a recording again, the way the on-screen keys make sound, so the result sits with the rest of the take's family. */
object MidiRender {
    /** The level the keys are mixed at when played live (see [LiveSynth]). */
    const val LIVE_GAIN = 1.6f

    fun pcm(notes: List<MidiNote>, sound: KeySound, speed: Double = 1.0): ShortArray =
        Synth.render(MidiTools.toEvents(notes, speed), Synth.RATE, tailSec = 1.2, sound = sound, liveGain = LIVE_GAIN)

    /** Writes the notes as a mono WAV; false when there is nothing to play. */
    fun writeWav(notes: List<MidiNote>, sound: KeySound, out: File, speed: Double = 1.0): Boolean {
        val pcm = pcm(notes, sound, speed)
        if (pcm.isEmpty()) return false
        WavWriter(out, Synth.RATE, 1).use { it.write(pcm, pcm.size) }
        return true
    }
}
