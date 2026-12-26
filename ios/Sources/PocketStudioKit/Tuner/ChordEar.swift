import Foundation

/// Names the chord that the microphone hears. The work is done away from the main thread.
public final class ChordEar: @unchecked Sendable {
    public struct Heard: Equatable, Sendable {
        /// Nil as long as it is quiet, or nothing fits well enough.
        public var chord: String?
        /// How strong each of the twelve notes is, from C on.
        public var strengths: [Double]

        public init(chord: String? = nil, strengths: [Double] = [Double](repeating: 0, count: 12)) {
            self.chord = chord
            self.strengths = strengths
        }
    }

    public static let window = 16384
    private static let minScore = 0.72
    /// Strings ring out: that long the last chord stays when it gets quiet.
    private static let holdSec = 0.6

    private let queue = DispatchQueue(label: "ChordEar", qos: .userInitiated)
    // Only touched on the queue.
    private var sound: [Float] = []
    private var analyzer: ChromaAnalyzer?
    private var analyzerRate = 0
    private var heard = Heard()
    private var challenger: String?
    private var challengerWins = 0
    private var quietSec = 0.0

    private let lock = NSLock()
    private var waiting = 0
    private var round = 0

    public init() {}

    /// Forgets what was heard so far.
    public func reset() {
        lock.lock()
        round += 1
        lock.unlock()
        queue.async { [self] in
            sound.removeAll(keepingCapacity: true)
            forget()
        }
    }

    public func hear(_ samples: [Float], rate: Int, found: @escaping @Sendable (Heard) -> Void) {
        guard rate > 0, !samples.isEmpty else { return }
        lock.lock()
        // On a slow phone it is better to leave something out than to fall behind.
        guard waiting < 3 else { return lock.unlock() }
        waiting += 1
        let round = round
        lock.unlock()
        queue.async { [self] in
            let before = heard
            listen(samples, rate)
            let now = heard
            lock.lock()
            waiting -= 1
            let isCurrent = round == self.round
            lock.unlock()
            if isCurrent, now != before { found(now) }
        }
    }

    private func forget() {
        heard = Heard()
        challenger = nil
        challengerWins = 0
        quietSec = 0
    }

    private func listen(_ samples: [Float], _ rate: Int) {
        sound.append(contentsOf: samples)
        if sound.count > Self.window { sound.removeFirst(sound.count - Self.window) }
        let analyzer: ChromaAnalyzer
        if let known = self.analyzer, analyzerRate == rate {
            analyzer = known
        } else {
            analyzer = ChromaAnalyzer(rate: rate, size: Self.window)
            self.analyzer = analyzer
            analyzerRate = rate
        }

        let chroma = analyzer.analyze(samples: sound)
        guard chroma.contains(where: { $0 > 0 }) else {
            quietSec += Double(samples.count) / Double(rate)
            if quietSec > Self.holdSec { forget() }
            return
        }
        quietSec = 0
        heard.strengths = zip(heard.strengths, chroma).map { 0.55 * $0 + 0.45 * $1 }

        guard let best = ChordMatcher.rank(chroma: heard.strengths, bass: analyzer.bass, limit: 1).first, best.score >= Self.minScore else { return }
        if best.name == heard.chord {
            challenger = nil
            challengerWins = 0
            return
        }
        // Another chord has to win twice, so that the name does not flicker between two that are alike.
        challengerWins = best.name == challenger ? challengerWins + 1 : 1
        challenger = best.name
        if heard.chord == nil || challengerWins >= 2 {
            heard.chord = best.name
            challenger = nil
            challengerWins = 0
        }
    }
}
