import Foundation

public struct MixSource: Sendable {
    public let url: URL
    public let volume: Float
    public let pan: Float
    public let offsetMs: Int
    public let bassDb: Int
    public let trebleDb: Int
    public let reverbPercent: Int
    public let srcStartMs: Int64
    public let srcEndMs: Int64
    public let edgeFadeMs: Int

    public init(
        url: URL,
        volume: Float = 1.0,
        pan: Float = 0.0,
        offsetMs: Int = 0,
        bassDb: Int = 0,
        trebleDb: Int = 0,
        reverbPercent: Int = 0,
        srcStartMs: Int64 = 0,
        srcEndMs: Int64 = 0,
        edgeFadeMs: Int = 0
    ) {
        self.url = url
        self.volume = volume
        self.pan = pan
        self.offsetMs = offsetMs
        self.bassDb = bassDb
        self.trebleDb = trebleDb
        self.reverbPercent = reverbPercent
        self.srcStartMs = srcStartMs
        self.srcEndMs = srcEndMs
        self.edgeFadeMs = edgeFadeMs
    }
}

public struct MixTone: Equatable, Sendable {
    public var masterPercent: Int
    public var bassDb: Int
    public var trebleDb: Int

    public init(masterPercent: Int = 100, bassDb: Int = 0, trebleDb: Int = 0) {
        self.masterPercent = masterPercent
        self.bassDb = bassDb
        self.trebleDb = trebleDb
    }

    public var isNeutral: Bool {
        return masterPercent == 100 && bassDb == 0 && trebleDb == 0
    }
}

public final class Biquad {
    private let b0f: Float
    private let b1f: Float
    private let b2f: Float
    private let a1f: Float
    private let a2f: Float
    private var z1: Float = 0.0
    private var z2: Float = 0.0

    public init(b0: Double, b1: Double, b2: Double, a1: Double, a2: Double) {
        self.b0f = Float(b0)
        self.b1f = Float(b1)
        self.b2f = Float(b2)
        self.a1f = Float(a1)
        self.a2f = Float(a2)
    }

    public func process(_ x: Float) -> Float {
        let y = b0f * x + z1
        z1 = b1f * x - a1f * y + z2
        z2 = b2f * x - a2f * y
        return y
    }

    public static func lowShelf(rate: Int, freq: Double, gainDb: Double) -> Biquad {
        let a = pow(10.0, gainDb / 40.0)
        let w0 = 2.0 * Double.pi * freq / Double(rate)
        let cosW0 = cos(w0)
        let alpha = sin(w0) / 2.0 * sqrt(2.0)
        let sq = 2.0 * sqrt(a) * alpha
        let a0 = (a + 1.0) + (a - 1.0) * cosW0 + sq
        return Biquad(
            b0: a * ((a + 1.0) - (a - 1.0) * cosW0 + sq) / a0,
            b1: 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0) / a0,
            b2: a * ((a + 1.0) - (a - 1.0) * cosW0 - sq) / a0,
            a1: -2.0 * ((a - 1.0) + (a + 1.0) * cosW0) / a0,
            a2: ((a + 1.0) + (a - 1.0) * cosW0 - sq) / a0
        )
    }

    public static func highShelf(rate: Int, freq: Double, gainDb: Double) -> Biquad {
        let a = pow(10.0, gainDb / 40.0)
        let w0 = 2.0 * Double.pi * freq / Double(rate)
        let cosW0 = cos(w0)
        let alpha = sin(w0) / 2.0 * sqrt(2.0)
        let sq = 2.0 * sqrt(a) * alpha
        let a0 = (a + 1.0) - (a - 1.0) * cosW0 + sq
        return Biquad(
            b0: a * ((a + 1.0) + (a - 1.0) * cosW0 + sq) / a0,
            b1: -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0) / a0,
            b2: a * ((a + 1.0) + (a - 1.0) * cosW0 - sq) / a0,
            a1: 2.0 * ((a - 1.0) - (a + 1.0) * cosW0) / a0,
            a2: ((a + 1.0) - (a - 1.0) * cosW0 - sq) / a0
        )
    }
}

