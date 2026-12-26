import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Written music: guitar tab, and sheet music for piano.
struct MusicTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    let ideaId: String
    let bpm: Int

    @StateObject private var player = NotationPlayer()
    @State private var mode: Mode = .tab
    @State private var tab: TabDoc
    @State private var score: Score

    enum Mode: String, CaseIterable {
        case tab = "Guitar tab"
        case score = "Sheet music"
    }

    init(idea: Idea) {
        ideaId = idea.id
        bpm = idea.bpm
        _tab = State(initialValue: TabCodec.decode(idea.tabJson) ?? .blank())
        _score = State(initialValue: ScoreCodec.decode(idea.scoreJson) ?? .blank())
    }

    private var isEmpty: Bool { mode == .tab ? tab.isEmpty : score.isEmpty }

    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 10) {
                Picker("Notation", selection: $mode) {
                    ForEach(Mode.allCases, id: \.self) { Text($0.rawValue).tag($0) }
                }
                .pickerStyle(.segmented)

                Button {
                    player.isPlaying ? player.stop() : play()
                } label: {
                    Image(systemName: player.isPlaying ? "stop.fill" : "play.fill")
                        .frame(width: 44, height: 34)
                        .background(isEmpty ? palette.surfaceContainerHigh : palette.primary)
                        .foregroundColor(isEmpty ? palette.onSurfaceVariant : palette.onPrimary)
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(isEmpty)
                .accessibilityLabel(player.isPlaying ? "Stop" : "Play the \(mode.rawValue.lowercased())")
            }
            .padding(.horizontal, 16)

            switch mode {
            case .tab:
                TabEditorView(doc: tab, place: player.place) { new in
                    player.stop()
                    tab = new
                    state.repository.updateIdea(id: ideaId) { $0.tabJson = TabCodec.encode(new) }
                }
            case .score:
                ScoreEditorView(score: score, place: player.place) { new in
                    player.stop()
                    score = new
                    state.repository.updateIdea(id: ideaId) { $0.scoreJson = ScoreCodec.encode(new) }
                }
            }
        }
        .onChange(of: mode) { _ in player.stop() }
        .onDisappear { player.stop() }
    }

    private func play() {
        let bpm = bpm
        switch mode {
        case .tab:
            let tab = tab
            player.play(NotationPlayback.events(tab, bpm: bpm)) { NotationPlayback.position(tab, bpm: bpm, sec: $0) }
        case .score:
            let score = score
            // Written notes on a drum kit would be a random mix of drums.
            let sound = state.settings.keySound == .drums ? KeySound.grand : state.settings.keySound
            player.play(NotationPlayback.events(score, bpm: bpm), sound: sound) { second in
                NotationPlayback.position(score, bpm: bpm, sec: second).map { TabPosition(section: 0, bar: $0.bar, step: $0.at) }
            }
        }
    }
}

// MARK: - Guitar tab

struct TabEditorView: View {
    @Environment(\.studioPalette) private var palette
    let doc: TabDoc
    let place: TabPosition?
    let onChange: (TabDoc) -> Void

    struct Spot: Hashable {
        let bar: Int
        let string: Int
        let step: Int
    }

    @State private var section = 0
    @State private var spot: Spot? = nil
    @State private var lastTyped: (spot: Spot, at: Date)? = nil
    @State private var isNaming = false
    @State private var isNewPart = false
    @State private var name = ""
    @State private var isCopied = false

    private var current: Int { max(0, min(doc.sections.count - 1, section)) }
    private var bars: [TabBar] { doc.sections.indices.contains(current) ? doc.sections[current].bars : [] }

