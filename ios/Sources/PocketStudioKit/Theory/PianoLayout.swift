import CoreGraphics

/// Where the keys of a piano are, drawn and touched alike.
public struct PianoLayout: Equatable, Sendable {
    public struct Key: Equatable, Identifiable, Sendable {
        public let midi: Int
        public let isBlack: Bool
        public let frame: CGRect
        public var id: Int { midi }
    }

    /// The black ones come last, because they lie on top.
    public let keys: [Key]

    private static let gap: CGFloat = 2

    /// `lowest` has to be a white key, such as a C.
    public init(from lowest: Int, whiteKeys: Int, size: CGSize) {
        guard whiteKeys > 0, size.width > 0, size.height > 0 else {
            keys = []
            return
        }
        let step = (size.width + Self.gap) / CGFloat(whiteKeys)
        let width = max(1, step - Self.gap)
        var white: [Key] = []
        var black: [Key] = []
        var midi = lowest
        while midi <= 127, white.count < whiteKeys || Self.isBlack(midi) {
            if Self.isBlack(midi) {
                // Half over the white key before it. The last white key has none, it would stick out.
                if white.count < whiteKeys {
                    let blackWidth = width * 0.64
                    let middle = CGFloat(white.count) * step - Self.gap / 2
                    black.append(Key(midi: midi, isBlack: true, frame: CGRect(x: middle - blackWidth / 2, y: 0, width: blackWidth, height: size.height * 0.6)))
                }
            } else {
                white.append(Key(midi: midi, isBlack: false, frame: CGRect(x: CGFloat(white.count) * step, y: 0, width: width, height: size.height)))
            }
            midi += 1
        }
        keys = white + black
    }

    public static func isBlack(_ midi: Int) -> Bool {
        [1, 3, 6, 8, 10].contains(((midi % 12) + 12) % 12)
    }

    public func key(at point: CGPoint) -> Int? {
        if let black = keys.last(where: { $0.isBlack && $0.frame.contains(point) }) { return black.midi }
        // The gap between two white keys belongs to the one before it.
        return keys.first { !$0.isBlack && point.x >= $0.frame.minX && point.x < $0.frame.maxX + Self.gap && point.y >= 0 && point.y <= $0.frame.maxY }?.midi
    }
}
