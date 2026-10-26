import Foundation

public enum ChordVoicings {
    private static let X = -100

    private static let open: [String: String] = [
        // major, minor
        "C": "x32010", "D": "xx0232", "E": "022100", "G": "320003", "A": "x02220",
        "Am": "x02210", "Dm": "xx0231", "Em": "022000",
        // sevenths
        "C7": "x32310", "D7": "xx0212", "E7": "020100", "G7": "320001", "A7": "x02020", "B7": "x21202",
        "Am7": "x02010", "Dm7": "xx0211", "Em7": "020000", "Bm7": "x20202",
        "Cmaj7": "x32000", "Dmaj7": "xx0222", "Fmaj7": "xx3210", "Gmaj7": "320002", "Amaj7": "x02120", "Emaj7": "021100",
        // suspended and added notes
        "Dsus2": "xx0230", "Dsus4": "xx0233", "Asus2": "x02200", "Asus4": "x02230", "Esus4": "022200", "Gsus4": "330013",
        "Csus4": "x33011", "Esus2": "024400",
        "Cadd9": "x32030", "Gadd9": "320203", "Aadd9": "x02420", "Eadd9": "022102",
        // sixths and ninths
        "A6": "x02222", "C6": "x32210", "D6": "xx0202", "E6": "022120", "G6": "320000",
        "Am6": "x02212", "Em6": "022020", "Dm6": "xx0201",
        "E9": "020102", "A9": "x02423", "Am9": "x02413", "Em9": "020002",
        "A7sus4": "x02030", "D7sus4": "xx0213", "E7sus4": "020200", "G7sus4": "330011",
        // diminished and augmented
        "Adim": "x0121x", "Ddim": "xx0131", "Ddim7": "xx0101", "Adim7": "x01212",
        "Am7b5": "x0101x", "Em7b5": "010030", "Dm7b5": "xx0111",
        "Caug": "x32110", "Eaug": "032110", "Aaug": "x03221", "Daug": "xx0332", "Gaug": "321003",
        // power chords
        "E5": "022xxx", "A5": "x022xx", "D5": "xx023x",
        // slash chords
        "G/B": "x20003", "D/F#": "200232", "C/G": "332010", "Am/G": "302210", "C/B": "x22010", "C/E": "032010",
        "D/A": "x00232", "Am/E": "002210", "E/G#": "422100", "A/C#": "x42220", "D/C": "x30232"
    ]

    private struct Form {
        let rootString: Int
        let patterns: [String: [Int]]
    }

    private static func p(_ v: Int...) -> [Int] { v }

    private static let eForm = Form(
        rootString: 0,
        patterns: [
            "": p(0, 2, 2, 1, 0, 0), "m": p(0, 2, 2, 0, 0, 0), "7": p(0, 2, 0, 1, 0, 0), "m7": p(0, 2, 0, 0, 0, 0),
            "maj7": p(0, 2, 1, 1, 0, 0), "6": p(0, 2, 2, 1, 2, 0), "m6": p(0, 2, 2, 0, 2, 0), "9": p(0, 2, 0, 1, 0, 2),
            "m9": p(0, 2, 0, 0, 0, 2), "sus4": p(0, 2, 2, 2, 0, 0), "sus2": p(0, 2, 4, 4, 0, 0), "7sus4": p(0, 2, 0, 2, 0, 0),
            "aug": p(0, 3, 2, 1, 1, 0), "5": p(0, 2, 2, X, X, X), "add9": p(0, 2, 2, 1, 0, 2), "maj9": p(0, 2, 1, 1, 0, 2),
            "m7b5": p(0, 1, 0, 0, X, X), "dim": p(0, 1, 2, 0, X, X)
        ]
    )

    private static let aForm = Form(
        rootString: 1,
        patterns: [
            "": p(X, 0, 2, 2, 2, 0), "m": p(X, 0, 2, 2, 1, 0), "7": p(X, 0, 2, 0, 2, 0), "m7": p(X, 0, 2, 0, 1, 0),
            "maj7": p(X, 0, 2, 1, 2, 0), "6": p(X, 0, 2, 2, 2, 2), "m6": p(X, 0, 2, 2, 1, 2), "9": p(X, 0, 2, 4, 2, 3),
            "m9": p(X, 0, 2, 4, 1, 3), "maj9": p(X, 0, -1, 1, 0, 0), "add9": p(X, 0, 2, 4, 2, 0), "sus4": p(X, 0, 2, 2, 3, 0),
            "sus2": p(X, 0, 2, 2, 0, 0), "7sus4": p(X, 0, 2, 0, 3, 0), "dim": p(X, 0, 1, 2, 1, X), "dim7": p(X, 0, 1, 2, 1, 2),
            "m7b5": p(X, 0, 1, 0, 1, X), "aug": p(X, 0, 3, 2, 2, 1), "5": p(X, 0, 2, 2, X, X)
        ]
    )

