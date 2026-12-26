import CoreGraphics
import Foundation
import Testing
@testable import PocketStudioKit

private func file(_ name: String) -> URL { FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString)-\(name)") }

private func tone(_ hz: Double, seconds: Double, rate: Int = 44_100, from: Int = 0, loudness: Double = 0.4) -> [Float] {
    (from..<(from + Int(seconds * Double(rate)))).map {
        let turn = 2 * Double.pi * hz * Double($0) / Double(rate)
        return Float(loudness * (sin(turn) + 0.5 * sin(2 * turn) + 0.25 * sin(3 * turn)) / 1.75)
    }
}

@Suite("Files")
struct WavTests {
    @Test("A recording that broke off gets a header that fits")
    func repair() throws {
        let url = file("a.wav")
        defer { try? FileManager.default.removeItem(at: url) }
        let writer = try WavWriter(url: url, sampleRate: 8000, channels: 1)
        try writer.write(samples: [Int16](repeating: 100, count: 4000))
        #expect(Wav.info(url: url)?.durationMs == 500, "Also while it is being written")
        // Half a sample at the end, as when the phone was switched off.
        try writer.write(bytes: Data([7]))
        Wav.repair(url: url)
        #expect(Wav.info(url: url)?.frameCount == 4000)
        let header = try Data(contentsOf: url).prefix(44)
        #expect(header.suffix(4).reversed().reduce(0) { $0 << 8 | Int($1) } == 8000)
    }

    @Test("What is no sound file is refused")
    func noSound() throws {
        let url = file("b.wav")
        defer { try? FileManager.default.removeItem(at: url) }
        try Data("RIFF1234WAVEfmt nothing that makes any sense at all here".utf8).write(to: url)
        #expect(Wav.info(url: url) == nil)
        #expect(Wav.peaks(url: url).isEmpty)
        Wav.repair(url: url)
    }

    @Test("The picture of a recording is loud where the recording is")
    func peaks() throws {
        let url = file("c.wav")
        defer { try? FileManager.default.removeItem(at: url) }
        let writer = try WavWriter(url: url, sampleRate: 44_100, channels: 1)
        try writer.write(samples: [Int16](repeating: 0, count: 200_000) + [Int16](repeating: 32_767, count: 200_000))
        try writer.close()
        let peaks = Wav.peaks(url: url, buckets: 10)
        #expect(peaks == [0, 0, 0, 0, 0, 255, 255, 255, 255, 255])
    }

    @Test("Sound keeps its pitch and length at another rate, however it is cut into pieces")
    func resampler() {
        let resampler = LinearResampler(from: 44_100, to: 48_000)
        let sound = tone(440, seconds: 1)
        var out: [Float] = []
        var at = 0
        for size in [1, 700, 3, 4096] + [Int](repeating: 2048, count: 40) where at < sound.count {
            out += resampler.process(Array(sound[at..<min(sound.count, at + size)]))
            at += size
        }
        #expect(abs(out.count - 48_000) <= 2)
        let crossings = zip(out, out.dropFirst()).filter { $0 < 0 && $1 >= 0 }.count
        #expect(abs(crossings - 440) <= 1)
    }
}

@Suite("Recorder")
@MainActor
struct RecorderTests {
    private func settle() async { try? await Task.sleep(nanoseconds: 100_000_000) }

    @Test("What comes in ends up in the file")
    func records() async throws {
        let hub = AudioMicHub(useHardware: false), recorder = AudioRecorder(hub: hub), url = file("take.wav")
        defer { try? FileManager.default.removeItem(at: url) }
        recorder.start(to: url)
        #expect(recorder.isRecording)
        for _ in 0..<10 { hub.injectSamples([Float](repeating: 0.25, count: 4410), sampleRate: 44_100) }
        recorder.pause()
        hub.injectSamples([Float](repeating: 0.9, count: 4410), sampleRate: 44_100)
        recorder.resume()
        // Headphones with another rate were plugged in.
        for _ in 0..<10 { hub.injectSamples([Float](repeating: 0.25, count: 4800), sampleRate: 48_000) }
        await settle()
        let made = try #require(recorder.stop())
        #expect(made.sampleRate == 44_100)
        #expect(abs(made.durationMs - 2000) <= 2)
        #expect(!made.clipped)
        #expect(Wav.info(url: url)?.durationMs == made.durationMs)
        #expect(!hub.isOwnedBy(AudioRecorder.ownerId))
    }

