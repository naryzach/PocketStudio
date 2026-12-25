import Foundation

public enum Loops {
    public static let beats = 4
    public static let minBpm = 40
    public static let maxBpm = 240
    public static let maxBars = 32

    private static let drumHitMs = 120
    private static let tailSec = 1.5

    public enum Kind: String, CaseIterable, Identifiable, Sendable {
        case pad = "Pads"
        case drums = "Drums"
        case bass = "Bass"

        public var id: String { rawValue }
        public var label: String { rawValue }

        public var targetPeak: Float {
            switch self {
            case .pad: return 0.35
            case .drums: return 0.55
            case .bass: return 0.50
            }
        }
    }

    public struct Style: Equatable, Identifiable, Sendable {
        public let id: String
        public let kind: Kind
        public let label: String
        public let blurb: String
        public let sound: KeySound

        public init(id: String, kind: Kind, label: String, blurb: String, sound: KeySound) {
            self.id = id
            self.kind = kind
            self.label = label
            self.blurb = blurb
            self.sound = sound
        }
    }

    public static let styles: [Style] = [
        Style(id: "warm", kind: .pad, label: "Warm pad", blurb: "Slow, soft chords that glide from one to the next", sound: .pad),
        Style(id: "shimmer", kind: .pad, label: "High shimmer", blurb: "The chords an octave up, thin and airy", sound: .pad),
        Style(id: "organ", kind: .pad, label: "Organ", blurb: "Steady organ chords, one a bar", sound: .organ),
        Style(id: "stabs", kind: .pad, label: "Offbeat stabs", blurb: "Short, bright chords between the beats", sound: .lead),
        Style(id: "arp", kind: .pad, label: "Arpeggio", blurb: "The notes of each chord rippling up and down", sound: .lead),

        Style(id: "rock", kind: .drums, label: "Rock", blurb: "Kick on 1 and 3, snare on 2 and 4, steady hats", sound: .drums),
        Style(id: "pop", kind: .drums, label: "Pop", blurb: "Light and clean, with a clap on the backbeat", sound: .drums),
        Style(id: "hiphop", kind: .drums, label: "Hip-hop", blurb: "Laid-back boom-bap with swung hats", sound: .drums),
        Style(id: "funk", kind: .drums, label: "Funk", blurb: "Busy sixteenth hats and ghost notes on the snare", sound: .drums),
        Style(id: "house", kind: .drums, label: "Four on the floor", blurb: "Kick on every beat, open hat in between", sound: .drums),
        Style(id: "shuffle", kind: .drums, label: "Shuffle", blurb: "A swinging triplet feel, like the blues", sound: .drums),
        Style(id: "ballad", kind: .drums, label: "Ballad", blurb: "Slow half-time: one big snare in the middle of the bar", sound: .drums),

        Style(id: "long", kind: .bass, label: "Long roots", blurb: "One low note a bar, holding the chord down", sound: .bass),
        Style(id: "fifths", kind: .bass, label: "Root and fifth", blurb: "The root, then the fifth halfway through", sound: .bass),
        Style(id: "eighths", kind: .bass, label: "Driving eighths", blurb: "Eight pumping notes a bar", sound: .bass),
        Style(id: "sync", kind: .bass, label: "Syncopated", blurb: "Off-beat hits with octave jumps", sound: .bass),
        Style(id: "walk", kind: .bass, label: "Walking", blurb: "Four steps a bar, leading into the next chord", sound: .bass)
    ]

    public static func style(_ id: String) -> Style? {
        return styles.first { $0.id == id }
    }

    public static func of(_ kind: Kind) -> [Style] {
        return styles.filter { $0.kind == kind }
    }

    public static func takeName(_ style: Style) -> String {
        switch style.kind {
        case .drums: return "\(style.label) beat"
        case .bass: return "\(style.label) bass"
        case .pad: return style.label
        }
    }

    public static func defaultBars(chordCount: Int) -> Int {
        if chordCount <= 4 { return 4 }
        if chordCount <= 8 { return 8 }
        if chordCount == 12 { return 12 }
        let clamped = min(chordCount, maxBars)
        return clamped <= 16 ? 16 : clamped
    }

    public struct Made: Equatable, Sendable {
        public let style: Style
        public let notes: [MidiNote]
        public let lengthMs: Int
        public let bpm: Int
        public let bars: Int

        public var sound: KeySound { style.sound }

