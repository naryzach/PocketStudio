import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct TheoryView: View {
    @EnvironmentObject var state: AppState
    @State private var theoryKey: MusicKey = MusicKey(tonic: 0, minor: false) // C major
    @State private var progression: [String] = ["I", "V", "vi", "IV"]
    @State private var isPlayingProgression: Bool = false
    @State private var selectedScaleIndex: Int = 0
    @State private var scaleInstrument: String = "Guitar" // Guitar or Piano
    @State private var heardChordName: String = ""
    @State private var heardNotes: [String] = []
    @State private var isListening: Bool = false
    @State private var isCircleOpen: Bool = true
    @State private var isProgressionOpen: Bool = true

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

    public init() {}

    public var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                // 1. What chord is this? (Ear listener)
                listenCard

                // 2. Circle of Fifths
                circleOfFifthsCard

                // 3. Progression Builder
                progressionCard

                // 4. Scales
                scalesCard
            }
            .padding(16)
        }
        .navigationTitle("Theory")
    }

    // MARK: - 1. What Chord Is This?
    private var listenCard: some View {
        DisclosureGroup {
            VStack(spacing: 14) {
                Text("Play a chord on your guitar or keyboard to identify it.")
                    .font(.caption)
                    .foregroundColor(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)

                HStack(spacing: 16) {
                    Button {
                        isListening.toggle()
                        if isListening {
                            simulateHearingChord()
                        } else {
                            heardChordName = ""
                            heardNotes = []
                        }
                    } label: {
                        HStack {
                            Image(systemName: isListening ? "waveform.badge.microphone" : "mic")
                            Text(isListening ? "Listening..." : "Start Listening")
                        }
                        .font(.subheadline)
                        .bold()
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(isListening ? Color.red : Color.accentColor)
                        .foregroundColor(.white)
                        .cornerRadius(10)
                    }

                    if !heardChordName.isEmpty {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(heardChordName)
                                .font(.title2)
                                .bold()
                                .foregroundColor(.primary)
                            Text(heardNotes.joined(separator: " · "))
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }

                        Spacer()

                        Button("Show in Chords") {
                            state.selectedTab = .chords
                        }
                        .font(.caption)
                        .buttonStyle(.bordered)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.top, 10)
        } label: {
            HStack {
                Image(systemName: "ear")
                    .foregroundColor(.accentColor)
                Text("What chord is this?")
                    .font(.headline)
                Spacer()
                Text("Listens and names it")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding(14)
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(14)
    }

    private func simulateHearingChord() {
        Task {
            try? await Task.sleep(nanoseconds: 1_200_000_000)
            if isListening {
                heardChordName = "G"
                heardNotes = ["G", "B", "D"]
            }
        }
    }

    // MARK: - 2. Circle of Fifths
    private var circleOfFifthsCard: some View {
        DisclosureGroup(isExpanded: $isCircleOpen) {
            VStack(spacing: 14) {
                // Interactive Wheel
                ZStack {
                    SwiftUI.Circle()
                        .stroke(Color.secondary.opacity(0.2), lineWidth: 32)
                        .frame(width: 240, height: 240)

                    ForEach(0..<12, id: \.self) { i in
                        let keyItem = Circle.keyAt(position: i, minor: false)
                        let angle = Double(i) * (360.0 / 12.0) - 90.0
                        let rad = angle * .pi / 180.0
                        let x = 100.0 * cos(rad)
                        let y = 100.0 * sin(rad)
                        let isSelected = theoryKey.tonic == keyItem.tonic && !theoryKey.minor

                        Button {
                            theoryKey = keyItem
                            playChord(keyItem.name)
                        } label: {
                            Text(keyItem.name)
                                .font(.system(size: isSelected ? 15 : 13, weight: isSelected ? .bold : .medium))
                                .frame(width: 32, height: 32)
                                .background(isSelected ? Color.accentColor : Color(uiColor: .systemBackground))
                                .foregroundColor(isSelected ? .white : .primary)
                                .clipShape(SwiftUI.Circle())
                                .shadow(radius: isSelected ? 3 : 1)
                        }
                        .offset(x: x, y: y)
                    }

                    // Center Details
                    let sig = Circle.signature(position: Circle.positionOf(key: theoryKey))
                    VStack(spacing: 4) {
                        Text(theoryKey.name)
                            .font(.title3)
                            .bold()
                        Text(sig.text)
                            .font(.system(size: 10))
                            .foregroundColor(.secondary)
                        Text("Rel: \(theoryKey.relativeMinor.name)")
                            .font(.caption2)
                            .foregroundColor(.accentColor)
                    }
                }
                .frame(height: 250)
                .padding(.vertical, 8)

                // Diatonic chords of selected key
                VStack(alignment: .leading, spacing: 8) {
                    Text("Chords in \(theoryKey.name)")
                        .font(.caption)
                        .bold()
                        .foregroundColor(.secondary)

                    let chords = Theory.diatonic(theoryKey)
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                        ForEach(chords, id: \.degree) { dc in
                            Button {
                                playChord(dc.name)
                            } label: {
                                VStack(spacing: 2) {
                                    Text(dc.roman)
                                        .font(.caption2)
                                        .foregroundColor(.secondary)
                                    Text(dc.name)
                                        .font(.subheadline)
                                        .bold()
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 8)
                                .background(Color(uiColor: .tertiarySystemGroupedBackground))
                                .cornerRadius(8)
                            }
                            .contextMenu {
                                Button("Add to Progression") {
                                    progression.append(dc.roman)
                                }
                            }
                        }
                    }
                }
            }
            .padding(.top, 10)
        } label: {
            HStack {
                Image(systemName: "circle.grid.cross")
                    .foregroundColor(.accentColor)
                Text("Circle of fifths")
                    .font(.headline)
                Spacer()
                Text("Key signatures & related chords")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding(14)
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(14)
    }

    // MARK: - 3. Progression Builder
    private var progressionCard: some View {
        DisclosureGroup(isExpanded: $isProgressionOpen) {
            VStack(spacing: 14) {
                // Key Selector & Presets
                HStack {
                    Menu {
                        ForEach(Circle.majorLabels, id: \.self) { label in
                            Button(label) {
                                if let parsed = MusicKey.parse(label) {
                                    theoryKey = parsed
                                }
                            }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Text("Key: \(theoryKey.name)")
                                .font(.subheadline)
                                .bold()
                            Image(systemName: "chevron.down")
                                .font(.caption2)
                        }
                    }

                    Spacer()

                    Menu("Presets") {
                        Button("Pop 4-Chord (I-V-vi-IV)") {
                            progression = ["I", "V", "vi", "IV"]
                        }
                        Button("50s Doo-Wop (I-vi-IV-V)") {
                            progression = ["I", "vi", "IV", "V"]
                        }
                        Button("Jazz 2-5-1 (ii-V-I)") {
                            progression = ["ii", "V", "I"]
                        }
                        Button("12-Bar Blues (I-IV-I-V)") {
                            progression = ["I", "IV", "I", "V"]
                        }
                    }
                    .font(.caption)
                    .buttonStyle(.bordered)
                }

                // Progression Chips
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Array(progression.enumerated()), id: \.offset) { index, token in
                            let resolved = Theory.resolve(theoryKey, token)
                            HStack(spacing: 6) {
                                VStack(alignment: .leading, spacing: 0) {
                                    Text(token)
                                        .font(.caption2)
                                        .foregroundColor(.secondary)
                                    Text(resolved)
                                        .font(.subheadline)
                                        .bold()
                                }

                                Button {
                                    progression.remove(at: index)
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(Color(uiColor: .tertiarySystemGroupedBackground))
                            .cornerRadius(8)
                        }

                        // Add Chord button
                        Menu {
                            ForEach(Theory.diatonic(theoryKey), id: \.degree) { dc in
                                Button("\(dc.roman) (\(dc.name))") {
                                    progression.append(dc.roman)
                                }
                            }
                        } label: {
                            Image(systemName: "plus")
                                .font(.subheadline)
                                .bold()
                                .frame(width: 32, height: 32)
                                .background(Color(uiColor: .tertiarySystemGroupedBackground))
                                .cornerRadius(8)
                        }
                    }
                    .padding(.vertical, 4)
                }

                // Playback and Actions Bar
                HStack(spacing: 12) {
                    Button {
                        playProgression()
                    } label: {
                        HStack {
                            Image(systemName: isPlayingProgression ? "stop.fill" : "play.fill")
                            Text(isPlayingProgression ? "Stop" : "Play Loop")
                        }
                        .font(.subheadline)
                        .bold()
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(isPlayingProgression ? Color.red : Color.accentColor)
                        .foregroundColor(.white)
                        .cornerRadius(8)
                    }

                    Spacer()

                    Button {
                        sendProgressionToSession()
                    } label: {
                        HStack {
                            Image(systemName: "square.and.arrow.down")
                            Text("Send to Session")
                        }
                        .font(.caption)
                    }
                    .buttonStyle(.bordered)
                }
            }
            .padding(.top, 10)
        } label: {
            HStack {
                Image(systemName: "music.quarternote.3")
                    .foregroundColor(.accentColor)
                Text("Progression builder")
                    .font(.headline)
                Spacer()
                Text("Write in Roman numerals & hear it")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding(14)
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(14)
    }

    private func playChord(_ name: String) {
        Task {
            let notes = ChordTheory.notes(name)
            var voices: [PianoVoice] = []
            for note in notes {
                let semi = Spelling.pitchClass(note)
                let midi = 60 + semi
                voices.append(PianoVoice(midi: midi, velocity: 0.8, rate: 44100))
            }
            // Synthesize short preview buffer
            let samples = 44100 / 2
            var buffer = [Float](repeating: 0, count: samples)
            for i in 0..<samples {
                var s: Float = 0
                for v in voices { s += v.next() }
                buffer[i] = s
            }
        }
    }

    private func playProgression() {
        if isPlayingProgression {
            isPlayingProgression = false
            return
        }
        isPlayingProgression = true
        Task {
            for token in progression {
                guard isPlayingProgression else { break }
                let chord = Theory.resolve(theoryKey, token)
                playChord(chord)
                try? await Task.sleep(nanoseconds: 600_000_000)
            }
            isPlayingProgression = false
        }
    }

    private func sendProgressionToSession() {
        let chordTokens = progression.map { "[\(Theory.resolve(theoryKey, $0))]" }.joined(separator: " ")
        var idea = state.createNewIdea()
        idea.title = "Progression in \(theoryKey.name)"
        idea.musicalKey = theoryKey.name
        idea.lyrics = "\(chordTokens)\nWrite your song here..."
        state.repository.upsertIdea(idea)
        state.selectedTab = .sessions
    }

    // MARK: - 4. Scales
    private var scalesCard: some View {
        DisclosureGroup {
            VStack(spacing: 14) {
                // Scale Picker
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Array(scalePatterns.enumerated()), id: \.offset) { idx, scale in
                            Button(scale.name) {
                                selectedScaleIndex = idx
                            }
                            .font(.caption)
                            .bold(selectedScaleIndex == idx)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(selectedScaleIndex == idx ? Color.accentColor : Color(uiColor: .tertiarySystemGroupedBackground))
                            .foregroundColor(selectedScaleIndex == idx ? .white : .primary)
                            .cornerRadius(8)
                        }
                    }
                }

                // Scale notes
                let currentScale = scalePatterns[selectedScaleIndex]
                let rootSemi = theoryKey.tonic
                let scaleNotes = currentScale.intervals.map { Spelling.name(rootSemi + $0, flats: theoryKey.flats) }

                HStack {
                    Text("Notes in \(theoryKey.tonicName) \(currentScale.name):")
                        .font(.caption)
                        .foregroundColor(.secondary)
                    Text(scaleNotes.joined(separator: " - "))
                        .font(.subheadline)
                        .bold()
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                // Fretboard or Piano toggle
                Picker("Instrument", selection: $scaleInstrument) {
                    Text("Fretboard").tag("Guitar")
                    Text("Piano").tag("Piano")
                }
                .pickerStyle(.segmented)

                if scaleInstrument == "Guitar" {
                    guitarScaleFretboard(scaleNotes: scaleNotes, rootSemi: rootSemi)
                } else {
                    pianoScaleKeyboard(scaleNotes: scaleNotes, rootSemi: rootSemi)
                }
            }
            .padding(.top, 10)
        } label: {
            HStack {
                Image(systemName: "music.note")
                    .foregroundColor(.accentColor)
                Text("Scales")
                    .font(.headline)
                Spacer()
                Text("Guitar & piano reference")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding(14)
        .background(Color(uiColor: .secondarySystemGroupedBackground))
        .cornerRadius(14)
    }

    private func guitarScaleFretboard(scaleNotes: [String], rootSemi: Int) -> some View {
        let tuning = [4, 11, 7, 2, 9, 4] // Standard guitar E B G D A E
        return VStack(spacing: 4) {
            ForEach(0..<6, id: \.self) { stringIndex in
                HStack(spacing: 2) {
                    Text(Spelling.name(tuning[stringIndex], flats: false))
                        .font(.system(size: 10, weight: .bold))
                        .frame(width: 16)

                    ForEach(0...12, id: \.self) { fret in
                        let noteSemi = (tuning[stringIndex] + fret) % 12
                        let noteName = Spelling.name(noteSemi, flats: theoryKey.flats)
                        let isRoot = noteSemi == rootSemi
                        let isInScale = scaleNotes.contains(noteName)

                        ZStack {
                            Rectangle()
                                .fill(Color.secondary.opacity(0.15))
                                .frame(height: 18)

                            if isInScale {
                                SwiftUI.Circle()
                                    .fill(isRoot ? Color.red : Color.accentColor)
                                    .frame(width: 14, height: 14)
                                Text("\(fret == 0 ? "O" : "\(fret)")")
                                    .font(.system(size: 8, weight: .bold))
                                    .foregroundColor(.white)
                            }
                        }
                    }
                }
            }
        }
        .padding(.vertical, 4)
    }

    private func pianoScaleKeyboard(scaleNotes: [String], rootSemi: Int) -> some View {
        HStack(spacing: 2) {
            ForEach(0..<14, id: \.self) { keyIdx in
                let noteSemi = keyIdx % 12
                let noteName = Spelling.name(noteSemi, flats: theoryKey.flats)
                let isBlack = [1, 3, 6, 8, 10].contains(noteSemi)
                let isInScale = scaleNotes.contains(noteName)

                Rectangle()
                    .fill(isInScale ? (noteSemi == rootSemi ? Color.red : Color.accentColor) : (isBlack ? Color.black : Color(uiColor: .systemGray5)))
                    .frame(height: isBlack ? 40 : 60)
                    .cornerRadius(2)
            }
        }
    }
}
