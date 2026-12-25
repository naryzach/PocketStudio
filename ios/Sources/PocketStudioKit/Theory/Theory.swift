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

public struct MusicKey: Equatable, Sendable {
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

    public static func diatonic(_ key: MusicKey, sevenths: Bool = false) -> [DegreeChord] {
        let pattern = key.minor ? naturalMinor : major
        let symbols = sevenths ? (key.minor ? minorSeventh : majorSeventh) : (key.minor ? minorTriad : majorTriad)
        let romans = key.minor ? minorRoman : majorRoman
        let roles = key.minor ? minorRole : majorRole

        let spelled = Spelling.spell(root: key.tonicName, pcs: pattern.map { (key.tonic + $0) % 12 }, offsets: Array(0..<7))
        var chords: [DegreeChord] = []
        for i in 0..<7 {
            let root = (key.tonic + pattern[i]) % 12
            let name = spelled[i] + symbols[i]
            let r = (sevenths && romans[i] == "V") ? "V7" : romans[i]
            chords.append(DegreeChord(degree: i + 1, roman: r, name: name, root: root, symbol: symbols[i], role: roles[i]))
        }
        return chords
    }

    public static func resolve(_ key: MusicKey, _ numeral: String) -> String {
        let clean = numeral.trimmingCharacters(in: .whitespaces)
        let chords = diatonic(key, sevenths: clean.contains("7"))
        if let match = chords.first(where: { $0.roman == clean }) {
            return match.name
        }
        // Fallback checks
        for c in diatonic(key, sevenths: false) {
            if clean.hasPrefix(c.roman) {
                let suffix = clean.dropFirst(c.roman.count)
                return c.name + suffix
            }
        }
        return clean
    }

    public static func resolveAll(_ key: MusicKey, _ numerals: [String]) -> [String] {
        return numerals.map { resolve(key, $0) }
    }
}
