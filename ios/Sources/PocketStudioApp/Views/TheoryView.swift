import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Full Theory screen matching Android v0.4.1:
/// - Circle of Fifths with outer Major & inner Minor rings + neighbor highlight
/// - Progression Builder with `Theory.progressions` (major & minor) + real `TheoryPlayback`
/// - Real `ChordEar` live microphone chord listener (`AudioMicHub` -> `ChromaAnalyzer` + `ChordMatcher`)
/// - `Scales` reference (12 scales, Guitar & Piano) + live `ScalePractice` (auto-ends if mic preempted!)
public struct TheoryView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.horizontalSizeClass) var sizeClass
    @ObservedObject private var micHub = AudioMicHub.shared

    private static let chordEarOwner = "chord-ear"
    private static let scalePracticeOwner = "scale-practice"

    @State private var theoryKey: MusicKey = MusicKey(tonic: 0, minor: false)
    @State private var showSevenths: Bool = false
    @State private var progression: [String] = ["I", "V", "vi", "IV"]
    @State private var progressionBpm: Int = 100
    @State private var selectedScaleId: String = "major"
    @State private var scaleInstrument: String = "Guitar"

    // Chord Ear real DSP state
    @State private var chromaAnalyzer = ChromaAnalyzer(rate: 44100, size: 16384)
    @State private var chordRing = [Float](repeating: 0.0, count: 16384)
    @State private var chordSmooth = [Double](repeating: 0.0, count: 12)
    @State private var heardChordName: String = ""
    @State private var heardNotes: [String] = []
    @State private var heardConfidence: Float = 0.0
    @State private var shownChord: String? = nil
    @State private var challengerChord: String? = nil
    @State private var challengerWins: Int = 0
    @State private var quietCount: Int = 0
    @State private var earError: String? = nil

    // Scale Practice real DSP state
    @State private var scalePractice: ScalePractice? = nil
    @State private var scalePracticeDown: Bool = false
    @State private var scalePracticeRing = [Float](repeating: 0.0, count: 4096)
    @State private var scalePracticeVerdict: ScalePractice.Verdict = .none

    private let chromaticNames = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]

    public init() {}

    private var isListeningChords: Bool {
        micHub.activeOwner == Self.chordEarOwner && micHub.isListening
    }

    private var isPracticingScale: Bool {
        scalePractice != nil && micHub.activeOwner == Self.scalePracticeOwner && micHub.isListening
    }

    private var selectedScale: ScaleDef {
        Scales.find(selectedScaleId)
    }

    public var body: some View {
        ScrollView {
            Group {
                if sizeClass == .regular {
                    HStack(alignment: .top, spacing: 18) {
                        circleOfFifthsCard
                            .frame(maxWidth: .infinity)
                        VStack(spacing: 16) {
                            progressionCard
                            listenCard
                            scalesCard
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(.horizontal, 18)
                } else {
                    VStack(spacing: 14) {
                        circleOfFifthsCard
                        progressionCard
                        listenCard
                        scalesCard
                    }
                    .padding(.horizontal, 16)
                }
            }
            .padding(.top, 10)
            .padding(.bottom, 28)
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Theory")
        .onAppear {
            if let k = MusicKey.parse(state.settings.theoryKey) {
                theoryKey = k
            }
            if !state.settings.progression.isEmpty {
                progression = state.settings.progression
            }
            progressionBpm = max(50, min(200, state.settings.bpm))
        }
        .onDisappear {
            stopChordEar()
            stopScalePractice()
        }
    }

    // MARK: - 1. Circle of Fifths (Major outer ring + Minor inner ring)
    private var circleOfFifthsCard: some View {
        let pos = Circle.positionOf(key: theoryKey)
        let sig = Circle.signature(position: pos)
        let nbr = Circle.neighbors(position: pos)
        let neighborSet = Set([nbr.left, nbr.home, nbr.right])

        return CollapsibleCard(
            title: "Circle of fifths",
            summary: "\(theoryKey.name) · \(sig.text)",
            icon: "circle.grid.cross",
            initiallyExpanded: true
        ) {
            // Interactive Major (outer) + Minor (inner) Wheel
            ZStack {
                SwiftUI.Circle()
                    .stroke(palette.surfaceVariant, lineWidth: 38)
                    .frame(width: 244, height: 244)

                SwiftUI.Circle()
                    .stroke(palette.surfaceContainerHigh, lineWidth: 30)
                    .frame(width: 162, height: 162)

                // Outer Major ring (12 keys)
                ForEach(0..<12, id: \.self) { i in
                    let keyItem = Circle.keyAt(position: i, minor: false)
                    let angle = Double(i) * 30.0 - 90.0
                    let rad = angle * .pi / 180.0
                    let isSelected = theoryKey.tonic == keyItem.tonic && !theoryKey.minor
                    let isNeighbor = neighborSet.contains(i)

                    Button {
                        selectKey(keyItem)
                    } label: {
                        Text(Circle.majorLabels[i].split(separator: "/").first.map(String.init) ?? keyItem.name)
                            .font(.system(size: isSelected ? 14 : 12, weight: isSelected ? .bold : .semibold))
                            .frame(width: 34, height: 34)
                            .background(isSelected ? palette.primary : (isNeighbor ? palette.primaryContainer : palette.surfaceContainerLowest))
                            .foregroundColor(isSelected ? palette.onPrimary : (isNeighbor ? palette.onPrimaryContainer : palette.onSurface))
                            .clipShape(SwiftUI.Circle())
                    }
                    .buttonStyle(.plain)
                    .offset(x: 122.0 * cos(rad), y: 122.0 * sin(rad))
                }

                // Inner Relative Minor ring (12 keys)
                ForEach(0..<12, id: \.self) { i in
                    let keyItem = Circle.keyAt(position: i, minor: true)
                    let angle = Double(i) * 30.0 - 90.0
                    let rad = angle * .pi / 180.0
                    let isSelected = theoryKey.tonic == keyItem.tonic && theoryKey.minor
                    let isNeighbor = neighborSet.contains(i)

                    Button {
                        selectKey(keyItem)
                    } label: {
                        Text(keyItem.name)
                            .font(.system(size: 10, weight: isSelected ? .bold : .medium))
                            .frame(width: 30, height: 30)
                            .background(isSelected ? palette.tertiary : (isNeighbor ? palette.secondaryContainer : palette.surfaceContainer))
                            .foregroundColor(isSelected ? palette.onTertiary : (isNeighbor ? palette.onSecondaryContainer : palette.onSurfaceVariant))
                            .clipShape(SwiftUI.Circle())
                    }
                    .buttonStyle(.plain)
                    .offset(x: 81.0 * cos(rad), y: 81.0 * sin(rad))
                }

                // Center summary
                VStack(spacing: 2) {
                    Text(theoryKey.name)
                        .font(.title2.weight(.bold))
                        .foregroundColor(palette.onSurface)
                    Text(theoryKey.minor ? "rel. \(theoryKey.relativeMajor.name)" : "rel. \(theoryKey.relativeMinor.name)")
                        .font(.caption2.weight(.semibold))
                        .foregroundColor(palette.primary)
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: 284)

            Text(sig.text)
                .font(.caption)
                .foregroundColor(palette.onSurfaceVariant)
                .frame(maxWidth: .infinity, alignment: .center)

            Divider()

            // Diatonic chords grid
            HStack {
                Text("Chords in \(theoryKey.name)")
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(palette.onSurface)
                Spacer()
                StudioChip("7ths", selected: showSevenths) {
                    showSevenths.toggle()
                }
            }

            let chords = Theory.diatonic(theoryKey, sevenths: showSevenths)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                ForEach(chords, id: \.degree) { dc in
                    Button {
                        playChordNamed(dc.name)
                    } label: {
                        VStack(spacing: 2) {
                            Text(dc.roman)
                                .font(.caption2)
                                .foregroundColor(palette.onSurfaceVariant)
                            Text(dc.name)
                                .font(.subheadline.weight(.bold))
                                .foregroundColor(palette.onSurface)
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .background(palette.surfaceContainerHigh)
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .contextMenu {
                        Button { playChordNamed(dc.name) } label: { Label("Play Chord", systemImage: "play.fill") }
                        Button {
                            progression.append(dc.roman)
                            state.settingsStore.update { $0.progression = progression }
                        } label: { Label("Add \(dc.roman) to Progression", systemImage: "plus") }
                        Button { state.openChordInLibrary(dc.name) } label: { Label("Show Fingering in Chords", systemImage: "music.note") }
                    }
                }
            }
        }
    }

    // MARK: - 2. Progression Builder Card
    private var progressionCard: some View {
        let resolved = Theory.resolveAll(theoryKey, progression)
        return CollapsibleCard(
            title: "Progression builder",
            summary: resolved.joined(separator: " – "),
            icon: "music.quarternote.3",
            initiallyExpanded: true
        ) {
            HStack(spacing: 8) {
                Menu {
                    ForEach(Theory.progressions.filter { $0.minor == theoryKey.minor }) { p in
                        Button("\(p.name) (\(p.steps.joined(separator: " – ")))") {
                            progression = p.steps
                            state.settingsStore.update { $0.progression = p.steps }
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "wand.and.stars")
                        Text("Presets")
                        Image(systemName: "chevron.down").font(.caption2)
                    }
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.surfaceContainerHigh)
                    .foregroundColor(palette.onSurface)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                }

                Spacer()

                Button {
                    playProgression()
                } label: {
                    Label("Play", systemImage: "play.fill")
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(palette.primary)
                        .foregroundColor(palette.onPrimary)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }

            FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                ForEach(Array(progression.enumerated()), id: \.offset) { index, token in
                    let chordName = Theory.resolve(theoryKey, token)
                    HStack(spacing: 6) {
                        Button {
                            playChordNamed(chordName)
                        } label: {
                            VStack(spacing: 1) {
                                Text(token).font(.caption2).foregroundColor(palette.onSecondaryContainer.opacity(0.75))
                                Text(chordName).font(.subheadline.weight(.bold)).foregroundColor(palette.onSecondaryContainer)
                            }
                        }
                        .buttonStyle(.plain)

                        Button {
                            progression.remove(at: index)
                            state.settingsStore.update { $0.progression = progression }
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.caption)
                                .foregroundColor(palette.onSecondaryContainer.opacity(0.6))
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.secondaryContainer)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                }

                Menu {
                    ForEach(Theory.diatonic(theoryKey, sevenths: showSevenths), id: \.degree) { dc in
                        Button("\(dc.roman) (\(dc.name))") {
                            progression.append(dc.roman)
                            state.settingsStore.update { $0.progression = progression }
                        }
                    }
                } label: {
                    Label("Add", systemImage: "plus")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 10)
                        .padding(.vertical, 10)
                        .background(palette.surfaceContainerHigh)
                        .foregroundColor(palette.onSurface)
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                }
            }

            Button {
                sendProgressionToSession()
            } label: {
                Label("Start session with these chords", systemImage: "square.and.arrow.up")
                    .font(.caption.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .background(palette.primaryContainer)
                    .foregroundColor(palette.onPrimaryContainer)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
            }
            .buttonStyle(.plain)
        }
    }

    // MARK: - 3. Real ChordEar Listener Card
    private var listenCard: some View {
        CollapsibleCard(
            title: "What chord is this?",
            summary: heardChordName.isEmpty ? "Listens and names it" : heardChordName,
            icon: "ear",
            initiallyExpanded: true
        ) {
            Text("Strum a chord on your instrument. Real-time FFT chroma analysis identifies active pitch classes and names the chord.")
                .font(.caption)
                .foregroundColor(palette.onSurfaceVariant)

            // 12-bin live Chromagram bars
            HStack(alignment: .bottom, spacing: 4) {
                ForEach(0..<12, id: \.self) { i in
                    let strength = isListeningChords ? chordSmooth[i] : 0.05
                    let strong = isListeningChords && strength > 0.45
                    VStack(spacing: 4) {
                        RoundedRectangle(cornerRadius: 3)
                            .fill(strong ? palette.primary : palette.wave)
                            .frame(maxWidth: .infinity)
                            .frame(height: CGFloat(max(8, min(52, strength * 52))))
                            .animation(.easeOut(duration: 0.1), value: strength)
                        Text(chromaticNames[i])
                            .font(.system(size: 9, weight: strong ? .bold : .regular))
                            .foregroundColor(strong ? palette.primary : palette.onSurfaceVariant)
                    }
                }
            }
            .frame(height: 70)

            if let err = earError {
                Text(err).font(.caption).foregroundColor(palette.error)
            }

            HStack(spacing: 12) {
                Button {
                    if isListeningChords { stopChordEar() } else { startChordEar() }
                } label: {
                    Label(isListeningChords ? "Stop Listening" : "Listen", systemImage: isListeningChords ? "stop.fill" : "mic.fill")
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(isListeningChords ? palette.record : palette.primary)
                        .foregroundColor(isListeningChords ? palette.onRecord : palette.onPrimary)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)

                if !heardChordName.isEmpty {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(heardChordName)
                            .font(.title3.weight(.bold))
                            .foregroundColor(palette.onSurface)
                        Text(heardNotes.joined(separator: " · "))
                            .font(.caption2)
                            .foregroundColor(palette.onSurfaceVariant)
                    }
                    Spacer()
                    Button("Show fingering") {
                        state.openChordInLibrary(heardChordName)
                    }
                    .font(.caption.weight(.semibold))
                    .buttonStyle(.bordered)
                }
            }
        }
    }

    // MARK: - 4. Scales Reference + Live Scale Practice Card
    private var scalesCard: some View {
        let scale = selectedScale
        let rootTonic = theoryKey.tonic
        let pcs = Set(Scales.pitchClasses(root: rootTonic, scale: scale))
        let spelled = Scales.names(root: theoryKey.tonicName, scale: scale)

        return CollapsibleCard(
            title: "Scales & practice",
            summary: "\(theoryKey.tonicName) \(scale.name)",
            icon: "pianokeys",
            initiallyExpanded: true
        ) {
            HStack(spacing: 8) {
                Menu {
                    ForEach(Scales.all) { s in
                        Button("\(s.name) — \(s.blurb)") {
                            selectedScaleId = s.id
                            if isPracticingScale { startScalePractice() }
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text("\(theoryKey.tonicName) \(scale.name)")
                            .font(.subheadline.weight(.semibold))
                        Image(systemName: "chevron.down").font(.caption2)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.surfaceContainerHigh)
                    .foregroundColor(palette.onSurface)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                }

                Spacer()

                Picker("Instrument", selection: $scaleInstrument) {
                    Text("Guitar").tag("Guitar")
                    Text("Piano").tag("Piano")
                }
                .pickerStyle(.segmented)
                .frame(width: 130)
            }

            Text("\(scale.blurb) · Notes: \(spelled.joined(separator: " "))")
                .font(.caption)
                .foregroundColor(palette.onSurfaceVariant)

            // Play scale & Live Scale Practice row
            HStack(spacing: 8) {
                StudioChip("Hear scale", icon: "play.fill") {
                    let midis = Scales.runMidis(root: rootTonic, scale: scale, low: 48, down: scalePracticeDown)
                    SoundPreview.shared.playEvents(TheoryPlayback.run(midis), sound: state.settings.keySound)
                }

                StudioChip(
                    isPracticingScale ? "Stop practice" : "Practice with mic",
                    selected: isPracticingScale,
                    icon: isPracticingScale ? "stop.fill" : "mic.fill"
                ) {
                    if isPracticingScale { stopScalePractice() } else { startScalePractice() }
                }

                StudioChip("Up & down", selected: scalePracticeDown) {
                    scalePracticeDown.toggle()
                    if isPracticingScale { startScalePractice() }
                }
            }

            // Live Scale Practice Progress Strip
            if let practice = scalePractice {
                VStack(alignment: .leading, spacing: 6) {
                    if practice.isDone {
                        Label("Scale complete!", systemImage: "checkmark.circle.fill")
                            .font(.subheadline.weight(.bold))
                            .foregroundColor(palette.good)
                    } else if let nextPc = practice.nextTarget {
                        HStack {
                            Text("Play next: \(Spelling.name(nextPc, flats: theoryKey.flats))")
                                .font(.subheadline.weight(.bold))
                                .foregroundColor(palette.primary)
                            Spacer()
                            if let wrong = practice.lastWrong {
                                Text("Heard \(Spelling.name(wrong, flats: theoryKey.flats))")
                                    .font(.caption.weight(.semibold))
                                    .foregroundColor(palette.warn)
                            }
                            Text("\(practice.index)/\(practice.targets.count)")
                                .font(.caption.monospacedDigit())
                                .foregroundColor(palette.onSurfaceVariant)
                        }
                    }

                    FlowLayout(horizontalSpacing: 5, verticalSpacing: 5) {
                        ForEach(Array(practice.targets.enumerated()), id: \.offset) { idx, pc in
                            let done = idx < practice.index
                            let current = idx == practice.index
                            Text(Spelling.name(pc, flats: theoryKey.flats))
                                .font(.caption2.weight(.bold))
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(done ? palette.good.opacity(0.25) : (current ? palette.primary : palette.surfaceContainerHigh))
                                .foregroundColor(done ? palette.good : (current ? palette.onPrimary : palette.onSurfaceVariant))
                                .clipShape(Capsule())
                        }
                    }
                }
                .padding(10)
                .background(palette.surfaceContainerHigh)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
            }

            if scaleInstrument == "Guitar" {
                fretboardDiagram(scalePitchClasses: pcs, rootTonic: rootTonic)
            } else {
                pianoDiagram(scalePitchClasses: pcs, rootTonic: rootTonic)
            }
        }
    }

    private func fretboardDiagram(scalePitchClasses: Set<Int>, rootTonic: Int) -> some View {
        let openMidis = [64, 59, 55, 50, 45, 40]
        return VStack(spacing: 3) {
            ForEach(0..<6, id: \.self) { stringIdx in
                let openMidi = openMidis[stringIdx]
                HStack(spacing: 2) {
                    ForEach(0...12, id: \.self) { fret in
                        let midi = openMidi + fret
                        let pitch = midi % 12
                        let inScale = scalePitchClasses.contains(pitch)
                        let isRoot = pitch == rootTonic
                        Button {
                            SoundPreview.shared.playEvents([NoteEvent(at: 0, len: 1.0, midi: midi, vel: 0.8, timbre: .pluck)])
                        } label: {
                            ZStack {
                                Rectangle()
                                    .fill(fret == 0 ? palette.surfaceVariant : Color.clear)
                                    .overlay(alignment: .trailing) {
                                        Rectangle().fill(palette.outlineVariant).frame(width: 1)
                                    }
                                Rectangle().fill(palette.outline.opacity(0.5)).frame(height: CGFloat(1.0 + Double(stringIdx) * 0.25))
                                if inScale {
                                    SwiftUI.Circle()
                                        .fill(isRoot ? palette.primary : palette.secondary)
                                        .frame(width: isRoot ? 16 : 13, height: isRoot ? 16 : 13)
                                        .overlay {
                                            Text(Spelling.name(pitch, flats: theoryKey.flats))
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
            HStack(spacing: 2) {
                ForEach(0...12, id: \.self) { fret in
                    Text("\(fret)")
                        .font(.system(size: 8))
                        .foregroundColor(palette.onSurfaceVariant)
                        .frame(maxWidth: .infinity)
                }
            }
        }
    }

    private func pianoDiagram(scalePitchClasses: Set<Int>, rootTonic: Int) -> some View {
        HStack(spacing: 2) {
            ForEach(0..<24, id: \.self) { keyIndex in
                let pitch = keyIndex % 12
                let isBlack = [1, 3, 6, 8, 10].contains(pitch)
                let inScale = scalePitchClasses.contains(pitch)
                let isRoot = pitch == rootTonic

                Button {
                    SoundPreview.shared.playMidi(48 + keyIndex, sound: state.settings.keySound)
                } label: {
                    ZStack(alignment: .bottom) {
                        Rectangle()
                            .fill(isBlack ? InstrumentColors.ebony : InstrumentColors.ivory)
                            .overlay(Rectangle().stroke(InstrumentColors.keyLine.opacity(0.4), lineWidth: 0.5))
                        if inScale {
                            SwiftUI.Circle()
                                .fill(isRoot ? palette.primary : palette.tertiary)
                                .frame(width: 9, height: 9)
                                .padding(.bottom, 5)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: isBlack ? 52 : 78)
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Actions & Real Mic DSP
    private func selectKey(_ key: MusicKey) {
        theoryKey = key
        state.settingsStore.update { $0.theoryKey = key.name }
        playChordNamed(key.name)
    }

    private func playChordNamed(_ name: String) {
        let events = TheoryPlayback.chord(name)
        if !events.isEmpty {
            SoundPreview.shared.playEvents(events, sound: state.settings.keySound)
        }
    }

    private func playProgression() {
        let names = Theory.resolveAll(theoryKey, progression)
        let events = TheoryPlayback.progression(names, bpm: progressionBpm)
        SoundPreview.shared.playEvents(events, sound: state.settings.keySound)
    }

    private func startChordEar() {
        earError = nil
        shownChord = nil
        challengerChord = nil
        challengerWins = 0
        quietCount = 0
        chordSmooth = [Double](repeating: 0.0, count: 12)
        heardChordName = ""
        heardNotes = []

        let err = micHub.start(
            owner: Self.chordEarOwner,
            bufferSize: 4096,
            onPreempted: {
                DispatchQueue.main.async {
                    self.heardChordName = ""
                    self.heardNotes = []
                }
            },
            onSamples: { samples, rate in
                DispatchQueue.main.async {
                    self.processChordAudio(samples: samples, sampleRate: rate)
                }
            }
        )
        if let err = err { earError = err }
    }

    private func stopChordEar() {
        micHub.stop(owner: Self.chordEarOwner)
        heardChordName = ""
        heardNotes = []
        chordSmooth = [Double](repeating: 0.0, count: 12)
    }

    private func processChordAudio(samples: [Float], sampleRate: Int) {
        let winSize = 16384
        if samples.count >= winSize {
            chordRing = Array(samples.suffix(winSize))
        } else {
            let keep = winSize - samples.count
            chordRing.replaceSubrange(0..<keep, with: chordRing[samples.count..<winSize])
            chordRing.replaceSubrange(keep..<winSize, with: samples)
        }

        if chromaAnalyzer.level == 0 && sampleRate != 44100 {
            chromaAnalyzer = ChromaAnalyzer(rate: sampleRate, size: winSize)
        }
        let chroma = chromaAnalyzer.analyze(samples: chordRing)
        if chroma.allSatisfy({ $0 == 0.0 }) {
            quietCount += 1
            if quietCount > 6 {
                chordSmooth = [Double](repeating: 0.0, count: 12)
                shownChord = nil
                challengerChord = nil
                heardChordName = ""
                heardNotes = []
            }
            return
        }
        quietCount = 0
        for i in 0..<12 {
            chordSmooth[i] = 0.55 * chordSmooth[i] + 0.45 * chroma[i]
        }

        guard let best = ChordMatcher.rank(chroma: chordSmooth, bass: chromaAnalyzer.bass, limit: 1).first else { return }
        let minScore = 0.72
        guard best.score >= minScore else { return }

        if best.name == shownChord {
            challengerChord = nil
            challengerWins = 0
        } else {
            if best.name == challengerChord {
                challengerWins += 1
            } else {
                challengerChord = best.name
                challengerWins = 1
            }
            if shownChord == nil || challengerWins >= 2 {
                shownChord = best.name
                challengerChord = nil
                challengerWins = 0
            }
        }
        if shownChord == best.name {
            heardChordName = best.name
            heardNotes = ChordNotes.of(best.name)
            heardConfidence = Float(max(0.0, min(1.0, (best.score - minScore) / (1.0 - minScore))))
        }
    }

    private func startScalePractice() {
        let targets = Scales.run(root: theoryKey.tonic, scale: selectedScale, down: scalePracticeDown)
        scalePractice = ScalePractice(targets: targets, needed: 3)
        scalePracticeVerdict = .none
        let err = micHub.start(
            owner: Self.scalePracticeOwner,
            bufferSize: 2048,
            onPreempted: {
                // Ends cleanly if chord listening or recording takes over the microphone (commit 0a3ae33)
                DispatchQueue.main.async {
                    self.scalePractice = nil
                }
            },
            onSamples: { samples, rate in
                DispatchQueue.main.async {
                    self.processScalePracticeAudio(samples: samples, sampleRate: rate)
                }
            }
        )
        if err != nil {
            scalePractice = nil
        }
    }

    private func stopScalePractice() {
        micHub.stop(owner: Self.scalePracticeOwner)
        scalePractice = nil
    }

    private func processScalePracticeAudio(samples: [Float], sampleRate: Int) {
        guard let practice = scalePractice else { return }
        let winSize = scalePracticeRing.count
        if samples.count >= winSize {
            scalePracticeRing = Array(samples.suffix(winSize))
        } else {
            let keep = winSize - samples.count
            scalePracticeRing.replaceSubrange(0..<keep, with: scalePracticeRing[samples.count..<winSize])
            scalePracticeRing.replaceSubrange(keep..<winSize, with: samples)
        }
        if Yin.rms(scalePracticeRing) < 0.01 {
            _ = practice.hear(nil)
            return
        }
        if let hz = Yin.detect(samples: scalePracticeRing, sampleRate: sampleRate, minHz: 60, maxHz: 1100) {
            let midi = Int(round(69.0 + 12.0 * log(Double(hz) / 440.0) / log(2.0)))
            scalePracticeVerdict = practice.hear(midi % 12)
            // Trigger SwiftUI refresh by mutating state
            scalePractice = practice
            if practice.isDone {
                micHub.stop(owner: Self.scalePracticeOwner)
            }
        }
    }

    private func sendProgressionToSession() {
        let chords = Theory.resolveAll(theoryKey, progression)
        let chordLine = chords.map { "[\($0)]" }.joined(separator: "    ")
        let idea = Idea(
            title: "Progression in \(theoryKey.name)",
            lyrics: "\(chordLine)\n\n\(chordLine)\n",
            bpm: progressionBpm,
            musicalKey: theoryKey.name,
            chordSet: chords.joined(separator: " ")
        )
        state.repository.upsertIdea(idea)
        state.activeIdeaId = idea.id
        state.navPath = [.idea(idea.id)]
    }
}
