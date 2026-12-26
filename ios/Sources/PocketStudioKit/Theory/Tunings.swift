import Foundation

public struct Tuning: Identifiable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let group: String
    public let notes: [Int]
    public let flats: Bool
    public let custom: Bool

    public init(id: String, name: String, group: String, notes: [Int], flats: Bool = false, custom: Bool = false) {
        self.id = id
        self.name = name
        self.group = group
        self.notes = notes
        self.flats = flats
        self.custom = custom
    }

    public var isChromatic: Bool { notes.isEmpty }

    public var summary: String {
        if isChromatic { return "any note" }
        return notes.map { Tunings.noteName($0, flats: flats) }.joined(separator: " ")
    }

    public var detail: String {
        if isChromatic { return "any note" }
        return notes.map { Tunings.label($0, flats: flats) }.joined(separator: " ")
    }
}

public struct CustomTuning: Codable, Identifiable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let notes: [Int]
    public let flats: Bool

    public init(id: String, name: String, notes: [Int], flats: Bool = false) {
        self.id = id
        self.name = name
        self.notes = notes
        self.flats = flats
    }

    public func toTuning() -> Tuning {
        return Tuning(id: id, name: name, group: Tunings.customGroup, notes: notes, flats: flats, custom: true)
    }
}

public enum Tunings {
    public static let customGroup = "Mine"
    public static let defaultId = "guitar-standard"
    public static let lowest = 12   // C0
    public static let highest = 96  // C7

