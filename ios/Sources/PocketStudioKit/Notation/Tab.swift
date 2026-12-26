import Foundation

public struct TabBar: Codable, Equatable, Sendable {
    public static let strings = 6
    public static let defaultSteps = 8
    public static let stepChoices = [4, 6, 8, 12, 16]

    public var steps: Int
    public var cells: [String]

    public init(steps: Int = defaultSteps, cells: [String]? = nil) {
        self.steps = steps
        self.cells = cells ?? [String](repeating: "", count: Self.strings * steps)
    }

    public func cell(string: Int, step: Int) -> String {
        let idx = string * steps + step
        guard idx >= 0 && idx < cells.count else { return "" }
        return cells[idx]
    }

    public var isEmpty: Bool {
        return cells.allSatisfy { $0.isEmpty }
    }
}

public struct TabSection: Codable, Equatable, Sendable {
    public var name: String
    public var bars: [TabBar]

    public init(name: String, bars: [TabBar]) {
        self.name = name
        self.bars = bars
    }
}

public struct TabDoc: Codable, Equatable, Sendable {
    public static let stringNames = ["e", "B", "G", "D", "A", "E"]

    public var sections: [TabSection]

    public init(sections: [TabSection]) {
        self.sections = sections
    }

    public var isEmpty: Bool {
        return sections.allSatisfy { s in s.bars.allSatisfy { $0.isEmpty } }
    }

    public func setCell(section: Int, bar: Int, string: Int, step: Int, text: String) -> TabDoc {
        return updateBar(section: section, bar: bar) { b in
            guard string >= 0 && string < TabBar.strings && step >= 0 && step < b.steps else { return b }
            var mutableCells = b.cells
            let idx = string * b.steps + step
            if idx < mutableCells.count {
                mutableCells[idx] = text
            }
            return TabBar(steps: b.steps, cells: mutableCells)
        }
    }

    public func addBar(section: Int, after: Int) -> TabDoc {
        return updateBars(section: section) { bars in
            let steps = (after >= 0 && after < bars.count) ? bars[after].steps : TabBar.defaultSteps
            var mutableBars = bars
            let insertIdx = max(0, min(mutableBars.count, after + 1))
            mutableBars.insert(TabBar(steps: steps), at: insertIdx)
            return mutableBars
        }
    }

    public func duplicateBar(section: Int, bar: Int) -> TabDoc {
        return updateBars(section: section) { bars in
            guard bar >= 0 && bar < bars.count else { return bars }
            var mutableBars = bars
            mutableBars.insert(bars[bar], at: bar + 1)
            return mutableBars
        }
    }

    public func deleteBar(section: Int, bar: Int) -> TabDoc {
        return updateBars(section: section) { bars in
            if bars.count <= 1 {
                return [TabBar()]
            }
            var mutableBars = bars
            if bar >= 0 && bar < mutableBars.count {
                mutableBars.remove(at: bar)
            }
            return mutableBars
        }
    }

    public func setSteps(section: Int, bar: Int, steps: Int) -> TabDoc {
        return updateBar(section: section, bar: bar) { b in
            if steps == b.steps { return b }
            var newCells = [String](repeating: "", count: TabBar.strings * steps)
            for i in 0..<newCells.count {
                let s = i / steps
                let col = i % steps
                if col < b.steps {
                    newCells[i] = b.cell(string: s, step: col)
                }
            }
            return TabBar(steps: steps, cells: newCells)
        }
    }

    public func addSection(name: String) -> TabDoc {
        let sectionName = name.trimmingCharacters(in: .whitespaces).isEmpty ? "Part \(sections.count + 1)" : name
        var updated = self
        updated.sections.append(TabSection(name: sectionName, bars: [TabBar()]))
        return updated
    }

    public func renameSection(section: Int, name: String) -> TabDoc {
        guard section >= 0 && section < sections.count else { return self }
        var updated = self
        let fallback = sections[section].name
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        updated.sections[section].name = trimmed.isEmpty ? fallback : trimmed
        return updated
    }

    public func deleteSection(section: Int) -> TabDoc {
        if sections.count <= 1 {
            return TabDoc(sections: [TabSection(name: sections.first?.name ?? "Riff", bars: [TabBar()])])
        }
        var updated = self
        if section >= 0 && section < updated.sections.count {
            updated.sections.remove(at: section)
        }
        return updated
    }

