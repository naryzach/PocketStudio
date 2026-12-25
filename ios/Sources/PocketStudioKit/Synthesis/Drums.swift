import Foundation

public enum DrumKit {
    public enum Kind: String, CaseIterable, Sendable {
        case kick = "Kick"
        case snare = "Snare"
        case closedHat = "Closed Hat"
        case openHat = "Open Hat"
        case tom = "Tom"
        case crash = "Crash"
        case ride = "Ride"
        case clap = "Clap"
        case rim = "Rim"
        case cowbell = "Cowbell"
        case tambourine = "Tambourine"
        case shaker = "Shaker"
        case conga = "Conga"
    }

    public struct Pad: Identifiable, Equatable, Sendable {
        public var id: Int { midi }
        public let midi: Int
        public let label: String
        public let kind: Kind

        public init(midi: Int, label: String, kind: Kind) {
            self.midi = midi
            self.label = label
            self.kind = kind
        }
    }

    public static let top: [Pad] = [
        Pad(midi: 49, label: "Crash", kind: .crash),
        Pad(midi: 51, label: "Ride", kind: .ride),
        Pad(midi: 46, label: "Open hat", kind: .openHat),
        Pad(midi: 42, label: "Closed hat", kind: .closedHat),
        Pad(midi: 39, label: "Clap", kind: .clap)
    ]

    public static let bottom: [Pad] = [
        Pad(midi: 50, label: "Tom 1", kind: .tom),
        Pad(midi: 47, label: "Tom 2", kind: .tom),
        Pad(midi: 43, label: "Floor tom", kind: .tom),
        Pad(midi: 38, label: "Snare", kind: .snare),
        Pad(midi: 36, label: "Kick", kind: .kick)
    ]

    public static let pads: [Pad] = top + bottom

    /// Percussion voices on the 16-pad grid in addition to the standard acoustic kit.
    public static let extra: [Pad] = [
        Pad(midi: 37, label: "Rim", kind: .rim),
        Pad(midi: 56, label: "Cowbell", kind: .cowbell),
        Pad(midi: 54, label: "Tambourine", kind: .tambourine),
        Pad(midi: 70, label: "Shaker", kind: .shaker),
        Pad(midi: 63, label: "Conga high", kind: .conga),
        Pad(midi: 64, label: "Conga low", kind: .conga)
    ]

    /// Every drum and percussion voice there is a sound for.
    public static let all: [Pad] = pads + extra

    public static func padFor(midi: Int) -> Pad? {
        return all.first { $0.midi == midi }
    }

    public static func kindOf(midi: Int) -> Kind {
        switch midi {
        case 35, 36: return .kick
        case 38, 40: return .snare
        case 37: return .rim
        case 39: return .clap
        case 42, 44: return .closedHat
        case 46: return .openHat
        case 49, 52, 55, 57: return .crash
        case 51, 53, 59: return .ride
        case 54: return .tambourine
        case 56: return .cowbell
        case 69, 70, 82: return .shaker
        case 62, 63, 64: return .conga
        case 41, 43, 45, 47, 48, 50: return .tom
        default: return midi < 36 ? .kick : .tom
        }
    }

    public static func tomHz(midi: Int) -> Double {
        switch midi {
        case 41: return 82.0
        case 43: return 100.0
        case 45: return 120.0
        case 47: return 145.0
        case 48: return 165.0
        case 50: return 190.0
        default: return 130.0
        }
    }

    /// Pitch a conga rings at: the high conga sits a fourth above the low one.
    public static func congaHz(midi: Int) -> Double {
        return midi == 64 ? 215.0 : 320.0
    }
}

public final class DrumVoice: Voice {
    private static let metal = [3180.0, 4560.0, 5890.0, 7320.0]
    private static let cymbal = [2870.0, 3980.0, 5260.0, 6670.0, 8140.0]
    private static let ride = [2480.0, 3510.0, 4730.0, 6240.0]
    private static let jingle = [5830.0, 7240.0, 8650.0, 9710.0]

    private let kind: DrumKit.Kind
    private let tom: Double
    private let conga: Double
    private let level: Float
    private var seed: UInt32
    private var age: Int = 0
    private var phase: Double = 0.0
    private var phase2: Double = 0.0
    private var lowNoise: Float = 0.0
    private var lastNoise: Float = 0.0
    private var band1: Float = 0.0
    private var band2: Float = 0.0
    private let rate: Int
    private let frames: Int

    public init(midi: Int, velocity: Float, rate: Int) {
        self.rate = rate
        self.kind = DrumKit.kindOf(midi: midi)
        self.tom = DrumKit.tomHz(midi: midi)
        self.conga = DrumKit.congaHz(midi: midi)
        let vel = max(0.05, min(1.0, velocity))
        self.level = 0.35 + 0.65 * vel
        self.seed = UInt32(0x9E3779B9) ^ UInt32(truncatingIfNeeded: midi * 7919)

        let seconds: Double
        switch kind {
        case .kick: seconds = 0.6
        case .snare: seconds = 0.45
        case .closedHat: seconds = 0.16
        case .openHat: seconds = 0.8
        case .tom: seconds = 0.75
        case .crash: seconds = 1.9
        case .ride: seconds = 1.5
        case .clap: seconds = 0.5
        case .rim: seconds = 0.14
        case .cowbell: seconds = 0.5
        case .tambourine: seconds = 0.5
        case .shaker: seconds = 0.22
        case .conga: seconds = 0.5
        }
        self.frames = Int(seconds * Double(rate))
    }

