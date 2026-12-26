import Foundation

public struct ScoreNote: Codable, Equatable, Hashable, Sendable {
    public let step: Int
    public let alter: Int?

    public init(step: Int, alter: Int? = nil) {
        self.step = step
        self.alter = alter
    }

    public var letter: Int { ((step % 7) + 7) % 7 }
    public var octave: Int { Int(floor(Double(step) / 7.0)) }

    private static let semitones = [0, 2, 4, 5, 7, 9, 11]

    public func midi(fifths: Int) -> Int {
        return (octave + 1) * 12 + Self.semitones[letter] + (alter ?? Score.keyAlter(letter: letter, fifths: fifths))
    }
}

public struct ScoreEvent: Codable, Equatable, Sendable {
    public let at: Int
    public let len: Int
    public let notes: [ScoreNote]

    public init(at: Int, len: Int, notes: [ScoreNote] = []) {
        self.at = at
        self.len = len
        self.notes = notes
    }

    /// The Android app leaves out what has its usual value, here and in the two below.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        at = try c.decode(Int.self, forKey: .at)
        len = try c.decode(Int.self, forKey: .len)
        notes = try c.decodeIfPresent([ScoreNote].self, forKey: .notes) ?? []
    }

    public var isRest: Bool { notes.isEmpty }
    public var end: Int { at + len }
}

public enum Staff: String, Codable, CaseIterable, Sendable {
    case treble = "TREBLE"
    case bass = "BASS"

    public var bottomStep: Int {
        switch self {
        case .treble: return 30
        case .bass: return 18
        }
    }

    public var middleStep: Int {
        switch self {
        case .treble: return 34
        case .bass: return 22
        }
    }
}

public struct ScoreBar: Codable, Equatable, Sendable {
    public var treble: [ScoreEvent]
    public var bass: [ScoreEvent]

    public init(treble: [ScoreEvent] = [], bass: [ScoreEvent] = []) {
        self.treble = treble
        self.bass = bass
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        treble = try c.decodeIfPresent([ScoreEvent].self, forKey: .treble) ?? []
        bass = try c.decodeIfPresent([ScoreEvent].self, forKey: .bass) ?? []
    }

    public func of(_ staff: Staff) -> [ScoreEvent] {
        return staff == .treble ? treble : bass
    }

    public func with(_ staff: Staff, events: [ScoreEvent]) -> ScoreBar {
        return staff == .treble ? ScoreBar(treble: events, bass: bass) : ScoreBar(treble: treble, bass: events)
    }
}

public struct Score: Codable, Equatable, Sendable {
    public var num: Int
    public var den: Int
    public var fifths: Int
    public var bars: [ScoreBar]

    public init(num: Int = 4, den: Int = 4, fifths: Int = 0, bars: [ScoreBar] = []) {
        self.num = num
        self.den = den
        self.fifths = fifths
        self.bars = bars
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        num = try c.decodeIfPresent(Int.self, forKey: .num) ?? 4
        den = try c.decodeIfPresent(Int.self, forKey: .den) ?? 4
        fifths = try c.decodeIfPresent(Int.self, forKey: .fifths) ?? 0
        bars = try c.decodeIfPresent([ScoreBar].self, forKey: .bars) ?? []
    }

    public var barLen: Int { num * 16 / den }
    public var compound: Bool { den == 8 && num >= 6 && num % 3 == 0 }
    public var beamSpan: Int { compound ? 6 : 4 }

    public var isEmpty: Bool {
        return bars.allSatisfy { b in
            b.treble.allSatisfy { $0.isRest } && b.bass.allSatisfy { $0.isRest }
        }
    }

    private static let sharpLetters = [3, 0, 4, 1, 5, 2, 6]  // F C G D A E B
    private static let flatLetters = [6, 2, 5, 1, 4, 0, 3]   // B E A D G C F

    public static func keyAlter(letter: Int, fifths: Int) -> Int {
        if fifths > 0 {
            let active = sharpLetters.prefix(min(fifths, 7))
            return active.contains(letter) ? 1 : 0
        } else if fifths < 0 {
            let active = flatLetters.prefix(min(-fifths, 7))
            return active.contains(letter) ? -1 : 0
        }
        return 0
    }

    public static func keySignatureSteps(fifths: Int) -> [Int] {
        if fifths > 0 {
            return Array([38, 35, 39, 36, 33, 37, 34].prefix(min(fifths, 7)))
        } else {
            return Array([34, 37, 33, 36, 32, 35, 31].prefix(min(-fifths, 7)))
        }
    }

    public static let lengths = [1, 2, 3, 4, 6, 8, 12, 16, 24]

    public static func representableAtMost(_ n: Int) -> Int {
        return lengths.last(where: { $0 <= n }) ?? 0
    }

    public static func blank(num: Int = 4, den: Int = 4, fifths: Int = 0, bars: Int = 4) -> Score {
        let initialBars = (0..<bars).map { _ in ScoreBar() }
        return Score(num: num, den: den, fifths: fifths, bars: initialBars).normalized()
    }

    public static func keyName(fifths: Int) -> String {
        if fifths == 0 { return "C major" }
        if fifths > 0 {
            let names = ["G", "D", "A", "E", "B", "F#", "C#"]
            return names[min(names.count - 1, fifths - 1)] + " major"
        } else {
            let names = ["F", "Bb", "Eb", "Ab", "Db", "Gb", "Cb"]
            return names[min(names.count - 1, -fifths - 1)] + " major"
        }
    }

