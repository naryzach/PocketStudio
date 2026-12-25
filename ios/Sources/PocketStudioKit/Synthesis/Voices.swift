import Foundation

public func midiFrequency(_ midi: Int) -> Double {
    return 440.0 * pow(2.0, Double(midi - 69) / 12.0)
}

public protocol Voice: AnyObject {
    func next() -> Float
    func release()
    var isDone: Bool { get }
}

public struct PianoStyle: Sendable {
    public let ring: Double
    public let rolloff: Double
    public let partials: Int
    public let attackSec: Float
    public let gain: Float

    public init(ring: Double, rolloff: Double, partials: Int, attackSec: Float, gain: Float = 1.0) {
        self.ring = ring
        self.rolloff = rolloff
        self.partials = partials
        self.attackSec = attackSec
        self.gain = gain
    }

    public static let grand = PianoStyle(ring: 1.0, rolloff: 1.3, partials: 10, attackSec: 0.004)
    public static let bright = PianoStyle(ring: 0.85, rolloff: 0.85, partials: 14, attackSec: 0.003, gain: 1.9)
    public static let soft = PianoStyle(ring: 0.7, rolloff: 2.1, partials: 6, attackSec: 0.009, gain: 0.8)
}

public final class PianoVoice: Voice {
    private static let maxPartials = 14
    private let count: Int
    private var c = [Float](repeating: 0.0, count: maxPartials)
    private var r2 = [Float](repeating: 0.0, count: maxPartials)
    private var y1 = [Float](repeating: 0.0, count: maxPartials)
    private var y2 = [Float](repeating: 0.0, count: maxPartials)
    private var amp = [Float](repeating: 0.0, count: maxPartials)
    private let attack: Int
    private let releaseStep: Float
    private let fundamentalDecay: Float
    private var level: Float = 1.0
    private var age: Int = 0
    private var releasing: Bool = false
    private var fade: Float = 1.0

    public init(midi: Int, velocity: Float, rate: Int, style: PianoStyle = .grand) {
        let f = midiFrequency(midi)
        let tau0 = max(0.6, min(4.5, 4.2 - 0.045 * Double(midi - 36))) * style.ring
        let vel = max(0.05, min(1.0, velocity))
        var n = 0
        var total: Float = 0.0
        let limitPartials = min(style.partials, Self.maxPartials)
        for k in 1...limitPartials {
            let fk = Double(k) * f * sqrt(1.0 + 0.00035 * Double(k * k))
            if fk > 0.45 * Double(rate) { break }
            let w = 2.0 * Double.pi * fk / Double(rate)
            let tau = tau0 / (1.0 + 0.9 * Double(k - 1))
            let r = exp(-1.0 / (tau * Double(rate)))
            c[n] = Float(2.0 * r * cos(w))
            r2[n] = Float(r * r)
            y1[n] = Float(sin(-w) / r)
            y2[n] = Float(sin(-2.0 * w) / (r * r))
            let a = (1.0 / pow(Double(k), style.rolloff - 0.5 * Double(vel))) * (0.6 + 0.4 * abs(sin(Double.pi * Double(k) * 0.14)))
            amp[n] = Float(a)
            total += Float(a)
            n += 1
        }
        self.count = n
        let scale = (0.42 * vel * style.gain) / (total > 0 ? total : 1.0)
        for i in 0..<count { amp[i] *= scale }
        self.fundamentalDecay = Float(exp(-1.0 / (tau0 * Double(rate))))
        self.attack = max(1, Int(Float(rate) * style.attackSec))
        self.releaseStep = Float(exp(-1.0 / (Double(rate) * 0.09)))
    }

    public func next() -> Float {
        if isDone { return 0.0 }
        var sum: Float = 0.0
        for i in 0..<count {
            let y = c[i] * y1[i] - r2[i] * y2[i]
            y2[i] = y1[i]
            y1[i] = y
            sum += y * amp[i]
        }
        if age < attack {
            sum *= Float(age) / Float(attack)
        }
        age += 1
        level *= fundamentalDecay
        if releasing { fade *= releaseStep }
        return sum * fade
    }

    public func release() {
        releasing = true
    }

    public var isDone: Bool {
        return fade < 0.001 || (level < 0.0005 && age > attack)
    }
}

public final class PluckVoice: Voice {
    private let loop: Double
    private var buffer: [Float]
    private var write: Int = 0
    private let gain: Float
    private let releaseStep: Float
    private var releasing = false
    private var fade: Float = 1.0
    private var energy: Float = 1.0
    private let energyStep: Float

