import Foundation

/// Brings samples to another rate, piece by piece. A recording keeps its rate when another microphone is plugged in.
public final class LinearResampler {
    public let from: Int
    public let to: Int
    private let step: Double
    private var position = 0.0
    private var last: Float = 0
    private var isFirst = true

    public init(from: Int, to: Int) {
        self.from = max(1, from)
        self.to = max(1, to)
        step = Double(self.from) / Double(self.to)
    }

    public func process(_ samples: [Float]) -> [Float] {
        guard !samples.isEmpty else { return [] }
        guard from != to else { return samples }
        if isFirst {
            last = samples[0]
            isFirst = false
        }
        // Position 0 is the last sample of the piece before, and 1 the first one of this piece.
        var out: [Float] = []
        out.reserveCapacity(Int(Double(samples.count) / step) + 2)
        while position < Double(samples.count) {
            let index = Int(position)
            let part = Float(position - Double(index))
            let a = index == 0 ? last : samples[index - 1]
            let b = samples[index]
            out.append(a + (b - a) * part)
            position += step
        }
        position -= Double(samples.count)
        last = samples[samples.count - 1]
        return out
    }
}
