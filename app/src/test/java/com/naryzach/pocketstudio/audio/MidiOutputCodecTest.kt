package com.naryzach.pocketstudio.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class MidiOutputCodecTest {
    @Test
    fun encodesNoteOnAndOff() {
        assertArrayEquals(byteArrayOf(0x90.toByte(), 60, 100), MidiOutputCodec.noteOn(0, 60, 100))
        assertArrayEquals(byteArrayOf(0x89.toByte(), 36, 0), MidiOutputCodec.noteOff(9, 36))
    }

    @Test
    fun encodesPitchBendAndWifiFrame() {
        assertArrayEquals(byteArrayOf(0xE0.toByte(), 0x00, 0x40), MidiOutputCodec.pitchBend(0, 0))
        val cc = MidiOutputCodec.controlChange(0, 64, 127)
        val framed = MidiOutputCodec.wrapWifiFrame(cc)
        assertArrayEquals(
            byteArrayOf(0x57, 0x53, 0x44, 0x31, 0x03, 0xB0.toByte(), 64, 127),
            framed,
        )
    }
}
