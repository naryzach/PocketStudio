import Testing
import Foundation
@testable import PocketStudioKit

@Suite("MIDI Output Codec Tests")
struct MidiOutputTests {
    @Test("Encodes NoteOn and NoteOff raw MIDI bytes")
    func encodesNoteOnAndOff() {
        let on = MidiOutputPacket.noteOn(channel: 0, note: 60, velocity: 100)
        #expect(on.rawBytes == [0x90, 60, 100])

        let off = MidiOutputPacket.noteOff(channel: 9, note: 36, velocity: 0)
        #expect(off.rawBytes == [0x89, 36, 0])
    }

    @Test("Encodes Pitch Bend center, min, and max")
    func encodesPitchBend() {
        let center = MidiOutputPacket.pitchBend(channel: 0, value: 0)
        #expect(center.rawBytes == [0xE0, 0x00, 0x40])

        let minBend = MidiOutputPacket.pitchBend(channel: 2, value: -8192)
        #expect(minBend.rawBytes == [0xE2, 0x00, 0x00])

        let maxBend = MidiOutputPacket.pitchBend(channel: 0, value: 8191)
        #expect(maxBend.rawBytes == [0xE0, 0x7F, 0x7F])
    }

    @Test("Frames Wi-Fi Direct UDP packet with WSD1 magic header")
    func framesWifiPacket() {
        let pkt = MidiOutputPacket.controlChange(channel: 0, controller: 64, value: 127)
        let data = Array(pkt.wifiFrameData)
        #expect(data == [0x57, 0x53, 0x44, 0x31, 0x03, 0xB0, 64, 127])
    }
}