    private static let dForm = Form(
        rootString: 2,
        patterns: [
            "": p(X, X, 0, 2, 3, 2), "m": p(X, X, 0, 2, 3, 1), "7": p(X, X, 0, 2, 1, 2), "m7": p(X, X, 0, 2, 1, 1),
            "maj7": p(X, X, 0, 2, 2, 2), "6": p(X, X, 0, 2, 0, 2), "m6": p(X, X, 0, 2, 0, 1),
            "sus4": p(X, X, 0, 2, 3, 3), "sus2": p(X, X, 0, 2, 3, 0), "dim": p(X, X, 0, 1, 3, 1), "aug": p(X, X, 0, 3, 3, 2),
            "m7b5": p(X, X, 0, 1, 1, 1), "5": p(X, X, 0, 2, 3, X)
        ]
    )

    private static let cForm = Form(
        rootString: 3,
        patterns: [
            "": p(X, 3, 2, 0, 1, 0), "7": p(X, 3, 2, 3, 1, 0), "maj7": p(X, 3, 2, 0, 0, 0), "add9": p(X, 3, 2, 0, 3, 0)
        ]
    )

    private static let primary = [eForm, aForm]
    private static let alternate = [dForm, cForm]

    private static func parseOpen(_ text: String) -> ChordShape {
        let clean = text.replacingOccurrences(of: " ", with: "")
        let chars = Array(clean)
        let frets = (0..<6).map { i -> Int in
            if i < chars.count && chars[i] == "x" { return -1 }
            if i < chars.count, let digit = Int(String(chars[i])) { return digit }
            return -1
        }
        return ChordShape.of(frets)
    }

    public static func openShape(_ chord: String) -> ChordShape? {
        guard let withBass = ChordShapes.canonicalName(chord, withBass: true),
              let plain = ChordShapes.canonicalName(chord) else { return nil }
        if let s = open[withBass] ?? open[plain] {
            return parseOpen(s)
        }
        return nil
    }

    private static func fretFor(form: Form, root: Int) -> Int {
        switch form.rootString {
        case 0: return ((root - 4) % 12 + 12) % 12
        case 1: return ((root - 9) % 12 + 12) % 12
        case 2: return ((root - 2) % 12 + 12) % 12
        default:
            let f = ((root - 9) % 12 + 12) % 12 - 3
            return f < 0 ? f + 12 : f
        }
    }

    private static func build(pattern: [Int], fret: Int) -> ChordShape? {
        let frets = (0..<6).map { i -> Int in
            pattern[i] == X ? -1 : pattern[i] + fret
        }
        let played = frets.enumerated().filter { pattern[$0.offset] != X }.map { $0.element }
        if (played.max() ?? 0) > 15 || (played.min() ?? 0) < 0 { return nil }
        return ChordShape.of(frets)
    }

    public static func of(_ chord: String) -> [ChordShape] {
        guard let parsed = Chords.parseChord(chord) else { return [] }
        let quality = ChordShapes.canonicalQuality(parsed.quality)
        var result: [ChordShape] = []

        if let open = openShape(chord) {
            result.append(open)
        }

        for group in [primary, alternate] {
            var found: [(Int, ChordShape)] = []
            for form in group {
                guard let pattern = form.patterns[quality] else { continue }
                let fret = fretFor(form: form, root: parsed.root)
                if let shape = build(pattern: pattern, fret: fret) {
                    found.append((fret, shape))
                }
            }
            found.sort(by: { $0.0 < $1.0 })
            for (_, shape) in found {
                result.append(shape)
            }
        }

        // Distinct shapes preserving order
        var seen = Set<ChordShape>()
        var distinctResult: [ChordShape] = []
        for s in result {
            if !seen.contains(s) {
                seen.insert(s)
                distinctResult.append(s)
            }
        }
        return distinctResult
    }
}