    private func noise() -> Float {
        seed ^= (seed << 13)
        seed ^= (seed >> 17)
        seed ^= (seed << 5)
        return (Float(seed & 0xFFFF) / 32768.0) - 1.0
    }

    private func bright(_ n: Float) -> Float {
        lowNoise += 0.35 * (n - lowNoise)
        return n - lowNoise
    }

    private func partials(t: Double, hz: [Double], decay: Double) -> Double {
        var s = 0.0
        for (i, f) in hz.enumerated() {
            s += sin(2.0 * Double.pi * f * t + Double(i) * 1.3) * (1.0 / (1.0 + Double(i) * 0.4))
        }
        return s * exp(-t / decay) * 0.12
    }

    public func next() -> Float {
        if age >= frames { return 0.0 }
        let t = Double(age) / Double(rate)
        age += 1
        let n = noise()
        let out: Double

        switch kind {
        case .kick:
            phase += 2.0 * Double.pi * (46.0 + 125.0 * exp(-t / 0.035)) / Double(rate)
            out = sin(phase) * exp(-t / 0.2) * 0.85 + Double(n) * exp(-t / 0.002) * 0.22
        case .snare:
            let tone = sin(2.0 * Double.pi * 185.0 * t) * exp(-t / 0.07) * 0.38 + sin(2.0 * Double.pi * 330.0 * t) * exp(-t / 0.05) * 0.16
            out = tone + Double(bright(n)) * exp(-t / 0.1) * 0.55
        case .closedHat:
            let h = (n - lastNoise) * 0.5
            lastNoise = n
            out = Double(h) * exp(-t / 0.03) * 0.9 + partials(t: t, hz: Self.metal, decay: 0.03)
        case .openHat:
            let h = (n - lastNoise) * 0.5
            lastNoise = n
            out = Double(h) * exp(-t / 0.2) * 0.8 + partials(t: t, hz: Self.metal, decay: 0.2)
        case .tom:
            phase += 2.0 * Double.pi * tom * (1.0 + 0.55 * exp(-t / 0.03)) / Double(rate)
            out = sin(phase) * exp(-t / 0.28) * 0.8 + Double(bright(n)) * exp(-t / 0.01) * 0.15
        case .crash:
            let h = (n - lastNoise) * 0.5
            lastNoise = n
            out = Double(h) * exp(-t / 0.55) * 0.75 + partials(t: t, hz: Self.cymbal, decay: 0.6)
        case .ride:
            let h = (n - lastNoise) * 0.5
            lastNoise = n
            out = Double(h) * exp(-t / 0.12) * 0.25 + partials(t: t, hz: Self.ride, decay: 0.7) * 2.2
        case .clap:
            band1 += 0.25 * (n - band1)
            band2 += 0.12 * (band1 - band2)
            let bp = Double(band1 - band2)
            var burst = 0.0
            for k in 0...2 {
                let offset = Double(k) * 0.011
                if t >= offset { burst += exp(-(t - offset) / 0.006) }
            }
            out = bp * (burst * 1.2 + exp(-t / 0.1) * 0.7)
        case .rim:
            out = sin(2.0 * Double.pi * 455.0 * t) * exp(-t / 0.012) * 0.5
                + sin(2.0 * Double.pi * 1810.0 * t) * exp(-t / 0.005) * 0.3
                + Double(bright(n)) * exp(-t / 0.006) * 0.45
        case .cowbell:
            phase += 2.0 * Double.pi * 587.0 / Double(rate)
            phase2 += 2.0 * Double.pi * 845.0 / Double(rate)
            let bell = tanh(2.2 * (sin(phase) + sin(phase2)) * 0.5)
            out = bell * (exp(-t / 0.075) * 0.55 + exp(-t / 0.4) * 0.12) + Double(bright(n)) * exp(-t / 0.002) * 0.15
        case .tambourine:
            let h = (n - lastNoise) * 0.5
            lastNoise = n
            out = Double(h) * exp(-t / 0.075) * 0.5
                + partials(t: t, hz: Self.jingle, decay: 0.13)
                + sin(2.0 * Double.pi * 310.0 * t) * exp(-t / 0.01) * 0.08
        case .shaker:
            let h = (n - lastNoise) * 0.5
            lastNoise = n
            out = Double(h) * (1.0 - exp(-t / 0.014)) * exp(-t / 0.055) * 1.5
        case .conga:
            phase += 2.0 * Double.pi * conga * (1.0 + 0.22 * exp(-t / 0.018)) / Double(rate)
            out = sin(phase) * exp(-t / 0.13) * 0.75
                + sin(phase * 2.3) * exp(-t / 0.03) * 0.12
                + Double(bright(n)) * exp(-t / 0.004) * 0.22
        }
        return Float(out) * level
    }

    public func release() {}

    public var isDone: Bool {
        return age >= frames
    }
}