public final class ToneControl {
    private let lowL: Biquad?
    private let lowR: Biquad?
    private let highL: Biquad?
    private let highR: Biquad?

    public init(rate: Int, bassDb: Int, trebleDb: Int) {
        if bassDb != 0 {
            self.lowL = Biquad.lowShelf(rate: rate, freq: 200.0, gainDb: Double(bassDb))
            self.lowR = Biquad.lowShelf(rate: rate, freq: 200.0, gainDb: Double(bassDb))
        } else {
            self.lowL = nil
            self.lowR = nil
        }
        if trebleDb != 0 {
            self.highL = Biquad.highShelf(rate: rate, freq: 4000.0, gainDb: Double(trebleDb))
            self.highR = Biquad.highShelf(rate: rate, freq: 4000.0, gainDb: Double(trebleDb))
        } else {
            self.highL = nil
            self.highR = nil
        }
    }

    public var isActive: Bool {
        return lowL != nil || highL != nil
    }

    public func process(left: inout [Float], right: inout [Float], count: Int) {
        for i in 0..<count {
            var l = left[i]
            var r = right[i]
            if let lowL = lowL, let lowR = lowR {
                l = lowL.process(l)
                r = lowR.process(r)
            }
            if let highL = highL, let highR = highR {
                l = highL.process(l)
                r = highR.process(r)
            }
            left[i] = l
            right[i] = r
        }
    }
}

public final class Reverb {
    private final class Comb {
        var buffer: [Float]
        var index: Int = 0
        var store: Float = 0.0

        init(size: Int) {
            self.buffer = [Float](repeating: 0.0, count: max(1, size))
        }

        func process(input: Float, feedback: Float, damp: Float) -> Float {
            let out = buffer[index]
            store = out * (1.0 - damp) + store * damp
            buffer[index] = input + store * feedback
            index += 1
            if index >= buffer.count { index = 0 }
            return out
        }
    }

    private final class AllPass {
        var buffer: [Float]
        var index: Int = 0

        init(size: Int) {
            self.buffer = [Float](repeating: 0.0, count: max(1, size))
        }

        func process(input: Float) -> Float {
            let held = buffer[index]
            let out = held - input
            buffer[index] = input + held * 0.5
            index += 1
            if index >= buffer.count { index = 0 }
            return out
        }
    }

    private static let combs = [1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617]
    private static let allpass = [556, 441, 341, 225]
    private static let spread = 23

    private let combsL: [Comb]
    private let combsR: [Comb]
    private let allL: [AllPass]
    private let allR: [AllPass]
    private let feedback: Float
    private let damp: Float
    private let wet: Float
    private let dry: Float

    public init(sampleRate: Int, amount: Float) {
        let scale = Float(sampleRate) / 44100.0
        func size(_ n: Int, _ s: Int) -> Int {
            return Int(Float(n + s) * scale)
        }
        self.combsL = Self.combs.map { Comb(size: size($0, 0)) }
        self.combsR = Self.combs.map { Comb(size: size($0, Self.spread)) }
        self.allL = Self.allpass.map { AllPass(size: size($0, 0)) }
        self.allR = Self.allpass.map { AllPass(size: size($0, Self.spread)) }

        self.feedback = 0.80 + 0.06 * amount
        self.damp = 0.25
        self.wet = amount * 2.5
        self.dry = 1.0 - 0.25 * amount
    }

    public func process(left: inout [Float], right: inout [Float], count: Int) {
        for i in 0..<count {
            let input = (left[i] + right[i]) * 0.015
            var outL: Float = 0.0
            var outR: Float = 0.0
            for c in combsL { outL += c.process(input: input, feedback: feedback, damp: damp) }
            for c in combsR { outR += c.process(input: input, feedback: feedback, damp: damp) }
            for a in allL { outL = a.process(input: outL) }
            for a in allR { outR = a.process(input: outR) }
            left[i] = left[i] * dry + outL * wet
            right[i] = right[i] * dry + outR * wet
        }
    }
}