    public init(midi: Int, velocity: Float, rate: Int, muted: Bool = false) {
        let f = midiFrequency(midi)
        self.loop = max(2.0, Double(rate) / f - 0.5)
        let size = Int(ceil(loop)) + 3
        self.buffer = [Float](repeating: 0.0, count: size)
        let tau = muted ? 0.03 : 2.4
        self.gain = Float(min(0.9995, exp(-1.0 / (tau * f))))
        self.energyStep = Float(exp(-1.0 / (tau * Double(rate) * 1.6)))
        self.releaseStep = Float(exp(-1.0 / (Double(rate) * 0.06)))

        let vel = max(0.05, min(1.0, velocity))
        var prev: Float = 0.0
        var mean: Float = 0.0
        var seed = UInt32(truncatingIfNeeded: Int64(midi) * 7919 + Int64(vel * 1000))
        for i in 0..<size {
            seed = seed &* 1664525 &+ 1013904223
            let raw = (Float(seed & 0xFFFF) / 32768.0) - 1.0
            let soft = prev * (0.55 - 0.3 * vel) + raw * (0.45 + 0.3 * vel)
            buffer[i] = soft
            prev = soft
            mean += soft
        }
        mean /= Float(size)
        for i in 0..<size {
            buffer[i] = (buffer[i] - mean) * 0.55 * vel
        }
    }

    private func read(distance: Double) -> Float {
        let i = Int(floor(distance))
        let frac = Float(distance - Double(i))
        let bSize = buffer.count
        let idxA = ((write - i) % bSize + bSize) % bSize
        let idxB = ((write - i - 1) % bSize + bSize) % bSize
        let a = buffer[idxA]
        let b = buffer[idxB]
        return a + (b - a) * frac
    }

    public func next() -> Float {
        if isDone { return 0.0 }
        let out = 0.5 * (read(distance: loop) + read(distance: loop + 1.0))
        buffer[write] = out * gain
        write = (write + 1) % buffer.count
        energy *= energyStep
        if releasing { fade *= releaseStep }
        return out * fade
    }

    public func release() {
        releasing = true
    }

    public var isDone: Bool {
        return fade < 0.001 || energy < 0.0004
    }
}

public final class ElectricPianoVoice: Voice {
    private let w: Double
    private let vel: Float
    private let bendStep: Double
    private let ampStep: Double
    private let tineStep: Double
    private let tineW: Double
    private let releaseStep: Float
    private let attack: Int
    private var bend: Double
    private var amp: Double
    private var tine: Double = 0.6
    private var phase: Double = 0.0
    private var age: Int = 0
    private var fade: Float = 1.0
    private var releasing = false

    public init(midi: Int, velocity: Float, rate: Int) {
        self.w = 2.0 * Double.pi * midiFrequency(midi) / Double(rate)
        self.vel = max(0.05, min(1.0, velocity))
        self.bendStep = exp(-1.0 / (0.45 * Double(rate)))
        let decay = max(0.7, min(3.4, 3.2 - 0.03 * Double(midi - 36)))
        self.ampStep = exp(-1.0 / (decay * Double(rate)))
        self.tineStep = exp(-1.0 / (0.07 * Double(rate)))
        self.tineW = w * 7.0
        self.releaseStep = Float(exp(-1.0 / (Double(rate) * 0.12)))
        self.attack = max(1, Int(Float(rate) * 0.003))
        self.bend = 0.5 + 2.4 * Double(vel)
        self.amp = 0.28 * Double(vel)
    }

    public func next() -> Float {
        if isDone { return 0.0 }
        let carrier = sin(phase + bend * sin(phase))
        var out = carrier * amp
        if tineW < Double.pi * 0.9 {
            out += 0.06 * Double(vel) * tine * sin(phase * 7.0)
        }
        phase += w
        if phase > 2.0 * Double.pi * 64.0 { phase -= 2.0 * Double.pi * 64.0 }
        bend = 0.18 + (bend - 0.18) * bendStep
        amp *= ampStep
        tine *= tineStep
        if releasing { fade *= releaseStep }
        var s = Float(out)
        if age < attack { s *= Float(age) / Float(attack) }
        age += 1
        return s * fade
    }

    public func release() {
        releasing = true
    }

    public var isDone: Bool {
        return fade < 0.001 || amp < 0.0004
    }
}

