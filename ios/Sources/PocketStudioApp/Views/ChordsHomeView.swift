import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct ChordsHomeView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.horizontalSizeClass) var sizeClass

    @State private var selectedRoot = "C"
    @State private var selectedQuality = ""
    /// A chord from the lyrics that the two rows can't show in full, such as G/B.
    @State private var askedChord: String? = nil
    @State private var sheet: Sheet? = nil

    private enum Sheet: Identifiable {
        case look(ChordShape, name: String)
        case design(ChordShape?, name: String, customId: String?)

        var id: String {
            switch self {
            case .look(let shape, let name): return "look \(name) \(shape.id)"
            case .design(let shape, let name, let customId): return "design \(name) \(shape?.id ?? "") \(customId ?? "")"
            }
        }
    }

    public init() {}

    private var chord: String { askedChord ?? selectedRoot + selectedQuality }

    public var body: some View {
        let chord = chord
        let customChords = state.repository.customChords
        let voicings = ChordShapes.voicings(chord, custom: customChords)
        let notes = ChordTheory.notes(chord)

        ScrollViewReader { page in
            ScrollView {
                VStack(spacing: 16) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(ChordTheory.roots, id: \.self) { root in
                                choice(root, isOn: selectedRoot == root, name: root) {
                                    selectedRoot = root
                                    askedChord = nil
                                }
                                .id("root \(root)")
                            }
                        }
                        .padding(.horizontal, 16)
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(ChordTheory.qualities, id: \.symbol) { quality in
                                choice(quality.label, isOn: selectedQuality == quality.symbol, name: quality.label) {
                                    selectedQuality = quality.symbol
                                    askedChord = nil
                                }
                                .id("quality \(quality.symbol)")
                            }
                        }
                        .padding(.horizontal, 16)
                    }

                    HStack(alignment: .firstTextBaseline, spacing: 12) {
                        Text(chord)
                            .font(.system(size: 34, weight: .bold))
                            .foregroundColor(palette.primary)
                            .fixedSize()
                        Text(notes.joined(separator: "  "))
                            .font(.headline)
                            .foregroundColor(palette.onSurfaceVariant)
                            .lineLimit(1)
                            .minimumScaleFactor(0.7)
                        Spacer(minLength: 0)
                        if let first = voicings.first {
                            StudioChip("Strum", icon: "speaker.wave.2.fill") { strum(first) }
                                .fixedSize()
                        }
                    }
                    .padding(.horizontal, 16)

                    if voicings.isEmpty {
                        VStack(spacing: 10) {
                            Text("No ready-made fingerings for \(chord). You can design one yourself.")
                                .font(.subheadline)
                                .foregroundColor(palette.onSurfaceVariant)
                                .multilineTextAlignment(.center)
                            Button("Design \(chord)") { sheet = .design(nil, name: chord, customId: nil) }
                                .buttonStyle(.borderedProminent)
                        }
                        .padding()
                    } else if sizeClass == .regular {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 160), spacing: 14)], spacing: 14) {
                            ForEach(voicings) { card($0, chord) }
                        }
                        .padding(.horizontal, 16)
                    } else {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 12) {
                                ForEach(voicings) { card($0, chord).frame(width: 152) }
                            }
                            .padding(.horizontal, 16)
                        }
                        // Another chord starts at its first fingering.
                        .id(chord)
                    }

                    CollapsibleCard(
                        title: "My chords",
                        summary: "\(customChords.count) saved",
                        icon: "bookmark",
                        initiallyExpanded: true
                    ) {
                        if customChords.isEmpty {
                            Text("Chords you design are kept here. They come first wherever a chord of that name is shown.")
                                .font(.caption)
                                .foregroundColor(palette.onSurfaceVariant)
                        } else {
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 124), spacing: 12)], spacing: 12) {
                                ForEach(customChords) { custom in
                                    if let shape = custom.shape { mine(custom, shape) }
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                }
                .padding(.vertical, 12)
            }
            .onAppear { showRequestedChord(page) }
            .onChange(of: state.requestedChord) { _ in showRequestedChord(page) }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Chords")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    sheet = .design(nil, name: chord, customId: nil)
                } label: {
                    Label("Design a chord", systemImage: "plus")
                }
            }
        }
        .sheet(item: $sheet) { sheet in
            Group {
                switch sheet {
                case .look(let shape, let name): look(shape, name)
                case .design(let shape, let name, let customId): ChordDesignerView(name: name, shape: shape, customId: customId)
                }
            }
            .environmentObject(state)
            .environment(\.studioPalette, palette)
        }
    }

    private func choice(_ title: String, isOn: Bool, name: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.subheadline.weight(isOn ? .bold : .medium))
                .padding(.horizontal, 14)
                .frame(minHeight: 38)
                .background(isOn ? palette.primary : palette.surfaceContainerHigh)
                .foregroundColor(isOn ? palette.onPrimary : palette.onSurface)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
        .accessibilityAddTraits(isOn ? .isSelected : [])
    }

    /// Shows the chord that was tapped in the lyrics.
    private func showRequestedChord(_ page: ScrollViewProxy) {
        guard let asked = state.requestedChord else { return }
        state.requestedChord = nil
        guard let parsed = Chords.parseChord(asked) else { return }
        selectedRoot = ChordTheory.roots.first { Chords.parseChord($0)?.root == parsed.root } ?? selectedRoot
        let quality = ChordShapes.canonicalQuality(parsed.quality)
        let isListed = ChordTheory.qualities.contains { $0.symbol == quality }
        selectedQuality = isListed ? quality : ""
        askedChord = isListed && parsed.bass == nil && selectedRoot + quality == asked ? nil : asked
        page.scrollTo("root \(selectedRoot)", anchor: .center)
        page.scrollTo("quality \(selectedQuality)", anchor: .center)
    }

    private func strum(_ shape: ChordShape) { shape.strum() }

    private func card(_ shape: ChordShape, _ name: String) -> some View {
        Button {
            sheet = .look(shape, name: name)
        } label: {
            VStack(spacing: 6) {
                Text(shape.position)
                    .font(.caption2)
                    .foregroundColor(palette.onSurfaceVariant)
                    .lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.trailing, 26)
                ChordDiagram(shape: shape)
                    .frame(height: 130)
                Text(shape.written)
                    .font(.caption2.monospaced())
                    .foregroundColor(palette.onSurfaceVariant)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
            .padding(10)
            .background(palette.surfaceContainerLow)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous)
                    .stroke(palette.outlineVariant.opacity(0.45), lineWidth: 0.5)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(name), \(shape.position), \(shape.written)")
        .overlay(alignment: .topTrailing) { listen(shape, "Strum \(name), \(shape.position)") }
    }

    private func listen(_ shape: ChordShape, _ name: String) -> some View {
        Button { strum(shape) } label: {
            Image(systemName: "speaker.wave.2")
                .font(.caption)
                .foregroundColor(palette.primary)
                .frame(width: 40, height: 36)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
    }

    private func mine(_ custom: CustomChord, _ shape: ChordShape) -> some View {
        Button {
            sheet = .design(shape, name: custom.name, customId: custom.id)
        } label: {
            VStack(spacing: 6) {
                Text(custom.name)
                    .font(.subheadline.weight(.bold))
                    .foregroundColor(palette.onSurface)
                    .lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.trailing, 28)
                ChordDiagram(shape: shape)
                    .frame(height: 110)
                Text("Edit")
                    .font(.caption.weight(.semibold))
                    .foregroundColor(palette.primary)
            }
            .padding(10)
            .background(palette.surfaceContainerHigh)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Edit \(custom.name), \(shape.written)")
        .overlay(alignment: .topTrailing) { listen(shape, "Strum \(custom.name)") }
    }

    private func look(_ shape: ChordShape, _ name: String) -> some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    ChordDiagram(shape: shape)
                        .frame(width: 200, height: 240)
                        .padding()
                        .background(palette.surfaceContainerLow)
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.lg, style: .continuous))

                    Text(shape.position)
                        .font(.headline)
                        .foregroundColor(palette.onSurface)

                    Text(shape.written)
                        .font(.title3.monospaced())
                        .foregroundColor(palette.onSurfaceVariant)

                    HStack(spacing: 12) {
                        Button { strum(shape) } label: { Label("Strum", systemImage: "speaker.wave.3.fill") }
                            .buttonStyle(.borderedProminent)
                        Button {
                            sheet = .design(shape, name: name, customId: nil)
                        } label: {
                            Label("Edit a copy", systemImage: "pencil")
                        }
                        .buttonStyle(.bordered)
                    }
                    .font(.headline)
                    .controlSize(.large)
                }
                .frame(maxWidth: .infinity)
                .padding()
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { sheet = nil }
                }
            }
        }
    }
}

