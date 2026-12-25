import Testing
import Foundation
@testable import PocketStudioKit

@Suite("Theory, Tuner, Tab, Midi and Audio Tests")
struct TheoryAndTunerTests {
    @Test("The circle goes up in fifths and holds relative minors")
    func circleOfFifths() {
        let majors = (0..<12).map { Circle.keyAt(position: $0, minor: false).name }
        #expect(majors == ["C", "G", "D", "A", "E", "B", "F#", "Db", "Ab", "Eb", "Bb", "F"])
        let minors = (0..<12).map { Circle.keyAt(position: $0, minor: true).name }
        #expect(minors == ["Am", "Em", "Bm", "F#m", "C#m", "G#m", "Ebm", "Bbm", "Fm", "Cm", "Gm", "Dm"])

        let keyC = MusicKey.parse("C")!
        let keyAm = MusicKey.parse("Am")!
        #expect(Circle.positionOf(key: keyC) == Circle.positionOf(key: keyAm))
        #expect(Circle.positionOf(key: MusicKey.parse("G")!) == 1)
        #expect(Circle.positionOf(key: MusicKey.parse("Em")!) == 1)
        #expect(Circle.positionOf(key: MusicKey.parse("F")!) == 11)
        #expect(Circle.positionOf(key: MusicKey.parse("Dm")!) == 11)
    }

    @Test("Key signature counts off the circle")
    func keySignature() {
        #expect(Circle.signature(position: 0).text == "no sharps or flats")
        #expect(Circle.signature(position: 1).text == "1 sharp: F#")
        #expect(Circle.signature(position: 2).text == "2 sharps: F# C#")
        #expect(Circle.signature(position: 11).text == "1 flat: Bb")
        #expect(Circle.signature(position: 9).text == "3 flats: Bb Eb Ab")
        #expect(Circle.signature(position: 6).count == 6)
        #expect(Circle.signature(position: 7).count == 5)

        let d = MusicKey.parse("D")!.scale.map { Spelling.name($0, flats: false) }
        #expect(d.contains("F#") && d.contains("C#") && !d.contains("G#"))
    }

    @Test("Chords of a key sit next to it on the circle")
    func chordsNeighborsOnCircle() {
        let keyC = MusicKey.parse("C")!
        let (left, home, right) = Circle.neighbors(position: Circle.positionOf(key: keyC))
        #expect(Circle.keyAt(position: left, minor: false).name == "F")
        #expect(Circle.keyAt(position: home, minor: false).name == "C")
        #expect(Circle.keyAt(position: right, minor: false).name == "G")
        #expect(Circle.keyAt(position: left, minor: true).name == "Dm")
        #expect(Circle.keyAt(position: home, minor: true).name == "Am")
        #expect(Circle.keyAt(position: right, minor: true).name == "Em")

        let inKey = Set(Theory.diatonic(keyC).map { $0.name })
        #expect(inKey.subtracting(["Bdim"]) == Set(["C", "F", "G", "Dm", "Am", "Em"]))
    }

    @Test("Numerals become chords in any key")
    func numeralsResolution() {
        let keyC = MusicKey.parse("C")!
        let keyG = MusicKey.parse("G")!
        let keyA = MusicKey.parse("A")!
        #expect(Theory.resolveAll(keyC, ["I", "V", "vi", "IV"]) == ["C", "G", "Am", "F"])
        #expect(Theory.resolveAll(keyG, ["I", "V", "vi", "IV"]) == ["G", "D", "Em", "C"])
        #expect(Theory.resolveAll(keyC, ["ii7", "V7", "Imaj7"]) == ["Dm7", "G7", "Cmaj7"])
        #expect(Theory.resolveAll(keyA, ["I", "IV", "V"]) == ["A", "D", "E"])
        #expect(Theory.resolve(keyA, "I7") == "A7")
    }

    // ---- Tuner Tests ----

    private func tone(hz: Double, frames: Int = 4096, rate: Int = 44100, harmonics: Bool = true) -> [Float] {
        return (0..<frames).map { i in
            let t = Double(i) / Double(rate)
            var v = sin(2.0 * Double.pi * hz * t)
            if harmonics {
                v += 0.5 * sin(2.0 * Double.pi * 2.0 * hz * t) + 0.3 * sin(2.0 * Double.pi * 3.0 * hz * t)
            }
            return Float(v * 0.3)
        }
    }

    @Test("Every open guitar string is found by Yin")
    func openGuitarStringsPitchDetection() {
        let rate = 44100
        for hz in [82.41, 110.0, 146.83, 196.0, 246.94, 329.63] {
            let found = Yin.detect(samples: tone(hz: hz, rate: rate), sampleRate: rate)
            #expect(found != nil, "no pitch found for \(hz)")
            if let found = found {
                #expect(abs(Double(found) - hz) < 0.6)
            }
        }
    }

    @Test("Silence and noise give no pitch")
    func silenceAndNoise() {
        let rate = 44100
        #expect(Yin.detect(samples: [Float](repeating: 0.0, count: 4096), sampleRate: rate) == nil)
        var seed: UInt32 = 7
        let noise = (0..<4096).map { _ -> Float in
            seed = seed &* 1664525 &+ 1013904223
            return (Float(seed & 0xFFFF) / 32768.0 - 1.0) * 0.2
        }
        #expect(Yin.detect(samples: noise, sampleRate: rate) == nil)
    }

