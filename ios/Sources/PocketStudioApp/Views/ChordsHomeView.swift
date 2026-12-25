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
    @State private var designerTarget: DesignTarget? = nil
    @State private var inspectingVoicing: ChordShape? = nil

    public struct DesignTarget: Identifiable {
        public let id = UUID()
        public let shape: ChordShape?
        public let name: String
        public let customId: String?
    }

    public init() {}

    private var currentChordName: String { selectedRoot + selectedQuality }
    private var voicings: [ChordShape] { ChordVoicings.of(currentChordName) }
    private var customChords: [CustomChord] { state.repository.customChords }

    public var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                // Root Picker
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(ChordTheory.roots, id: \.self) { r in
                            Button(r) { selectedRoot = r }
                                .font(.subheadline.weight(selectedRoot == r ? .bold : .medium))
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .background(selectedRoot == r ? palette.primary : palette.surfaceContainerHigh)
                                .foregroundColor(selectedRoot == r ? palette.onPrimary : palette.onSurface)
                                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                        }
                    }
                    .padding(.horizontal, 16)
                }

                // Quality Picker
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(ChordTheory.qualities, id: \.symbol) { q in
                            Button(q.label) { selectedQuality = q.symbol }
                                .font(.subheadline.weight(selectedQuality == q.symbol ? .bold : .medium))
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(selectedQuality == q.symbol ? palette.primaryContainer : palette.surfaceContainerHigh)
                                .foregroundColor(selectedQuality == q.symbol ? palette.onPrimaryContainer : palette.onSurface)
                                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.xs, style: .continuous))
                        }
                    }
                    .padding(.horizontal, 16)
                }

                // Chord Title + Notes + Strum
                HStack(alignment: .lastTextBaseline, spacing: 12) {
                    Text(currentChordName)
                        .font(.system(size: 34, weight: .bold))
                        .foregroundColor(palette.primary)

                    let notes = ChordTheory.notes(currentChordName)
                    if !notes.isEmpty {
                        Text(notes.joined(separator: "  "))
                            .font(.headline)
                            .foregroundColor(palette.onSurfaceVariant)
                    }

                    Spacer()

                    if let firstVoicing = voicings.first {
                        Button {
                            strum(firstVoicing)
                        } label: {
                            Label("Strum", systemImage: "speaker.wave.2.fill")
                                .font(.subheadline.weight(.semibold))
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background(palette.secondaryContainer)
                                .foregroundColor(palette.onSecondaryContainer)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)

                // Voicings
                if voicings.isEmpty {
                    VStack(spacing: 10) {
                        Text("No ready-made fingerings for \(currentChordName). You can design one yourself.")
                            .font(.subheadline)
                            .foregroundColor(palette.onSurfaceVariant)
                            .multilineTextAlignment(.center)
                        Button("Design \(currentChordName)") {
                            designerTarget = DesignTarget(shape: nil, name: currentChordName, customId: nil)
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    .padding()
                } else if sizeClass == .regular {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 160), spacing: 14)], spacing: 14) {
                        ForEach(Array(voicings.enumerated()), id: \.offset) { idx, shape in
                            voicingCard(shape: shape, index: idx)
                        }
                    }
                    .padding(.horizontal, 16)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 12) {
                            ForEach(Array(voicings.enumerated()), id: \.offset) { idx, shape in
                                voicingCard(shape: shape, index: idx)
                                    .frame(width: 152)
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                }

                // My Chords CollapsibleCard
                CollapsibleCard(
                    title: "My chords",
                    summary: "\(customChords.count) saved",
                    icon: "bookmark",
                    initiallyExpanded: !customChords.isEmpty
                ) {
                    if customChords.isEmpty {
                        Text("Chords you design are kept here, and used for their name wherever it shows in your lyrics.")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                    } else {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 124), spacing: 12)], spacing: 12) {
                            ForEach(customChords) { custom in
                                if let shape = ChordShape.fromText(custom.frets) {
                                    VStack(spacing: 6) {
                                        HStack {
                                            Text(custom.name)
                                                .font(.caption.weight(.bold))
                                                .foregroundColor(palette.onSurface)
                                            Spacer()
                                            Button { strum(shape) } label: {
                                                Image(systemName: "speaker.wave.2")
                                                    .font(.caption2)
                                                    .foregroundColor(palette.primary)
                                            }
                                        }
                                        miniChordDiagram(shape: shape).frame(height: 110)
                                        Button("Edit") {
                                            designerTarget = DesignTarget(shape: shape, name: custom.name, customId: custom.id)
                                        }
                                        .font(.caption2)
                                        .buttonStyle(.bordered)
                                    }
                                    .padding(8)
                                    .background(palette.surfaceContainerHigh)
                                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
            }
            .padding(.vertical, 12)
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Chords")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    designerTarget = DesignTarget(shape: nil, name: currentChordName, customId: nil)
                } label: {
                    Label("Design", systemImage: "plus")
                }
            }
        }
        .sheet(item: $designerTarget) { target in
            ChordDesignerView(initialName: target.name, initialShape: target.shape, customId: target.customId)
        }
        .sheet(item: $inspectingVoicing) { shape in
            voicingDetailSheet(shape)
        }
        .onAppear { applyRequestedChord() }
        .onChange(of: state.requestedChord) { _ in applyRequestedChord() }
    }

    private func applyRequestedChord() {
        guard let req = state.requestedChord, let parsed = Chords.parseChord(req) else { return }
        let rootName = Spelling.roots[parsed.root]
        if ChordTheory.roots.contains(rootName) {
            selectedRoot = rootName
        } else {
            selectedRoot = Spelling.name(parsed.root, flats: parsed.flat ?? false)
        }
        let canon = ChordShapes.canonicalQuality(parsed.quality)
        if ChordTheory.qualities.contains(where: { $0.symbol == canon }) {
            selectedQuality = canon
        } else {
            selectedQuality = ""
        }
        state.requestedChord = nil
    }

    private func strum(_ shape: ChordShape) {
        let midis = shape.toMidis()
        let events = midis.enumerated().map { idx, m in
            NoteEvent(at: Double(idx) * 0.028, len: 1.8, midi: m, vel: 0.78, timbre: .pluck)
        }
        SoundPreview.shared.playEvents(events)
    }

    private func voicingCard(shape: ChordShape, index: Int) -> some View {
        Button {
            inspectingVoicing = shape
        } label: {
            VStack(spacing: 6) {
                HStack {
                    Text(voicingLabel(shape))
                        .font(.caption2)
                        .foregroundColor(palette.onSurfaceVariant)
                        .lineLimit(1)
                    Spacer()
                    Button { strum(shape) } label: {
                        Image(systemName: "speaker.wave.2")
                            .font(.caption)
                            .foregroundColor(palette.primary)
                            .padding(4)
                    }
                    .buttonStyle(.plain)
                }

                miniChordDiagram(shape: shape)
                    .frame(height: 130)

                Text(shape.frets.map { $0 < 0 ? "x" : "\($0)" }.joined(separator: " "))
                    .font(.system(size: 10, design: .monospaced))
                    .foregroundColor(palette.onSurfaceVariant)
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
    }

    private func voicingLabel(_ shape: ChordShape) -> String {
        if let barre = shape.barre() { return "Barre at fret \(barre.fret)" }
        if shape.frets.contains(0) || shape.baseFret == 1 { return "Open" }
        return "Up the neck, fret \(shape.baseFret)"
    }

    private func miniChordDiagram(shape: ChordShape) -> some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let padX: CGFloat = 16
            let padY: CGFloat = 18
            let stringSpacing = (w - padX * 2) / 5
            let fretSpacing = (h - padY * 2) / 5

            ZStack {
                if shape.baseFret == 1 {
                    Rectangle()
                        .fill(palette.onSurface)
                        .frame(width: w - padX * 2, height: 4)
                        .position(x: w / 2, y: padY)
                } else {
                    Text("\(shape.baseFret)fr")
                        .font(.system(size: 9, weight: .bold))
                        .foregroundColor(palette.onSurfaceVariant)
                        .position(x: padX - 8, y: padY + fretSpacing / 2)
                }

                ForEach(0..<6, id: \.self) { f in
                    let y = padY + CGFloat(f) * fretSpacing
                    Path { p in
                        p.move(to: CGPoint(x: padX, y: y))
                        p.addLine(to: CGPoint(x: w - padX, y: y))
                    }
                    .stroke(palette.outlineVariant, lineWidth: 1)
                }

                ForEach(0..<6, id: \.self) { s in
                    let x = padX + CGFloat(s) * stringSpacing
                    Path { p in
                        p.move(to: CGPoint(x: x, y: padY))
                        p.addLine(to: CGPoint(x: x, y: h - padY))
                    }
                    .stroke(palette.outline.opacity(0.6), lineWidth: 1)
                }

                if let barre = shape.barre() {
                    let fretOffset = CGFloat(barre.fret - shape.baseFret)
                    let y = padY + (fretOffset + 0.5) * fretSpacing
                    let startX = padX + CGFloat(barre.from) * stringSpacing
                    let endX = padX + CGFloat(barre.to) * stringSpacing
                    Capsule()
                        .fill(palette.primary)
                        .frame(width: endX - startX + 12, height: 10)
                        .position(x: (startX + endX) / 2, y: y)
                }

                ForEach(0..<6, id: \.self) { s in
                    let fret = shape.frets[s]
                    let x = padX + CGFloat(s) * stringSpacing
                    if fret == 0 {
                        SwiftUI.Circle()
                            .stroke(palette.onSurface, lineWidth: 1.5)
                            .frame(width: 7, height: 7)
                            .position(x: x, y: padY - 8)
                    } else if fret < 0 {
                        Text("×")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(palette.onSurfaceVariant)
                            .position(x: x, y: padY - 8)
                    } else if shape.barre() == nil || fret != shape.barre()?.fret {
                        let fretOffset = CGFloat(fret - shape.baseFret)
                        let y = padY + (fretOffset + 0.5) * fretSpacing
                        SwiftUI.Circle()
                            .fill(palette.primary)
                            .frame(width: 10, height: 10)
                            .position(x: x, y: y)
                    }
                }
            }
        }
    }

    private func voicingDetailSheet(_ shape: ChordShape) -> some View {
        NavigationStack {
            VStack(spacing: 20) {
                Text(currentChordName)
                    .font(.largeTitle.weight(.bold))
                    .foregroundColor(palette.primary)

                miniChordDiagram(shape: shape)
                    .frame(width: 200, height: 240)
                    .padding()
                    .background(palette.surfaceContainerLow)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.lg, style: .continuous))

                Text(voicingLabel(shape))
                    .font(.headline)
                    .foregroundColor(palette.onSurface)

                Text(shape.frets.map { $0 < 0 ? "x" : "\($0)" }.joined(separator: " "))
                    .font(.system(.title3, design: .monospaced))
                    .foregroundColor(palette.onSurfaceVariant)

                HStack(spacing: 16) {
                    Button { strum(shape) } label: {
                        Label("Strum Chord", systemImage: "speaker.wave.3.fill")
                            .font(.headline)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                    }
                    .buttonStyle(.borderedProminent)

                    Button {
                        inspectingVoicing = nil
                        designerTarget = DesignTarget(shape: shape, name: currentChordName, customId: nil)
                    } label: {
                        Label("Edit a copy", systemImage: "pencil")
                            .font(.headline)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                    }
                    .buttonStyle(.bordered)
                }

                Spacer()
            }
            .padding()
            .background(palette.background.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Done") { inspectingVoicing = nil }
                }
            }
        }
    }
}

