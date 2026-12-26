import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Draws sheet music, as the Android app does. `g` is the space between two staff lines.
struct ScorePen {
    let g: CGFloat
    let ink: Color
    let paper: Color

    private var thin: CGFloat { max(0.8, g * 0.085) }

    private func line(_ c: inout GraphicsContext, _ x1: CGFloat, _ y1: CGFloat, _ x2: CGFloat, _ y2: CGFloat, _ width: CGFloat, round: Bool = false) {
        var path = Path()
        path.move(to: CGPoint(x: x1, y: y1))
        path.addLine(to: CGPoint(x: x2, y: y2))
        c.stroke(path, with: .color(ink), style: StrokeStyle(lineWidth: width, lineCap: round ? .round : .butt))
    }

    private func dot(_ c: inout GraphicsContext, _ x: CGFloat, _ y: CGFloat, _ radius: CGFloat) {
        c.fill(Path(ellipseIn: CGRect(x: x - radius, y: y - radius, width: radius * 2, height: radius * 2)), with: .color(ink))
    }

    private func box(_ c: inout GraphicsContext, _ x: CGFloat, _ y: CGFloat, _ width: CGFloat, _ height: CGFloat) {
        c.fill(Path(CGRect(x: x, y: y, width: width, height: height)), with: .color(ink))
    }

    /// A curve through points given in staff spaces from (x, y): the start, then two control points and an end for each part.
    private func curve(_ x: CGFloat, _ y: CGFloat, from start: (CGFloat, CGFloat), _ parts: [((CGFloat, CGFloat), (CGFloat, CGFloat), (CGFloat, CGFloat))]) -> Path {
        func at(_ p: (CGFloat, CGFloat)) -> CGPoint { CGPoint(x: x + p.0 * g, y: y + p.1 * g) }
        var path = Path()
        path.move(to: at(start))
        for part in parts { path.addCurve(to: at(part.2), control1: at(part.0), control2: at(part.1)) }
        return path
    }

