import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct ChordsHomeView: View {
    @EnvironmentObject var state: AppState
    @State private var selectedRoot = "C"
    @State private var selectedQuality = ""
    @State private var showDesigner = false
    @State private var inspectingVoicing: ChordShape? = nil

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
            VStack(spacing: 20) {
                // Root Picker
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(ChordTheory.roots, id: \.self) { r in
                            Button(r) {
                                selectedRoot = r
                            }
                            .font(.subheadline)
                            .bold(selectedRoot == r)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(selectedRoot == r ? Color.accentColor : Color(uiColor: .tertiarySystemGroupedBackground))
                            .foregroundColor(selectedRoot == r ? .white : .primary)
                            .cornerRadius(8)
                        }
                    }
                    .padding(.horizontal)
                }

                // Quality Picker
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(ChordTheory.qualities, id: \.symbol) { q in
                            Button(q.label) {
                                selectedQuality = q.symbol
                            }
                            .font(.caption)
                            .bold(selectedQuality == q.symbol)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(selectedQuality == q.symbol ? Color.accentColor : Color(uiColor: .tertiarySystemGroupedBackground))
                            .foregroundColor(selectedQuality == q.symbol ? .white : .primary)
                            .cornerRadius(6)
                        }
                    }
                    .padding(.horizontal)
                }

                // Chord Title and notes
                VStack(spacing: 4) {
                    Text(currentChordName)
                        .font(.system(size: 32, weight: .bold))
                    let notes = ChordTheory.notes(currentChordName)
                    Text(notes.joined(separator: " · "))
                        .font(.caption)
                        .foregroundColor(.secondary)
                }

                // Horizontal Voicings Cards
                if voicings.isEmpty {
                    VStack(spacing: 8) {
                        Text("No built-in shapes for \(currentChordName).")
                            .font(.subheadline)
                            .foregroundColor(.secondary)
                        Button("Design \(currentChordName)") {
                            showDesigner = true
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    .padding()
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 14) {
                            ForEach(Array(voicings.enumerated()), id: \.offset) { idx, shape in
                                voicingCard(shape: shape, index: idx)
                            }
                        }
                        .padding(.horizontal)
                    }
                }

                Divider()
                    .padding(.horizontal)

                // "My Chords" Collapsible Section
                DisclosureGroup("My chords (\(customChords.count) saved)") {
                    if customChords.isEmpty {
                        Text("Chords you design are kept here, and replace built-in diagrams wherever that chord appears in your lyrics.")
                            .font(.caption)
                            .foregroundColor(.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, 8)
                    } else {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 90), spacing: 12)], spacing: 12) {
                            ForEach(customChords) { custom in
                                if let shape = ChordShape.fromText(custom.frets) {
                                    VStack(spacing: 4) {
                                        Text(custom.name)
                                            .font(.caption)
                                            .bold()
                                        miniChordDiagram(shape: shape)
                                            .frame(width: 80, height: 95)
                                    }
                                    .padding(6)
                                    .background(Color(uiColor: .tertiarySystemGroupedBackground))
                                    .cornerRadius(10)
                                }
                            }
                        }
                        .padding(.top, 8)
                    }
                }
                .padding(.horizontal)
            }
            .padding(.vertical)
        }
        .navigationTitle("Chords")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    showDesigner = true
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                        Text("Design")
                    }
                }
            }
        }
        .sheet(isPresented: $showDesigner) {
            ChordDesignerView(initialName: currentChordName)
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
                miniChordDiagram(shape: shape)
                    .frame(width: 120, height: 145)

                Text(voicingLabel(shape))
                    .font(.caption2)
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
            let padX: CGFloat = 14
            let padY: CGFloat = 16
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
                    .frame(width: 180, height: 220)
                    .padding()

                Text(voicingLabel(shape))
                    .font(.headline)

                Text(shape.frets.map { $0 < 0 ? "x" : "\($0)" }.joined(separator: " "))
                    .font(.subheadline)
                    .foregroundColor(.secondary)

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
    @State var frets: [Int] = [0, 1, 0, 2, 3, -1] // standard C shape [high E to low E]
    @State var baseFret: Int = 1

    public init(initialName: String = "Custom") {
        _chordName = State(initialValue: initialName)
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                HStack {
                    TextField("Chord Name", text: $chordName)
                        .font(.title2)
                        .bold()
                        .textFieldStyle(.roundedBorder)

                    Stepper("Fret: \(baseFret)", value: $baseFret, in: 1...12)
                        .font(.caption)
                }
                .padding(.horizontal)

                Text("Tap strings and frets to design your fingering:")
                    .font(.caption)
                    .foregroundColor(.secondary)

                // Interactive Fretboard
                VStack(spacing: 6) {
                    ForEach(0..<6, id: \.self) { s in
                        HStack(spacing: 6) {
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
                                    .font(.system(size: 12, weight: .bold))
                                    .frame(width: 28, height: 28)
                                    .background(frets[s] == -1 ? Color.secondary.opacity(0.2) : (frets[s] == 0 ? Color.green.opacity(0.2) : Color.accentColor))
                                    .foregroundColor(frets[s] > 0 ? .white : .primary)
                                    .clipShape(SwiftUI.Circle())
                            }

                            // Frets
                            ForEach(0..<5, id: \.self) { f in
                                let targetFret = baseFret + f
                                Button {
                                    frets[s] = targetFret
                                } label: {
                                    ZStack {
                                        Rectangle()
                                            .fill(frets[s] == targetFret ? Color.accentColor : Color.secondary.opacity(0.12))
                                            .frame(height: 28)
                                        if frets[s] == targetFret {
                                            SwiftUI.Circle()
                                                .fill(Color.white)
                                                .frame(width: 8, height: 8)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal)

                Spacer()
            }
            .padding(.top)
            .navigationTitle("Design Chord")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Save") {
                        let custom = CustomChord(name: chordName, frets: frets.map(String.init).joined(separator: " "), baseFret: baseFret)
                        state.repository.upsertCustomChord(custom)
                        dismiss()
                    }
                    .bold()
                }
            }
        }
    }
}
