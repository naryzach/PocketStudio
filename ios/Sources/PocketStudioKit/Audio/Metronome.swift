import Foundation

/// A click to practice to. A whole bar is made at once and repeated by the player, so that it keeps time whatever the screen is doing.
@MainActor
public final class Metronome: ObservableObject {
    @Published public private(set) var isOn = false
    private var bpm = 0
    private var change: Task<Void, Never>?
    private static let loop = "metronome"

    public init() {}

    public nonisolated static func bar(bpm: Int, beats: Int = 4, rate: Int = Synth.rate) -> [Int16] {
        let usable = max(RecordClock.minBpm, min(RecordClock.maxBpm, bpm))
        let beat = Double(rate) * 60 / Double(usable)
        var out = [Int16](repeating: 0, count: Int((beat * Double(beats)).rounded()))
        for i in 0..<beats {
            let start = Int((beat * Double(i)).rounded())
            for (j, sample) in RecordClock.blip(rate: rate, hz: i == 0 ? 1760 : 1175).enumerated() where start + j < out.count {
                out[start + j] = Int16(max(-1, min(1, sample)) * 32767)
            }
        }
        return out
    }

    public func start(bpm: Int) {
        change?.cancel()
        self.bpm = bpm
        SoundPreview.shared.startLoop(pcm: Self.bar(bpm: bpm), id: Self.loop)
        isOn = SoundPreview.shared.loopingId == Self.loop
    }

    public func stop() {
        change?.cancel()
        if isOn, SoundPreview.shared.loopingId == Self.loop { SoundPreview.shared.stopLoop() }
        isOn = false
    }

    /// Follows a new tempo a moment later, as a slider changes it many times on the way.
    public func follow(bpm: Int) {
        guard isOn, bpm != self.bpm else { return }
        change?.cancel()
        change = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 200_000_000)
            guard !Task.isCancelled, let self, self.isOn else { return }
            self.start(bpm: bpm)
        }
    }
}

/// The tempo that somebody taps.
public struct TapTempo: Sendable {
    private var taps: [Date] = []

    public init() {}

    /// Nil until there are two taps in a row.
    public mutating func tap(at now: Date = Date()) -> Int? {
        // After a pause it is a new try.
        if let last = taps.last, now.timeIntervalSince(last) > 2.2 { taps = [] }
        taps.append(now)
        if taps.count > 5 { taps.removeFirst() }
        guard taps.count >= 2, let first = taps.first else { return nil }
        let beat = now.timeIntervalSince(first) / Double(taps.count - 1)
        guard beat > 0.05 else { return nil }
        return max(RecordClock.minBpm, min(RecordClock.maxBpm, Int((60 / beat).rounded())))
    }
}