    @Test("Note reading and cents")
    func noteReadingAndCents() {
        let a = Notes.fromFrequency(440.0)
        #expect(a.label == "A4")
        #expect(abs(a.cents - 0.0) < 0.5)
        #expect(a.inTune)
        #expect(Notes.fromFrequency(82.41).label == "E2")
        #expect(Notes.fromFrequency(329.63).label == "E4")
        #expect(Notes.fromFrequency(261.63).label == "C4")
        #expect(Notes.fromFrequency(185.0).label == "F#3")
    }

    // ---- Tab Tests ----

    @Test("TabDoc editing and ASCII export")
    func tabDocEditing() {
        var doc = TabDoc.blank()
        #expect(!doc.sections.isEmpty)
        doc = doc.setCell(section: 0, bar: 0, string: 0, step: 0, text: "0")
        doc = doc.setCell(section: 0, bar: 0, string: 0, step: 1, text: "3")
        doc = doc.setCell(section: 0, bar: 0, string: 0, step: 2, text: "5")
        #expect(doc.sections[0].bars[0].cell(string: 0, step: 0) == "0")
        #expect(doc.sections[0].bars[0].cell(string: 0, step: 1) == "3")
        #expect(doc.sections[0].bars[0].cell(string: 0, step: 2) == "5")

        let ascii = doc.toAscii()
        #expect(ascii.contains("[Riff]"))
        #expect(ascii.contains("e|0-3-5-"))

        #expect(TabInput.press(current: "1", key: "2", continuing: true) == "12")
        #expect(TabInput.press(current: "12", key: "h", continuing: false) == "12h")
    }

    // ---- Midi & Synth Tests ----

    @Test("MidiTools conversion")
    func midiToolsConversion() {
        let marks = [
            KeyMark(on: true, midi: 60, velocity: 0.8, frame: 0),
            KeyMark(on: false, midi: 60, velocity: 0.0, frame: 24000), // 0.5s at 48k
            KeyMark(on: true, midi: 64, velocity: 0.7, frame: 24000),
            KeyMark(on: false, midi: 64, velocity: 0.0, frame: 48000)
        ]
        let notes = MidiTools.fromKeyMarks(marks: marks, totalFrames: 48000, rate: 48000)
        #expect(notes.count == 2)
        #expect(notes[0].midi == 60)
        #expect(notes[0].start == 0)
        #expect(notes[0].dur == 500)
        #expect(notes[1].midi == 64)
        #expect(notes[1].start == 500)
        #expect(notes[1].dur == 500)
    }

    @Test("Voices produce audio and decay")
    func voicesAudioProduction() {
        let piano = PianoVoice(midi: 60, velocity: 0.8, rate: 48000)
        var maxSample: Float = 0.0
        for _ in 0..<1000 {
            let s = abs(piano.next())
            if s > maxSample { maxSample = s }
        }
        #expect(maxSample > 0.05, "Piano did not produce sound")
        piano.release()
        for _ in 0..<48000 {
            _ = piano.next()
            if piano.isDone { break }
        }
        #expect(piano.isDone)

        let drum = DrumVoice(midi: 36, velocity: 0.9, rate: 48000) // kick
        var drumMax: Float = 0.0
        for _ in 0..<1000 {
            let s = abs(drum.next())
            if s > drumMax { drumMax = s }
        }
        #expect(drumMax > 0.1, "Kick did not produce sound")
    }

    @Test("Mixdown and Wav writing")
    func mixdownAndWavWriting() throws {
        let tmpDir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: tmpDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tmpDir) }

        let wavUrl = tmpDir.appendingPathComponent("test.wav")
        let writer = try WavWriter(url: wavUrl, sampleRate: 48000, channels: 1)
        let samples: [Int16] = (0..<48000).map { i in
            Int16(round(Double(Int16.max / 2) * sin(2.0 * Double.pi * 440.0 * Double(i) / 48000.0)))
        }
        try writer.write(samples: samples)
        try writer.close()

        guard let info = Wav.info(url: wavUrl) else {
            #expect(Bool(false), "Wav info is nil")
            return
        }
        #expect(info.sampleRate == 48000)
        #expect(info.channels == 1)
        #expect(info.bitsPerSample == 16)
        #expect(info.frameCount == 48000)
        #expect(info.durationMs == 1000)

        let peaks = Wav.peaks(url: wavUrl, buckets: 16)
        #expect(peaks.count == 16)
        #expect(peaks.allSatisfy { $0 > 50 })

        let outUrl = tmpDir.appendingPathComponent("mixed.wav")
        let rendered = Mixdown.render(
            sources: [MixSource(url: wavUrl, volume: 0.8, pan: 0.0)],
            outURL: outUrl
        )
        #expect(rendered)
        let outInfo = Wav.info(url: outUrl)
        #expect(outInfo != nil)
        #expect(outInfo?.channels == 2)
        #expect(outInfo?.sampleRate == 48000)
    }
}
