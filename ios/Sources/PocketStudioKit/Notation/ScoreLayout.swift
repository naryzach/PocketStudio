import Foundation

public struct ScoreHit: Equatable, Sendable {
    public let bar: Int
    public let staff: Staff
    public let at: Int
    public let step: Int

    public init(bar: Int, staff: Staff, at: Int, step: Int) {
        self.bar = bar
        self.staff = staff
        self.at = at
        self.step = step
    }
}

public final class SystemLayout {
    public let firstBar: Int
    public let barCount: Int
    public let width: Float
    public let g: Float
    public let fifths: Int
    public let showTime: Bool
    public let barLen: Int

    public let trebleTop: Float
    public let trebleBottom: Float
    public let bassTop: Float
    public let bassBottom: Float
    public let height: Float

    public let braceX: Float
    public let lineX: Float
    public let clefX: Float
    public let keyX: Float
    public let keyStep: Float
    public let timeX: Float
    public let barsLeft: Float
    private let rightMargin: Float
    public let barWidth: Float
    public let barPadLeft: Float
    public let barPadRight: Float

    public init(
        firstBar: Int,
        barCount: Int,
        width: Float,
        g: Float,
        fifths: Int,
        showTime: Bool,
        barLen: Int
    ) {
        self.firstBar = firstBar
        self.barCount = barCount
        self.width = width
        self.g = g
        self.fifths = fifths
        self.showTime = showTime
        self.barLen = barLen

        self.trebleTop = 3.5 * g
        self.trebleBottom = trebleTop + 4.0 * g
        self.bassTop = trebleBottom + 5.5 * g
        self.bassBottom = bassTop + 4.0 * g
        self.height = bassBottom + 3.5 * g

        self.braceX = 0.4 * g
        self.lineX = 1.7 * g
        self.clefX = 2.0 * g
        self.keyX = clefX + 3.6 * g
        self.keyStep = 1.15 * g
        self.timeX = keyX + Float(abs(fifths)) * keyStep + (fifths != 0 ? 0.5 * g : 0.0)
        self.barsLeft = timeX + (showTime ? 2.8 * g : 0.4 * g)
        self.rightMargin = 0.6 * g
        self.barWidth = (width - barsLeft - rightMargin) / Float(barCount)
        self.barPadLeft = 1.3 * g
        self.barPadRight = 1.0 * g
    }

    private var usable: Float {
        return barWidth - barPadLeft - barPadRight
    }

    public func barLeft(_ local: Int) -> Float {
        return barsLeft + Float(local) * barWidth
    }

    public var endX: Float {
        return barLeft(barCount)
    }

    public func xOf(local: Int, at: Int) -> Float {
        return barLeft(local) + barPadLeft + (Float(at) / Float(barLen)) * usable
    }

    public func staffBottom(_ staff: Staff) -> Float {
        return staff == .treble ? trebleBottom : bassBottom
    }

    public func staffTop(_ staff: Staff) -> Float {
        return staffBottom(staff) - 4.0 * g
    }

    public func yOf(staff: Staff, step: Int) -> Float {
        return staffBottom(staff) - Float(step - staff.bottomStep) * g / 2.0
    }

    public func hit(x: Float, y: Float, grid: Int) -> ScoreHit? {
        if x < barsLeft - 0.2 * g || x > endX + 0.5 * g { return nil }
        let local = max(0, min(barCount - 1, Int((x - barsLeft) / barWidth)))
        let rel = (x - barLeft(local) - barPadLeft) / usable * Float(barLen)
        let g2 = max(1, grid)
        let at = max(0, min((barLen - 1) / g2 * g2, Int(round(rel / Float(g2))) * g2))
        let staff: Staff = y < (trebleBottom + bassTop) / 2.0 ? .treble : .bass
        let step = staff.bottomStep + Int(round((staffBottom(staff) - y) / (g / 2.0)))
        let clampedStep = max(staff.bottomStep - 12, min(staff.bottomStep + 20, step))
        return ScoreHit(bar: firstBar + local, staff: staff, at: at, step: clampedStep)
    }
}

public enum ScoreLayout {
    public static func systems(score: Score, barsPerLine: Int, width: Float, g: Float) -> [SystemLayout] {
        let per = max(1, barsPerLine)
        let totalBars = score.bars.count
        let systemCount = (totalBars + per - 1) / per
        return (0..<systemCount).map { i in
            let first = i * per
            let count = min(per, totalBars - first)
            return SystemLayout(
                firstBar: first,
                barCount: count,
                width: width,
                g: g,
                fifths: score.fifths,
                showTime: i == 0,
                barLen: score.barLen
            )
        }
    }

    public static func stemUp(staff: Staff, notes: [ScoreNote]) -> Bool {
        guard let far = notes.max(by: { abs($0.step - staff.middleStep) < abs($1.step - staff.middleStep) }) else {
            return true
        }
        return far.step < staff.middleStep
    }
}
