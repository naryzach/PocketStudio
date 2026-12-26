import Foundation

public struct ChordShape: Equatable, Hashable, Sendable {
    public let frets: [Int]
    public let baseFret: Int

    public init(frets: [Int], baseFret: Int) {
        self.frets = frets
        self.baseFret = baseFret
    }

    public func toText() -> String {
        return frets.map(String.init).joined(separator: ",")
    }

    public struct Barre: Equatable, Sendable {
        public let fret: Int
        public let from: Int
        public let to: Int

        public init(fret: Int, from: Int, to: Int) {
            self.fret = fret
            self.from = from
            self.to = to
        }
    }

    public func barre() -> Barre? {
        let pressed = frets.filter { $0 > 0 }
        if pressed.count < 3 { return nil }
        guard let low = pressed.min() else { return nil }
        let on = frets.indices.filter { frets[$0] == low }
        guard on.count >= 2, let from = on.first, let to = on.last else { return nil }
        if to - from < 3 { return nil }
        if (from...to).contains(where: { frets[$0] < low }) { return nil }
        return Barre(fret: low, from: from, to: to)
    }

    public func toMidis() -> [Int] {
        let openMidis = [40, 45, 50, 55, 59, 64]
        var result: [Int] = []
        for s in 0..<min(6, frets.count) {
            let f = frets[s]
            if f >= 0 {
                result.append(openMidis[s] + f)
            }
        }
        return result
    }

    public static func of(_ frets: [Int]) -> ChordShape {
        let played = frets.filter { $0 > 0 }
        let base = (played.isEmpty || (played.max() ?? 0) <= 4) ? 1 : (played.min() ?? 1)
        return ChordShape(frets: frets, baseFret: base)
    }

    public static func fromText(_ text: String) -> ChordShape? {
        let parts = text.split(separator: ",").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) }
        if parts.count == 6 && parts.allSatisfy({ $0 >= -1 && $0 <= 24 }) {
            return of(parts)
        }
        return nil
    }
}

public extension CustomChord {
    /// Nil when what is stored is not a fingering for six strings.
    var shape: ChordShape? { ChordShape.fromText(frets).map { ChordShape(frets: $0.frets, baseFret: max(1, min(15, baseFret))) } }
}

public enum ChordShapes {
    private static let sharpNames = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]

    private static let qualityAlias: [String: String] = [
        "maj": "", "M": "", "min": "m", "-": "m", "min7": "m7", "-7": "m7", "M7": "maj7",
        "sus": "sus4", "add2": "sus2", "+": "aug", "°": "dim", "°7": "dim7", "ø": "m7b5",
        "ø7": "m7b5", "M9": "maj9", "min9": "m9", "m7-5": "m7b5"
    ]

    public static func canonicalQuality(_ q: String) -> String {
        return qualityAlias[q] ?? q
    }

    public static func canonicalName(_ chord: String, withBass: Bool = false) -> String? {
        guard let p = Chords.parseChord(chord) else { return nil }
        let bass = withBass ? (p.bass.map { "/" + sharpNames[$0] }) : nil
        return sharpNames[p.root] + canonicalQuality(p.quality) + (bass ?? "")
    }

    public static func isOpen(_ chord: String) -> Bool {
        return ChordVoicings.openShape(chord) != nil
    }

    /// The user's own fingerings of a chord first, then the ready-made ones from the open position up the neck.
    public static func voicings(_ chord: String, custom: [CustomChord]) -> [ChordShape] {
        let name = canonicalName(chord)
        var shapes = name == nil ? [] : custom.filter { canonicalName($0.name) == name }.compactMap(\.shape)
        for shape in ChordVoicings.of(chord) where !shapes.contains(shape) { shapes.append(shape) }
        return shapes
    }

    public static func shape(_ chord: String) -> ChordShape? {
        return ChordVoicings.of(chord).first
    }
}
