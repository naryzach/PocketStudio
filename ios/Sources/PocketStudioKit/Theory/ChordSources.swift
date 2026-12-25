import Foundation

public struct ChordOption: Equatable, Identifiable, Sendable {
    public var id: String { "\(label):\(chords.joined(separator: ","))" }
    public let label: String
    public let chords: [String]
    public let fromSong: Bool

    public init(label: String, chords: [String], fromSong: Bool = false) {
        self.label = label
        self.chords = chords
        self.fromSong = fromSong
    }
}

public enum ChordSources {
    public static func options(idea: Idea, key: MusicKey, most: Int = 8) -> [ChordOption] {
        var out: [ChordOption] = []
        let fromLyrics = Array(Chords.chordsIn(idea.lyrics).filter { ChordVoicing.parts($0) != nil }.prefix(most))
        if !fromLyrics.isEmpty {
            out.append(ChordOption(label: "From the lyrics", chords: fromLyrics, fromSong: true))
        }
        let chosen = idea.chordSet.split(separator: " ").map(String.init).filter { !$0.isEmpty && ChordVoicing.parts($0) != nil }
        if !chosen.isEmpty && chosen != fromLyrics {
            out.append(ChordOption(label: "Chosen for this session", chords: chosen, fromSong: true))
        }
        for p in Theory.progressions where p.minor == key.minor {
            out.append(ChordOption(label: "\(p.name) in \(key.name)", chords: Theory.resolveAll(key, p.steps)))
        }
        return out
    }

    public static func parseTyped(_ text: String) -> [String] {
        let separators = CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: ",|"))
        return text.components(separatedBy: separators).filter { !$0.isEmpty && ChordVoicing.parts($0) != nil }
    }
}