extension ChordShape: Identifiable {
    public var id: String {
        "\(baseFret)-\(frets.map(String.init).joined(separator: "-"))"
    }
}

public struct ChordDesignerView: View {
    @Environment(\.dismiss) var dismiss
    @Environment(\.studioPalette) private var palette
    @EnvironmentObject var state: AppState
    @State var chordName: String
    @State var frets: [Int]
    @State var baseFret: Int
    let customId: String?

    public init(initialName: String = "Custom", initialShape: ChordShape? = nil, customId: String? = nil) {
        _chordName = State(initialValue: initialName)
        _frets = State(initialValue: initialShape?.frets ?? [-1, 3, 2, 0, 1, 0])
        _baseFret = State(initialValue: initialShape?.baseFret ?? 1)
        self.customId = customId
    }

    private var currentShape: ChordShape { ChordShape(frets: frets, baseFret: baseFret) }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                HStack(spacing: 12) {
                    TextField("Chord Name", text: $chordName)
                        .font(.title2.weight(.bold))
                        .textFieldStyle(.roundedBorder)
                    Stepper("Base: \(baseFret)", value: $baseFret, in: 1...15)
                        .font(.subheadline)
                }
                .padding(.horizontal)

                HStack {
                    Text("Tap strings and frets to design your fingering:")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                    Spacer()
                    Button {
                        let events = currentShape.toMidis().enumerated().map { i, m in
                            NoteEvent(at: Double(i) * 0.025, len: 1.6, midi: m, vel: 0.8, timbre: .pluck)
                        }
                        SoundPreview.shared.playEvents(events)
                    } label: {
                        Label("Strum", systemImage: "speaker.wave.2.fill").font(.caption)
                    }
                    .buttonStyle(.bordered)
                }
                .padding(.horizontal)