    @Test("A phone call pauses the recording, and nobody else gets the microphone meanwhile")
    func interrupted() async throws {
        let hub = AudioMicHub(useHardware: false), recorder = AudioRecorder(hub: hub), url = file("take.wav")
        defer { try? FileManager.default.removeItem(at: url) }
        recorder.start(to: url)
        let answer = hub.start(owner: "tuner", onSamples: { _, _ in })
        #expect(answer == AudioMicHub.busyMessage)
        hub.injectSamples([Float](repeating: 0.25, count: 44_100), sampleRate: 44_100)
        hub.interrupt()
        await settle()
        #expect(recorder.isRecording && recorder.isPaused)
        recorder.resume()
        hub.injectSamples([Float](repeating: 0.25, count: 44_100), sampleRate: 44_100)
        let made = try #require(recorder.stop())
        #expect(made.durationMs == 2000)
    }

    @Test("Discarding leaves no file behind")
    func cancelled() {
        let hub = AudioMicHub(useHardware: false), recorder = AudioRecorder(hub: hub), url = file("take.wav")
        recorder.start(to: url)
        hub.injectSamples([Float](repeating: 0.25, count: 4410), sampleRate: 44_100)
        recorder.cancel()
        #expect(!recorder.isRecording)
        #expect(!FileManager.default.fileExists(atPath: url.path))
    }
}

@Suite("Listening")
struct ListeningTests {
    @Test("The tuner follows a note, down to the lowest string of a bass")
    func pitch() async {
        for hz in [30.87, 41.2, 110, 659.3] {
            let follower = PitchFollower()
            follower.lowestHz = 25
            let heard = Box<Float>()
            var at = 0
            for _ in 0..<12 {
                follower.hear(tone(hz, seconds: 2048.0 / 44_100, from: at), rate: 44_100) { if let new = $0 { heard.value = new } }
                at += 2048
                try? await Task.sleep(nanoseconds: 40_000_000)
            }
            #expect(abs(Double(heard.value ?? 0) - hz) < hz * 0.01, "\(hz) Hz was heard as \(heard.value ?? 0)")
        }
    }

    @Test("A chord that rings is named")
    func chord() async {
        let ear = ChordEar()
        let heard = Box<String>()
        let sound = [220.0, 261.63, 329.63].map { tone($0, seconds: 1.4, loudness: 0.25) }
        let mix = sound[0].indices.map { sound[0][$0] + sound[1][$0] + sound[2][$0] }
        for start in stride(from: 0, to: mix.count - 2048, by: 2048) {
            ear.hear(Array(mix[start..<(start + 2048)]), rate: 44_100) { if let chord = $0.chord { heard.value = chord } }
            try? await Task.sleep(nanoseconds: 30_000_000)
        }
        #expect(heard.value == "Am")
    }

    private final class Box<Value>: @unchecked Sendable {
        private let lock = NSLock()
        private var stored: Value?
        var value: Value? {
            get { lock.lock(); defer { lock.unlock() }; return stored }
            set { lock.lock(); stored = newValue; lock.unlock() }
        }
    }
}

@Suite("Tempo")
struct TempoTests {
    @Test("A bar of the metronome is as long as the tempo says, and starts with the high click")
    func bar() {
        let bar = Metronome.bar(bpm: 120, rate: 48_000)
        #expect(bar.count == 96_000)
        #expect(bar[0..<2000].contains { $0 != 0 })
        #expect(bar[24_000..<26_000].contains { $0 != 0 })
        #expect(!bar[12_000..<20_000].contains { $0 != 0 })
        #expect(Metronome.bar(bpm: 0).count > 0)
    }

