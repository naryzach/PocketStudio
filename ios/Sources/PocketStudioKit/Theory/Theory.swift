import Foundation

public enum Spelling {
    private static let sharp = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    private static let flat = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]
    private static let letters: [Character] = ["C", "D", "E", "F", "G", "A", "B"]
    private static let natural = [0, 2, 4, 5, 7, 9, 11]

    public static let roots = ["C", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]

    public static func name(_ pc: Int, flats: Bool) -> String {
        let idx = ((pc % 12) + 12) % 12
        return flats ? flat[idx] : sharp[idx]
    }

    public static func pitchClass(_ root: String) -> Int {
        if let idx = roots.firstIndex(of: root) { return idx }
        if let idx = sharp.firstIndex(of: root) { return idx }
        if let idx = flat.firstIndex(of: root) { return idx }
        return 0
    }

    public static func prefersFlats(_ root: String) -> Bool {
        return (root.count > 1 && root.contains("b")) || root == "F"
    }

    public static func spell(root: String, pcs: [Int], offsets: [Int]) -> [String] {
        guard let firstChar = root.first, let start = letters.firstIndex(of: firstChar), offsets.count == pcs.count else {
            return pcs.map { name($0, flats: prefersFlats(root)) }
        }
        var out: [String] = []
        for i in pcs.indices {
            let letterIndex = (start + offsets[i]) % 7
            let diff = (((pcs[i] - natural[letterIndex] + 6) % 12 + 12) % 12) - 6
            let letter = String(letters[letterIndex])
            switch diff {
            case 0: out.append(letter)
            case 1: out.append("\(letter)#")
            case -1: out.append("\(letter)b")
            default: return pcs.map { name($0, flats: prefersFlats(root)) }
            }
        }
        return out
    }
}

public struct MusicKey: Equatable, Hashable, Sendable {
    public let tonic: Int
    public let minor: Bool

    public init(tonic: Int, minor: Bool) {
        self.tonic = ((tonic % 12) + 12) % 12
        self.minor = minor
    }

    public var flats: Bool {
        return minor ? [0, 2, 3, 5, 7, 10].contains(tonic) : [1, 3, 5, 8, 10].contains(tonic)
    }

    public var tonicName: String {
        return Spelling.name(tonic, flats: flats)
    }

    public var name: String {
        return tonicName + (minor ? "m" : "")
    }

    public var relativeMajor: MusicKey {
        return MusicKey(tonic: minor ? (tonic + 3) % 12 : tonic, minor: false)
    }

    public var relativeMinor: MusicKey {
        return MusicKey(tonic: minor ? tonic : (tonic + 9) % 12, minor: true)
    }

    public var scale: [Int] {
        let pattern = minor ? Theory.naturalMinor : Theory.major
        return pattern.map { (tonic + $0) % 12 }
    }

    public static func parse(_ text: String) -> MusicKey? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.isEmpty { return nil }
        let minor = t.hasSuffix("m") && !t.hasSuffix("dim") && !t.hasSuffix("maj")
        let root = minor ? String(t.dropLast()) : t
        let sharpRoots = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
        let flatRoots = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]

        if let idx = sharpRoots.firstIndex(of: root) {
            return MusicKey(tonic: idx, minor: minor)
        }
        if let idx = flatRoots.firstIndex(of: root) {
            return MusicKey(tonic: idx, minor: minor)
        }
        return nil
    }
}

public struct DegreeChord: Equatable, Sendable {
    public let degree: Int
    public let roman: String
    public let name: String
    public let root: Int
    public let symbol: String
    public let role: String

    public init(degree: Int, roman: String, name: String, root: Int, symbol: String, role: String) {
        self.degree = degree
        self.roman = roman
        self.name = name
        self.root = root
        self.symbol = symbol
        self.role = role
    }
}

public enum Circle {
    public static let majorLabels = ["C", "G", "D", "A", "E", "B", "F#/Gb", "Db", "Ab", "Eb", "Bb", "F"]
    public static let minorLabels = ["Am", "Em", "Bm", "F#m", "C#m", "G#m", "Ebm", "Bbm", "Fm", "Cm", "Gm", "Dm"]

