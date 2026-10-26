import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct ChordsHomeView: View {
    @State private var selectedRoot = "C"
    @State private var selectedQuality = ""
    @State private var showCircle = false
    @State private var showProgression = false
    @State private var showEar = false
    @State private var showScales = false

    public init() {}

    private var currentChordName: String {
        return selectedRoot + selectedQuality
    }

    private var shapes: [ChordShape] {
        return ChordVoicings.of(currentChordName)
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
                            .background(selectedRoot == r ? Color.accentColor : Color.secondary.opacity(0.12))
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
                            .background(selectedQuality == q.symbol ? Color.accentColor : Color.secondary.opacity(0.12))
                            .foregroundColor(selectedQuality == q.symbol ? .white : .primary)
                            .cornerRadius(6)
                        }
                    }
                    .padding(.horizontal)
                }

                // Chord Display Card
                VStack(spacing: 12) {
                    Text(currentChordName)
                        .font(.system(size: 36, weight: .bold))

                    let notes = ChordTheory.notes(currentChordName)
                    Text(notes.joined(separator: " · "))
                        .font(.subheadline)
                        .foregroundColor(.secondary)

                    // Fingerings
                    if shapes.isEmpty {
                        Text("No built-in fingering diagram.")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    } else {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 16) {
                                ForEach(Array(shapes.enumerated()), id: \.offset) { idx, shape in
                                    fretboardCard(shape: shape, index: idx)
                                }
                            }
                            .padding(.horizontal)
                        }
                    }
                }
                .padding()
                .background(Color(uiColor: .secondarySystemBackground))
                .cornerRadius(12)
                .padding(.horizontal)

                // 4 Theory Cards
                VStack(spacing: 10) {
                    theoryCard(title: "Circle of Fifths", subtitle: "Keys, signatures, and neighbor chords", icon: "circle.circle") {
                        showCircle = true
                    }
                    theoryCard(title: "Progression Builder", subtitle: "Build and hear Roman numeral progressions", icon: "music.note") {
                        showProgression = true
                    }
                    theoryCard(title: "What Chord Is This?", subtitle: "Identify chord from notes or frets", icon: "ear") {
                        showEar = true
                    }
                    theoryCard(title: "Scales Explorer", subtitle: "12 scales along fretboard and piano", icon: "music.quarternote.3") {
                        showScales = true
                    }
                }
                .padding(.horizontal)
            }
            .padding(.vertical)
        }
        .navigationTitle("Chords")
        .sheet(isPresented: $showCircle) {
            NavigationStack {
                CircleOfFifthsView()
            }
        }
    }

    private func fretboardCard(shape: ChordShape, index: Int) -> some View {
        VStack(spacing: 6) {
            Text(shape.toText())
                .font(.system(.caption, design: .monospaced))
                .foregroundColor(.secondary)

            // Diagram representation
            VStack(spacing: 4) {
                ForEach(0..<6) { s in
                    HStack(spacing: 4) {
                        Text(TabDoc.stringNames[5 - s])
                            .font(.system(size: 9, design: .monospaced))
                            .frame(width: 12)
                        let fret = shape.frets[5 - s]
                        Text(fret >= 0 ? "\(fret)" : "x")
                            .font(.system(size: 10, weight: .bold, design: .monospaced))
                            .frame(width: 24, height: 16)
                            .background(fret >= 0 ? Color.accentColor.opacity(0.18) : Color.clear)
                            .cornerRadius(3)
                    }
                }
            }
            .padding(8)
            .background(Color(uiColor: .tertiarySystemBackground))
            .cornerRadius(8)
        }
    }

    private func theoryCard(title: String, subtitle: String, icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack {
                Image(systemName: icon)
                    .font(.title2)
                    .foregroundColor(.accentColor)
                    .frame(width: 32)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(.headline)
                        .foregroundColor(.primary)
                    Text(subtitle)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                Spacer()
                Image(systemName: "chevron.right")
                    .foregroundColor(.secondary)
            }
            .padding()
            .background(Color(uiColor: .secondarySystemBackground))
            .cornerRadius(10)
        }
    }
}

public struct CircleOfFifthsView: View {
    @Environment(\.dismiss) var dismiss

    public var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                Text("Circle of Fifths")
                    .font(.title2).bold()

                ForEach(0..<12) { i in
                    let major = Circle.keyAt(position: i, minor: false)
                    let minor = Circle.keyAt(position: i, minor: true)
                    let sig = Circle.signature(position: i)

                    HStack {
                        Text(major.name)
                            .font(.headline)
                            .frame(width: 40, alignment: .leading)
                        Text(minor.name)
                            .font(.subheadline)
                            .foregroundColor(.secondary)
                            .frame(width: 50, alignment: .leading)
                        Spacer()
                        Text(sig.text)
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    .padding(.vertical, 4)
                    Divider()
                }
            }
            .padding()
        }
        .navigationTitle("Circle of Fifths")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { dismiss() }
            }
        }
    }
}