public final class SynthVoice: Voice {
    private let f: Double
    private let vel: Float
    private let rate: Int
    private let pad: Bool
    private let cents: [Double]
    private let dt: [Double]
    private var phase: [Double]
    private var lp1: Float = 0.0
    private var lp2: Float = 0.0
    private var coef: Float = 0.0
    private let attackSamples: Int
    private let releaseStep: Float
    private let gain: Float
    private var age: Int = 0
    private var fade: Float = 1.0
    private var releasing = false

    public init(midi: Int, velocity: Float, rate: Int, pad: Bool) {
        let freq = midiFrequency(midi)
        self.f = freq
        let v = max(0.05, min(1.0, velocity))
        self.vel = v
        self.rate = rate
        self.pad = pad
        let c: [Double] = pad ? [-9.0, 0.0, 9.0] : [-6.0, 0.0, 6.0]
        self.cents = c
        self.dt = c.map { freq * pow(2.0, $0 / 1200.0) / Double(rate) }
        self.phase = (0..<c.count).map { Double($0) / Double(c.count) }
        self.attackSamples = max(1, Int(Double(rate) * (pad ? 0.16 : 0.006)))
        self.releaseStep = Float(exp(-1.0 / (Double(rate) * (pad ? 0.25 : 0.14))))
        self.gain = (pad ? 0.16 : 0.18) * v / Float(Double(c.count) * 0.5 + 1.0)
        setCutoff(age: 0)
    }

    private func setCutoff(age: Int) {
        let t = Double(age) / Double(rate)
        let hz = pad ? f * 3.0 + 500.0 + 700.0 * Double(vel) * (1.0 - exp(-t / 0.6))
                     : f * 3.0 + 900.0 + (3200.0 * Double(vel)) * exp(-t / 0.22)
        coef = Float(1.0 - exp(-2.0 * Double.pi * min(0.4 * Double(rate), hz) / Double(rate)))
    }

    private func blep(t: Double, d: Double) -> Double {
        if t < d {
            let x = t / d
            return x + x - x * x - 1.0
        } else if t > 1.0 - d {
            let x = (t - 1.0) / d
            return x * x + x + x + 1.0
        }
        return 0.0
    }

    public func next() -> Float {
        if isDone { return 0.0 }
        if age % 32 == 0 { setCutoff(age: age) }
        var sum = 0.0
        for i in 0..<phase.count {
            let raw = 2.0 * phase[i] - 1.0 - blep(t: phase[i], d: dt[i])
            sum += raw
            phase[i] += dt[i]
            if phase[i] >= 1.0 { phase[i] -= 1.0 }
        }
        lp1 += coef * (Float(sum) - lp1)
        lp2 += coef * (lp1 - lp2)
        var s = lp2 * gain * 2.2
        if age < attackSamples { s *= Float(age) / Float(attackSamples) }
        age += 1
        if releasing { fade *= releaseStep }
        return s * fade
    }

    public func release() {
        releasing = true
    }

    public var isDone: Bool {
        return fade < 0.001
    }
}

public final class OrganVoice: Voice {
    private static let drawbarMultipliers = [1, 2, 3, 4, 6, 8]
    private static let drawbarLevels = [1.0, 0.75, 0.5, 0.4, 0.22, 0.14]

    private let w: Double
    private let harmonics: [Int]
    private let levels: [Double]
    private let gain: Float
    private let attack: Int
    private let releaseStep: Float
    private var phase: Double = 0.0
    private var age: Int = 0
    private var fade: Float = 1.0
    private var releasing = false

    public init(midi: Int, velocity: Float, rate: Int) {
        self.w = 2.0 * Double.pi * midiFrequency(midi) / Double(rate)
        var h: [Int] = []
        var l: [Double] = []
        for (idx, mult) in Self.drawbarMultipliers.enumerated() {
            if w * Double(mult) < Double.pi * 0.9 {
                h.append(mult)
                l.append(Self.drawbarLevels[idx])
            }
        }
        self.harmonics = h
        self.levels = l
        let vel = max(0.05, min(1.0, velocity))
        let levelSum = max(0.001, l.reduce(0, +))
        self.gain = 0.32 * (0.5 + 0.5 * vel) / Float(levelSum)
        self.attack = max(1, Int(Float(rate) * 0.008))
        self.releaseStep = Float(exp(-1.0 / (Double(rate) * 0.07)))
    }

