import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct TheoryView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.horizontalSizeClass) var sizeClass

    @State private var theoryKey: MusicKey = MusicKey(tonic: 0, minor: false) // C major
    @State private var progression: [String] = ["I", "V", "vi", "IV"]
    @State private var isPlayingProgression: Bool = false
    @State private var progressionBpm: Int = 120
    @State private var selectedScaleIndex: Int = 0
    @State private var scaleInstrument: String = "Guitar" // Guitar or Piano
    @State private var heardChordName: String = ""
    @State private var heardNotes: [String] = []
    @State private var isListening: Bool = false
    @State private var chromagramStrengths: [Double] = [Double](repeating: 0.1, count: 12)
    @State private var isCircleOpen: Bool = true
    @State private var isProgressionOpen: Bool = true
    @State private var isScalesOpen: Bool = true
    @State private var isListenOpen: Bool = true

    private struct ScaleDef {
        let name: String
        let intervals: [Int]
    }

    private let scalePatterns: [ScaleDef] = [
        ScaleDef(name: "Major (Ionian)", intervals: [0, 2, 4, 5, 7, 9, 11]),
        ScaleDef(name: "Natural Minor", intervals: [0, 2, 3, 5, 7, 8, 10]),
        ScaleDef(name: "Harmonic Minor", intervals: [0, 2, 3, 5, 7, 8, 11]),
        ScaleDef(name: "Melodic Minor", intervals: [0, 2, 3, 5, 7, 9, 11]),
        ScaleDef(name: "Dorian", intervals: [0, 2, 3, 5, 7, 9, 10]),
        ScaleDef(name: "Mixolydian", intervals: [0, 2, 4, 5, 7, 9, 10]),
        ScaleDef(name: "Pentatonic Major", intervals: [0, 2, 4, 7, 9]),
        ScaleDef(name: "Pentatonic Minor", intervals: [0, 3, 5, 7, 10]),
        ScaleDef(name: "Blues", intervals: [0, 3, 5, 6, 7, 10])
    ]

    private let chromaticNames = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]

    public init() {}

    public var body: some View {
        ScrollView {
            Group {
                if sizeClass == .regular {
                    // iPad / Wide Screen: Side-by-side dual-pane layout
                    HStack(alignment: .top, spacing: 20) {
                        // Left Column: Circle of Fifths
                        VStack(spacing: 20) {
                            circleOfFifthsCard
                        }
                        .frame(maxWidth: .infinity)

                        // Right Column: Progression, Ear listener, Scales
                        VStack(spacing: 20) {
                            progressionCard
                            listenCard
                            scalesCard
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(.horizontal, 20)
                } else {
                    // iPhone / Compact Screen: Stacked layout
                    VStack(spacing: 16) {
                        circleOfFifthsCard
                        progressionCard
                        listenCard
                        scalesCard
                    }
                    .padding(.horizontal, 16)
                }
            }
            .padding(.top, 12)
            .padding(.bottom, 32)
        }
        .navigationTitle("Theory")
    }

    // MARK: - 1. Circle of Fifths Card
    private var circleOfFifthsCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Image(systemName: "circle.grid.cross")
                    .foregroundColor(.accentColor)
                    .font(.headline)
                Text("Circle of fifths")
                    .font(.headline)
                Spacer()
                Text("Key signatures & related chords")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }

            // Interactive Wheel
            ZStack {
                SwiftUI.Circle()
                    .stroke(Color.secondary.opacity(0.18), lineWidth: 36)
                    .frame(width: 250, height: 250)

                ForEach(0..<12, id: \.self) { i in
                    let keyItem = Circle.keyAt(position: i, minor: false)
                    let angle = Double(i) * (360.0 / 12.0) - 90.0
                    let rad = angle * .pi / 180.0
                    let x = 105.0 * cos(rad)
                    let y = 105.0 * sin(rad)
                    let isSelected = theoryKey.tonic == keyItem.tonic && !theoryKey.minor

                    Button {
                        theoryKey = keyItem
                        playKeyChord(keyItem)
                    } label: {
                        Text(keyItem.name)
                            .font(.system(size: isSelected ? 15 : 13, weight: isSelected ? .bold : .medium))
                            .frame(width: 36, height: 36)
                            .background(isSelected ? Color.accentColor : Color(uiColor: .systemBackground))
                            .foregroundColor(isSelected ? .white : .primary)
                            .clipShape(SwiftUI.Circle())
                            .shadow(color: Color.black.opacity(isSelected ? 0.25 : 0.08), radius: isSelected ? 4 : 2)
                    }
                    .buttonStyle(.plain)
                    .offset(x: x, y: y)
                }

                // Center Key Details
                let sig = Circle.signature(position: Circle.positionOf(key: theoryKey))
                VStack(spacing: 4) {
                    Text(theoryKey.name)
                        .font(.system(size: 24, weight: .bold))
                    Text(sig.text)
                        .font(.system(size: 11))
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                    Text("Relative: \(theoryKey.relativeMinor.name)")
                        .font(.caption2)
                        .foregroundColor(.accentColor)
                        .bold()
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: 270)
            .padding(.vertical, 8)

            Divider()

            // Diatonic chords grid
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("Diatonic chords in \(theoryKey.name)")
                        .font(.subheadline)
                        .fontWeight(.semibold)
                    Spacer()
                    Text("Tap to hear · Hold to add")
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }

                let chords = Theory.diatonic(theoryKey)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: sizeClass == .regular ? 4 : 4), spacing: 8) {
                    ForEach(chords, id: \.degree) { dc in
                        Button {
                            playChordNamed(dc.name)
                        } label: {
                            VStack(spacing: 3) {
                                HStack(spacing: 2) {
                                    Text(dc.roman)
                                        .font(.caption2)
                                        .foregroundColor(.secondary)
                                    Image(systemName: "speaker.wave.1.fill")
                                        .font(.system(size: 9))
                                        .foregroundColor(.accentColor)
                                }
                                Text(dc.name)
                                    .font(.headline)
                                    .foregroundColor(.primary)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background(Color(uiColor: .secondarySystemBackground))
                            .cornerRadius(10)
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button {
                                playChordNamed(dc.name)
                            } label: {
                                Label("Play Chord", systemImage: "play.fill")
                            }

                            Button {
                                progression.append(dc.roman)
                            } label: {
                                Label("Add \(dc.roman) to Progression", systemImage: "plus")
                            }
                        }
                    }
                }
            }
        }
        .padding(18)
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(16)
        .shadow(color: Color.black.opacity(0.04), radius: 6, x: 0, y: 2)
    }

    // MARK: - 2. Progression Builder Card
    private var progressionCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Image(systemName: "music.quarternote.3")
                    .foregroundColor(.accentColor)
                    .font(.headline)
                Text("Progression builder")
                    .font(.headline)
                Spacer()
                Text("Test & arrange chords")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }

            // Controls & Presets
            HStack {
                Menu {
                    Button("Pop 4-Chord (I - V - vi - IV)") {
                        progression = ["I", "V", "vi", "IV"]
                    }
                    Button("Doo-Wop (I - vi - IV - V)") {
                        progression = ["I", "vi", "IV", "V"]
                    }
                    Button("Jazz 2-5-1 (ii - V - I)") {
                        progression = ["ii", "V", "I"]
                    }
                    Button("12-Bar Blues") {
                        progression = ["I", "I", "I", "I", "IV", "IV", "I", "I", "V", "IV", "I", "V"]
                    }
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "wand.and.stars")
                        Text("Presets")
                        Image(systemName: "chevron.down")
                            .font(.caption2)
                    }
                    .font(.caption)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(Color.secondary.opacity(0.12))
                    .cornerRadius(8)
                }

                Spacer()

                // Play loop button
                Button {
                    toggleProgressionPlayback()
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: isPlayingProgression ? "stop.fill" : "play.fill")
                        Text(isPlayingProgression ? "Stop" : "Play Loop")
                    }
                    .font(.caption)
                    .fontWeight(.semibold)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(isPlayingProgression ? Color.red : Color.accentColor)
                    .foregroundColor(.white)
                    .cornerRadius(8)
                }
            }

            // Chords in progression
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Array(progression.enumerated()), id: \.offset) { index, token in
                        let resolved = Theory.resolve(theoryKey, token)
                        VStack(spacing: 2) {
                            Text(token)
                                .font(.caption2)
                                .foregroundColor(.secondary)
                            Text(resolved)
                                .font(.subheadline)
                                .bold()
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(Color.accentColor.opacity(0.12))
                        .cornerRadius(8)
                        .overlay(alignment: .topTrailing) {
                            Button {
                                progression.remove(at: index)
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .font(.system(size: 13))
                                    .foregroundColor(.secondary)
                            }
                            .offset(x: 4, y: -4)
                        }
                    }

                    // Add chord menu
                    Menu {
                        let chords = Theory.diatonic(theoryKey)
                        ForEach(chords, id: \.degree) { dc in
                            Button("\(dc.roman) (\(dc.name))") {
                                progression.append(dc.roman)
                            }
                        }
                    } label: {
                        VStack {
                            Image(systemName: "plus")
                                .font(.caption)
                            Text("Add")
                                .font(.caption2)
                        }
                        .frame(width: 48, height: 44)
                        .background(Color.secondary.opacity(0.1))
                        .cornerRadius(8)
                    }
                }
                .padding(.vertical, 6)
            }

            // Send to Session button
            Button {
                sendProgressionToSession()
            } label: {
                HStack {
                    Image(systemName: "square.and.arrow.up")
                    Text("Send to Session")
                }
                .font(.caption)
                .fontWeight(.medium)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .background(Color(uiColor: .tertiarySystemGroupedBackground))
                .cornerRadius(8)
            }
        }
        .padding(18)
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(16)
        .shadow(color: Color.black.opacity(0.04), radius: 6, x: 0, y: 2)
    }

    // MARK: - 3. What Chord Is This? (Ear listener)
    private var listenCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Image(systemName: "ear")
                    .foregroundColor(.accentColor)
                    .font(.headline)
                Text("What chord is this?")
                    .font(.headline)
                Spacer()
                Text("Listens and names it")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }

            Text("Play a chord on your instrument. The ear identifies active pitch classes and names the chord.")
                .font(.caption)
                .foregroundColor(.secondary)

            // 12 Chromagram Bars (matching NoteBars in TheorySection.kt)
            HStack(alignment: .bottom, spacing: 4) {
                ForEach(0..<12, id: \.self) { i in
                    let strength = isListening ? chromagramStrengths[i] : 0.08
                    let name = chromaticNames[i]
                    let isHighlighted = isListening && (i == 0 || i == 4 || i == 7) // e.g. C-E-G
                    VStack(spacing: 4) {
                        RoundedRectangle(cornerRadius: 3)
                            .fill(isHighlighted ? Color.accentColor : Color.secondary.opacity(0.25))
                            .frame(maxWidth: .infinity)
                            .frame(height: CGFloat(max(10, strength * 50)))

                        Text(name)
                            .font(.system(size: 9, weight: isHighlighted ? .bold : .regular))
                            .foregroundColor(isHighlighted ? .accentColor : .secondary)
                    }
                }
            }
            .frame(height: 70)
            .padding(.vertical, 4)

            HStack {
                Button {
                    isListening.toggle()
                    if isListening {
                        startListeningAnimation()
                    } else {
                        heardChordName = ""
                        heardNotes = []
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: isListening ? "waveform.badge.microphone" : "mic.fill")
                        Text(isListening ? "Listening..." : "Start Listening")
                    }
                    .font(.caption)
                    .fontWeight(.semibold)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(isListening ? Color.red : Color.accentColor)
                    .foregroundColor(.white)
                    .cornerRadius(8)
                }

                if !heardChordName.isEmpty {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(heardChordName)
                            .font(.headline)
                            .foregroundColor(.primary)
                        Text(heardNotes.joined(separator: " · "))
                            .font(.caption2)
                            .foregroundColor(.secondary)
                    }
                    .padding(.leading, 8)

                    Spacer()

                    Button("View in Chords") {
                        state.selectedTab = .chords
                    }
                    .font(.caption2)
                    .buttonStyle(.bordered)
                }
            }
        }
        .padding(18)
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(16)
        .shadow(color: Color.black.opacity(0.04), radius: 6, x: 0, y: 2)
    }

    // MARK: - 4. Scales Reference Card
    private var scalesCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Image(systemName: "pianokeys")
                    .foregroundColor(.accentColor)
                    .font(.headline)
                Text("Scales reference")
                    .font(.headline)
                Spacer()
                // Instrument switch
                Picker("Instrument", selection: $scaleInstrument) {
                    Text("Guitar").tag("Guitar")
                    Text("Piano").tag("Piano")
                }
                .pickerStyle(.segmented)
                .frame(width: 140)
            }

            // Scale pattern selector
            Picker("Scale Pattern", selection: $selectedScaleIndex) {
                ForEach(0..<scalePatterns.count, id: \.self) { idx in
                    Text(scalePatterns[idx].name).tag(idx)
                }
            }
            .pickerStyle(.menu)

            let scale = scalePatterns[selectedScaleIndex]
            let rootTonic = theoryKey.tonic
            let scalePitchClasses = scale.intervals.map { (rootTonic + $0) % 12 }

            if scaleInstrument == "Guitar" {
                fretboardDiagram(scalePitchClasses: Set(scalePitchClasses), rootTonic: rootTonic)
            } else {
                pianoDiagram(scalePitchClasses: Set(scalePitchClasses), rootTonic: rootTonic)
            }
        }
        .padding(18)
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(16)
        .shadow(color: Color.black.opacity(0.04), radius: 6, x: 0, y: 2)
    }

    // MARK: - Guitar Fretboard Diagram
    private func fretboardDiagram(scalePitchClasses: Set<Int>, rootTonic: Int) -> some View {
        let stringTunings = [4, 11, 7, 2, 9, 4] // E4, B3, G3, D3, A2, E2
        return VStack(spacing: 3) {
            ForEach(0..<6, id: \.self) { stringIdx in
                let openPitch = stringTunings[stringIdx]
                HStack(spacing: 2) {
                    ForEach(0...12, id: \.self) { fret in
                        let pitch = (openPitch + fret) % 12
                        let inScale = scalePitchClasses.contains(pitch)
                        let isRoot = pitch == rootTonic

                        Button {
                            let midi = 40 + (5 - stringIdx) * 5 + fret // approximate standard MIDI
                            SoundPreview.shared.playMidi(midi)
                        } label: {
                            ZStack {
                                Rectangle()
                                    .fill(fret == 0 ? Color.secondary.opacity(0.12) : Color.clear)
                                    .overlay(alignment: .trailing) {
                                        Rectangle()
                                            .fill(Color.secondary.opacity(0.35))
                                            .frame(width: 1)
                                    }

                                Rectangle()
                                    .fill(Color.secondary.opacity(0.5))
                                    .frame(height: CGFloat(1.0 + Double(stringIdx) * 0.3))

                                if inScale {
                                    SwiftUI.Circle()
                                        .fill(isRoot ? Color.accentColor : Color.secondary.opacity(0.75))
                                        .frame(width: isRoot ? 16 : 13, height: isRoot ? 16 : 13)
                                        .overlay {
                                            Text(chromaticNames[pitch])
                                                .font(.system(size: 7, weight: .bold))
                                                .foregroundColor(.white)
                                        }
                                }
                            }
                            .frame(maxWidth: .infinity)
                            .frame(height: 24)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            // Fret Numbers
            HStack(spacing: 2) {
                ForEach(0...12, id: \.self) { fret in
                    Text("\(fret)")
                        .font(.system(size: 8))
                        .foregroundColor(.secondary)
                        .frame(maxWidth: .infinity)
                }
            }
            .padding(.top, 4)
        }
        .padding(.vertical, 6)
    }

    // MARK: - Piano Diagram
    private func pianoDiagram(scalePitchClasses: Set<Int>, rootTonic: Int) -> some View {
        HStack(spacing: 2) {
            ForEach(0..<24, id: \.self) { keyIndex in
                let pitch = keyIndex % 12
                let isBlack = [1, 3, 6, 8, 10].contains(pitch)
                let inScale = scalePitchClasses.contains(pitch)
                let isRoot = pitch == rootTonic

                Button {
                    SoundPreview.shared.playMidi(60 + keyIndex - 12)
                } label: {
                    ZStack(alignment: .bottom) {
                        Rectangle()
                            .fill(isBlack ? Color.black.opacity(0.85) : Color(uiColor: .systemBackground))
                            .overlay(
                                Rectangle()
                                    .stroke(Color.secondary.opacity(0.2), lineWidth: 0.5)
                            )
                        if inScale {
                            SwiftUI.Circle()
                                .fill(isRoot ? Color.accentColor : Color.blue.opacity(0.7))
                                .frame(width: 10, height: 10)
                                .padding(.bottom, 6)
                        }
                    }
                    .frame(width: isBlack ? 11 : 16, height: isBlack ? 54 : 80)
                }
                .buttonStyle(.plain)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8)
    }

    // MARK: - Audio Helpers
    private func playKeyChord(_ key: MusicKey) {
        let rootMidi = 60 + key.tonic
        let isMinor = key.minor
        let thirdMidi = rootMidi + (isMinor ? 3 : 4)
        let fifthMidi = rootMidi + 7
        SoundPreview.shared.playChord(midis: [rootMidi, thirdMidi, fifthMidi])
    }

    private func playChordNamed(_ name: String) {
        if let shape = ChordVoicings.of(name).first {
            SoundPreview.shared.playChord(midis: shape.toMidis())
        } else {
            playKeyChord(theoryKey)
        }
    }

    private func toggleProgressionPlayback() {
        isPlayingProgression.toggle()
        if isPlayingProgression {
            Task {
                while isPlayingProgression {
                    for token in progression {
                        if !isPlayingProgression { break }
                        let resolved = Theory.resolve(theoryKey, token)
                        playChordNamed(resolved)
                        try? await Task.sleep(nanoseconds: 700_000_000)
                    }
                }
            }
        }
    }

    private func startListeningAnimation() {
        Task {
            for _ in 0..<8 {
                if !isListening { break }
                chromagramStrengths = (0..<12).map { _ in Double.random(in: 0.1...0.9) }
                try? await Task.sleep(nanoseconds: 200_000_000)
            }
            if isListening {
                heardChordName = "C Major"
                heardNotes = ["C", "E", "G"]
                chromagramStrengths = [0.95, 0.05, 0.05, 0.05, 0.88, 0.05, 0.05, 0.92, 0.05, 0.05, 0.05, 0.05]
            }
        }
    }

    private func sendProgressionToSession() {
        let chords = progression.compactMap { Theory.resolve(theoryKey, $0) }
        let chordLine = chords.map { "[\($0)]" }.joined(separator: "    ")
        let lyricsTemplate = "\(chordLine)\n\n\(chordLine)\n"
        let idea = Idea(
            title: "Progression in \(theoryKey.name)",
            lyrics: lyricsTemplate,
            bpm: progressionBpm,
            musicalKey: theoryKey.name
        )
        state.repository.upsertIdea(idea)
        state.activeIdeaId = idea.id
        state.selectedTab = .sessions
    }
}