extension ChordShape: Identifiable {
    public var id: String {
        "\(baseFret)-\(frets.map(String.init).joined(separator: "-"))"
    }

    /// As guitarists write it: x 3 2 0 1 0.
    var written: String { frets.map { $0 < 0 ? "x" : "\($0)" }.joined(separator: " ") }

    /// Where on the neck it is.
    var position: String {
        if let barre = barre() { return "Barre at fret \(barre.fret)" }
        if frets.contains(0) || baseFret == 1 { return "Open" }
        return "Up the neck, fret \(baseFret)"
    }

    @MainActor func strum() {
        SoundPreview.shared.playEvents(toMidis().enumerated().map { i, midi in
            NoteEvent(at: Double(i) * 0.028, len: 1.8, midi: midi, vel: 0.78, timbre: .pluck)
        })
    }
}

/// The neck of the guitar with one fingering: the low E string is on the left.
struct ChordDiagram: View {
    @Environment(\.studioPalette) private var palette
    let shape: ChordShape

    var body: some View {
        Canvas { g, size in
            let left = size.width * 0.22, right = size.width * 0.92
            let top = size.height * 0.16, bottom = size.height * 0.96
            let stringGap = (right - left) / 5, fretGap = (bottom - top) / 5
            let radius = min(8, stringGap * 0.42)
            func line(_ from: CGPoint, _ to: CGPoint, _ color: Color, _ width: CGFloat) {
                var path = Path()
                path.move(to: from)
                path.addLine(to: to)
                g.stroke(path, with: .color(color), lineWidth: width)
            }
            for i in 0...5 {
                let x = left + CGFloat(i) * stringGap, y = top + CGFloat(i) * fretGap
                line(CGPoint(x: x, y: top), CGPoint(x: x, y: bottom), palette.outline, 1)
                let isNut = i == 0 && shape.baseFret == 1
                line(CGPoint(x: left, y: y), CGPoint(x: right, y: y), isNut ? palette.onSurface : palette.outline, isNut ? 4 : 1)
            }
            if shape.baseFret > 1 {
                g.draw(
                    Text("\(shape.baseFret)fr").font(.system(size: 11, weight: .semibold)).foregroundColor(palette.onSurface),
                    at: CGPoint(x: left - radius - 3, y: top + fretGap / 2), anchor: .trailing
                )
            }

            let barre = shape.barre()
            if let barre {
                let y = top + (CGFloat(barre.fret - shape.baseFret) + 0.5) * fretGap
                let bar = CGRect(x: left + CGFloat(barre.from) * stringGap - radius, y: y - radius, width: CGFloat(barre.to - barre.from) * stringGap + 2 * radius, height: 2 * radius)
                g.fill(Path(roundedRect: bar, cornerRadius: radius), with: .color(palette.primary))
            }
            for (string, fret) in shape.frets.prefix(6).enumerated() {
                let x = left + CGFloat(string) * stringGap
                if fret < 0 {
                    line(CGPoint(x: x - 4, y: top - 14), CGPoint(x: x + 4, y: top - 6), palette.onSurfaceVariant, 1.6)
                    line(CGPoint(x: x + 4, y: top - 14), CGPoint(x: x - 4, y: top - 6), palette.onSurfaceVariant, 1.6)
                } else if fret == 0 {
                    g.stroke(Path(ellipseIn: CGRect(x: x - 4, y: top - 14, width: 8, height: 8)), with: .color(palette.onSurface), lineWidth: 1.6)
                } else if fret != barre?.fret, (0..<5).contains(fret - shape.baseFret) {
                    let y = top + (CGFloat(fret - shape.baseFret) + 0.5) * fretGap
                    g.fill(Path(ellipseIn: CGRect(x: x - radius, y: y - radius, width: 2 * radius, height: 2 * radius)), with: .color(palette.primary))
                }
            }
        }
        .accessibilityHidden(true)
    }
}