    public func next() -> Float {
        if isDone { return 0.0 }
        var sum = 0.0
        for i in harmonics.indices {
            sum += levels[i] * sin(phase * Double(harmonics[i]))
        }
        phase += w
        if phase > 2.0 * Double.pi * 64.0 { phase -= 2.0 * Double.pi * 64.0 }
        var out = Float(sum) * gain
        if age < attack { out *= Float(age) / Float(attack) }
        age += 1
        if releasing { fade *= releaseStep }
        return out * fade
    }

    public func release() {
        releasing = true
    }

    public var isDone: Bool {
        return fade < 0.001
    }
}

/// A synthesizer bass: a round low tone with 2nd/3rd partials so it speaks on phone speakers,
/// plus a short bright pluck on the front of every note.
public final class BassVoice: Voice {
    private let w: Double
    private let vel: Float
    private let gain: Float
    private let hasSecond: Bool
    private let hasUpper: Bool
    private let hasBright: Bool
    private let attack: Int
    private let bodyStep: Double
    private let pluckStep: Double
    private let releaseStep: Float
    private var phase: Double = 0.0
    private var body: Double = 1.0
    private var pluck: Double = 1.0
    private var age: Int = 0
    private var fade: Float = 1.0
    private var releasing = false

    public init(midi: Int, velocity: Float, rate: Int) {
        let freq = midiFrequency(midi)
        self.w = 2.0 * Double.pi * freq / Double(rate)
        let v = max(0.05, min(1.0, velocity))
        self.vel = v
        self.gain = 0.2 * (0.55 + 0.45 * v)
        self.hasSecond = w * 2.0 < Double.pi * 0.9
        self.hasUpper = w * 3.0 < Double.pi * 0.9
        self.hasBright = w * 6.0 < Double.pi * 0.9
        self.attack = max(1, Int(Float(rate) * 0.004))
        self.bodyStep = exp(-1.0 / (Double(rate) * 3.0))
        self.pluckStep = exp(-1.0 / (Double(rate) * 0.05))
        self.releaseStep = Float(exp(-1.0 / (Double(rate) * 0.07)))
    }

    public func next() -> Float {
        if isDone { return 0.0 }
        var s = sin(phase)
        if hasSecond { s += 0.55 * sin(2.0 * phase) }
        if hasUpper { s += 0.3 * sin(3.0 * phase) }
        if hasBright { s += pluck * (0.35 * sin(4.0 * phase) + 0.25 * sin(6.0 * phase)) }
        phase += w
        if phase > 2.0 * Double.pi * 64.0 { phase -= 2.0 * Double.pi * 64.0 }
        body *= bodyStep
        pluck *= pluckStep
        var out = Float(s * body) * gain
        if age < attack { out *= Float(age) / Float(attack) }
        age += 1
        if releasing { fade *= releaseStep }
        return out * fade
    }

    public func release() {
        releasing = true
    }

    public var isDone: Bool {
        return fade < 0.001 || body < 0.0005
    }
}

public enum Timbre: String, Codable, Equatable, Sendable {
    case piano
    case pluck
}