    var body: some View {
        VStack(spacing: 0) {
            parts
            ScrollViewReader { pages in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 12) {
                        ForEach(Array(bars.enumerated()), id: \.offset) { index, bar in
                            barCard(index, bar).id(index)
                        }
                        Button { onChange(doc.addBar(section: current, after: bars.count - 1)) } label: { Label("Add a bar", systemImage: "plus") }
                            .buttonStyle(.bordered)
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 6)
                }
                .onChange(of: spot?.bar) { bar in
                    if let bar { withAnimation { pages.scrollTo(bar) } }
                }
                .onChange(of: place?.bar) { bar in
                    if let bar { withAnimation { pages.scrollTo(bar) } }
                }
                .onChange(of: place?.section) { playing in
                    guard let playing, playing != current else { return }
                    section = playing
                    spot = nil
                }
            }
            pad
        }
        .alert(isNewPart ? "New part" : "Rename this part", isPresented: $isNaming) {
            TextField("Intro, Solo, Verse riff…", text: $name)
            Button(isNewPart ? "Add" : "Save") {
                let name = name.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !name.isEmpty else { return }
                if isNewPart {
                    section = doc.sections.count
                    spot = nil
                    onChange(doc.addSection(name: name))
                } else {
                    onChange(doc.renameSection(section: current, name: name))
                }
            }
            Button("Cancel", role: .cancel) {}
        }
        .alert("Copied", isPresented: $isCopied) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("The tab is on the clipboard as text.")
        }
    }

    private var parts: some View {
        HStack(spacing: 0) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Array(doc.sections.enumerated()), id: \.offset) { index, part in
                        StudioChip(part.name, selected: index == current) {
                            section = index
                            spot = nil
                        }
                    }
                    StudioChip("Part", icon: "plus") {
                        name = ""
                        isNewPart = true
                        isNaming = true
                    }
                    .accessibilityLabel("Add a part")
                }
                .padding(.leading, 16)
                .padding(.vertical, 2)
            }
            Menu {
                Button {
                    UIPasteboard.general.string = doc.toAscii()
                    isCopied = true
                } label: { Label("Copy the tab as text", systemImage: "doc.on.doc") }
                ShareLink(item: doc.toAscii()) { Label("Share the tab as text", systemImage: "square.and.arrow.up") }
                Divider()
                Button {
                    name = doc.sections[current].name
                    isNewPart = false
                    isNaming = true
                } label: { Label("Rename this part", systemImage: "pencil") }
                if doc.sections.count > 1 {
                    Button(role: .destructive) {
                        spot = nil
                        let gone = current
                        section = 0
                        onChange(doc.deleteSection(section: gone))
                    } label: { Label("Delete this part", systemImage: "trash") }
                }
            } label: {
                Image(systemName: "ellipsis.circle").frame(width: 48, height: 40).contentShape(Rectangle())
            }
            .accessibilityLabel("Tab options")
        }
    }

    private func barCard(_ index: Int, _ bar: TabBar) -> some View {
        let playing = place.flatMap { $0.section == current && $0.bar == index ? $0.step : nil }
        return VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text("Bar \(index + 1)")
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(palette.onSurfaceVariant)
                Spacer()
                Menu {
                    Picker("Steps in this bar", selection: Binding(get: { bar.steps }, set: { steps in
                        spot = nil
                        onChange(doc.setSteps(section: current, bar: index, steps: steps))
                    })) {
                        ForEach(TabBar.stepChoices, id: \.self) { Text("\($0) steps").tag($0) }
                    }
                    Button { onChange(doc.addBar(section: current, after: index)) } label: { Label("Insert a bar after", systemImage: "plus") }
                    Button { onChange(doc.duplicateBar(section: current, bar: index)) } label: { Label("Duplicate this bar", systemImage: "plus.square.on.square") }
                    Button(role: .destructive) {
                        spot = nil
                        onChange(doc.deleteBar(section: current, bar: index))
                    } label: { Label("Delete this bar", systemImage: "trash") }
                } label: {
                    HStack(spacing: 4) {
                        Text("\(bar.steps) steps")
                        Image(systemName: "chevron.down").font(.caption2)
                    }
                    .font(.subheadline)
                    .frame(minHeight: 32)
                    .contentShape(Rectangle())
                }
                .accessibilityLabel("Bar \(index + 1), \(bar.steps) steps. Options")
            }
            TabGrid(bar: bar, selected: spot?.bar == index ? spot : nil, playing: playing) { string, step in
                spot = Spot(bar: index, string: string, step: step)
            }
        }
    }

    // MARK: - Typing

    @ViewBuilder
    private var pad: some View {
        VStack(spacing: 5) {
            if spot == nil {
                Text("Tap a spot on the tab, then type the fret.")
                    .font(.caption)
                    .foregroundColor(palette.onSurfaceVariant)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 2)
            } else {
                HStack(spacing: 5) { ForEach(["0", "1", "2", "3", "4", "5", "6", "7"], id: \.self) { key($0, "Fret \($0)") } }
                HStack(spacing: 5) {
                    key("8", "Fret 8")
                    key("9", "Fret 9")
                    key("x", "Muted")
                    key("h", "Hammer-on")
                    key("p", "Pull-off")
                    key("/", "Slide up")
                    key("\\", "Slide down")
                    key("~", "Vibrato")
                }
                HStack(spacing: 5) {
                    key("b", "Bend")
                    symbol("delete.left", "Clear") { press(nil) }
                    symbol("arrow.left", "Step back") { move(steps: -1) }
                    symbol("arrow.right", "Next step") { move(steps: 1) }
                    symbol("arrow.up", "String above") { move(strings: -1) }
                    symbol("arrow.down", "String below") { move(strings: 1) }
                    Button { spot = nil } label: { face(Text("Done").font(.subheadline.weight(.semibold))) }
                }
            }
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(palette.surfaceContainer.ignoresSafeArea(edges: .bottom))
    }

    private func face<Content: View>(_ content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, minHeight: 38)
            .background(palette.surfaceContainerHighest)
            .foregroundColor(palette.onSurface)
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .contentShape(Rectangle())
    }

    private func key(_ text: String, _ label: String) -> some View {
        Button { press(text) } label: { face(Text(text).font(.system(.body, design: .monospaced).weight(.medium))) }
            .accessibilityLabel(label)
    }

    private func symbol(_ image: String, _ label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) { face(Image(systemName: image).font(.subheadline.weight(.medium))) }
            .accessibilityLabel(label)
    }

    private func press(_ key: String?) {
        guard let spot, bars.indices.contains(spot.bar) else { return }
        let before = bars[spot.bar].cell(string: spot.string, step: spot.step)
        // A second digit soon after the first makes one number: 1 and 2 are fret 12.
        let isContinuing = lastTyped.map { $0.spot == spot && -$0.at.timeIntervalSinceNow < 1.2 } ?? false
        let after = key.map { TabInput.press(current: before, key: $0, continuing: isContinuing) } ?? ""
        lastTyped = (spot, Date())
        if after != before { onChange(doc.setCell(section: current, bar: spot.bar, string: spot.string, step: spot.step, text: after)) }
        if let fret = TabDoc.fretOf(after) {
            SoundPreview.shared.playEvents([NoteEvent(at: 0, len: 1.0, midi: NotationPlayback.openStrings[spot.string] + fret, vel: 0.8, timbre: .pluck)])
        }
    }

    private func move(steps: Int = 0, strings: Int = 0) {
        guard let spot, bars.indices.contains(spot.bar) else { return }
        var bar = spot.bar
        var step = spot.step + steps
        if step < 0 {
            if bar > 0 { bar -= 1; step = bars[bar].steps - 1 } else { step = 0 }
        } else if step >= bars[bar].steps {
            if bar + 1 < bars.count { bar += 1; step = 0 } else { step = bars[bar].steps - 1 }
        }
        self.spot = Spot(bar: bar, string: max(0, min(TabBar.strings - 1, spot.string + strings)), step: step)
    }
}