                VStack(spacing: 8) {
                    let stringNames = ["E", "A", "D", "G", "B", "e"]
                    ForEach(0..<6, id: \.self) { s in
                        HStack(spacing: 6) {
                            Text(stringNames[s])
                                .font(.caption.weight(.bold))
                                .foregroundColor(palette.onSurfaceVariant)
                                .frame(width: 14)

                            Button {
                                if frets[s] == -1 { frets[s] = 0 }
                                else if frets[s] == 0 { frets[s] = baseFret }
                                else { frets[s] = -1 }
                            } label: {
                                Text(frets[s] == -1 ? "×" : (frets[s] == 0 ? "O" : "\(frets[s])"))
                                    .font(.system(size: 13, weight: .bold))
                                    .frame(width: 32, height: 32)
                                    .background(frets[s] == -1 ? palette.surfaceVariant : (frets[s] == 0 ? palette.good.opacity(0.25) : palette.primary))
                                    .foregroundColor(frets[s] > 0 ? palette.onPrimary : palette.onSurface)
                                    .clipShape(SwiftUI.Circle())
                            }

                            ForEach(0..<5, id: \.self) { f in
                                let targetFret = baseFret + f
                                Button {
                                    frets[s] = (frets[s] == targetFret) ? 0 : targetFret
                                } label: {
                                    ZStack {
                                        RoundedRectangle(cornerRadius: 4)
                                            .fill(frets[s] == targetFret ? palette.primary : palette.surfaceContainerHigh)
                                            .frame(height: 32)
                                        if frets[s] == targetFret {
                                            SwiftUI.Circle()
                                                .fill(palette.onPrimary)
                                                .frame(width: 10, height: 10)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal)

                Text("Frets: " + frets.map { $0 < 0 ? "x" : "\($0)" }.joined(separator: " "))
                    .font(.system(.subheadline, design: .monospaced))
                    .foregroundColor(palette.onSurfaceVariant)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal)

                if let cid = customId {
                    Button(role: .destructive) {
                        state.repository.deleteCustomChord(id: cid)
                        dismiss()
                    } label: {
                        Label("Delete this chord", systemImage: "trash")
                    }
                }

                Spacer()
            }
            .padding(.top)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(customId != nil ? "Edit Chord" : "Design Chord")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Save") {
                        let custom = CustomChord(
                            id: customId ?? UUID().uuidString,
                            name: chordName.isEmpty ? "My Chord" : chordName,
                            frets: frets.map(String.init).joined(separator: ","),
                            baseFret: baseFret
                        )
                        state.repository.upsertCustomChord(custom)
                        dismiss()
                    }
                    .bold()
                }
            }
        }
    }
}