        public init(style: Style, notes: [MidiNote], lengthMs: Int, bpm: Int, bars: Int) {
            self.style = style
            self.notes = notes
            self.lengthMs = lengthMs
            self.bpm = bpm
            self.bars = bars
        }
    }

    public static func make(style: Style, chordNames: [String], bpm: Int, bars: Int) -> Made {
        let tempo = max(minBpm, min(maxBpm, bpm))
        let n = max(1, min(maxBars, bars))
        var chords = chordNames.compactMap(chordOf)
        if chords.isEmpty, let c = chordOf("C") {
            chords = [c]
        }
        let perBar = (0..<n).map { chords[$0 % chords.count] }
        let notes: [MidiNote]
        switch style.kind {
        case .pad: notes = pad(style: style, perBar: perBar, bpm: tempo)
        case .drums: notes = drums(style: style, bars: n, bpm: tempo)
        case .bass: notes = bass(style: style, perBar: perBar, bpm: tempo)
        }
        let sorted = notes.sorted { a, b in
            a.start == b.start ? a.midi < b.midi : a.start < b.start
        }
        return Made(style: style, notes: sorted, lengthMs: ms(Double(n * beats), bpm: tempo), bpm: tempo, bars: n)
    }

    /// Renders `made` as mono 16-bit PCM of exact bar length, folding the 1.5s ring-out tail onto the start.
    public static func render(_ made: Made) -> [Int16] {
        let total = Int(ceil(Double(made.lengthMs) / 1000.0 * Double(Synth.rate)))
        if total <= 0 { return [] }
        let long = Synth.render(
            events: MidiTools.toEvents(made.notes),
            rate: Synth.rate,
            tailSec: tailSec,
            sound: made.sound,
            liveGain: MidiRender.liveGain
        )
        var sum = [Int](repeating: 0, count: total)
        for i in long.indices {
            sum[i % total] += Int(long[i])
        }
        return sum.map { Int16(clamping: $0) }
    }

    public static func peak(_ pcm: [Int16]) -> Float {
        var m = 0
        for s in pcm {
            let a = s == Int16.min ? 32768 : abs(Int(s))
            if a > m { m = a }
        }
        return Float(m) / 32768.0
    }

    public static func mixVolume(pcm: [Int16], kind: Kind) -> Float {
        let p = peak(pcm)
        if p < 0.001 { return 1.0 }
        return max(0.2, min(1.5, kind.targetPeak / p))
    }

    public static func scaled(_ pcm: [Int16], volume: Float) -> [Int16] {
        return pcm.map { Int16(clamping: Int(round(Float($0) * volume))) }
    }

    // MARK: - Chords & Voice Leading

    public struct LoopChord: Equatable, Sendable {
        public let root: Int
        public let bass: Int
        public let intervals: [Int]
        public let pitchClasses: [Int]

        public init(root: Int, bass: Int, intervals: [Int]) {
            self.root = root
            self.bass = bass
            self.intervals = intervals
            var seen = Set<Int>()
            var pcs: [Int] = []
            for iv in intervals {
                let pc = ((root + iv) % 12 + 12) % 12
                if seen.insert(pc).inserted { pcs.append(pc) }
            }
            self.pitchClasses = pcs
        }
    }

    public static func chordOf(_ name: String) -> LoopChord? {
        guard let parts = ChordVoicing.parts(name) else { return nil }
        return LoopChord(root: parts.root, bass: parts.bass, intervals: parts.intervals)
    }

    public static func voiceLead(_ chords: [LoopChord], low: Int, high: Int) -> [[Int]] {
        let center = Double(low + high) / 2.0
        var out: [[Int]] = []
        var previous: [Int]? = nil

        for c in chords {
            let choices = c.pitchClasses.map { pc in
                (low...high).filter { (($0 % 12) + 12) % 12 == pc }
            }
            var best: [Int] = []
            var bestScore = Double.greatestFiniteMagnitude
            var picked = [Int](repeating: 0, count: choices.count)

            func search(_ i: Int) {
                if i == choices.count {
                    let v = picked.sorted()
                    guard let first = v.first, let last = v.last else { return }
                    let span = Double(last - first)
                    let score: Double
                    if let prev = previous {
                        let movement = v.reduce(0.0) { acc, n in
                            let nearest = prev.map { abs($0 - n) }.min() ?? 0
                            return acc + Double(nearest)
                        }
                        score = movement + 0.4 * span
                    } else {
                        let avg = Double(v.reduce(0, +)) / Double(v.count)
                        score = abs(avg - center) + 0.3 * span
                    }
                    if score < bestScore {
                        bestScore = score
                        best = v
                    }
                    return
                }
                for n in choices[i] {
                    picked[i] = n
                    search(i + 1)
                }
            }
            search(0)
            out.append(best)
            previous = best
        }
        return out
    }