/// One bar as six string lines.
private struct TabGrid: View {
    @Environment(\.studioPalette) private var palette
    let bar: TabBar
    let selected: TabEditorView.Spot?
    let playing: Int?
    let onTap: (_ string: Int, _ step: Int) -> Void

    private static let rowHeight: CGFloat = 34

    var body: some View {
        GeometryReader { space in
            // The steps share the width there is. A bar of 16 scrolls sideways, as it would be too small to tap.
            let width = max(30, min(46, (space.size.width - 26) / CGFloat(max(1, bar.steps))))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 0) {
                    VStack(spacing: 0) {
                        ForEach(0..<TabBar.strings, id: \.self) { string in
                            Text(TabDoc.stringNames[string])
                                .font(.system(size: 12, weight: .bold, design: .monospaced))
                                .foregroundColor(palette.onSurfaceVariant)
                                .frame(width: 24, height: Self.rowHeight)
                        }
                    }
                    .accessibilityHidden(true)
                    VStack(spacing: 0) {
                        ForEach(0..<TabBar.strings, id: \.self) { string in
                            HStack(spacing: 0) {
                                ForEach(0..<bar.steps, id: \.self) { step in cell(string, step, width) }
                            }
                        }
                    }
                    Rectangle().fill(palette.outline).frame(width: 2, height: Self.rowHeight * CGFloat(TabBar.strings))
                }
            }
        }
        .frame(height: Self.rowHeight * CGFloat(TabBar.strings))
        .padding(.vertical, 6)
        .background(palette.surfaceContainerLowest)
        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private func cell(_ string: Int, _ step: Int, _ width: CGFloat) -> some View {
        let text = bar.cell(string: string, step: step)
        let isSelected = selected?.string == string && selected?.step == step
        let back = isSelected ? palette.primaryContainer
            : playing == step ? palette.tertiaryContainer
            : (step / 2) % 2 == 0 ? palette.surfaceContainerLow : palette.surfaceContainerLowest
        return Button { onTap(string, step) } label: {
            ZStack {
                back
                Rectangle().fill(palette.outline).frame(height: 1)
                if !text.isEmpty {
                    Text(text)
                        .font(.system(size: 15, weight: .bold, design: .monospaced))
                        .foregroundColor(isSelected ? palette.onPrimaryContainer : palette.onSurface)
                        .padding(.horizontal, 2)
                        .background(back)
                }
            }
            .frame(width: width, height: Self.rowHeight)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(Self.names[string]) string, step \(step + 1)")
        .accessibilityValue(text.isEmpty ? "Empty" : text)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private static let names = ["High E", "B", "G", "D", "A", "Low E"]
}
