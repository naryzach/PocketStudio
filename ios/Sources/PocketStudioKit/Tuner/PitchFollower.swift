import Foundation

/// Tells which note the microphone hears. The work is done away from the main thread.
public final class PitchFollower: @unchecked Sendable {
    public static let window = 4096
    /// A string rings out, and gaps in between are normal: that long the last note stays.
    private static let holdSec = 0.4

    private let queue = DispatchQueue(label: "PitchFollower", qos: .userInitiated)
    // Only touched on the queue.
    private var heard: [Float] = []
    private var recent: [Float] = []
    private var quietSec = 0.0

    private let lock = NSLock()
    private var waiting = 0
    private var round = 0
    private var lowest: Float = 60

    /// The lowest note to listen for.
    public var lowestHz: Float {
        get { lock.lock(); defer { lock.unlock() }; return lowest }
        set { lock.lock(); lowest = newValue; lock.unlock() }
    }

    public init() {}

    /// Forgets what was heard so far.
    public func reset() {
        lock.lock()
        round += 1
        lock.unlock()
        queue.async { [self] in
            heard.removeAll(keepingCapacity: true)
            recent.removeAll()
            quietSec = 0
        }
    }

    /// `found` gets the frequency of the note, or nil once it is quiet. It is not called while there is nothing new to tell.
    public func hear(_ samples: [Float], rate: Int, found: @escaping @Sendable (Float?) -> Void) {
        guard rate > 0, !samples.isEmpty else { return }
        lock.lock()
        // On a slow phone it is better to leave something out than to fall behind.
        guard waiting < 3 else { return lock.unlock() }
        waiting += 1
        let round = round, lowest = lowest
        lock.unlock()
        queue.async { [self] in
            let result = follow(samples, rate, lowest)
            lock.lock()
            waiting -= 1
            let isCurrent = round == self.round
            lock.unlock()
            switch result {
            case .note(let hz) where isCurrent: found(hz)
            case .quiet where isCurrent: found(nil)
            default: break
            }
        }
    }

    private enum Result { case note(Float), quiet, nothingNew }

    private func follow(_ samples: [Float], _ rate: Int, _ lowestHz: Float) -> Result {
        heard.append(contentsOf: samples)
        if heard.count > Self.window { heard.removeFirst(heard.count - Self.window) }
        guard heard.count == Self.window else { return .nothingNew }

        if Yin.rms(heard) >= 0.008, let hz = Yin.detect(samples: heard, sampleRate: rate, minHz: lowestHz, maxHz: 1200) {
            quietSec = 0
            recent.append(hz)
            if recent.count > 3 { recent.removeFirst() }
            // The one in the middle of the last three leaves out a stray octave jump.
            return .note(recent.sorted()[recent.count / 2])
        }
        let before = quietSec
        quietSec += Double(samples.count) / Double(rate)
        guard before <= Self.holdSec, quietSec > Self.holdSec else { return .nothingNew }
        recent.removeAll()
        return .quiet
    }
}
