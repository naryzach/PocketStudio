import Foundation

public struct QualityDef: Equatable, Sendable {
    public let symbol: String
    public let label: String
    public let intervals: [Int]

    public init(symbol: String, label: String, intervals: [Int]) {
        self.symbol = symbol
        self.label = label
        self.intervals = intervals
    }
}

public enum ChordTheory {
    public static let qualities: [QualityDef] = [
        QualityDef(symbol: "", label: "Major", intervals: [0, 4, 7]),
        QualityDef(symbol: "m", label: "Minor", intervals: [0, 3, 7]),
        QualityDef(symbol: "7", label: "7", intervals: [0, 4, 7, 10]),
        QualityDef(symbol: "m7", label: "m7", intervals: [0, 3, 7, 10]),
        QualityDef(symbol: "maj7", label: "maj7", intervals: [0, 4, 7, 11]),
        QualityDef(symbol: "sus4", label: "sus4", intervals: [0, 5, 7]),
        QualityDef(symbol: "sus2", label: "sus2", intervals: [0, 2, 7]),
        QualityDef(symbol: "add9", label: "add9", intervals: [0, 4, 7, 2]),
        QualityDef(symbol: "6", label: "6", intervals: [0, 4, 7, 9]),
        QualityDef(symbol: "m6", label: "m6", intervals: [0, 3, 7, 9]),
        QualityDef(symbol: "9", label: "9", intervals: [0, 4, 7, 10, 2]),
        QualityDef(symbol: "m9", label: "m9", intervals: [0, 3, 7, 10, 2]),
        QualityDef(symbol: "maj9", label: "maj9", intervals: [0, 4, 7, 11, 2]),
        QualityDef(symbol: "7sus4", label: "7sus4", intervals: [0, 5, 7, 10]),
        QualityDef(symbol: "dim", label: "dim", intervals: [0, 3, 6]),
        QualityDef(symbol: "dim7", label: "dim7", intervals: [0, 3, 6, 9]),
        QualityDef(symbol: "m7b5", label: "m7b5", intervals: [0, 3, 6, 10]),
        QualityDef(symbol: "aug", label: "aug", intervals: [0, 4, 8]),
        QualityDef(symbol: "5", label: "Power (5)", intervals: [0, 7])
    ]

    public static let roots = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]
    private static let sharps = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    private static let flats = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]

    private static func intervalsOf(_ quality: String) -> [Int]? {
        let canonical = ChordShapes.canonicalQuality(quality)
        return qualities.first { $0.symbol == canonical }?.intervals
    }

    public static func notes(_ chord: String) -> [String] {
        guard let p = Chords.parseChord(chord), let intervals = intervalsOf(p.quality) else {
            return []
        }
        let names = p.flat == true ? flats : sharps
        return intervals.map { names[((p.root + $0) % 12 + 12) % 12] }
    }

    public static let standardMidi = [40, 45, 50, 55, 59, 64]

    public static func identify(frets: [Int], tuning: [Int] = standardMidi) -> String? {
        let played = frets.indices.filter { frets[$0] >= 0 && $0 < tuning.count }
        if played.count < 2 { return nil }
        let notes = played.map { ((tuning[$0] + frets[$0]) % 12 + 12) % 12 }
        return nameOf(notes: notes)
    }

    public static func identifyMidi(_ midis: [Int]) -> String? {
        if midis.count < 2 { return nil }
        let notes = midis.sorted().map { (($0 % 12) + 12) % 12 }
        return nameOf(notes: notes)
    }

    private static func nameOf(notes: [Int]) -> String? {
        let set = Set(notes)
        guard let bass = notes.first else { return nil }

        var bestScore: Int? = nil
        var bestName: String? = nil

        for root in set {
            for (rank, q) in qualities.enumerated() {
                let chord = Set(q.intervals.map { (root + $0) % 12 })
                if !chord.isSuperset(of: set) { continue }
                let missing = chord.subtracting(set)
                let fifth = (root + 7) % 12
                let onlyFifthMissing = missing.isEmpty || (missing == Set([fifth]) && chord.count > 2)
                if !onlyFifthMissing { continue }

                let score = (root == bass ? 0 : 100) + (missing.isEmpty ? 0 : 10) + rank
                if bestScore == nil || score < bestScore! {
                    bestScore = score
                    let rootName = sharps[root]
                    let finalRoot: String
                    if rootName.contains("#") && flatPreferred.contains(root) {
                        finalRoot = flats[root]
                    } else {
                        finalRoot = rootName
                    }
                    var chordName = finalRoot + q.symbol
                    if root != bass {
                        chordName += "/" + sharps[bass]
                    }
                    bestName = chordName
                }
            }
        }
        return bestName
    }

    private static let flatPreferred: Set<Int> = [3, 8, 10]
}
