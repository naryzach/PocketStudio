import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct ChordsHomeView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.horizontalSizeClass) var sizeClass

    @State private var selectedRoot = "C"
    @State private var selectedQuality = ""
    @State private var showDesigner = false
    @State private var designerTarget: DesignTarget? = nil
    @State private var inspectingVoicing: ChordShape? = nil

    public struct DesignTarget: Identifiable {
        public let id = UUID()
        public let shape: ChordShape?
        public let name: String
        public let customId: String?
    }

    public init() {}

    private var currentChordName: String {
        return selectedRoot + selectedQuality
    }

    private var voicings: [ChordShape] {
        return ChordVoicings.of(currentChordName)
    }

    private var customChords: [CustomChord] {
        return state.repository.customChords
    }

    public var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                // Root Picker
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(ChordTheory.roots, id: \.self) { r in
                            Button(r) {
                                selectedRoot = r
                            }
                            .font(.subheadline)
                            .bold(selectedRoot == r)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(selectedRoot == r ? Color.accentColor : Color(uiColor: .tertiarySystemGroupedBackground))
                            .foregroundColor(selectedRoot == r ? .white : .primary)
                            .cornerRadius(10)
                        }
                    }
                    .padding(.horizontal, 16)
                }

                // Quality Picker
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(ChordTheory.qualities, id: \.symbol) { q in
                            Button(q.label) {
                                selectedQuality = q.symbol
                            }
                            .font(.subheadline)
                            .bold(selectedQuality == q.symbol)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(selectedQuality == q.symbol ? Color.accentColor : Color(uiColor: .tertiarySystemGroupedBackground))
                            .foregroundColor(selectedQuality == q.symbol ? .white : .primary)
                            .cornerRadius(8)
                        }
                    }
                    .padding(.horizontal, 16)
                }

                // Chord Title and notes with Play all button
                HStack(alignment: .lastTextBaseline, spacing: 12) {
                    Text(currentChordName)
                        .font(.system(size: 34, weight: .bold))
                        .foregroundColor(.accentColor)

                    let notes = ChordTheory.notes(currentChordName)
                    if !notes.isEmpty {
                        Text(notes.joined(separator: "  "))
                            .font(.headline)
                            .foregroundColor(.secondary)
                    }

                    Spacer()

                    if let firstVoicing = voicings.first {
                        Button {
                            SoundPreview.shared.playChord(midis: firstVoicing.toMidis())
                        } label: {
                            Label("Strum", systemImage: "speaker.wave.2.fill")
                                .font(.subheadline)
                                .bold()
                        }
                        .buttonStyle(.bordered)
                    }
                }
                .padding(.horizontal, 16)

                // Voicings Grid / Row
                if voicings.isEmpty {
                    VStack(spacing: 10) {
                        Text("No ready-made fingerings for \(currentChordName). You can design one yourself.")
                            .font(.subheadline)
                            .foregroundColor(.secondary)
                            .multilineTextAlignment(.center)
                        Button("Design \(currentChordName)") {
                            designerTarget = DesignTarget(shape: nil, name: currentChordName, customId: nil)
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    .padding()
                } else {
                    if sizeClass == .regular {
                        // iPad responsive adaptive grid
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 160), spacing: 16)], spacing: 16) {
                            ForEach(Array(voicings.enumerated()), id: \.offset) { idx, shape in
                                voicingCard(shape: shape, index: idx)
                            }
                        }
                        .padding(.horizontal, 16)
                    } else {
                        // iPhone horizontal scroll
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 14) {
                                ForEach(Array(voicings.enumerated()), id: \.offset) { idx, shape in
                                    voicingCard(shape: shape, index: idx)
                                }
                            }
                            .padding(.horizontal, 16)
                        }
                    }
                }

                Divider()
                    .padding(.horizontal, 16)
                    .padding(.vertical, 4)

                // "My Chords" Collapsible Section
                DisclosureGroup("My chords (\(customChords.count) saved)") {
                    if customChords.isEmpty {
                        Text("Chords you design are kept here, and used for their name wherever it shows in your lyrics.")
                            .font(.caption)
                            .foregroundColor(.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, 8)
                    } else {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 120), spacing: 12)], spacing: 12) {
                            ForEach(customChords) { custom in
                                if let shape = ChordShape.fromText(custom.frets) {
                                    VStack(spacing: 6) {
                                        HStack {
                                            Text(custom.name)
                                                .font(.caption)
                                                .bold()
                                            Spacer()
                                            Button {
                                                SoundPreview.shared.playChord(midis: shape.toMidis())
                                            } label: {
                                                Image(systemName: "speaker.wave.2")
                                                    .font(.caption2)
                                                    .foregroundColor(.accentColor)
                                            }
                                        }

                                        miniChordDiagram(shape: shape)
                                            .frame(height: 110)

                                        Button("Edit") {
                                            designerTarget = DesignTarget(shape: shape, name: custom.name, customId: custom.id)
                                        }
                                        .font(.caption2)
                                        .buttonStyle(.bordered)
                                    }
                                    .padding(8)
                                    .background(Color(uiColor: .tertiarySystemGroupedBackground))
                                    .cornerRadius(10)
                                }
                            }
                        }
                        .padding(.top, 8)
                    }
                }
                .padding(.horizontal, 16)
            }
            .padding(.vertical, 12)
        }
        .navigationTitle("Chords")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    designerTarget = DesignTarget(shape: nil, name: currentChordName, customId: nil)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        Text("Design")
                    }
                }
            }
        }
        .sheet(item: $designerTarget) { target in
            ChordDesignerView(initialName: target.name, initialShape: target.shape, customId: target.customId)
        }
        .sheet(item: $inspectingVoicing) { shape in
            voicingDetailSheet(shape)
        }
    }

    private func voicingCard(shape: ChordShape, index: Int) -> some View {
        Button {
            inspectingVoicing = shape
        } label: {
            VStack(spacing: 6) {
                HStack {
                    Text(voicingLabel(shape))
                        .font(.caption2)
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                    Spacer()
                    Button {
                        SoundPreview.shared.playChord(midis: shape.toMidis())
                    } label: {
                        Image(systemName: "speaker.wave.2")
                            .font(.caption)
                            .foregroundColor(.accentColor)
                            .padding(4)
                    }
                    .buttonStyle(.plain)
                }

                miniChordDiagram(shape: shape)
                    .frame(height: 130)

                Text(shape.frets.map { $0 < 0 ? "x" : "\($0)" }.joined(separator: " "))
                    .font(.system(size: 10, design: .monospaced))
                    .foregroundColor(.secondary)
            }
            .padding(10)
            .background(Color(uiColor: .secondarySystemGroupedBackground))
            .cornerRadius(12)
            .shadow(color: Color.black.opacity(0.04), radius: 4, y: 2)
        }
        .buttonStyle(.plain)
    }

    private func voicingLabel(_ shape: ChordShape) -> String {
        if let barre = shape.barre() {
            return "Barre at fret \(barre.fret)"
        }
        if shape.frets.contains(0) || shape.baseFret == 1 {
            return "Open"
        }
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
                // Nut or fret indicator
                if shape.baseFret == 1 {
                    Rectangle()
                        .fill(Color.primary)
                        .frame(width: w - padX * 2, height: 4)
                        .position(x: w / 2, y: padY)
                } else {
                    Text("\(shape.baseFret)fr")
                        .font(.system(size: 9, weight: .bold))
                        .position(x: padX - 8, y: padY + fretSpacing / 2)
                }

                // Frets
                ForEach(0..<6, id: \.self) { f in
                    let y = padY + CGFloat(f) * fretSpacing
                    Path { p in
                        p.move(to: CGPoint(x: padX, y: y))
                        p.addLine(to: CGPoint(x: w - padX, y: y))
                    }
                    .stroke(Color.secondary.opacity(0.3), lineWidth: 1)
                }

                // Strings
                ForEach(0..<6, id: \.self) { s in
                    let x = padX + CGFloat(s) * stringSpacing
                    Path { p in
                        p.move(to: CGPoint(x: x, y: padY))
                        p.addLine(to: CGPoint(x: x, y: h - padY))
                    }
                    .stroke(Color.secondary.opacity(0.4), lineWidth: 1)
                }

                // Barre line
                if let barre = shape.barre() {
                    let fretOffset = CGFloat(barre.fret - shape.baseFret)
                    let y = padY + (fretOffset + 0.5) * fretSpacing
                    let startX = padX + CGFloat(barre.from) * stringSpacing
                    let endX = padX + CGFloat(barre.to) * stringSpacing
                    Capsule()
                        .fill(Color.accentColor)
                        .frame(width: endX - startX + 12, height: 10)
                        .position(x: (startX + endX) / 2, y: y)
                }

                // Finger markers
                ForEach(0..<6, id: \.self) { s in
                    let fret = shape.frets[s]
                    let x = padX + CGFloat(s) * stringSpacing
                    if fret == 0 {
                        SwiftUI.Circle()
                            .stroke(Color.primary, lineWidth: 1.5)
                            .frame(width: 7, height: 7)
                            .position(x: x, y: padY - 8)
                    } else if fret < 0 {
                        Text("×")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(.secondary)
                            .position(x: x, y: padY - 8)
                    } else if shape.barre() == nil || fret != shape.barre()?.fret {
                        let fretOffset = CGFloat(fret - shape.baseFret)
                        let y = padY + (fretOffset + 0.5) * fretSpacing
                        SwiftUI.Circle()
                            .fill(Color.accentColor)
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
                    .font(.largeTitle)
                    .bold()

                miniChordDiagram(shape: shape)
                    .frame(width: 200, height: 240)
                    .padding()
                    .background(Color(uiColor: .secondarySystemBackground))
                    .cornerRadius(16)

                Text(voicingLabel(shape))
                    .font(.headline)

                Text(shape.frets.map { $0 < 0 ? "x" : "\($0)" }.joined(separator: " "))
                    .font(.system(.title3, design: .monospaced))
                    .foregroundColor(.secondary)

                HStack(spacing: 16) {
                    Button {
                        SoundPreview.shared.playChord(midis: shape.toMidis())
                    } label: {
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
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Done") {
                        inspectingVoicing = nil
                    }
                }
            }
        }
    }
}