    public static func lowRoot(_ pitchClass: Int) -> Int {
        return 28 + (((pitchClass - 28) % 12) + 12) % 12
    }

    // MARK: - Time

    private static func ms(_ beats: Double, bpm: Int) -> Int {
        return Int(round(beats * 60000.0 / Double(bpm)))
    }

    private static func note(startBeats: Double, durBeats: Double, midi: Int, velocity: Float, bpm: Int) -> MidiNote {
        let start = ms(startBeats, bpm: bpm)
        let end = ms(startBeats + durBeats, bpm: bpm)
        let dur = max(MidiTools.minDurMs, end - start)
        let vel = max(1, min(127, Int(round(velocity * 127.0))))
        return MidiNote(start: start, dur: dur, midi: midi, vel: vel)
    }

    // MARK: - Pads

    private static func pad(style: Style, perBar: [LoopChord], bpm: Int) -> [MidiNote] {
        let range: (Int, Int)
        switch style.id {
        case "shimmer": range = (67, 86)
        case "arp": range = (60, 83)
        default: range = (55, 74)
        }
        let doubled = voiceLead(perBar + perBar, low: range.0, high: range.1)
        let voicings = Array(doubled.suffix(perBar.count))
        switch style.id {
        case "stabs":
            return voicings.enumerated().flatMap { (bar, v) in
                (0..<beats).flatMap { beat in
                    v.map { note(startBeats: Double(bar) * 4.0 + Double(beat) + 0.5, durBeats: 0.3, midi: $0, velocity: 0.75, bpm: bpm) }
                }
            }
        case "arp":
            return voicings.enumerated().flatMap { (bar, v) -> [MidiNote] in
                guard let first = v.first else { return [] }
                let up = v + [first + 12]
                let middle = up.count > 2 ? Array(up.dropFirst().dropLast().reversed()) : []
                let cycle = up + middle
                return (0..<8).map { i in
                    note(startBeats: Double(bar) * 4.0 + Double(i) * 0.5, durBeats: 0.45, midi: cycle[i % cycle.count], velocity: i % 2 == 0 ? 0.8 : 0.6, bpm: bpm)
                }
            }
        case "shimmer":
            return held(voicings: voicings, bpm: bpm, velocity: 0.55)
        default:
            return held(voicings: voicings, bpm: bpm, velocity: 0.7)
        }
    }

    private static func held(voicings: [[Int]], bpm: Int, velocity: Float) -> [MidiNote] {
        struct Open {
            let midi: Int
            let startBeat: Double
            var endBeat: Double
        }
        var finished: [Open] = []
        var open: [Int: Open] = [:]
        for (bar, v) in voicings.enumerated() {
            let start = Double(bar) * 4.0
            let vSet = Set(v)
            for m in Array(open.keys) where !vSet.contains(m) {
                if let removed = open.removeValue(forKey: m) { finished.append(removed) }
            }
            for m in v {
                if var existing = open[m] {
                    existing.endBeat = start + 4.0
                    open[m] = existing
                } else {
                    open[m] = Open(midi: m, startBeat: start, endBeat: start + 4.0)
                }
            }
        }
        finished.append(contentsOf: open.values)
        return finished.map { note(startBeats: $0.startBeat, durBeats: $0.endBeat - $0.startBeat, midi: $0.midi, velocity: velocity, bpm: bpm) }
    }

    // MARK: - Drums

    private struct Lane {
        let midi: Int
        let steps: String
    }

    private struct DrumPattern {
        let perBar: Int
        let swing: Double
        let lanes: [Lane]
    }

    private static let kick = 36
    private static let snare = 38
    private static let clap = 39
    private static let hat = 42
    private static let openHat = 46