    private func updateBars(section: Int, _ f: ([TabBar]) -> [TabBar]) -> TabDoc {
        guard section >= 0 && section < sections.count else { return self }
        var updated = self
        updated.sections[section].bars = f(sections[section].bars)
        return updated
    }

    private func updateBar(section: Int, bar: Int, _ f: (TabBar) -> TabBar) -> TabDoc {
        return updateBars(section: section) { bars in
            bars.enumerated().map { i, b in
                i == bar ? f(b) : b
            }
        }
    }

    public func toAscii(barsPerLine: Int = 4) -> String {
        var sb = ""
        for section in sections {
            if section.bars.allSatisfy({ $0.isEmpty }) && sections.count > 1 {
                continue
            }
            sb += "[\(section.name)]\n"
            let strideCount = max(1, barsPerLine)
            for chunkStart in stride(from: 0, to: section.bars.count, by: strideCount) {
                let chunkEnd = min(section.bars.count, chunkStart + strideCount)
                let chunk = Array(section.bars[chunkStart..<chunkEnd])

                for string in 0..<TabBar.strings {
                    sb += Self.stringNames[string] + "|"
                    for bar in chunk {
                        for step in 0..<bar.steps {
                            let w = columnWidth(bar: bar, step: step)
                            sb += renderCell(bar: bar, string: string, step: step, width: w)
                        }
                        sb += "|"
                    }
                    sb += "\n"
                }
                sb += "\n"
            }
        }
        return sb.trimmingCharacters(in: .newlines) + "\n"
    }

    public static func isValidCell(_ text: String) -> Bool {
        if text.isEmpty { return true }
        let pattern = #"^(x|\d{1,2}[hp/\\b~]?)$"#
        return text.range(of: pattern, options: .regularExpression) != nil
    }

    public static func fretOf(_ cell: String) -> Int? {
        let digits = cell.prefix(while: { $0.isNumber })
        return Int(digits)
    }

    private func columnWidth(bar: TabBar, step: Int) -> Int {
        var maxDigits = 1
        for s in 0..<TabBar.strings {
            let c = bar.cell(string: s, step: step)
            let digits = c == "x" ? 1 : c.filter({ $0.isNumber }).count
            if digits > maxDigits { maxDigits = digits }
        }
        return max(2, maxDigits + 1)
    }

    private func renderCell(bar: TabBar, string: Int, step: Int, width: Int) -> String {
        let c = bar.cell(string: string, step: step)
        let padCount = max(0, width - c.count)
        return c + String(repeating: "-", count: padCount)
    }

    public static func blank() -> TabDoc {
        return TabDoc(sections: [TabSection(name: "Riff", bars: [TabBar()])])
    }
}

public enum TabCodec {
    public static func encode(_ doc: TabDoc) -> String {
        guard let data = try? JSONEncoder().encode(doc) else { return "" }
        return String(decoding: data, as: UTF8.self)
    }

    /// Nil for empty or damaged text. Bars are repaired so that every one has exactly 6 x steps cells.
    public static func decode(_ text: String) -> TabDoc? {
        guard let raw = try? JSONDecoder().decode(TabDoc.self, from: Data(text.utf8)), !raw.sections.isEmpty else { return nil }
        return TabDoc(sections: raw.sections.map { section in
            let bars = section.bars.isEmpty ? [TabBar()] : section.bars
            return TabSection(name: section.name, bars: bars.map { bar in
                let steps = max(1, min(32, bar.steps))
                return TabBar(steps: steps, cells: (0..<(TabBar.strings * steps)).map { i in
                    i < bar.cells.count && TabDoc.isValidCell(bar.cells[i]) ? bar.cells[i] : ""
                })
            })
        })
    }
}

public enum TabInput {
    public static let techniques = "hp/\\b~"

    public static func press(current: String, key: String, continuing: Bool) -> String {
        if key.count == 1, let firstKey = key.first, firstKey.isNumber {
            if continuing, current.count == 1, let firstCurr = current.first, firstCurr.isNumber {
                if let combined = Int(current + key), combined <= 24 {
                    return current + key
                }
            }
            return key
        }
        if key == "x" { return "x" }
        if key.count == 1, let firstKey = key.first, techniques.contains(firstKey) {
            if let _ = TabDoc.fretOf(current) {
                let digits = current.prefix(while: { $0.isNumber })
                return String(digits) + key
            }
            return current
        }
        return current
    }
}