    public func normalized() -> Score {
        let fixed = bars.map { b in
            ScoreBar(
                treble: fill(events: b.treble, barLen: barLen, compound: compound),
                bass: fill(events: b.bass, barLen: barLen, compound: compound)
            )
        }
        var s = self
        s.bars = fixed
        return s
    }

    public func place(bar: Int, staff: Staff, at: Int, len: Int, note: ScoreNote) -> Score {
        if bar < 0 || bar >= bars.count || at < 0 || at >= barLen { return self }
        let use = Self.representableAtMost(min(len, barLen - at))
        if use == 0 { return self }
        let existing = bars[bar].of(staff).filter { !$0.isRest }

        let same = existing.first(where: { $0.at == at && $0.len == use })
        let next: [ScoreEvent]
        if let same = same {
            let sameStep = same.notes.first(where: { $0.step == note.step })
            let notes: [ScoreNote]
            if sameStep == nil {
                notes = (same.notes + [note]).sorted(by: { $0.step < $1.step })
            } else if sameStep == note {
                notes = same.notes.filter { $0 != sameStep }
            } else {
                notes = same.notes.map { $0.step == note.step ? note : $0 }
            }
            let filteredExisting = existing.filter { $0 != same }
            next = filteredExisting + (notes.isEmpty ? [] : [ScoreEvent(at: same.at, len: same.len, notes: notes)])
        } else {
            var kept: [ScoreEvent] = []
            for e in existing {
                if e.end <= at || e.at >= at + use {
                    kept.append(e)
                } else if e.at < at {
                    let shortened = Self.representableAtMost(at - e.at)
                    if shortened > 0 {
                        kept.append(ScoreEvent(at: e.at, len: shortened, notes: e.notes))
                    }
                }
            }
            next = kept + [ScoreEvent(at: at, len: use, notes: [note])]
        }
        return withStaff(bar: bar, staff: staff, events: next)
    }

    public func erase(bar: Int, staff: Staff, at: Int) -> Score {
        if bar < 0 || bar >= bars.count { return self }
        let left = bars[bar].of(staff).filter { !$0.isRest && !(at >= $0.at && at < $0.end) }
        return withStaff(bar: bar, staff: staff, events: left)
    }

    public func addBar() -> Score {
        var s = self
        s.bars.append(ScoreBar())
        return s.normalized()
    }

    public func removeLastBar() -> Score {
        if bars.count <= 1 { return self }
        var s = self
        s.bars.removeLast()
        return s
    }

    public func clear() -> Score {
        let cleared = bars.map { _ in ScoreBar() }
        var s = self
        s.bars = cleared
        return s.normalized()
    }

    public func withTime(num: Int, den: Int) -> Score {
        var s = self
        s.num = num
        s.den = den
        return s.normalized()
    }

    private func withStaff(bar: Int, staff: Staff, events: [ScoreEvent]) -> Score {
        var updated = bars
        updated[bar] = bars[bar].with(staff, events: fill(events: events, barLen: barLen, compound: compound))
        var s = self
        s.bars = updated
        return s
    }
}

internal func fill(events: [ScoreEvent], barLen: Int, compound: Bool) -> [ScoreEvent] {
    var out: [ScoreEvent] = []
    var pos = 0
    for e in events.filter({ !$0.isRest }).sorted(by: { $0.at < $1.at }) {
        if e.at < pos || e.at >= barLen { continue }
        let len = Score.representableAtMost(min(e.len, barLen - e.at))
        if len == 0 { continue }
        restsBetween(from: pos, to: e.at, compound: compound).forEach { out.append($0) }
        out.append(ScoreEvent(at: e.at, len: len, notes: e.notes))
        pos = e.at + len
    }
    restsBetween(from: pos, to: barLen, compound: compound).forEach { out.append($0) }
    return out
}

internal func restsBetween(from: Int, to: Int, compound: Bool) -> [ScoreEvent] {
    var out: [ScoreEvent] = []
    var p = from
    let choices = compound ? [12, 6, 8, 4, 2, 1] : [16, 8, 4, 2, 1]
    while p < to {
        let room = to - p
        let d = choices.first { size in
            guard size <= room else { return false }
            let modVal = (size == 12 || size == 6) ? 6 : size
            return p % modVal == 0
        } ?? 1
        out.append(ScoreEvent(at: p, len: d, notes: []))
        p += d
    }
    return out
}

public enum ScoreCodec {
    private static var encoder: JSONEncoder {
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted]
        return enc
    }

    private static var decoder: JSONDecoder {
        return JSONDecoder()
    }

    public static func encode(_ score: Score) -> String {
        guard let data = try? encoder.encode(score) else { return "" }
        return String(decoding: data, as: UTF8.self)
    }

    public static func decode(_ text: String) -> Score? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return nil }
        guard let data = trimmed.data(using: .utf8),
              let score = try? decoder.decode(Score.self, from: data) else {
            return nil
        }
        if score.bars.isEmpty || score.num < 1 || score.num > 16 || ![2, 4, 8, 16].contains(score.den) || score.fifths < -7 || score.fifths > 7 {
            return nil
        }
        return score.normalized()
    }
}