    private static let drumPatterns: [String: DrumPattern] = [
        "rock": DrumPattern(perBar: 16, swing: 0.0, lanes: [
            Lane(midi: kick, steps: "9.......9.7....."),
            Lane(midi: snare, steps: "....9.......9..."),
            Lane(midi: hat, steps: "7.5.6.5.7.5.6.5.")
        ]),
        "pop": DrumPattern(perBar: 16, swing: 0.0, lanes: [
            Lane(midi: kick, steps: "9.....5.9.5....."),
            Lane(midi: snare, steps: "....9.......9..."),
            Lane(midi: clap, steps: "....5.......5..."),
            Lane(midi: hat, steps: "7.5.7.5.7.5.7.5.")
        ]),
        "hiphop": DrumPattern(perBar: 16, swing: 0.18, lanes: [
            Lane(midi: kick, steps: "9.....6..9.6...."),
            Lane(midi: snare, steps: "....9.......9..."),
            Lane(midi: hat, steps: "7.3.7.3.7.3.7.35")
        ]),
        "funk": DrumPattern(perBar: 16, swing: 0.0, lanes: [
            Lane(midi: kick, steps: "9..5..6...9.5..."),
            Lane(midi: snare, steps: "....9..3.3..9..3"),
            Lane(midi: hat, steps: "7353735373537353")
        ]),
        "house": DrumPattern(perBar: 16, swing: 0.0, lanes: [
            Lane(midi: kick, steps: "9...9...9...9..."),
            Lane(midi: clap, steps: "....7.......7..."),
            Lane(midi: openHat, steps: "..8...8...8...8."),
            Lane(midi: hat, steps: ".3.3.3.3.3.3.3.3")
        ]),
        "shuffle": DrumPattern(perBar: 12, swing: 0.0, lanes: [
            Lane(midi: kick, steps: "9.....7....."),
            Lane(midi: snare, steps: "...9.....9.."),
            Lane(midi: hat, steps: "7.57.57.57.5")
        ]),
        "ballad": DrumPattern(perBar: 16, swing: 0.0, lanes: [
            Lane(midi: kick, steps: "9.....5.....5..."),
            Lane(midi: snare, steps: "........8......."),
            Lane(midi: hat, steps: "4.3.4.3.4.3.4.3.")
        ])
    ]

    private static func drums(style: Style, bars: Int, bpm: Int) -> [MidiNote] {
        guard let p = drumPatterns[style.id] else { return [] }
        let step = Double(beats) / Double(p.perBar)
        var out: [MidiNote] = []
        for bar in 0..<bars {
            for lane in p.lanes {
                for (i, ch) in lane.steps.enumerated() {
                    guard let strength = ch.wholeNumberValue else { continue }
                    let at = Double(bar) * 4.0 + Double(i) * step + (i % 2 == 1 ? p.swing * step : 0.0)
                    let start = ms(at, bpm: bpm)
                    let vel = max(1, min(127, Int(round(Float(strength) / 9.0 * 127.0))))
                    out.append(MidiNote(start: start, dur: drumHitMs, midi: lane.midi, vel: vel))
                }
            }
        }
        return out
    }

    // MARK: - Bass

    private static let syncSteps = [0, 3, 6, 8, 11, 14]
    private static let syncStrength: [Float] = [0.95, 0.7, 0.8, 0.9, 0.7, 0.8]
    private static let syncOctave = [0, 0, 12, 0, 0, 12]

    private static func bass(style: Style, perBar: [LoopChord], bpm: Int) -> [MidiNote] {
        var out: [MidiNote] = []
        for (bar, c) in perBar.enumerated() {
            let b = Double(bar) * 4.0
            let root = lowRoot(c.bass)
            let next = lowRoot(perBar[(bar + 1) % perBar.count].bass)
            func add(_ beat: Double, _ dur: Double, _ midi: Int, _ velocity: Float) {
                out.append(note(startBeats: b + beat, durBeats: dur, midi: midi, velocity: velocity, bpm: bpm))
            }
            switch style.id {
            case "long":
                add(0.0, 3.92, root, 0.85)
            case "fifths":
                add(0.0, 1.9, root, 0.9)
                add(2.0, 1.9, root + 7, 0.75)
            case "eighths":
                for i in 0..<8 {
                    add(Double(i) * 0.5, 0.45, root, i % 2 == 0 ? 0.9 : 0.65)
                }
            case "sync":
                for i in syncSteps.indices {
                    add(Double(syncSteps[i]) * 0.25, 0.4, root + syncOctave[i], syncStrength[i])
                }
            case "walk":
                let third = root + (c.intervals.count > 1 ? c.intervals[1] : 4)
                let fifth = root + (c.intervals.count > 2 ? c.intervals[2] : 7)
                let approach = next > root ? next - 1 : (next < root ? next + 1 : next - 1)
                add(0.0, 0.95, root, 0.9)
                add(1.0, 0.95, third, 0.7)
                add(2.0, 0.95, fifth, 0.75)
                add(3.0, 0.95, approach, 0.7)
            default:
                break
            }
        }
        return out
    }
}
