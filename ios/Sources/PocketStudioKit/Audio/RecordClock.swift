import Foundation

/// Sample-accurate recording click and count-in clock.
public final class RecordClock {
    public static let click = 1
    public static let accent = 2
    public static let start = 4
    public static let minBpm = 30
    public static let maxBpm = 300

    public let beatFrames: Double
    public let countInBeats: Int
    private let beatsPerBar: Int
    private var untilBeat: Double = 0.0
    private var beats: Int = 0

    public init(rate: Int, bpm: Int, countInBeats: Int, beatsPerBar: Int = 4) {
        let clamped = max(Self.minBpm, min(Self.maxBpm, bpm))
        self.beatFrames = Double(rate) * 60.0 / Double(clamped)
        self.countInBeats = max(0, countInBeats)
        self.beatsPerBar = max(1, beatsPerBar)
    }

    public var started: Bool {
        return beats > countInBeats
    }

    public var countInLeft: Int {
        if started { return 0 }
        return countInBeats - max(beats, 1) + 1
    }

    public func next() -> Int {
        var flags = 0
        if untilBeat <= 0.0 {
            let index = beats
            beats += 1
            untilBeat += beatFrames
            flags = Self.click
            if (((index - countInBeats) % beatsPerBar) + beatsPerBar) % beatsPerBar == 0 {
                flags |= Self.accent
            }
            if index == countInBeats {
                flags |= Self.start
            }
        }
        untilBeat -= 1.0
        return flags
    }

    public func framesToStart() -> Double {
        if started { return 0.0 }
        return untilBeat + Double(countInBeats - beats) * beatFrames
    }

    public static func blip(rate: Int, hz: Double) -> [Float] {
        let count = max(1, Int(Double(rate) * 0.04))
        return (0..<count).map { i in
            let t = Double(i) / Double(rate)
            return Float(sin(2.0 * Double.pi * hz * t) * exp(-t / 0.009) * 0.4)
        }
    }
}