    private static let sharp = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    private static let flat = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]

    public static func noteName(_ midi: Int, flats: Bool = false) -> String {
        let idx = ((midi % 12) + 12) % 12
        return flats ? flat[idx] : sharp[idx]
    }

    public static func label(_ midi: Int, flats: Bool = false) -> String {
        let octave = (midi / 12) - 1
        return "\(noteName(midi, flats: flats))\(octave)"
    }

    public static func frequency(_ midi: Int) -> Float {
        return Float(440.0 * pow(2.0, Double(midi - 69) / 12.0))
    }

    public static func parseNote(_ text: String) -> Int? {
        let pattern = #"^([A-Ga-g])([#b♯♭]?)(-?\d)$"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        let trimmed = text.trimmingCharacters(in: .whitespaces)
        let ns = trimmed as NSString
        guard let match = regex.firstMatch(in: trimmed, range: NSRange(location: 0, length: ns.length)) else { return nil }

        let letter = ns.substring(with: match.range(at: 1)).uppercased()
        let accidental = match.range(at: 2).location != NSNotFound ? ns.substring(with: match.range(at: 2)) : ""
        let octaveStr = ns.substring(with: match.range(at: 3))
        guard let octave = Int(octaveStr) else { return nil }

        let base: Int
        switch letter {
        case "C": base = 0
        case "D": base = 2
        case "E": base = 4
        case "F": base = 5
        case "G": base = 7
        case "A": base = 9
        default: base = 11
        }

        let shift: Int
        switch accidental {
        case "#", "♯": shift = 1
        case "b", "♭": shift = -1
        default: shift = 0
        }

        return (octave + 1) * 12 + base + shift
    }

    private static func parseNotesList(_ text: String) -> [Int] {
        return text.split(separator: " ").compactMap { parseNote(String($0)) }
    }

    private static func t(_ id: String, _ name: String, _ group: String, _ notesStr: String, flats: Bool = false) -> Tuning {
        return Tuning(id: id, name: name, group: group, notes: parseNotesList(notesStr), flats: flats)
    }

    public static let chromatic = Tuning(id: "chromatic", name: "Chromatic (any note)", group: "Other", notes: [])

    public static let presets: [Tuning] = [
        t("guitar-standard", "Standard", "Guitar", "E2 A2 D3 G3 B3 E4"),
        t("guitar-drop-d", "Drop D", "Guitar", "D2 A2 D3 G3 B3 E4"),
        t("guitar-double-drop-d", "Double drop D", "Guitar", "D2 A2 D3 G3 B3 D4"),
        t("guitar-half-down", "Half step down (E♭)", "Guitar", "D#2 G#2 C#3 F#3 A#3 D#4", flats: true),
        t("guitar-full-down", "Whole step down (D)", "Guitar", "D2 G2 C3 F3 A3 D4"),
        t("guitar-c", "Two steps down (C)", "Guitar", "C2 F2 A#2 D#3 G3 C4", flats: true),
        t("guitar-dadgad", "DADGAD", "Guitar", "D2 A2 D3 G3 A3 D4"),
        t("guitar-open-g", "Open G", "Guitar", "D2 G2 D3 G3 B3 D4"),
        t("guitar-open-d", "Open D", "Guitar", "D2 A2 D3 F#3 A3 D4"),
        t("guitar-open-e", "Open E", "Guitar", "E2 B2 E3 G#3 B3 E4"),
        t("guitar-open-a", "Open A", "Guitar", "E2 A2 E3 A3 C#4 E4"),
        t("guitar-open-c", "Open C", "Guitar", "C2 G2 C3 G3 C4 E4"),
        t("guitar-baritone", "Baritone (B)", "Guitar", "B1 F#2 B2 E3 G#3 C#4"),
        t("guitar-7", "7-string", "Guitar", "B1 E2 A2 D3 G3 B3 E4"),
        t("bass-4", "4-string", "Bass", "E1 A1 D2 G2"),
        t("bass-5", "5-string", "Bass", "B0 E1 A1 D2 G2"),
        t("bass-6", "6-string", "Bass", "B0 E1 A1 D2 G2 C3"),
        t("bass-drop-d", "Drop D", "Bass", "D1 A1 D2 G2"),
        t("uke-standard", "Soprano / concert (GCEA)", "Ukulele", "G4 C4 E4 A4"),
        t("uke-low-g", "Low G", "Ukulele", "G3 C4 E4 A4"),
        t("uke-baritone", "Baritone (DGBE)", "Ukulele", "D3 G3 B3 E4"),
        t("violin", "Violin", "Other", "G3 D4 A4 E5"),
        t("viola", "Viola", "Other", "C3 G3 D4 A4"),
        t("cello", "Cello", "Other", "C2 G2 D3 A3"),
        t("mandolin", "Mandolin", "Other", "G3 D4 A4 E5"),
        t("banjo", "Banjo (open G)", "Other", "G4 D3 G3 B3 D4"),
        chromatic
    ]

    public static let groups = ["Guitar", "Bass", "Ukulele", "Other"]

    public static func find(id: String, custom: [CustomTuning]) -> Tuning {
        return custom.first(where: { $0.id == id })?.toTuning() ?? presets.first(where: { $0.id == id }) ?? presets[0]
    }

    /// The lowest note to listen for: a good bit below the lowest string, because it may still have to be tuned up.
    public static func lowestHz(of tuning: Tuning) -> Float {
        guard let lowest = tuning.notes.min() else { return 27 }
        return max(24, min(60, frequency(lowest) * 0.8))
    }

    public static func nearestString(tuning: Tuning, hz: Float) -> Int {
        precondition(!tuning.isChromatic, "the chromatic tuner has no strings")
        let targetLog = log(Double(hz))
        return tuning.notes.indices.min(by: {
            abs(targetLog - log(Double(frequency(tuning.notes[$0])))) <
            abs(targetLog - log(Double(frequency(tuning.notes[$1]))))
        }) ?? 0
    }

    public static func cents(hz: Float, midi: Int) -> Float {
        return Float(1200.0 * log(Double(hz) / Double(frequency(midi))) / log(2.0))
    }

    public static func describe(notes: [Int], flats: Bool) -> String {
        return notes.map { noteName($0, flats: flats) }.joined(separator: " ")
    }
}
