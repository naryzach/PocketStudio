import Foundation

/// Plain in-place radix-2 FFT. `re` and `im` must have equal power-of-two length.
public enum Fft {
    public static func transform(re: inout [Double], im: inout [Double]) {
        let n = re.count
        precondition(n > 0 && (n & (n - 1)) == 0 && im.count == n, "length must be a power of two")
        var j = 0
        for i in 1..<n {
            var bit = n >> 1
            while (j & bit) != 0 {
                j ^= bit
                bit >>= 1
            }
            j ^= bit
            if i < j {
                re.swapAt(i, j)
                im.swapAt(i, j)
            }
        }
        var len = 2
        while len <= n {
            let angle = -2.0 * Double.pi / Double(len)
            let wr = cos(angle)
            let wi = sin(angle)
            var i = 0
            while i < n {
                var cr = 1.0
                var ci = 0.0
                let half = len >> 1
                for k in 0..<half {
                    let a = i + k
                    let b = a + half
                    let xr = re[b] * cr - im[b] * ci
                    let xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                    let nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len <<= 1
        }
    }
}

/// Computes normalized 12-bin pitch-class strengths (C=0...B=11) from audio samples.
public final class ChromaAnalyzer {
    private static let lowHz = 65.0
    private static let highHz = 3000.0
    private static let peakFloor = 0.05
    private static let bassHz = 330.0
    private static let bassFloor = 0.3
    private static let harmonics = 12
    private static let undertoneRatio = 0.35
    private static let overtoneWeight = 0.2
    private static let weightPower = 0.7
    private static let eps = 1e-12
    private static let ln2 = log(2.0)

    private let rate: Int
    private let size: Int
    private let window: [Double]
    private var re: [Double]
    private var im: [Double]

    public private(set) var bass: Int = -1
    public private(set) var level: Float = 0.0

    public init(rate: Int, size: Int = 16384) {
        self.rate = rate
        self.size = size
        self.window = (0..<size).map { 0.5 - 0.5 * cos(2.0 * Double.pi * Double($0) / Double(size - 1)) }
        self.re = [Double](repeating: 0.0, count: size)
        self.im = [Double](repeating: 0.0, count: size)
    }

    public func analyze(samples: [Float], minLevel: Float = 0.005) -> [Double] {
        let take = min(size, samples.count)
        let from = samples.count - take
        var sum = 0.0
        for i in 0..<size {
            let v = i < take ? Double(samples[from + i]) : 0.0
            re[i] = v * window[i]
            im[i] = 0.0
            sum += v * v
        }
        level = Float(sqrt(sum / Double(max(1, take))))
        bass = -1
        var out = [Double](repeating: 0.0, count: 12)
        if level < minLevel { return out }

        Fft.transform(re: &re, im: &im)

        let half = size / 2
        var mag = [Double](repeating: 0.0, count: half + 1)
        for i in 0...half {
            mag[i] = sqrt(re[i] * re[i] + im[i] * im[i])
        }
        let kMin = max(2, Int(Self.lowHz * Double(size) / Double(rate)))
        let kMax = min(half - 2, Int(Self.highHz * Double(size) / Double(rate)))
        if kMax < kMin { return out }

        var top = 0.0
        for k in kMin...kMax { top = max(top, mag[k]) }
        if top <= 0.0 { return out }
        let threshold = top * Self.peakFloor

        struct Peak {
            let freq: Double
            let strength: Double
            let midi: Double
        }

        var peaks: [Peak] = []
        for k in kMin...kMax {
            let m = mag[k]
            if m < threshold || m < mag[k - 1] || m < mag[k + 1] || m == mag[k - 1] { continue }
            let a = log(mag[k - 1] + Self.eps)
            let b = log(m + Self.eps)
            let c = log(mag[k + 1] + Self.eps)
            let denom = a - 2.0 * b + c
            let delta = denom == 0.0 ? 0.0 : max(-0.5, min(0.5, 0.5 * (a - c) / denom))
            let freq = (Double(k) + delta) * Double(rate) / Double(size)
            peaks.append(Peak(freq: freq, strength: m / top, midi: 69.0 + 12.0 * log(freq / 440.0) / Self.ln2))
        }

        var bassFreq = Double.greatestFiniteMagnitude
        var bassPc = -1
        for peak in peaks {
            let nearest = Int(round(peak.midi))
            let off = abs(peak.midi - Double(nearest))
            if off > 0.4 { continue }
            var weight = 1.0
            for k in 2...Self.harmonics {
                let fundamental = peak.freq / Double(k)
                if fundamental < Self.lowHz { break }
                let under = peaks.contains { q in
                    q.freq < peak.freq &&
                    abs(12.0 * log(q.freq / fundamental) / Self.ln2) < 0.35 &&
                    q.strength >= peak.strength * Self.undertoneRatio
                }
                if under {
                    weight = Self.overtoneWeight
                    break
                }
            }
            let pc = ((nearest % 12) + 12) % 12
            let closeness = 1.0 - pow(off / 0.5, 2.0)
            out[pc] += pow(peak.strength, Self.weightPower) * closeness * weight / (1.0 + pow(peak.freq / 1500.0, 2.0))
            if peak.freq < Self.bassHz && peak.strength >= Self.bassFloor && weight == 1.0 && peak.freq < bassFreq {
                bassFreq = peak.freq
                bassPc = pc
            }
        }
        bass = bassPc
        if let strongest = out.max(), strongest > 0.0 {
            for i in 0..<12 { out[i] /= strongest }
        }
        return out
    }
}

public enum ChordMatcher {
    public struct Candidate: Equatable, Sendable {
        public let name: String
        public let root: Int
        public let symbol: String
        public let score: Double

        public init(name: String, root: Int, symbol: String, score: Double) {
            self.name = name
            self.root = root
            self.symbol = symbol
            self.score = score
        }
    }

    private struct Template {
        let root: Int
        let symbol: String
        let vector: [Double]
        let notes: Int
        let rank: Int
    }

    private static let flatRoots: Set<Int> = [3, 8, 10]
    private static let extended: Set<String> = ["add9", "9", "m9", "maj9"]

    private static let templates: [Template] = {
        var list: [Template] = []
        for root in 0..<12 {
            for (rank, q) in ChordTheory.qualities.enumerated() {
                var v = [Double](repeating: 0.0, count: 12)
                for interval in q.intervals {
                    let mod = ((interval % 12) + 12) % 12
                    let weight: Double
                    switch mod {
                    case 0: weight = 1.0
                    case 3, 4, 5, 2: weight = (q.intervals.count <= 3 || mod != 2) ? 0.85 : 0.5
                    case 6, 7, 8: weight = 0.8
                    case 9, 10, 11: weight = 0.7
                    default: weight = 0.6
                    }
                    let pc = ((root + interval) % 12 + 12) % 12
                    v[pc] = max(v[pc], weight)
                }
                list.append(Template(root: root, symbol: q.symbol, vector: v, notes: q.intervals.count, rank: rank))
            }
        }
        return list
    }()

    public static func rank(chroma: [Double], bass: Int = -1, limit: Int = 3) -> [Candidate] {
        guard chroma.count >= 12 else { return [] }
        let norm = sqrt(chroma.prefix(12).reduce(0.0) { $0 + $1 * $1 })
        if norm == 0.0 { return [] }
        let scored = templates.map { t -> Candidate in
            var dot = 0.0
            var tn = 0.0
            for i in 0..<12 {
                dot += chroma[i] * t.vector[i]
                tn += t.vector[i] * t.vector[i]
            }
            var score = dot / (norm * sqrt(tn))
            let extPenalty = extended.contains(t.symbol) ? 0.06 : 0.02 * Double(max(0, t.notes - 3))
            score -= extPenalty + 0.002 * Double(t.rank)
            if bass >= 0 && bass < 12 {
                if t.root == bass {
                    score += 0.04
                } else if t.vector[bass] <= 0.0 {
                    score -= 0.03
                }
            }
            let name = Spelling.name(t.root, flats: flatRoots.contains(t.root)) + t.symbol
            return Candidate(name: name, root: t.root, symbol: t.symbol, score: score)
        }
        return Array(scored.sorted { $0.score > $1.score }.prefix(limit))
    }
}

public enum ChordNotes {
    public static func of(_ name: String) -> [String] {
        return ChordTheory.notes(name)
    }
}