/// Puts fingers on the neck: a tap on a fret presses or lifts a string, a tap above a string opens or mutes it.
struct ChordDesignerView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.studioPalette) private var palette
    @EnvironmentObject var state: AppState

    private static let fretsShown = 5
    private static let topFret = 15
    private static let stringNames = ["low E", "A", "D", "G", "B", "high E"]

    private let first: ChordShape
    private let firstName: String
    private let customId: String?
    @State private var name: String
    @State private var frets: [Int]
    @State private var window: Int
    @State private var asksToDelete = false

    init(name: String, shape: ChordShape?, customId: String?) {
        let muted = [Int](repeating: -1, count: 6)
        let shape = shape.flatMap { $0.frets.count == 6 ? $0 : nil } ?? ChordShape(frets: muted, baseFret: 1)
        first = shape
        firstName = name
        self.customId = customId
        _name = State(initialValue: name)
        _frets = State(initialValue: shape.frets)
        _window = State(initialValue: max(1, min(Self.topFret - Self.fretsShown + 1, shape.baseFret)))
    }

    var body: some View {
        let guess = ChordTheory.identify(frets: frets)
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    TextField(guess ?? "Name, such as Am7", text: $name)
                        .font(.title3.weight(.bold))
                        .textFieldStyle(.roundedBorder)
                        .autocorrectionDisabled()
                        .submitLabel(.done)
                        .accessibilityLabel("Name of the chord")
                        .onChange(of: name) { if $0.count > 24 { name = String($0.prefix(24)) } }

                    HStack {
                        if let guess, guess != name {
                            Text("Sounds like")
                                .font(.subheadline)
                                .foregroundColor(palette.onSurfaceVariant)
                            StudioChip(guess) { name = guess }
                                .accessibilityHint("Takes this name")
                        }
                        Spacer()
                        StudioChip("Strum", icon: "speaker.wave.2.fill") { ChordShape(frets: frets, baseFret: 1).strum() }
                            .disabled(!frets.contains { $0 >= 0 })
                    }
                    .frame(minHeight: 36)

                    neck

                    HStack(spacing: 4) {
                        Text("Neck position")
                            .font(.subheadline.weight(.semibold))
                            .foregroundColor(palette.onSurface)
                        Spacer()
                        step("minus", "Move the shape down the neck", by: -1)
                        Text(window == 1 ? "nut" : "fret \(window)")
                            .font(.headline)
                            .frame(minWidth: 60)
                        step("plus", "Move the shape up the neck", by: 1)
                    }

                    Text("Tap a fret to press a string, and tap it again to lift it. Tap above a string to switch between open and muted.")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .frame(maxWidth: .infinity, alignment: .leading)

                    if customId != nil {
                        Button("Delete this chord", role: .destructive) { asksToDelete = true }
                            .padding(.top, 8)
                    }
                }
                .padding()
            }
            .scrollDismissesKeyboard(.interactively)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(customId != nil ? "Edit chord" : "Design a chord")
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(frets != first.frets || name != firstName)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save", action: save)
                        .bold()
                        .disabled(frets.filter { $0 >= 0 }.count < 2 || (typedName.isEmpty && guess == nil))
                }
            }
            .confirmationDialog("Delete \(firstName)?", isPresented: $asksToDelete, titleVisibility: .visible) {
                Button("Delete", role: .destructive) {
                    if let customId { state.repository.deleteCustomChord(id: customId) }
                    dismiss()
                }
                Button("Cancel", role: .cancel) {}
            }
        }
    }

    private var typedName: String { name.trimmingCharacters(in: .whitespacesAndNewlines) }

    private func save() {
        let shape = ChordShape.of(frets)
        let name = typedName.isEmpty ? ChordTheory.identify(frets: frets) ?? "My chord" : typedName
        var chord = state.repository.customChords.first { $0.id == customId } ?? CustomChord(id: customId ?? UUID().uuidString, name: name, frets: "")
        chord.name = name
        chord.frets = shape.toText()
        chord.baseFret = shape.baseFret
        state.repository.upsertCustomChord(chord)
        dismiss()
    }

    /// Moves the picture along the neck, and every pressed string with it.
    private func step(_ image: String, _ title: String, by: Int) -> some View {
        let pressed = frets.filter { $0 > 0 }
        let canMove = (1...(Self.topFret - Self.fretsShown + 1)).contains(window + by) && pressed.allSatisfy { (1...Self.topFret).contains($0 + by) }
        return Button {
            window += by
            frets = frets.map { $0 > 0 ? $0 + by : $0 }
        } label: {
            Image(systemName: image)
                .font(.headline)
                .frame(width: 44, height: 40)
                .background(palette.surfaceContainerHigh)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(!canMove)
        .opacity(canMove ? 1 : 0.4)
        .accessibilityLabel(title)
    }

    private var neck: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Color.clear.frame(width: 26, height: 40)
                ForEach(0..<6, id: \.self) { string in
                    let fret = frets[string]
                    Button {
                        frets[string] = fret == -1 ? 0 : -1
                    } label: {
                        Image(systemName: fret == -1 ? "xmark" : "circle")
                            .font(.headline)
                            .foregroundColor(palette.onSurface)
                            .opacity(fret > 0 ? 0 : 1)
                            .frame(maxWidth: .infinity, minHeight: 40)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("\(Self.stringNames[string]) string")
                    .accessibilityValue(fret == -1 ? "muted" : fret == 0 ? "open" : "fret \(fret)")
                }
            }
            ForEach(0..<Self.fretsShown, id: \.self) { row in
                HStack(spacing: 0) {
                    Text("\(window + row)")
                        .font(.caption.monospacedDigit())
                        .foregroundColor(palette.onSurfaceVariant)
                        .frame(width: 26)
                    ForEach(0..<6, id: \.self) { string in cell(string, window + row, isNut: row == 0 && window == 1) }
                }
            }
            HStack(spacing: 0) {
                Color.clear.frame(width: 26, height: 30)
                ForEach(0..<6, id: \.self) { string in
                    Text(frets[string] < 0 ? " " : Tunings.noteName(ChordTheory.standardMidi[string] + frets[string]))
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(palette.onSurface)
                        .frame(maxWidth: .infinity)
                }
            }
        }
        .buttonStyle(.plain)
    }

    private func cell(_ string: Int, _ fret: Int, isNut: Bool) -> some View {
        let isPressed = frets[string] == fret
        return Button {
            frets[string] = isPressed ? 0 : fret
        } label: {
            ZStack {
                Rectangle().fill(palette.outline).frame(width: 1 + CGFloat(5 - string) * 0.3)
                if isPressed { SwiftUI.Circle().fill(palette.primary).frame(width: 30, height: 30) }
            }
            .frame(maxWidth: .infinity)
            .frame(height: 46)
            .overlay(alignment: .top) {
                // The frets go from the first string to the last, and not beyond.
                GeometryReader { box in
                    Rectangle()
                        .fill(isNut ? palette.onSurface : palette.outlineVariant)
                        .frame(width: string == 0 || string == 5 ? box.size.width / 2 : box.size.width, height: isNut ? 4 : 1.5)
                        .offset(x: string == 0 ? box.size.width / 2 : 0)
                }
                .allowsHitTesting(false)
            }
            .contentShape(Rectangle())
        }
        .accessibilityLabel("\(Self.stringNames[string]) string, fret \(fret)")
        .accessibilityAddTraits(isPressed ? .isSelected : [])
    }
}