    public static func positionOf(key: MusicKey) -> Int {
        return ((key.relativeMajor.tonic * 7) % 12 + 12) % 12
    }

    public static func keyAt(position: Int, minor: Bool) -> MusicKey {
        let p = ((position % 12) + 12) % 12
        let major = (p * 7) % 12
        return minor ? MusicKey(tonic: (major + 9) % 12, minor: true) : MusicKey(tonic: major, minor: false)
    }

    public struct Signature: Equatable, Sendable {
        public let count: Int
        public let sharps: Bool
        public let notes: [String]

        public var text: String {
            if count == 0 { return "no sharps or flats" }
            return "\(count) \(sharps ? "sharp" : "flat")\(count == 1 ? "" : "s"): \(notes.joined(separator: " "))"
        }
    }

    private static let sharpOrder = ["F#", "C#", "G#", "D#", "A#", "E#", "B#"]
    private static let flatOrder = ["Bb", "Eb", "Ab", "Db", "Gb", "Cb", "Fb"]

    public static func signature(position: Int) -> Signature {
        let p = ((position % 12) + 12) % 12
        if p <= 6 {
            return Signature(count: p, sharps: true, notes: Array(sharpOrder.prefix(p)))
        } else {
            return Signature(count: 12 - p, sharps: false, notes: Array(flatOrder.prefix(12 - p)))
        }
    }

    public static func neighbors(position: Int) -> (left: Int, home: Int, right: Int) {
        return (
            ((position - 1) % 12 + 12) % 12,
            ((position) % 12 + 12) % 12,
            ((position + 1) % 12 + 12) % 12
        )
    }
}

public enum Theory {
    public static let major = [0, 2, 4, 5, 7, 9, 11]
    public static let naturalMinor = [0, 2, 3, 5, 7, 8, 10]

    private static let majorRoman = ["I", "ii", "iii", "IV", "V", "vi", "vii°"]
    private static let minorRoman = ["i", "ii°", "III", "iv", "v", "VI", "VII"]
    private static let majorTriad = ["", "m", "m", "", "", "m", "dim"]
    private static let minorTriad = ["m", "dim", "", "m", "m", "", ""]
    private static let majorSeventh = ["maj7", "m7", "m7", "maj7", "7", "m7", "m7b5"]
    private static let minorSeventh = ["m7", "m7b5", "maj7", "m7", "m7", "maj7", "7"]
    private static let majorRole = ["home", "leads on", "leads on", "away from home", "wants to go home", "the relative minor", "pulls to home"]
    private static let minorRole = ["home", "pulls on", "the relative major", "away from home", "gentle tension", "the sixth", "the flat seventh"]

    public struct Progression: Equatable, Identifiable, Sendable {
        public var id: String { "\(name)-\(minor ? "m" : "M")" }
        public let name: String
        public let minor: Bool
        public let steps: [String]
        public let blurb: String

        public init(name: String, minor: Bool, steps: [String], blurb: String) {
            self.name = name
            self.minor = minor
            self.steps = steps
            self.blurb = blurb
        }
    }