    private func stroke(_ c: inout GraphicsContext, _ path: Path, _ width: CGFloat) {
        c.stroke(path, with: .color(ink), style: StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round))
    }

    // MARK: - One line of music

    /// `mark` lights up a place: a bar, and the sixteenth in it.
    func draw(_ score: Score, _ sys: SystemLayout, in c: inout GraphicsContext, mark: (bar: Int, at: Int)?, markColor: Color) {
        let (left, right) = (CGFloat(sys.lineX), CGFloat(sys.endX))
        let (top, bottom) = (CGFloat(sys.trebleTop), CGFloat(sys.bassBottom))
        if let mark, mark.bar >= sys.firstBar, mark.bar < sys.firstBar + sys.barCount {
            let x = CGFloat(sys.xOf(local: mark.bar - sys.firstBar, at: mark.at))
            let area = CGRect(x: x - 0.9 * g, y: top - 0.5 * g, width: 1.8 * g, height: bottom - top + g)
            c.fill(Path(roundedRect: area, cornerRadius: 0.4 * g), with: .color(markColor))
        }
        for staff in Staff.allCases {
            for i in 0..<5 {
                let y = CGFloat(sys.staffBottom(staff)) - CGFloat(i) * g
                line(&c, left, y, right, y, thin)
            }
        }
        line(&c, left, top, left, bottom, thin * 1.6)
        brace(&c, CGFloat(sys.braceX) + 0.9 * g, top, bottom)
        trebleClef(&c, CGFloat(sys.clefX) + g, CGFloat(sys.yOf(staff: .treble, step: 32)))
        bassClef(&c, CGFloat(sys.clefX) + 0.2 * g, CGFloat(sys.yOf(staff: .bass, step: 24)))
        for (i, step) in Score.keySignatureSteps(fifths: score.fifths).enumerated() {
            let x = CGFloat(sys.keyX) + CGFloat(i) * CGFloat(sys.keyStep) + 0.4 * g
            accidental(&c, score.fifths > 0 ? 1 : -1, x, CGFloat(sys.yOf(staff: .treble, step: step)))
            accidental(&c, score.fifths > 0 ? 1 : -1, x, CGFloat(sys.yOf(staff: .bass, step: step - 14)))
        }
        if sys.showTime {
            for staff in Staff.allCases {
                for (number, up) in [(score.num, 3.0), (score.den, 1.0)] {
                    let text = c.resolve(Text("\(number)").font(.system(size: g * 2.7, weight: .bold, design: .serif)).foregroundColor(ink))
                    c.draw(text, at: CGPoint(x: CGFloat(sys.timeX) + g, y: CGFloat(sys.staffBottom(staff)) - CGFloat(up) * g), anchor: .center)
                }
            }
        }
        for local in 1...max(1, sys.barCount) {
            let x = CGFloat(sys.barLeft(local))
            if local == sys.barCount && sys.firstBar + sys.barCount >= score.bars.count {
                line(&c, x - 0.35 * g, top, x - 0.35 * g, bottom, thin)
                line(&c, x - 0.05 * g, top, x - 0.05 * g, bottom, g * 0.3)
            } else {
                line(&c, x, top, x, bottom, thin)
            }
        }
        for local in 0..<sys.barCount where score.bars.indices.contains(sys.firstBar + local) {
            for staff in Staff.allCases {
                draw(score.bars[sys.firstBar + local].of(staff), score, sys, local, staff, &c)
            }
        }
    }

    private struct Stem {
        let up: Bool
        let tip: CGFloat
    }

    private func draw(_ events: [ScoreEvent], _ score: Score, _ sys: SystemLayout, _ local: Int, _ staff: Staff, _ c: inout GraphicsContext) {
        var stems: [Int: Stem] = [:]
        for group in Self.beamGroups(events, span: score.beamSpan) {
            let steps = group.flatMap(\.notes).map(\.step)
            let up = ScoreLayout.stemUp(staff: staff, notes: group.flatMap(\.notes))
            let middle = CGFloat(sys.yOf(staff: staff, step: staff.middleStep))
            // The stems share one beam, so their tips are decided together.
            let tip = up
                ? min(middle, CGFloat(sys.yOf(staff: staff, step: steps.max() ?? 0)) - 3.4 * g)
                : max(middle, CGFloat(sys.yOf(staff: staff, step: steps.min() ?? 0)) + 3.4 * g)
            for event in group { stems[event.at] = Stem(up: up, tip: tip) }
            beams(&c, group, sys, local, up, tip)
        }
        for event in events {
            if event.isRest {
                rest(&c, event, sys, local, staff, barLen: score.barLen)
            } else {
                chord(&c, event, sys, local, staff, fifths: score.fifths, beam: stems[event.at])
            }
        }
    }

    /// Runs of two or more eighth or sixteenth notes in a row inside one beat share a beam.
    static func beamGroups(_ events: [ScoreEvent], span: Int) -> [[ScoreEvent]] {
        var groups: [[ScoreEvent]] = []
        var run: [ScoreEvent] = []
        for event in events {
            let fits = !event.isRest && event.len <= 3
            if let last = run.last, !fits || last.at / span != event.at / span {
                groups.append(run)
                run = []
            }
            if fits { run.append(event) }
        }
        groups.append(run)
        return groups.filter { $0.count >= 2 }
    }

    private static func isDotted(_ len: Int) -> Bool { [3, 6, 12, 24].contains(len) }

    // MARK: - Notes

    private func chord(_ c: inout GraphicsContext, _ e: ScoreEvent, _ sys: SystemLayout, _ local: Int, _ staff: Staff, fifths: Int, beam: Stem?) {
        let x = CGFloat(sys.xOf(local: local, at: e.at))
        let notes = e.notes.sorted { $0.step < $1.step }
        guard let lowest = notes.first, let highest = notes.last else { return }
        func y(_ step: Int) -> CGFloat { CGFloat(sys.yOf(staff: staff, step: step)) }
        let up = beam?.up ?? ScoreLayout.stemUp(staff: staff, notes: notes)
        let headW = 1.3 * g
        let whole = e.len >= 16

        // Of two neighbours, one goes to the other side of the stem.
        var previous: Int?
        var wasShifted = false
        var headX: [Int: CGFloat] = [:]
        for note in up ? notes : notes.reversed() {
            let isNeighbour = previous.map { abs(note.step - $0) == 1 } ?? false
            let isShifted = isNeighbour && !wasShifted
            let hx = x + (isShifted ? (up ? headW * 0.92 : -headW * 0.92) : 0)
            headX[note.step] = hx
            ledgerLines(&c, note.step, staff, hx, headW, y)
            head(&c, hx, y(note.step), open: e.len >= 8, whole: whole)
            if Self.isDotted(e.len) {
                let onLine = (note.step - staff.bottomStep) % 2 == 0
                dot(&c, hx + headW * 0.5 + 0.55 * g, onLine ? y(note.step) - 0.5 * g : y(note.step), 0.17 * g)
            }
            previous = note.step
            wasShifted = isShifted
        }
        var column: CGFloat = 0
        var lastStep: Int?
        for note in notes.reversed() {
            guard let alter = note.alter, alter != Score.keyAlter(letter: note.letter, fifths: fifths) else { continue }
            column = lastStep.map { abs($0 - note.step) < 6 } ?? false ? column + 1 : 0
            lastStep = note.step
            accidental(&c, alter, (headX[note.step] ?? x) - headW * 0.5 - 0.9 * g - column * 1.05 * g, y(note.step))
        }

        if whole { return }
        let stemW = max(0.8, g * 0.1)
        let stemX = up ? x + headW * 0.5 - stemW / 2 : x - headW * 0.5 + stemW / 2
        let middle = y(staff.middleStep)
        let tip = beam?.tip ?? (up ? min(y(highest.step) - 3.4 * g, middle) : max(y(lowest.step) + 3.4 * g, middle))
        line(&c, stemX, up ? y(lowest.step) : y(highest.step), stemX, tip, stemW)
        if beam == nil, e.len <= 3 { flags(&c, stemX, tip, up: up, count: e.len == 1 ? 2 : 1) }
    }

    func head(_ c: inout GraphicsContext, _ x: CGFloat, _ y: CGFloat, open: Bool, whole: Bool) {
        let w = (whole ? 1.55 : 1.3) * g
        let h = 0.98 * g
        let oval = Path(ellipseIn: CGRect(x: -w / 2, y: -h / 2, width: w, height: h))
        if whole {
            c.fill(oval.applying(CGAffineTransform(translationX: x, y: y)), with: .color(ink))
            let hole = Path(ellipseIn: CGRect(x: -0.34 * g, y: -0.2 * g, width: 0.68 * g, height: 0.4 * g))
            c.fill(hole.applying(CGAffineTransform(translationX: x, y: y).rotated(by: -55 * .pi / 180)), with: .color(paper))
            return
        }
        let leaning = oval.applying(CGAffineTransform(translationX: x, y: y).rotated(by: -22 * .pi / 180))
        if open {
            c.stroke(leaning, with: .color(ink), lineWidth: g * 0.26)
        } else {
            c.fill(leaning, with: .color(ink))
        }
    }

    private func ledgerLines(_ c: inout GraphicsContext, _ step: Int, _ staff: Staff, _ x: CGFloat, _ headW: CGFloat, _ y: (Int) -> CGFloat) {
        let below = Array(stride(from: staff.bottomStep - 2, through: step, by: -2))
        let above = Array(stride(from: staff.bottomStep + 10, through: step, by: 2))
        for l in below + above { line(&c, x - headW * 0.95, y(l), x + headW * 0.95, y(l), thin) }
    }

    func flags(_ c: inout GraphicsContext, _ x: CGFloat, _ tip: CGFloat, up: Bool, count: Int) {
        let d: CGFloat = up ? 1 : -1
        for i in 0..<count {
            var path = curve(x, tip + CGFloat(i) * 0.95 * g * d, from: (0, 0), [
                ((0.1, 0.8 * d), (1.3, 1.0 * d), (0.95, 2.3 * d)),
                ((1.35, 1.2 * d), (0.3, 1.1 * d), (0, 1.35 * d))
            ])
            path.closeSubpath()
            c.fill(path, with: .color(ink))
        }
    }

    func stem(_ c: inout GraphicsContext, _ x: CGFloat, _ y1: CGFloat, _ y2: CGFloat) { line(&c, x, y1, x, y2, max(1, g * 0.12)) }

    private func beams(_ c: inout GraphicsContext, _ group: [ScoreEvent], _ sys: SystemLayout, _ local: Int, _ up: Bool, _ tip: CGFloat) {
        let thick = 0.5 * g
        func stemX(_ e: ScoreEvent) -> CGFloat { CGFloat(sys.xOf(local: local, at: e.at)) + (up ? 0.65 * g : -0.65 * g) }
        guard let first = group.first, let last = group.last else { return }
        let top = up ? tip : tip - thick
        box(&c, stemX(first) - 0.05 * g, top, stemX(last) - stemX(first) + 0.1 * g, thick)
        // A second beam for sixteenths: across two in a row, or a short stub on one that stands alone.
        let second = up ? top + 0.8 * g : top - 0.8 * g
        for (i, e) in group.enumerated() where e.len == 1 {
            if i + 1 < group.count, group[i + 1].len == 1 {
                box(&c, stemX(e), second, stemX(group[i + 1]) - stemX(e), thick * 0.9)
            } else if i > 0, group[i - 1].len == 1 {
                continue
            } else {
                box(&c, i + 1 < group.count ? stemX(e) : stemX(e) - g * 0.9, second, g * 0.9, thick * 0.9)
            }
        }
    }

    private func rest(_ c: inout GraphicsContext, _ e: ScoreEvent, _ sys: SystemLayout, _ local: Int, _ staff: Staff, barLen: Int) {
        // A rest for the whole bar stands in the middle of it.
        let x = e.len == barLen
            ? CGFloat(sys.barLeft(local) + sys.barLeft(local + 1)) / 2
            : CGFloat(sys.xOf(local: local, at: e.at))
        let mid = CGFloat(sys.yOf(staff: staff, step: staff.middleStep))
        let w = max(0.8, g * 0.1) * 1.6
        if e.len >= 8 {
            let y = e.len >= 16 ? CGFloat(sys.yOf(staff: staff, step: staff.bottomStep + 6)) : mid - 0.5 * g
            box(&c, x - 0.8 * g, y, 1.6 * g, 0.5 * g)
        } else if e.len >= 4 {
            var path = Path()
            path.move(to: CGPoint(x: x - 0.25 * g, y: mid - 1.5 * g))
            path.addLine(to: CGPoint(x: x + 0.45 * g, y: mid - 0.55 * g))
            path.addLine(to: CGPoint(x: x - 0.25 * g, y: mid + 0.25 * g))
            path.addLine(to: CGPoint(x: x + 0.4 * g, y: mid + g))
            path.addCurve(
                to: CGPoint(x: x + 0.05 * g, y: mid + 1.7 * g),
                control1: CGPoint(x: x - 0.5 * g, y: mid + 0.8 * g),
                control2: CGPoint(x: x - 0.6 * g, y: mid + 1.8 * g)
            )
            stroke(&c, path, g * 0.34)
        } else {
            let count = e.len == 1 ? 2 : 1
            for i in 0..<count {
                let y = mid - 0.6 * g + CGFloat(i) * g
                dot(&c, x - 0.35 * g, y, 0.32 * g)
                line(&c, x - 0.25 * g, y + 0.2 * g, x + 0.2 * g, y, w, round: true)
            }
            line(&c, x + 0.2 * g, mid - 0.6 * g, x - 0.3 * g, mid + 0.4 * g + CGFloat(count - 1) * g, w, round: true)
        }
        if Self.isDotted(e.len) { dot(&c, x + (e.len >= 8 ? 1.2 : 1.0) * g, mid - 0.5 * g, 0.17 * g) }
    }

    // MARK: - Signs

    /// A sharp (1), flat (-1) or natural (0) sign.
    private func accidental(_ c: inout GraphicsContext, _ alter: Int, _ x: CGFloat, _ y: CGFloat) {
        let w = max(0.8, g * 0.1)
        switch alter {
        case 1:
            line(&c, x - 0.22 * g, y - 1.15 * g, x - 0.22 * g, y + 1.25 * g, w)
            line(&c, x + 0.22 * g, y - 1.25 * g, x + 0.22 * g, y + 1.15 * g, w)
            line(&c, x - 0.5 * g, y - 0.15 * g, x + 0.5 * g, y - 0.55 * g, g * 0.3)
            line(&c, x - 0.5 * g, y + 0.6 * g, x + 0.5 * g, y + 0.2 * g, g * 0.3)
        case -1:
            line(&c, x - 0.2 * g, y - 1.9 * g, x - 0.2 * g, y + 0.5 * g, w * 1.1)
            stroke(&c, curve(x, y, from: (-0.2, 0.5), [((0.9, 0), (0.9, -1), (-0.2, -0.5))]), g * 0.22)
        default:
            line(&c, x - 0.22 * g, y - 1.3 * g, x - 0.22 * g, y + 0.6 * g, w)
            line(&c, x + 0.22 * g, y - 0.6 * g, x + 0.22 * g, y + 1.3 * g, w)
            line(&c, x - 0.22 * g, y - 0.35 * g, x + 0.22 * g, y - 0.55 * g, g * 0.28)
            line(&c, x - 0.22 * g, y + 0.5 * g, x + 0.22 * g, y + 0.3 * g, g * 0.28)
        }
    }

    /// The G clef winds round the second line. `x` is the middle of the stem, `y` the G line.
    private func trebleClef(_ c: inout GraphicsContext, _ x: CGFloat, _ y: CGFloat) {
        stroke(&c, curve(x, y, from: (-0.65, 2.35), [
            ((-0.55, 3.2), (0.75, 3.3), (0.7, 2.2)),
            ((0.65, 1.2), (0.1, -0.3), (0.05, -2.0)),
            ((0.0, -3.4), (0.55, -4.8), (0.75, -4.5)),
            ((1.0, -4.0), (0.3, -2.6), (-0.4, -1.7)),
            ((-1.5, -0.4), (-1.3, 0.9), (-0.1, 1.1)),
            ((1.2, 1.2), (1.5, -0.2), (0.9, -0.8)),
            ((0.4, -1.3), (-0.5, -0.8), (-0.35, -0.1)),
            ((-0.25, 0.3), (0.3, 0.3), (0.45, -0.1))
        ]), g * 0.26)
        dot(&c, x - 0.65 * g, y + 2.35 * g, 0.3 * g)
    }

    private func bassClef(_ c: inout GraphicsContext, _ x: CGFloat, _ y: CGFloat) {
        dot(&c, x + 0.3 * g, y, 0.5 * g)
        stroke(&c, curve(x, y, from: (0.3, -0.45), [((1.5, -0.9), (2.3, -0.1), (2.0, 1.0)), ((1.7, 2.0), (0.9, 2.6), (0.0, 3.0))]), g * 0.34)
        dot(&c, x + 2.9 * g, y - 0.5 * g, 0.2 * g)
        dot(&c, x + 2.9 * g, y + 0.5 * g, 0.2 * g)
    }

    private func brace(_ c: inout GraphicsContext, _ x: CGFloat, _ top: CGFloat, _ bottom: CGFloat) {
        let mid = (top + bottom) / 2, half = (bottom - top) / 2, w = 0.9 * g
        func p(_ dx: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: x - w * dx, y: y) }
        var path = Path()
        path.move(to: p(0, top))
        path.addCurve(to: p(1.2, mid), control1: p(1.4, top + half * 0.15), control2: p(0.2, top + half * 0.7))
        path.addCurve(to: p(0, bottom), control1: p(0.2, bottom - half * 0.7), control2: p(1.4, bottom - half * 0.15))
        path.addCurve(to: p(1.9, mid), control1: p(0.7, bottom - half * 0.2), control2: p(0.6, mid + half * 0.5))
        path.addCurve(to: p(0, top), control1: p(0.6, mid - half * 0.5), control2: p(0.7, top + half * 0.2))
        path.closeSubpath()
        c.fill(path, with: .color(ink))
    }
}