    @Test("Taps give the tempo, and a pause starts again")
    func taps() {
        var tempo = TapTempo()
        let start = Date(timeIntervalSince1970: 1000)
        let found = [0, 0.5, 1.0, 9.0, 9.6].map { tempo.tap(at: start + $0) }
        #expect(found == [nil, 120, 120, nil, 100])
    }
}

@Suite("Written music as sound")
struct PlaybackTests {
    @Test("A score becomes notes on the beat")
    func score() {
        let score = Score.blank(num: 4, den: 4)
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: ScoreNote(step: 28))
            .place(bar: 0, staff: .treble, at: 4, len: 8, note: ScoreNote(step: 32))
            .place(bar: 1, staff: .bass, at: 0, len: 16, note: ScoreNote(step: 14))
        let notes = NotationPlayback.events(score, bpm: 120).sorted { $0.at < $1.at }
        #expect(notes.map(\.midi) == [60, 67, 36])
        #expect(notes.map(\.at) == [0, 0.5, 2])
        #expect(notes.map(\.len) == [0.5, 1, 2])
        #expect(NotationPlayback.durationSec(score, bpm: 120) == 8)
        #expect(NotationPlayback.position(score, bpm: 120, sec: 2.6)?.bar == 1)
        #expect(NotationPlayback.position(score, bpm: 120, sec: 2.6)?.at == 4)
        #expect(NotationPlayback.position(score, bpm: 120, sec: 8) == nil)
    }

    @Test("The key changes the sound of a plain note")
    func key() {
        let sharp = Score.blank(fifths: 1).place(bar: 0, staff: .treble, at: 0, len: 4, note: ScoreNote(step: 31))
        #expect(NotationPlayback.events(sharp, bpm: 100).map(\.midi) == [66])
        let natural = Score.blank(fifths: 1).place(bar: 0, staff: .treble, at: 0, len: 4, note: ScoreNote(step: 31, alter: 0))
        #expect(NotationPlayback.events(natural, bpm: 100).map(\.midi) == [65])
    }

    @Test("Frets become notes on the right strings, and a string rings until it is struck again")
    func tab() {
        let doc = TabDoc.blank()
            .setCell(section: 0, bar: 0, string: 5, step: 0, text: "0")
            .setCell(section: 0, bar: 0, string: 5, step: 2, text: "5")
            .setCell(section: 0, bar: 0, string: 0, step: 4, text: "3")
        let notes = NotationPlayback.events(doc, bpm: 120)
        #expect(notes.map(\.midi) == [40, 45, 67])
        #expect(notes.map(\.at) == [0, 0.5, 1])
        #expect(abs(notes[0].len - 0.5) < 1e-9)
        #expect(NotationPlayback.position(doc, bpm: 120, sec: 1.0) == TabPosition(section: 0, bar: 0, step: 4))
        #expect(NotationPlayback.position(doc, bpm: 120, sec: 2.0) == nil)
        #expect(NotationPlayback.position(doc, bpm: 120, sec: -1) == nil)
    }

    @Test("A strum starts with the low string, a hammer-on is softer and a dead note has no pitch")
    func strum() {
        var doc = TabDoc.blank()
        for (string, step, text) in [(5, 0, "0"), (4, 0, "2"), (3, 0, "2"), (0, 3, "5h"), (0, 4, "7"), (1, 6, "x")] {
            doc = doc.setCell(section: 0, bar: 0, string: string, step: step, text: text)
        }
        let notes = NotationPlayback.events(doc, bpm: 100)
        #expect(notes.prefix(3).map(\.midi) == [40, 47, 52])
        #expect(notes[0].at < notes[1].at && notes[1].at < notes[2].at)
        let plucked = notes.first { $0.midi == 69 }, hammered = notes.first { $0.midi == 71 }
        #expect((hammered?.vel ?? 1) < (plucked?.vel ?? 0))
        #expect(notes.filter(\.muted).count == 1)
        #expect(NotationPlayback.events(TabDoc.blank(), bpm: 100).isEmpty)
    }

    @Test("Music from the Android app is read, also where it leaves out the usual values")
    func android() {
        let score = ScoreCodec.decode(#"{"fifths":1,"bars":[{"treble":[{"at":0,"len":4,"notes":[{"step":28}]},{"at":4,"len":12}]},{}]}"#)
        #expect(score?.num == 4 && score?.den == 4)
        #expect(score?.bars.count == 2)
        #expect(score.map { NotationPlayback.events($0, bpm: 100).map(\.midi) } == [60])
        #expect(ScoreCodec.decode(#"{"den":0,"bars":[{}]}"#)?.den != 0)

        #expect(MidiCodec.decode(#"[{"start":0,"dur":100,"midi":60},{"start":5,"dur":7,"midi":62,"vel":30}]"#).map(\.vel) == [100, 30])
        #expect(MidiCodec.decode("nonsense").isEmpty)
    }

    @Test("A damaged tab is repaired so that every bar has all its places")
    func repairedTab() throws {
        let doc = try #require(TabCodec.decode(#"{"sections":[{"name":"A","bars":[{"steps":4,"cells":["3","what?","5"]}]},{"name":"B","bars":[]}]}"#))
        #expect(doc.sections[0].bars[0].cells.count == 24)
        #expect(doc.sections[0].bars[0].cells.prefix(3) == ["3", "", "5"])
        #expect(doc.sections[1].bars.count == 1)
        #expect(TabCodec.decode("") == nil)
        #expect(TabCodec.decode(TabCodec.encode(doc)) == doc)
    }
}