public enum KeySound: String, CaseIterable, Codable, Identifiable, Sendable {
    case grand = "GRAND"
    case bright = "BRIGHT"
    case soft = "SOFT"
    case electric = "ELECTRIC"
    case pad = "PAD"
    case lead = "LEAD"
    case organ = "ORGAN"
    case bass = "BASS"
    case drums = "DRUMS"

    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .grand: return "Grand piano"
        case .bright: return "Bright piano"
        case .soft: return "Soft piano"
        case .electric: return "Electric piano"
        case .pad: return "Warm pad"
        case .lead: return "Lead"
        case .organ: return "Organ"
        case .bass: return "Synth bass"
        case .drums: return "Drum kit"
        }
    }

    public var group: String {
        switch self {
        case .grand, .bright, .soft, .electric: return "Piano"
        case .pad, .lead, .organ, .bass: return "Synth"
        case .drums: return "Drums"
        }
    }

    public static var melodic: [KeySound] {
        allCases.filter { $0 != .drums }
    }

    public func voice(midi: Int, velocity: Float, rate: Int) -> Voice {
        switch self {
        case .grand: return PianoVoice(midi: midi, velocity: velocity, rate: rate, style: .grand)
        case .bright: return PianoVoice(midi: midi, velocity: velocity, rate: rate, style: .bright)
        case .soft: return PianoVoice(midi: midi, velocity: velocity, rate: rate, style: .soft)
        case .electric: return ElectricPianoVoice(midi: midi, velocity: velocity, rate: rate)
        case .pad: return SynthVoice(midi: midi, velocity: velocity, rate: rate, pad: true)
        case .lead: return SynthVoice(midi: midi, velocity: velocity, rate: rate, pad: false)
        case .organ: return OrganVoice(midi: midi, velocity: velocity, rate: rate)
        case .bass: return BassVoice(midi: midi, velocity: velocity, rate: rate)
        case .drums: return DrumVoice(midi: midi, velocity: velocity, rate: rate)
        }
    }

    public static func byName(_ name: String?) -> KeySound {
        guard let raw = name?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return .grand }
        if let exact = KeySound(rawValue: raw.uppercased()) { return exact }
        if let byLabel = allCases.first(where: { $0.label.caseInsensitiveCompare(raw) == .orderedSame }) { return byLabel }
        let lower = raw.lowercased()
        if lower.contains("bright") { return .bright }
        if lower.contains("soft") { return .soft }
        if lower.contains("electric") { return .electric }
        if lower.contains("pad") { return .pad }
        if lower.contains("lead") { return .lead }
        if lower.contains("organ") { return .organ }
        if lower.contains("bass") { return .bass }
        if lower.contains("drum") { return .drums }
        return .grand
    }
}

public enum Synth {
    public static let rate = 48000

    public static func voiceFor(_ event: NoteEvent, rate: Int = Synth.rate, sound: KeySound = .grand) -> Voice {
        switch event.timbre {
        case .piano:
            return sound.voice(midi: event.midi, velocity: event.vel, rate: rate)
        case .pluck:
            return PluckVoice(midi: event.midi, velocity: event.vel, rate: rate, muted: event.muted)
        }
    }

    /// Renders `events` into mono 16-bit PCM samples.
    public static func render(
        events: [NoteEvent],
        rate: Int = Synth.rate,
        tailSec: Double = 1.5,
        liftTo: Float? = nil,
        sound: KeySound = .grand,
        lengthSec: Double? = nil,
        liveGain: Float? = nil
    ) -> [Int16] {
        if events.isEmpty { return [] }
        let end = events.map { $0.at + $0.len }.max() ?? 0.0
        let total = lengthSec != nil ? Int(ceil(lengthSec! * Double(rate))) : Int(ceil((end + tailSec) * Double(rate)))
        if total <= 0 { return [] }
        var mix = [Float](repeating: 0.0, count: total)
        for e in events {
            let start = max(0, Int(round(e.at * Double(rate))))
            if start >= total { continue }
            let voice = voiceFor(e, rate: rate, sound: sound)
            let releaseAt = start + Int(round(e.len * Double(rate)))
            var i = start
            while i < total && !voice.isDone {
                if i == releaseAt { voice.release() }
                mix[i] += voice.next()
                i += 1
            }
        }
        var peak: Float = 0.0
        for v in mix { peak = max(peak, abs(v)) }
        let gain: Float
        if let lg = liveGain {
            gain = lg
        } else if peak > 0.9 {
            gain = 0.9 / peak
        } else if let lift = liftTo, peak > 0.001, peak < lift {
            gain = lift / peak
        } else {
            gain = 1.0
        }
        var out = [Int16](repeating: 0, count: total)
        for i in 0..<total {
            let s = Float(tanh(Double(mix[i] * gain))) * 32767.0
            out[i] = Int16(clamping: Int(s))
        }
        return out
    }
}

public enum MidiRender {
    public static let liveGain: Float = 1.6

    public static func pcm(notes: [MidiNote], sound: KeySound, speed: Double = 1.0) -> [Int16] {
        return Synth.render(
            events: MidiTools.toEvents(notes, speed: speed),
            rate: Synth.rate,
            tailSec: 1.2,
            sound: sound,
            liveGain: liveGain
        )
    }

    @discardableResult
    public static func writeWav(notes: [MidiNote], sound: KeySound, outURL: URL, speed: Double = 1.0) -> Bool {
        let samples = pcm(notes: notes, sound: sound, speed: speed)
        if samples.isEmpty { return false }
        guard let writer = try? WavWriter(url: outURL, sampleRate: Synth.rate, channels: 1) else { return false }
        do {
            try writer.write(samples: samples)
            try writer.close()
            return true
        } catch {
            return false
        }
    }
}
