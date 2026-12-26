import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Sheet music for piano: choose how long the next note is, and tap where it goes. The same spot again with the same length makes a chord.
struct ScoreEditorView: View {
    @Environment(\.studioPalette) private var palette
    let score: Score
    let place: TabPosition?
    let onChange: (Score) -> Void

    /// The length of the next note in sixteenths, without a dot.
    @State private var base = 4
    @State private var isDotted = false
    @State private var isErasing = false
    /// 1 is sharp, -1 flat and 0 natural. Nil leaves it to the key.
    @State private var alter: Int? = nil
    /// Nil fits as many as the screen has room for.
    @State private var barsPerLine: Int? = nil
    @State private var mark: (bar: Int, at: Int)? = nil
    @State private var undone: [Score] = []
    @State private var done: [Score] = []
    @State private var showsSettings = false

    private var length: Int { isDotted && base >= 2 ? base * 3 / 2 : base }

    var body: some View {
        VStack(spacing: 6) {
            tools
            GeometryReader { space in
                let perLine = barsPerLine ?? max(1, min(4, Int(space.size.width / 170)))
                let g: CGFloat = perLine == 1 ? 12 : 10
                let lines = ScoreLayout.systems(score: score, barsPerLine: perLine, width: Float(max(200, space.size.width - 16)), g: Float(g))
                ScrollViewReader { pages in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 0) {
                            ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
                                staff(line, g).id(index)
                            }
                            Text("Tap the top staff for your right hand and the bottom one for your left. Tap the same spot again to build a chord."
                                + (base == 1 && perLine > 1 ? " For sixteenths, choose 1 bar per line in the settings." : ""))
                                .font(.caption)
                                .foregroundColor(palette.onSurfaceVariant)
                                .padding(8)
                        }
                        .padding(.horizontal, 8)
                    }
                    .onChange(of: place?.bar) { bar in
                        if let bar { withAnimation { pages.scrollTo(bar / perLine) } }
                    }
                }
            }
        }
        .sheet(isPresented: $showsSettings) {
            ScoreSettings(score: score, barsPerLine: $barsPerLine, onChange: change)
                .environment(\.studioPalette, palette)
        }
    }

    private func staff(_ line: SystemLayout, _ g: CGFloat) -> some View {
        let last = line.firstBar + line.barCount
        return Canvas { context, _ in
            let lit = place.map { (bar: $0.bar, at: $0.step) } ?? mark
            let color = place == nil ? palette.primary.opacity(0.16) : palette.tertiary.opacity(0.3)
            ScorePen(g: g, ink: palette.onSurface, paper: palette.background).draw(score, line, in: &context, mark: lit, markColor: color)
        }
        .frame(width: CGFloat(line.width), height: CGFloat(line.height))
        .contentShape(Rectangle())
        .onTapGesture(coordinateSpace: .local) { point in
            guard let hit = line.hit(x: Float(point.x), y: Float(point.y), grid: isErasing ? 1 : min(base, 4)) else { return }
            mark = (hit.bar, hit.at)
            change(isErasing
                ? score.erase(bar: hit.bar, staff: hit.staff, at: hit.at)
                : score.place(bar: hit.bar, staff: hit.staff, at: hit.at, len: length, note: ScoreNote(step: hit.step, alter: alter)))
        }
        .accessibilityElement()
        .accessibilityLabel(line.barCount == 1 ? "Bar \(last)" : "Bars \(line.firstBar + 1) to \(last)")
        .accessibilityValue(spoken(line))
    }

    private func spoken(_ line: SystemLayout) -> String {
        let count = score.bars[line.firstBar..<min(score.bars.count, line.firstBar + line.barCount)]
            .flatMap { $0.treble + $0.bass }.reduce(0) { $0 + $1.notes.count }
        return count == 0 ? "Empty" : "\(count) \(count == 1 ? "note" : "notes")"
    }

    private func change(_ new: Score) {
        guard new != score else { return }
        done.append(score)
        if done.count > 60 { done.removeFirst() }
        undone = []
        onChange(new)
    }

    // MARK: - Tools

    private var tools: some View {
        VStack(spacing: 6) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach([16, 8, 4, 2, 1], id: \.self) { lengthButton($0) }
                    StudioChip("Dotted", selected: isDotted) { isDotted.toggle() }
                    StudioChip("Erase", selected: isErasing) { isErasing.toggle() }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 1)
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    accidental("♯", "Sharp", 1)
                    accidental("♭", "Flat", -1)
                    accidental("♮", "Natural", 0)
                    arrow("arrow.uturn.backward", "Undo", isOn: !done.isEmpty) {
                        guard let last = done.popLast() else { return }
                        undone.append(score)
                        onChange(last)
                    }
                    arrow("arrow.uturn.forward", "Redo", isOn: !undone.isEmpty) {
                        guard let next = undone.popLast() else { return }
                        done.append(score)
                        onChange(next)
                    }
                    StudioChip("\(score.num)/\(score.den) · \(Self.shortKey(score.fifths))", trailingIcon: "chevron.down") { showsSettings = true }
                        .accessibilityLabel("Time, key and bars")
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 1)
            }
        }
    }

    private func accidental(_ sign: String, _ name: String, _ value: Int) -> some View {
        StudioChip(sign, selected: alter == value) { alter = alter == value ? nil : value }
            .accessibilityLabel(name)
    }

    static func shortKey(_ fifths: Int) -> String {
        Score.keyName(fifths: fifths).replacingOccurrences(of: " major", with: "")
    }

    private func arrow(_ image: String, _ name: String, isOn: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: image).frame(width: 40, height: 34).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundColor(isOn ? palette.primary : palette.onSurfaceVariant.opacity(0.5))
        .disabled(!isOn)
        .accessibilityLabel(name)
    }

    private func lengthButton(_ value: Int) -> some View {
        let isSelected = base == value && !isErasing
        let ink = isSelected ? palette.onPrimaryContainer : palette.onSurface
        let paper = isSelected ? palette.primaryContainer : palette.surfaceContainerHigh
        return Button {
            base = value
            isErasing = false
        } label: {
            Canvas { context, size in
                let g = size.height / 6.2
                let x = size.width * 0.42, y = size.height * 0.84
                let pen = ScorePen(g: g, ink: ink, paper: paper)
                if value == 16 {
                    ScorePen(g: g * 1.15, ink: ink, paper: paper).head(&context, size.width / 2, y - g * 1.8, open: true, whole: true)
                } else {
                    pen.head(&context, x, y, open: value == 8, whole: false)
                    pen.stem(&context, x + g * 0.6, y - g * 0.1, y - 4.2 * g)
                    if value <= 2 { pen.flags(&context, x + g * 0.6, y - 4.2 * g, up: true, count: value == 1 ? 2 : 1) }
                }
            }
            .padding(5)
            .frame(width: 42, height: 38)
            .background(paper)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous)
                    .stroke(isSelected ? palette.primary : palette.outlineVariant, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel([16: "Whole note", 8: "Half note", 4: "Quarter note", 2: "Eighth note", 1: "Sixteenth note"][value] ?? "Note")
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

private struct ScoreSettings: View {
    @Environment(\.dismiss) private var dismiss
    let score: Score
    @Binding var barsPerLine: Int?
    let onChange: (Score) -> Void

    private static let times = [(2, 4), (3, 4), (4, 4), (5, 4), (6, 4), (2, 2), (3, 8), (6, 8), (9, 8), (12, 8)]

    var body: some View {
        NavigationStack {
            Form {
                Section("Time signature") {
                    FlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                        ForEach(0..<Self.times.count, id: \.self) { i in
                            let (num, den) = Self.times[i]
                            StudioChip("\(num)/\(den)", selected: score.num == num && score.den == den) { onChange(score.withTime(num: num, den: den)) }
                        }
                    }
                }
                Section("Key") {
                    FlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                        ForEach(-7...7, id: \.self) { fifths in
                            let count = fifths == 0 ? "" : " \(abs(fifths))\(fifths > 0 ? "♯" : "♭")"
                            StudioChip(ScoreEditorView.shortKey(fifths) + count, selected: score.fifths == fifths) {
                                var new = score
                                new.fifths = fifths
                                onChange(new)
                            }
                        }
                    }
                }
                Section("Bars per line") {
                    Picker("Bars per line", selection: $barsPerLine) {
                        Text("Auto").tag(Int?.none)
                        ForEach(1...4, id: \.self) { Text("\($0)").tag(Int?.some($0)) }
                    }
                    .pickerStyle(.segmented)
                }
                Section {
                    Button("Add a bar") { onChange(score.addBar()) }
                    Button("Remove the last bar") { onChange(score.removeLastBar()) }
                        .disabled(score.bars.count <= 1)
                    Button("Clear all the notes", role: .destructive) { onChange(score.clear()) }
                        .disabled(score.isEmpty)
                } header: {
                    Text(score.bars.count == 1 ? "1 bar" : "\(score.bars.count) bars")
                } footer: {
                    Text("Undo brings back what was removed.")
                }
            }
            .navigationTitle("Sheet music")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
        }
    }
}