@Suite("Keys and strings")
struct LayoutTests {
    @Test("Two octaves of a piano have their keys where the picture has them")
    func piano() {
        let piano = PianoLayout(from: 60, whiteKeys: 14, size: CGSize(width: 700, height: 100))
        #expect(piano.keys.count == 24)
        #expect(piano.keys.filter(\.isBlack).count == 10)
        #expect(abs((piano.keys.filter { !$0.isBlack }.last?.frame.maxX ?? 0) - 700) < 0.01)
        for key in piano.keys {
            // Low on the key no black one is in the way.
            let point = CGPoint(x: key.frame.midX, y: key.isBlack ? 10 : 95)
            #expect(piano.key(at: point) == key.midi)
        }
        #expect(piano.key(at: CGPoint(x: 800, y: 50)) == nil)
        #expect(piano.key(at: CGPoint(x: -1, y: 50)) == nil)
        #expect(PianoLayout(from: 60, whiteKeys: 7, size: .zero).keys.isEmpty)
        #expect(PianoLayout(from: 120, whiteKeys: 14, size: CGSize(width: 100, height: 100)).keys.allSatisfy { $0.midi <= 127 })
    }

    @Test("The user's own fingerings come first")
    func ownVoicings() {
        let own = CustomChord(name: "Am", frets: "5,7,7,5,5,5", baseFret: 5)
        let shapes = ChordShapes.voicings("Am", custom: [own])
        #expect(shapes.first == own.shape)
        #expect(Set(shapes).count == shapes.count)
        #expect(shapes.count >= ChordShapes.voicings("Am", custom: []).count)
        #expect(ChordShapes.voicings("what?", custom: [own]).isEmpty)
    }

    @Test("Looking for a computer asks every address of the network once")
    func neighbors() {
        let own: UInt32 = 0xC0A8_0114 // 192.168.1.20
        let asked = MidiOutputEngine.neighbors(of: own, mask: 0xFFFF_FF00)
        #expect(asked.count == 253)
        #expect(!asked.contains(own))
        #expect(asked.first == 0xC0A8_0101 && asked.last == 0xC0A8_01FE)
        // In a huge network only the part around the phone.
        #expect(MidiOutputEngine.neighbors(of: own, mask: 0xFF00_0000).count == 253)
        #expect(MidiOutputEngine.neighbors(of: own, mask: 0xFFFF_FFFF).isEmpty)
    }
}
