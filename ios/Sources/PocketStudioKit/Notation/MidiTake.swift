import Foundation

public struct MidiNote: Codable, Equatable, Sendable {
    public var start: Int
    public var dur: Int
    public var midi: Int
    public var vel: Int

    public init(start: Int, dur: Int, midi: Int, vel: Int = 100) {
        self.start = start
        self.dur = dur
        self.midi = midi
        self.vel = vel
    }

    /// The Android app leaves out the usual loudness.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        start = try c.decode(Int.self, forKey: .start)
        dur = try c.decode(Int.self, forKey: .dur)
        midi = try c.decode(Int.self, forKey: .midi)
        vel = try c.decodeIfPresent(Int.self, forKey: .vel) ?? 100
    }
}

public struct KeyMark: Sendable {
    public let on: Bool
    public let midi: Int
    public let velocity: Float
    public let frame: Int64

    public init(on: Bool, midi: Int, velocity: Float, frame: Int64) {
        self.on = on
        self.midi = midi
        self.velocity = velocity
        self.frame = frame
    }
}

public struct NoteEvent: Equatable, Sendable {
    public let at: Double
    public let len: Double
    public let midi: Int
    public let vel: Float
    public let timbre: Timbre
    public let muted: Bool

    public init(at: Double, len: Double, midi: Int, vel: Float, timbre: Timbre = .piano, muted: Bool = false) {
        self.at = at
        self.len = len
        self.midi = midi
        self.vel = vel
        self.timbre = timbre
        self.muted = muted
    }
}

public enum MidiCodec {
    private static var encoder: JSONEncoder {
        let enc = JSONEncoder()
        return enc
    }
    private static var decoder: JSONDecoder {
        return JSONDecoder()
    }

    public static func encode(_ notes: [MidiNote]) -> String {
        guard let data = try? encoder.encode(notes) else { return "[]" }
        return String(decoding: data, as: UTF8.self)
    }

    public static func decode(_ text: String) -> [MidiNote] {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return [] }
        guard let data = trimmed.data(using: .utf8),
              let notes = try? decoder.decode([MidiNote].self, from: data) else {
            return []
        }
        return notes
    }
}

public enum MidiTools {
    public static let minDurMs = 30

    public static func fromKeyMarks(marks: [KeyMark], totalFrames: Int64, rate: Int) -> [MidiNote] {
        var open = [Int: KeyMark]()
        var out = [MidiNote]()

        func ms(_ frame: Int64) -> Int {
            return Int(round(Double(frame) * 1000.0 / Double(rate)))
        }

        func close(on: KeyMark, atFrame: Int64) {
            let start = ms(on.frame)
            let duration = max(minDurMs, ms(atFrame) - start)
            let velocity = max(1, min(127, Int(round(Double(on.velocity * 127.0)))))
            out.append(MidiNote(start: start, dur: duration, midi: on.midi, vel: velocity))
        }

        for m in marks {
            if m.on {
                if let existing = open.removeValue(forKey: m.midi) {
                    close(on: existing, atFrame: m.frame)
                }
                open[m.midi] = m
            } else {
                if let existing = open.removeValue(forKey: m.midi) {
                    close(on: existing, atFrame: m.frame)
                }
            }
        }

        for (_, on) in open {
            close(on: on, atFrame: totalFrames)
        }

        return out.sorted { a, b in
            if a.start == b.start {
                return a.midi < b.midi
            }
            return a.start < b.start
        }
    }

    public static func lengthMs(_ notes: [MidiNote]) -> Int {
        return notes.map { $0.start + $0.dur }.max() ?? 0
    }

    public static func toEvents(_ notes: [MidiNote], speed: Double = 1.0, transpose: Int = 0) -> [NoteEvent] {
        let safeSpeed = speed > 0 ? speed : 1.0
        return notes.map { n in
            let at = Double(n.start) / 1000.0 / safeSpeed
            let len = max(0.03, Double(n.dur) / 1000.0 / safeSpeed)
            let pitch = max(0, min(127, n.midi + transpose))
            let vel = Float(n.vel) / 127.0
            return NoteEvent(at: at, len: len, midi: pitch, vel: vel)
        }
    }

    public static func stretched(_ notes: [MidiNote], speed: Double) -> [MidiNote] {
        let safeSpeed = speed > 0 ? speed : 1.0
        return notes.map { n in
            let s = Int(round(Double(n.start) / safeSpeed))
            let d = max(minDurMs, Int(round(Double(n.dur) / safeSpeed)))
            return MidiNote(start: s, dur: d, midi: n.midi, vel: n.vel)
        }
    }

    public static func transposed(_ notes: [MidiNote], semitones: Int) -> [MidiNote] {
        return notes.map { n in
            var updated = n
            updated.midi = max(0, min(127, n.midi + semitones))
            return updated
        }
    }

    public static func snap(_ ms: Int, grid: Int) -> Int {
        if grid <= 0 { return ms }
        return Int(round(Double(ms) / Double(grid))) * grid
    }

    public static func quantized(_ notes: [MidiNote], grid: Int) -> [MidiNote] {
        return notes.map { n in
            let s = snap(n.start, grid: grid)
            let d = grid > 0 ? max(grid, snap(n.dur, grid: grid)) : n.dur
            return MidiNote(start: s, dur: d, midi: n.midi, vel: n.vel)
        }
    }
}
