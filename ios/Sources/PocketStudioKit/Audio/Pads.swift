import Foundation

public enum Pads {
    public static let cols = 4
    public static let rows = 4
    public static let count = cols * rows
    public static let topKey = 108

    public enum Bank: String, CaseIterable, Codable, Identifiable, Sendable {
        case drums = "DRUMS"
        case chords = "CHORDS"
        case notes = "NOTES"

        public var id: String { rawValue }

        public var label: String {
            switch self {
            case .drums: return "Drums"
            case .chords: return "Chords"
            case .notes: return "Notes"
            }
        }

        public var blurb: String {
            switch self {
            case .drums: return "Kick, snare, hats and percussion"
            case .chords: return "One tap, one chord. Hold it to let it ring"
            case .notes: return "Every pad is in the scale, so none is a wrong one"
            }
        }
    }

    public enum Tone: String, CaseIterable, Sendable {
        case kick, snare, hat, tom, cymbal, clap, perc
        case home, away, tension, chord
        case root, note
    }

    public struct Pad: Equatable, Sendable {
        public let label: String
        public let sub: String
        public let midis: [Int]
        public let tone: Tone

        public init(label: String, sub: String, midis: [Int], tone: Tone) {
            self.label = label
            self.sub = sub
            self.midis = midis
            self.tone = tone
        }
    }

    // MARK: - Drums

    public static func drums() -> [Pad?] {
        let layout = [
            49, 51, 56, 54,
            70, 63, 64, 37,
            50, 47, 43, 39,
            36, 38, 42, 46
        ]
        return layout.map { midi in
            guard let kitPad = DrumKit.padFor(midi: midi) else { return nil }
            let label = kitPad.kind == .tambourine ? "Tambo" : kitPad.label
            return Pad(label: label, sub: "", midis: [kitPad.midi], tone: toneOf(kitPad.kind))
        }
    }

    private static func toneOf(_ kind: DrumKit.Kind) -> Tone {
        switch kind {
        case .kick: return .kick
        case .snare, .rim: return .snare
        case .closedHat, .openHat: return .hat
        case .tom, .conga: return .tom
        case .crash, .ride: return .cymbal
        case .clap: return .clap
        case .cowbell, .tambourine, .shaker: return .perc
        }
    }

    // MARK: - Chords

    private static let chordLow = 55
    private static let chordHigh = 71
    private static let bassLow = 36

    public static func chordPad(name: String, sub: String, tone: Tone, lifted: Bool = false) -> Pad? {
        guard let chord = Loops.chordOf(name) else { return nil }
        let shift = lifted ? 12 : 0
        guard let upper = Loops.voiceLead([chord], low: chordLow + shift, high: chordHigh + shift).first, !upper.isEmpty else {
            return nil
        }
        let bass = bassLow + (((chord.bass - bassLow) % 12) + 12) % 12
        return Pad(label: name, sub: sub, midis: [bass] + upper, tone: tone)
    }

    private static func toneOfDegree(_ degree: Int) -> Tone {
        switch degree {
        case 1, 3, 6: return .home
        case 2, 4: return .away
        default: return .tension
        }
    }

    public static func keyChords(_ key: MusicKey) -> [Pad?] {
        func family(_ chords: [DegreeChord]) -> [Pad?] {
            var res = chords.map { chordPad(name: $0.name, sub: $0.roman, tone: toneOfDegree($0.degree)) }
            if let first = chords.first {
                res.append(chordPad(name: first.name, sub: "high", tone: .home, lifted: true))
            }
            return res
        }
        return family(Theory.diatonic(key, sevenths: false)) + family(Theory.diatonic(key, sevenths: true))
    }