    public static let progressions: [Progression] = [
        Progression(name: "Pop", minor: false, steps: ["I", "V", "vi", "IV"], blurb: "The four chords behind a huge number of songs"),
        Progression(name: "Fifties", minor: false, steps: ["I", "vi", "IV", "V"], blurb: "Doo-wop: home, relative minor, away, tension"),
        Progression(name: "Sad pop", minor: false, steps: ["vi", "IV", "I", "V"], blurb: "The pop loop starting on the minor"),
        Progression(name: "Folk", minor: false, steps: ["I", "IV", "V", "I"], blurb: "Three chords and home again"),
        Progression(name: "Canon", minor: false, steps: ["I", "V", "vi", "iii", "IV", "I", "IV", "V"], blurb: "Pachelbel's walk down and back up"),
        Progression(name: "Jazz ii-V-I", minor: false, steps: ["ii7", "V7", "Imaj7"], blurb: "The cadence jazz is built on"),
        Progression(name: "12-bar blues", minor: false, steps: ["I7", "I7", "I7", "I7", "IV7", "IV7", "I7", "I7", "V7", "IV7", "I7", "V7"], blurb: "The shape of the blues"),
        Progression(name: "Minor pop", minor: true, steps: ["i", "VI", "III", "VII"], blurb: "A minor key loop that lifts"),
        Progression(name: "Andalusian", minor: true, steps: ["i", "VII", "VI", "V"], blurb: "Flamenco's falling line"),
        Progression(name: "Minor blues", minor: true, steps: ["i7", "i7", "i7", "i7", "iv7", "iv7", "i7", "i7", "VI", "V7", "i7", "V7"], blurb: "Twelve bars in the minor")
    ]

    public static func diatonic(_ key: MusicKey, sevenths: Bool = false) -> [DegreeChord] {
        let pattern = key.minor ? naturalMinor : major
        let symbols = sevenths ? (key.minor ? minorSeventh : majorSeventh) : (key.minor ? minorTriad : majorTriad)
        let romans = key.minor ? minorRoman : majorRoman
        let roles = key.minor ? minorRole : majorRole

        var chords: [DegreeChord] = []
        for i in 0..<7 {
            let root = (key.tonic + pattern[i]) % 12
            let symbol = symbols[i]
            let numeral: String
            if sevenths {
                switch symbol {
                case "7", "m7": numeral = romans[i] + "7"
                case "maj7": numeral = romans[i] + "maj7"
                case "m7b5": numeral = romans[i].replacingOccurrences(of: "°", with: "") + "ø7"
                default: numeral = romans[i]
                }
            } else {
                numeral = romans[i]
            }
            let name = Spelling.name(root, flats: key.flats) + symbol
            chords.append(DegreeChord(degree: i + 1, roman: numeral, name: name, root: root, symbol: symbol, role: roles[i]))
        }
        return chords
    }

    public static func resolve(_ key: MusicKey, _ token: String) -> String {
        return resolveOptional(key, token) ?? token.trimmingCharacters(in: .whitespaces)
    }

    public static func resolveOptional(_ key: MusicKey, _ token: String) -> String? {
        let trimmed = token.trimmingCharacters(in: .whitespaces)
        let pattern = #"^([b#]?)([ivIV]+)(.*)$"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        let ns = trimmed as NSString
        guard let m = regex.firstMatch(in: trimmed, range: NSRange(location: 0, length: ns.length)) else { return nil }

        let accStr = ns.substring(with: m.range(at: 1))
        let numeral = ns.substring(with: m.range(at: 2))
        let suffix = ns.substring(with: m.range(at: 3))

        let accidental: Int = accStr == "b" ? -1 : (accStr == "#" ? 1 : 0)
        let degrees = ["i", "ii", "iii", "iv", "v", "vi", "vii"]
        guard let degree = degrees.firstIndex(of: numeral.lowercased()) else { return nil }
        let upper = numeral.first?.isUppercase ?? false
        let scale = key.minor ? naturalMinor : major
        let root = ((scale[degree] + key.tonic + accidental) % 12 + 12) % 12

        let symbol: String
        if suffix.contains("ø") || suffix.contains("m7b5") {
            symbol = "m7b5"
        } else if suffix.contains("°") || suffix.contains("dim") {
            symbol = suffix.contains("7") ? "dim7" : "dim"
        } else if suffix.contains("maj7") {
            symbol = "maj7"
        } else if suffix.contains("7") {
            symbol = upper ? "7" : "m7"
        } else {
            symbol = upper ? "" : "m"
        }

        let flats: Bool = accidental < 0 ? true : (accidental > 0 ? false : key.flats)
        return Spelling.name(root, flats: flats) + symbol
    }

