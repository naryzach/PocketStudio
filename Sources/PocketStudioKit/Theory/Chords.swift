import Foundation

public struct LyricSegment: Equatable, Sendable {
    public let chord: String?
    public let text: String

    public init(chord: String?, text: String) {
        self.chord = chord
        self.text = text
    }
}

public enum LyricLine: Equatable, Sendable {
    case blank
    case heading(String)
    case words([LyricSegment])

    public var hasChords: Bool {
        switch self {
        case .words(let segments):
            return segments.contains { $0.chord != nil }
        default:
            return false
        }
    }
}

public enum Chords {
    private static let sharps = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    private static let flats = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]
    private static let common = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]
    private static let naturalMap: [Character: Int] = ["C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11]

    public struct Parsed: Equatable, Sendable {
        public let root: Int
        public let flat: Bool?
        public let quality: String
        public let bass: Int?
        public let bassFlat: Bool?

        public init(root: Int, flat: Bool?, quality: String, bass: Int?, bassFlat: Bool?) {
            self.root = root
            self.flat = flat
            self.quality = quality
            self.bass = bass
            self.bassFlat = bassFlat
        }
    }

    public static func parseChord(_ token: String) -> Parsed? {
        let trimmed = token.trimmingCharacters(in: .whitespaces)
        let pattern = #"^([A-G])([#b]?)((?:maj|min|dim|aug|sus|add|m|M|[0-9]|[#b+°ø()-])*)(?:/([A-G])([#b]?))?$"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        let nsString = trimmed as NSString
        guard let match = regex.firstMatch(in: trimmed, range: NSRange(location: 0, length: nsString.length)) else { return nil }

        let letter = nsString.substring(with: match.range(at: 1))
        let accidental = match.range(at: 2).location != NSNotFound ? nsString.substring(with: match.range(at: 2)) : ""
        let quality = match.range(at: 3).location != NSNotFound ? nsString.substring(with: match.range(at: 3)) : ""
        let bassLetter = match.range(at: 4).location != NSNotFound ? nsString.substring(with: match.range(at: 4)) : ""
        let bassAccidental = match.range(at: 5).location != NSNotFound ? nsString.substring(with: match.range(at: 5)) : ""

        func index(_ l: String, _ a: String) -> Int {
            guard let first = l.first, let base = naturalMap[first] else { return 0 }
            let shift = a == "#" ? 1 : (a == "b" ? -1 : 0)
            return ((base + shift) % 12 + 12) % 12
        }

        func style(_ a: String) -> Bool? {
            if a == "#" { return false }
            if a == "b" { return true }
            return nil
        }

        let root = index(letter, accidental)
        let rootFlat = style(accidental)
        let bass = bassLetter.isEmpty ? nil : index(bassLetter, bassAccidental)
        let bassF = bassLetter.isEmpty ? nil : style(bassAccidental)

        return Parsed(root: root, flat: rootFlat, quality: quality, bass: bass, bassFlat: bassF)
    }

    public static func isChord(_ token: String) -> Bool {
        return parseChord(token) != nil
    }

    private static func noteName(_ index: Int, flat: Bool?) -> String {
        let i = ((index % 12) + 12) % 12
        switch flat {
        case true: return flats[i]
        case false: return sharps[i]
        case nil: return common[i]
        }
    }

    public static func transpose(_ chord: String, semitones: Int) -> String {
        guard let p = parseChord(chord) else { return chord }
        var result = noteName(p.root + semitones, flat: p.flat) + p.quality
        if let bass = p.bass {
            result += "/" + noteName(bass + semitones, flat: p.bassFlat ?? p.flat)
        }
        return result
    }

    public static func shapeWithCapo(_ chord: String, capo: Int) -> String {
        return capo <= 0 ? chord : transpose(chord, semitones: -capo)
    }

    public static func transposeText(_ lyrics: String, semitones: Int) -> String {
        if semitones == 0 { return lyrics }
        let pattern = #"\[([^\]]*)]"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return lyrics }
        let nsString = lyrics as NSString
        var result = ""
        var lastIdx = 0

        let matches = regex.matches(in: lyrics, range: NSRange(location: 0, length: nsString.length))
        for m in matches {
            result += nsString.substring(with: NSRange(location: lastIdx, length: m.range.location - lastIdx))
            let inner = nsString.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
            if isChord(inner) {
                result += "[\(transpose(inner, semitones: semitones))]"
            } else {
                result += nsString.substring(with: m.range)
            }
            lastIdx = m.range.location + m.range.length
        }
        result += nsString.substring(from: lastIdx)
        return result
    }

    public static func stripChords(_ lyrics: String) -> String {
        let pattern = #"\[([^\]]*)]"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return lyrics }
        let nsString = lyrics as NSString
        var result = ""
        var lastIdx = 0

        let matches = regex.matches(in: lyrics, range: NSRange(location: 0, length: nsString.length))
        for m in matches {
            result += nsString.substring(with: NSRange(location: lastIdx, length: m.range.location - lastIdx))
            let inner = nsString.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
            if !isChord(inner) {
                result += nsString.substring(with: m.range)
            }
            lastIdx = m.range.location + m.range.length
        }
        result += nsString.substring(from: lastIdx)
        return result
    }

    public static func chordsIn(_ lyrics: String) -> [String] {
        let pattern = #"\[([^\]]*)]"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
        let nsString = lyrics as NSString
        var chords: [String] = []

        let matches = regex.matches(in: lyrics, range: NSRange(location: 0, length: nsString.length))
        for m in matches {
            let inner = nsString.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
            if isChord(inner) && !chords.contains(inner) {
                chords.append(inner)
            }
        }
        return chords
    }

    public static func parseLine(_ line: String) -> LyricLine {
        let trimmed = line.trimmingCharacters(in: .whitespaces)
        if trimmed.isEmpty { return .blank }
        if trimmed.hasPrefix("[") && trimmed.hasSuffix("]") && trimmed.filter({ $0 == "[" }).count == 1 {
            let inner = String(trimmed.dropFirst().dropLast()).trimmingCharacters(in: .whitespaces)
            if !isChord(inner) {
                return .heading(inner)
            }
        }

        var segments: [LyricSegment] = []
        var currentChord: String? = nil
        var currentText = ""
        let pattern = #"\[([^\]]*)]"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else {
            return .words([LyricSegment(chord: nil, text: line)])
        }

        let nsString = line as NSString
        let matches = regex.matches(in: line, range: NSRange(location: 0, length: nsString.length))
        var lastIdx = 0

        func flush() {
            if currentChord != nil || !currentText.isEmpty {
                segments.append(LyricSegment(chord: currentChord, text: currentText))
            }
            currentText = ""
        }

        for m in matches {
            currentText += nsString.substring(with: NSRange(location: lastIdx, length: m.range.location - lastIdx))
            lastIdx = m.range.location + m.range.length
            let inner = nsString.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
            if isChord(inner) {
                flush()
                currentChord = inner
            } else {
                currentText += nsString.substring(with: m.range)
            }
        }
        currentText += nsString.substring(from: lastIdx)
        flush()

        return .words(segments)
    }

    public static func parseLyrics(_ lyrics: String) -> [LyricLine] {
        return lyrics.components(separatedBy: "\n").map(parseLine)
    }

    public static func suggestCapo(_ chords: [String]) -> Int {
        if chords.isEmpty { return 0 }
        var best = 0
        var bestScore = -1
        for capo in 0...7 {
            let score = chords.filter { ChordShapes.isOpen(shapeWithCapo($0, capo: capo)) }.count
            if score > bestScore {
                bestScore = score
                best = capo
            }
        }
        return best
    }

    public static func keyChords(_ key: String) -> [String] {
        guard let p = parseChord(key) else { return [] }
        let minor = p.quality.hasPrefix("m") && !p.quality.hasPrefix("maj")
        let offsets: [(Int, String)] = minor
            ? [(0, "m"), (3, ""), (5, "m"), (7, "m"), (8, ""), (10, "")]
            : [(0, ""), (2, "m"), (4, "m"), (5, ""), (7, ""), (9, "m")]
        return offsets.map { (o, q) in
            noteName(p.root + o, flat: p.flat) + q
        }
    }
}