    public static func listChords(_ names: [String], key: MusicKey?) -> [Pad?] {
        var known: [String: DegreeChord] = [:]
        if let k = key {
            for sevenths in [false, true] {
                for dc in Theory.diatonic(k, sevenths: sevenths) {
                    if known[dc.name] == nil { known[dc.name] = dc }
                }
            }
        }
        let pads: [Pad?] = Array(names.compactMap { n -> Pad? in
            let d = known[n]
            return chordPad(name: n, sub: d?.roman ?? "", tone: d != nil ? toneOfDegree(d!.degree) : .chord)
        }.prefix(count))
        return pads + Array(repeating: nil, count: max(0, count - pads.count))
    }

    // MARK: - Notes

    public static func scaleStart(tonic: Int, octave: Int) -> Int {
        return 12 * (octave + 1) + ((tonic % 12) + 12) % 12
    }

    public static func scaleKeys(scale: ScaleDef, start: Int, count: Int = Pads.count) -> [Int] {
        let n = max(1, scale.intervals.count)
        return (0..<count).map { i in
            start + 12 * (i / n) + scale.intervals[i % n]
        }
    }

    public static func highestOctave(tonic: Int, scale: ScaleDef) -> Int {
        var octave = 7
        while octave > 0, let last = scaleKeys(scale: scale, start: scaleStart(tonic: tonic, octave: octave)).last, last > topKey {
            octave -= 1
        }
        return octave
    }

    public static func notePads(tonic: Int, scale: ScaleDef, octave: Int, flats: Bool) -> [Pad?] {
        let keys = scaleKeys(scale: scale, start: scaleStart(tonic: tonic, octave: octave))
        let pads: [Pad?] = keys.map { k in
            let oct = Int(floor(Double(k) / 12.0)) - 1
            let isRoot = (((k - tonic) % 12) + 12) % 12 == 0
            return Pad(label: Spelling.name(k, flats: flats), sub: "\(oct)", midis: [k], tone: isRoot ? .root : .note)
        }
        var out: [Pad?] = []
        for row in stride(from: rows - 1, through: 0, by: -1) {
            out.append(contentsOf: pads[(row * cols)..<(row * cols + cols)])
        }
        return out
    }

    // MARK: - Touch and Time

    public static func velocity(fromMiddle: Float, dynamics: Bool) -> Float {
        if !dynamics { return 0.85 }
        let clamped = max(0.0, min(1.0, fromMiddle))
        return max(0.5, min(0.95, 0.95 - 0.4 * clamped))
    }

    public static func periodMs(bpm: Int, perBeat: Int) -> Int {
        if perBeat <= 0 { return 0 }
        return max(20, Int(round(60000.0 / Double(max(1, bpm)) / Double(perBeat))))
    }

    public static func settle(notes: [MidiNote], bpm: Int, perBeat: Int) -> [MidiNote] {
        if perBeat <= 0 {
            return notes.compactMap { n -> MidiNote? in
                let end = n.start + n.dur
                if end <= 0 { return nil }
                if n.start >= 0 { return n }
                return MidiNote(start: 0, dur: end, midi: n.midi, vel: n.vel)
            }.sorted { a, b in
                a.start == b.start ? a.midi < b.midi : a.start < b.start
            }
        }
        let step = 60000.0 / Double(max(1, bpm)) / Double(perBeat)
        func snap(_ ms: Int) -> Double {
            return round(Double(ms) / step) * step
        }
        let least = max(1, Int(round(step)))
        return notes.map { n in
            let start = max(0, Int(round(snap(n.start))))
            let end = Int(round(snap(n.start + n.dur)))
            return MidiNote(start: start, dur: max(least, end - start), midi: n.midi, vel: n.vel)
        }.sorted { a, b in
            a.start == b.start ? a.midi < b.midi : a.start < b.start
        }
    }

    public static func wholeBarsMs(spanMs: Int64, bpm: Int) -> Int64 {
        let bar = 4.0 * 60000.0 / Double(max(1, bpm))
        let bars = max(1.0, ceil(Double(spanMs) / bar - 1e-9))
        return Int64(round(bars * bar))
    }
}