    public static func resolveAll(_ key: MusicKey, _ numerals: [String]) -> [String] {
        return numerals.compactMap { resolveOptional(key, $0) }
    }
}

public enum ChordVoicing {
    public struct Parts: Equatable, Sendable {
        public let root: Int
        public let bass: Int
        public let intervals: [Int]

        public init(root: Int, bass: Int, intervals: [Int]) {
            self.root = root
            self.bass = bass
            self.intervals = intervals
        }
    }

    private static func intervalsOf(_ p: Chords.Parsed) -> [Int]? {
        let quality = ChordShapes.canonicalQuality(p.quality)
        if let q = ChordTheory.qualities.first(where: { $0.symbol == quality }) {
            return q.intervals
        }
        return quality == "dim7" ? [0, 3, 6, 9] : nil
    }

    public static func parts(_ chord: String) -> Parts? {
        guard let p = Chords.parseChord(chord), let intervals = intervalsOf(p) else { return nil }
        return Parts(root: p.root, bass: p.bass ?? p.root, intervals: intervals)
    }

    public static func midis(_ chord: String) -> [Int] {
        guard let p = Chords.parseChord(chord), let intervals = intervalsOf(p) else { return [] }
        let base = 48 + p.root
        var previous = -1
        let upper = intervals.map { step -> Int in
            let v = step < previous ? step + 12 : step
            previous = v
            return base + v
        }
        return [36 + (p.bass ?? p.root)] + upper
    }
}

public struct ScaleDef: Equatable, Identifiable, Sendable {
    public let id: String
    public let name: String
    public let intervals: [Int]
    public let blurb: String
    public let letters: [Int]

    public init(id: String, name: String, intervals: [Int], blurb: String, letters: [Int]? = nil) {
        self.id = id
        self.name = name
        self.intervals = intervals
        self.blurb = blurb
        self.letters = letters ?? Array(intervals.indices)
    }
}

public enum Scales {
    public static let all: [ScaleDef] = [
        ScaleDef(id: "major", name: "Major", intervals: [0, 2, 4, 5, 7, 9, 11], blurb: "Bright and settled"),
        ScaleDef(id: "minor", name: "Natural minor", intervals: [0, 2, 3, 5, 7, 8, 10], blurb: "Dark and serious"),
        ScaleDef(id: "majpent", name: "Major pentatonic", intervals: [0, 2, 4, 7, 9], blurb: "Five happy notes that never clash", letters: [0, 1, 2, 4, 5]),
        ScaleDef(id: "minpent", name: "Minor pentatonic", intervals: [0, 3, 5, 7, 10], blurb: "The rock and blues workhorse", letters: [0, 2, 3, 4, 6]),
        ScaleDef(id: "blues", name: "Blues", intervals: [0, 3, 5, 6, 7, 10], blurb: "Minor pentatonic plus the blue note", letters: [0, 2, 3, 4, 4, 6]),
        ScaleDef(id: "dorian", name: "Dorian", intervals: [0, 2, 3, 5, 7, 9, 10], blurb: "Minor with a lift"),
        ScaleDef(id: "phrygian", name: "Phrygian", intervals: [0, 1, 3, 5, 7, 8, 10], blurb: "Minor with a Spanish edge"),
        ScaleDef(id: "lydian", name: "Lydian", intervals: [0, 2, 4, 6, 7, 9, 11], blurb: "Major with a dreamy raised fourth"),
        ScaleDef(id: "mixolydian", name: "Mixolydian", intervals: [0, 2, 4, 5, 7, 9, 10], blurb: "Major with a bluesy flat seventh"),
        ScaleDef(id: "harmminor", name: "Harmonic minor", intervals: [0, 2, 3, 5, 7, 8, 11], blurb: "Minor with a pull up to the root"),
        ScaleDef(id: "melminor", name: "Melodic minor", intervals: [0, 2, 3, 5, 7, 9, 11], blurb: "Jazz minor"),
        ScaleDef(id: "wholetone", name: "Whole tone", intervals: [0, 2, 4, 6, 8, 10], blurb: "Floating, no home note", letters: [0, 1, 2, 3, 4, 5])
    ]