// Support sheet presenting ChordShape
extension ChordShape: Identifiable {
    public var id: String {
        return "\(baseFret)-\(frets.map(String.init).joined(separator: "-"))"
    }
}

// MARK: - Interactive Chord Designer View
public struct ChordDesignerView: View {
    @Environment(\.dismiss) var dismiss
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

    private var currentShape: ChordShape {
        ChordShape(frets: frets, baseFret: baseFret)
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                HStack(spacing: 12) {
                    TextField("Chord Name", text: $chordName)
                        .font(.title2)
                        .bold()
                        .textFieldStyle(.roundedBorder)

                    Stepper("Base: \(baseFret)", value: $baseFret, in: 1...15)
                        .font(.subheadline)
                }
                .padding(.horizontal)

                HStack {
                    Text("Tap strings and frets to design your fingering:")
                        .font(.caption)
                        .foregroundColor(.secondary)
                    Spacer()
                    Button {
                        SoundPreview.shared.playChord(midis: currentShape.toMidis())
                    } label: {
                        Label("Strum", systemImage: "speaker.wave.2.fill")
                            .font(.caption)
                    }
                    .buttonStyle(.bordered)
                }
                .padding(.horizontal)

                // Interactive Fretboard
                VStack(spacing: 8) {
                    let stringNames = ["E", "A", "D", "G", "B", "e"]
                    ForEach(0..<6, id: \.self) { s in
                        HStack(spacing: 6) {
                            Text(stringNames[s])
                                .font(.caption)
                                .bold()
                                .foregroundColor(.secondary)
                                .frame(width: 14)

                            // String Mute/Open button
                            Button {
                                if frets[s] == -1 {
                                    frets[s] = 0
                                } else if frets[s] == 0 {
                                    frets[s] = baseFret
                                } else {
                                    frets[s] = -1
                                }
                            } label: {
                                Text(frets[s] == -1 ? "×" : (frets[s] == 0 ? "O" : "\(frets[s])"))
                                    .font(.system(size: 13, weight: .bold))
                                    .frame(width: 32, height: 32)
                                    .background(frets[s] == -1 ? Color.secondary.opacity(0.2) : (frets[s] == 0 ? Color.green.opacity(0.2) : Color.accentColor))
                                    .foregroundColor(frets[s] > 0 ? .white : .primary)
                                    .clipShape(SwiftUI.Circle())
                            }

                            // Frets
                            ForEach(0..<5, id: \.self) { f in
                                let targetFret = baseFret + f
                                Button {
                                    if frets[s] == targetFret {
                                        frets[s] = 0
                                    } else {
                                        frets[s] = targetFret
                                    }
                                } label: {
                                    ZStack {
                                        Rectangle()
                                            .fill(frets[s] == targetFret ? Color.accentColor : Color.secondary.opacity(0.12))
                                            .frame(height: 32)
                                            .cornerRadius(4)
                                        if frets[s] == targetFret {
                                            SwiftUI.Circle()
                                                .fill(Color.white)
                                                .frame(width: 10, height: 10)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal)

                HStack {
                    Text("Frets: " + frets.map { $0 < 0 ? "x" : "\($0)" }.joined(separator: " "))
                        .font(.system(.subheadline, design: .monospaced))
                        .foregroundColor(.secondary)
                    Spacer()
                }
                .padding(.horizontal)

                if customId != nil {
                    Button(role: .destructive) {
                        if let cid = customId {
                            state.repository.deleteCustomChord(id: cid)
                            dismiss()
                        }
                    } label: {
                        Label("Delete this chord", systemImage: "trash")
                            .foregroundColor(.red)
                    }
                    .padding(.top, 12)
                }

                Spacer()
            }
            .padding(.top)
            .navigationTitle(customId != nil ? "Edit Chord" : "Design Chord")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Cancel") { dismiss() }
                }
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
