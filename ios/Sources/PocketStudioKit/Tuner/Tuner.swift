import Accelerate
import Foundation

public struct NoteReading: Equatable, Sendable {
    public let frequency: Float
    public let name: String
    public let octave: Int
    public let cents: Float

    public init(frequency: Float, name: String, octave: Int, cents: Float) {
        self.frequency = frequency
        self.name = name
        self.octave = octave
        self.cents = cents
    }

    public var label: String { "\(name)\(octave)" }
    public var inTune: Bool { abs(cents) <= 5.0 }
}

public struct GuitarString: Equatable, Sendable {
    public let name: String
    public let frequency: Float

    public init(name: String, frequency: Float) {
        self.name = name
        self.frequency = frequency
    }
}

public enum Notes {
    private static let names = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]

    public static let standard: [GuitarString] = [
        GuitarString(name: "E", frequency: 82.41),
        GuitarString(name: "A", frequency: 110.00),
        GuitarString(name: "D", frequency: 146.83),
        GuitarString(name: "G", frequency: 196.00),
        GuitarString(name: "B", frequency: 246.94),
        GuitarString(name: "e", frequency: 329.63),
    ]

    public static func fromFrequency(_ hz: Float) -> NoteReading {
        let midi = 69.0 + 12.0 * log(Double(hz) / 440.0) / log(2.0)
        let nearest = Int(round(midi))
        let pc = ((nearest % 12) + 12) % 12
        let octave = (nearest / 12) - 1
        let cents = Float((midi - Double(nearest)) * 100.0)
        return NoteReading(frequency: hz, name: names[pc], octave: octave, cents: cents)
    }

    public static func nearestString(_ hz: Float) -> GuitarString {
        return standard.min(by: { abs(log(Double(hz) / Double($0.frequency))) < abs(log(Double(hz) / Double($1.frequency))) }) ?? standard[0]
    }
}

public enum Yin {
    public static func detect(
        samples: [Float],
        sampleRate: Int,
        minHz: Float = 60.0,
        maxHz: Float = 1100.0,
        threshold: Float = 0.15
    ) -> Float? {
        let half = samples.count / 2
        let tauMin = max(2, Int(Float(sampleRate) / maxHz))
        let tauMax = min(half - 1, Int(Float(sampleRate) / minHz))
        if tauMax <= tauMin { return nil }

        var diff = [Float](repeating: 0.0, count: tauMax + 1)
        samples.withUnsafeBufferPointer { all in
            guard let start = all.baseAddress else { return }
            for tau in 1...tauMax { vDSP_distancesq(start, 1, start + tau, 1, &diff[tau], vDSP_Length(half)) }
        }

        var cmnd = [Float](repeating: 0.0, count: tauMax + 1)
        cmnd[0] = 1.0
        var running: Float = 0.0
        for tau in 1...tauMax {
            running += diff[tau]
            cmnd[tau] = running == 0.0 ? 1.0 : diff[tau] * Float(tau) / running
        }

        var tau = tauMin
        while tau <= tauMax {
            if cmnd[tau] < threshold {
                while tau + 1 <= tauMax && cmnd[tau + 1] < cmnd[tau] {
                    tau += 1
                }
                return Float(sampleRate) / refine(cmnd: cmnd, tau: tau)
            }
            tau += 1
        }
        return nil
    }

    private static func refine(cmnd: [Float], tau: Int) -> Float {
        if tau < 1 || tau + 1 >= cmnd.count { return Float(tau) }
        let s0 = cmnd[tau - 1]
        let s1 = cmnd[tau]
        let s2 = cmnd[tau + 1]
        let denominator = 2.0 * (s0 - 2.0 * s1 + s2)
        return denominator == 0.0 ? Float(tau) : Float(tau) + (s0 - s2) / denominator
    }

    public static func rms(_ samples: [Float]) -> Float {
        if samples.isEmpty { return 0.0 }
        var sum: Float = 0.0
        for s in samples { sum += s * s }
        return sqrt(sum / Float(samples.count))
    }
}

public final class TuneStreak {
    private let needed: Int
    private var index: Int = -1
    private var count: Int = 0

    public init(needed: Int = 4) {
        self.needed = needed
    }

    public func update(stringIndex: Int, inTune: Bool) -> Bool {
        if !inTune {
            count = 0
            return false
        }
        if stringIndex == index {
            count += 1
        } else {
            index = stringIndex
            count = 1
        }
        return count >= needed
    }

    public func reset() {
        index = -1
        count = 0
    }
}