    public static func find(_ id: String) -> ScaleDef {
        return all.first(where: { $0.id == id }) ?? all[0]
    }

    public static func pitchClasses(root: Int, scale: ScaleDef) -> [Int] {
        return scale.intervals.map { ((root + $0) % 12 + 12) % 12 }
    }

    public static func names(root: String, scale: ScaleDef) -> [String] {
        return Spelling.spell(root: root, pcs: pitchClasses(root: Spelling.pitchClass(root), scale: scale), offsets: scale.letters)
    }

    public static func fretboard(root: Int, scale: ScaleDef, tuning: [Int], frets: Int = 12) -> [[Int]] {
        let set = Set(pitchClasses(root: root, scale: scale))
        return tuning.map { open in
            (0...frets).filter { set.contains(((open + $0) % 12 + 12) % 12) }
        }
    }

    public static func run(root: Int, scale: ScaleDef, down: Bool) -> [Int] {
        let up = pitchClasses(root: root, scale: scale) + [((root % 12) + 12) % 12]
        return down ? up + Array(up.dropLast().reversed()) : up
    }

    public static func runMidis(root: Int, scale: ScaleDef, low: Int, down: Bool) -> [Int] {
        let start = low + (((root - low) % 12) + 12) % 12
        let steps = scale.intervals + [12]
        let up = steps.map { start + $0 }
        return down ? up + Array(up.dropLast().reversed()) : up
    }
}

public final class ScalePractice {
    public enum Verdict: Equatable, Sendable {
        case none
        case right
        case wrong
    }

    public let targets: [Int]
    private let needed: Int

    public private(set) var index: Int = 0
    public private(set) var lastWrong: Int? = nil

    public var isDone: Bool { index >= targets.count }
    public var nextTarget: Int? { index < targets.count ? targets[index] : nil }

    private var heard: Int = -1
    private var count: Int = 0
    private var spent: Bool = false

    public init(targets: [Int], needed: Int = 3) {
        self.targets = targets
        self.needed = max(1, needed)
    }

    public func hear(_ pc: Int?) -> Verdict {
        if isDone { return .none }
        guard let raw = pc else {
            heard = -1
            count = 0
            spent = false
            return .none
        }
        let p = ((raw % 12) + 12) % 12
        if p != heard {
            heard = p
            count = 1
            spent = false
        } else {
            count += 1
        }
        if spent || count < needed { return .none }
        spent = true
        if p == targets[index] {
            index += 1
            lastWrong = nil
            return .right
        } else {
            lastWrong = p
            return .wrong
        }
    }
}

public enum TheoryPlayback {
    public static func barSec(bpm: Int, beatsPerBar: Int = 4) -> Double {
        return Double(beatsPerBar) * 60.0 / Double(max(30, min(300, bpm)))
    }

    public static func chord(_ name: String, startSec: Double = 0.0, durSec: Double = 1.6, velocity: Float = 0.7) -> [NoteEvent] {
        return ChordVoicing.midis(name).enumerated().map { (i, midi) in
            NoteEvent(at: startSec + Double(i) * 0.012, len: durSec, midi: midi, vel: i == 0 ? min(1.0, velocity + 0.1) : velocity, timbre: .piano)
        }
    }

    public static func progression(_ chords: [String], bpm: Int, beatsPerBar: Int = 4) -> [NoteEvent] {
        let bar = barSec(bpm: bpm, beatsPerBar: beatsPerBar)
        return chords.enumerated().flatMap { (i, c) in
            chord(c, startSec: Double(i) * bar, durSec: max(bar - 0.1, bar * 0.85))
        }
    }

    public static func run(_ midis: [Int], noteSec: Double = 0.4) -> [NoteEvent] {
        return midis.enumerated().map { (i, m) in
            NoteEvent(at: Double(i) * noteSec, len: noteSec * 0.95, midi: m, vel: 0.75, timbre: .piano)
        }
    }
}