public enum Mixdown {
    public static let rate = 48000
    private static let block = 4096
    private static let tailSeconds = 2

    public static func softLimit(_ x: Float) -> Float {
        let a = abs(x)
        if a <= 0.8 { return x }
        let sign: Float = x < 0 ? -1.0 : 1.0
        return sign * (0.8 + 0.2 * Float(tanh(Double((a - 0.8) / 0.2))))
    }

    public static func toPcm(_ x: Float) -> Int16 {
        let lim = softLimit(x)
        let scaled = Int(lim * 32767.0)
        return Int16(clamping: scaled)
    }

    private final class Track {
        let reader: PcmReader
        let start: Int64
        let end: Int64
        let finish: Int64
        private let stereo: Bool
        private let fileRate: Int
        private let tone: ToneControl?
        private let room: Reverb?
        private var scratchL: [Float]?
        private var scratchR: [Float]?
        private let gainL: Float
        private let gainR: Float
        private let srcOffset: Int64
        private let fadeFrames: Int

        init(
            reader: PcmReader,
            volume: Float,
            pan: Float,
            start: Int64,
            end: Int64,
            bassDb: Int,
            trebleDb: Int,
            reverbPercent: Int,
            srcOffset: Int64,
            fadeFrames: Int
        ) {
            self.reader = reader
            self.stereo = reader.channels >= 2
            self.fileRate = reader.info.sampleRate
            self.start = start
            self.end = end
            self.srcOffset = srcOffset
            self.fadeFrames = fadeFrames

            let toneControl = ToneControl(rate: Mixdown.rate, bassDb: bassDb, trebleDb: trebleDb)
            self.tone = toneControl.isActive ? toneControl : nil
            self.room = reverbPercent > 0 ? Reverb(sampleRate: Mixdown.rate, amount: Float(reverbPercent) / 100.0) : nil
            self.finish = end + (self.room != nil ? Int64(Mixdown.rate * Mixdown.tailSeconds) : 0)

            if self.tone != nil || self.room != nil {
                self.scratchL = [Float](repeating: 0.0, count: Mixdown.block)
                self.scratchR = [Float](repeating: 0.0, count: Mixdown.block)
            } else {
                self.scratchL = nil
                self.scratchR = nil
            }

            let p = max(-1.0, min(1.0, pan))
            if self.stereo {
                self.gainL = volume * (p > 0 ? 1.0 - p : 1.0)
                self.gainR = volume * (p < 0 ? 1.0 + p : 1.0)
            } else {
                let angle = (p + 1.0) * Float.pi / 4.0
                self.gainL = volume * cos(angle)
                self.gainR = volume * sin(angle)
            }
        }

        func addTo(blockStart: Int64, count: Int, left: inout [Float], right: inout [Float]) {
            guard var sL = scratchL, var sR = scratchR else {
                mixInto(blockStart: blockStart, count: count, left: &left, right: &right)
                return
            }
            if blockStart >= finish { return }
            for i in 0..<count { sL[i] = 0.0; sR[i] = 0.0 }
            mixInto(blockStart: blockStart, count: count, left: &sL, right: &sR)
            tone?.process(left: &sL, right: &sR, count: count)
            room?.process(left: &sL, right: &sR, count: count)
            for i in 0..<count {
                left[i] += sL[i]
                right[i] += sR[i]
            }
            scratchL = sL
            scratchR = sR
        }

