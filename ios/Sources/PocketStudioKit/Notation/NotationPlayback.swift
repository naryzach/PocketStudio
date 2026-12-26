import Foundation

/// Where a guitar tab is being played: the part, the bar in it, and the step in the bar.
public struct TabPosition: Equatable, Sendable {
    public let section: Int
    public let bar: Int
    public let step: Int

    public init(section: Int, bar: Int, step: Int) {
        self.section = section
        self.bar = bar
        self.step = step
    }
}

/// Turns written music into notes to play, as the Android app does. Tempo is in quarter notes a minute, whatever the time signature.
public enum NotationPlayback {
    public static let defaultBpm = 100

    private static func usable(_ bpm: Int) -> Double { Double(max(30, min(300, bpm > 0 ? bpm : defaultBpm))) }

    /// Seconds in one sixteenth note.
    public static func sixteenthSec(bpm: Int) -> Double { 15.0 / usable(bpm) }

    // MARK: - Piano score

    public static func events(_ score: Score, bpm: Int) -> [NoteEvent] {
        let unit = sixteenthSec(bpm: bpm)
        var out: [NoteEvent] = []
        for (index, bar) in score.bars.enumerated() {
            for staff in Staff.allCases {
                for event in bar.of(staff) {
                    let start = Double(index * score.barLen + event.at) * unit
                    for note in event.notes {
                        let midi = max(0, min(127, note.midi(fifths: score.fifths)))
                        out.append(NoteEvent(at: start, len: Double(event.len) * unit, midi: midi, vel: staff == .treble ? 0.8 : 0.72))
                    }
                }
            }
        }
        return out
    }

    public static func durationSec(_ score: Score, bpm: Int) -> Double {
        Double(score.bars.count * score.barLen) * sixteenthSec(bpm: bpm)
    }

    /// The bar, and the sixteenth in it, that is played `sec` into the score. Nil before the start or after the end.
    public static func position(_ score: Score, bpm: Int, sec: Double) -> (bar: Int, at: Int)? {
        guard sec >= 0, score.barLen > 0 else { return nil }
        let sixteenths = Int(sec / sixteenthSec(bpm: bpm))
        let bar = sixteenths / score.barLen
        return score.bars.indices.contains(bar) ? (bar, sixteenths % score.barLen) : nil
    }

    // MARK: - Guitar tab

    /// MIDI note of each open string, from the high e (row 0) down to the low E (row 5).
    public static let openStrings = [64, 59, 55, 50, 45, 40]

    /// A bar is four beats long, split into as many equal steps as the bar has columns.
    public static func events(_ doc: TabDoc, bpm: Int) -> [NoteEvent] {
        let barSec = 240.0 / usable(bpm)
        struct Cell {
            let string: Int
            let start: Double
            let text: String
        }
        var cells: [Cell] = []
        var strings: [Double: Int] = [:]
        var barStart = 0.0
        for bar in doc.sections.flatMap(\.bars) {
            for step in 0..<bar.steps {
                let start = barStart + barSec * Double(step) / Double(bar.steps)
                for string in 0..<TabBar.strings {
                    let text = bar.cell(string: string, step: step)
                    guard !text.isEmpty else { continue }
                    cells.append(Cell(string: string, start: start, text: text))
                    strings[start, default: 0] += 1
                }
            }
            barStart += barSec
        }

        var out: [NoteEvent] = []
        for (string, played) in Dictionary(grouping: cells, by: \.string) {
            for (i, cell) in played.enumerated() {
                let next = i + 1 < played.count ? played[i + 1].start : cell.start + 2.5
                let held = max(0.05, min(3.0, next - cell.start))
                // A strum: when several strings start together, the low ones go first by a few milliseconds.
                let start = cell.start + ((strings[cell.start] ?? 0) > 1 ? Double(5 - string) * 0.007 : 0)
                if cell.text == "x" {
                    out.append(NoteEvent(at: start, len: 0.06, midi: openStrings[string], vel: 0.7, timbre: .pluck, muted: true))
                } else if let fret = TabDoc.fretOf(cell.text) {
                    // Hammer-ons, pull-offs and slides arrive from the note before them, so they are played softer.
                    let legato = i > 0 && (played[i - 1].text.last.map { "hp/\\".contains($0) } ?? false)
                    out.append(NoteEvent(at: start, len: held, midi: openStrings[string] + fret, vel: legato ? 0.5 : 0.85, timbre: .pluck))
                }
            }
        }
        return out.sorted { $0.at < $1.at }
    }

    public static func durationSec(_ doc: TabDoc, bpm: Int) -> Double {
        Double(doc.sections.reduce(0) { $0 + $1.bars.count }) * 240.0 / usable(bpm)
    }

    /// The part, bar and step that is played `sec` into the tab. Nil before the start or after the end.
    public static func position(_ doc: TabDoc, bpm: Int, sec: Double) -> TabPosition? {
        guard sec >= 0 else { return nil }
        let barSec = 240.0 / usable(bpm)
        var index = Int(sec / barSec)
        let within = sec / barSec - Double(index)
        for (s, section) in doc.sections.enumerated() {
            if index < section.bars.count {
                let steps = section.bars[index].steps
                return TabPosition(section: s, bar: index, step: max(0, min(steps - 1, Int(within * Double(steps)))))
            }
            index -= section.bars.count
        }
        return nil
    }
}