        private func mixInto(blockStart: Int64, count: Int, left: inout [Float], right: inout [Float]) {
            let from = max(blockStart, start)
            let to = min(blockStart + Int64(count), end)
            if to <= from { return }
            for o in from..<to {
                let pos = Double(o - start) * Double(fileRate) / Double(Mixdown.rate) + Double(srcOffset)
                let i0 = Int64(floor(pos))
                let frac = Float(pos - Double(i0))
                let l0 = reader.sample(frame: i0, channel: 0)
                let l1 = reader.sample(frame: i0 + 1, channel: 0)
                let l = l0 + (l1 - l0) * frac
                let r: Float
                if stereo {
                    let r0 = reader.sample(frame: i0, channel: 1)
                    let r1 = reader.sample(frame: i0 + 1, channel: 1)
                    r = r0 + (r1 - r0) * frac
                } else {
                    r = l
                }
                let idx = Int(o - blockStart)
                let edge: Float = fadeFrames > 0 ? min(1.0, Float(min(o - start, end - 1 - o)) / Float(fadeFrames)) : 1.0
                left[idx] += l * gainL * edge
                right[idx] += r * gainR * edge
            }
        }
    }

    public static func render(
        sources: [MixSource],
        outURL: URL,
        reverbPercent: Int = 0,
        tone: MixTone = MixTone(),
        onProgress: ((Float) -> Void)? = nil
    ) -> Bool {
        var tracks: [Track] = []
        for s in sources {
            guard let reader = try? PcmReader(url: DecodedAudio.wav(for: s.url)) else { continue }
            if reader.info.frameCount == 0 { reader.close(); continue }
            let fileRate = Int64(reader.info.sampleRate)
            let from = min(reader.info.frameCount, max(0, s.srcStartMs) * fileRate / 1000)
            let to = s.srcEndMs > 0 ? min(reader.info.frameCount, max(from, s.srcEndMs * fileRate / 1000)) : reader.info.frameCount
            if to <= from { reader.close(); continue }
            let start = Int64(s.offsetMs) * Int64(rate) / 1000
            let length = (to - from) * Int64(rate) / fileRate
            let cut = from > 0 || to < reader.info.frameCount
            let fade = (cut || s.edgeFadeMs > 0) ? s.edgeFadeMs * rate / 1000 : 0
            tracks.append(Track(
                reader: reader,
                volume: s.volume,
                pan: s.pan,
                start: start,
                end: start + length,
                bassDb: s.bassDb,
                trebleDb: s.trebleDb,
                reverbPercent: s.reverbPercent,
                srcOffset: from,
                fadeFrames: fade
            ))
        }

        if tracks.isEmpty { return false }
        defer {
            for t in tracks { t.reader.close() }
        }

        let reverb = reverbPercent > 0 ? Reverb(sampleRate: rate, amount: Float(reverbPercent) / 100.0) : nil
        let toneControl = ToneControl(rate: rate, bassDb: tone.bassDb, trebleDb: tone.trebleDb)
        let activeTone = toneControl.isActive ? toneControl : nil
        let master = Float(max(0, min(150, tone.masterPercent))) / 100.0
        let maxTrackFinish = tracks.map { $0.finish }.max() ?? 1
        let total = max(1, maxTrackFinish) + (reverb != nil ? Int64(rate * tailSeconds) : 0)

        do {
            let writer = try WavWriter(url: outURL, sampleRate: rate, channels: 2)
            var left = [Float](repeating: 0.0, count: block)
            var right = [Float](repeating: 0.0, count: block)
            var pcm = [Int16](repeating: 0, count: block * 2)

            var currentBlock: Int64 = 0
            while currentBlock < total {
                let n = Int(min(Int64(block), total - currentBlock))
                for i in 0..<n { left[i] = 0.0; right[i] = 0.0 }
                for t in tracks {
                    t.addTo(blockStart: currentBlock, count: n, left: &left, right: &right)
                }
                reverb?.process(left: &left, right: &right, count: n)
                activeTone?.process(left: &left, right: &right, count: n)
                for i in 0..<n {
                    pcm[2 * i] = toPcm(left[i] * master)
                    pcm[2 * i + 1] = toPcm(right[i] * master)
                }
                try writer.write(samples: Array(pcm[0..<n*2]))
                currentBlock += Int64(n)
                onProgress?(Float(currentBlock) / Float(total))
            }
            try writer.close()
            return true
        } catch {
            return false
        }
    }
}
