import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// The circle of fifths, a builder for chord progressions, an ear for chords, and the scales.
public struct TheoryView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.horizontalSizeClass) var sizeClass
    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject private var micHub = AudioMicHub.shared

    private static let earOwner = "chord-ear"

    @State private var theoryKey = MusicKey(tonic: 0, minor: false)
    @State private var showSevenths = false
    @StateObject private var player = NotationPlayer()

    @State private var ear = ChordEar()
    @State private var heard = ChordEar.Heard()
    @State private var earError: String?
    @State private var isShown = false

    private static let noteNames = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]

    public init() {}

    private var isListening: Bool { micHub.activeOwner == Self.earOwner && micHub.isListening }
    private var progression: [String] { state.settings.progression }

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
                            ScalesCard(theoryKey: theoryKey)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(.horizontal, 18)
                } else {
                    VStack(spacing: 14) {
                        circleOfFifthsCard
                        progressionCard
                        listenCard
                        ScalesCard(theoryKey: theoryKey)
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
            isShown = true
            if let saved = MusicKey.parse(state.settings.theoryKey) { theoryKey = saved }
        }
        .onDisappear {
            isShown = false
            stopListening()
            player.stop()
        }
        // Nobody wants to be listened to by an app that is not on the screen.
        .onChange(of: scenePhase) { if $0 == .background { stopListening() } }
        // What is playing was made from the chords before.
        .onChange(of: progression) { _ in player.stop() }
        .onChange(of: theoryKey) { _ in player.stop() }
        .onChange(of: state.settings.bpm) { _ in player.stop() }
    }

    // MARK: - Circle of fifths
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
            ZStack {
                SwiftUI.Circle()
                    .stroke(palette.surfaceVariant, lineWidth: 42)
                    .frame(width: 252, height: 252)

                SwiftUI.Circle()
                    .stroke(palette.surfaceContainerHigh, lineWidth: 37)
                    .frame(width: 170, height: 170)

                // Major outside, and the minor key with the same notes inside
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
                            .font(.system(size: isSelected ? 16 : 14, weight: isSelected ? .bold : .semibold))
                            .frame(width: 40, height: 40)
                            .background(isSelected ? palette.primary : (isNeighbor ? palette.primaryContainer : palette.surfaceContainerLowest))
                            .foregroundColor(isSelected ? palette.onPrimary : (isNeighbor ? palette.onPrimaryContainer : palette.onSurface))
                            .clipShape(SwiftUI.Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(keyItem.name) major")
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                    .offset(x: 126.0 * cos(rad), y: 126.0 * sin(rad))
                }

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
                            .font(.system(size: 12, weight: isSelected ? .bold : .medium))
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                            .frame(width: 35, height: 35)
                            .background(isSelected ? palette.tertiary : (isNeighbor ? palette.secondaryContainer : palette.surfaceContainer))
                            .foregroundColor(isSelected ? palette.onTertiary : (isNeighbor ? palette.onSecondaryContainer : palette.onSurfaceVariant))
                            .clipShape(SwiftUI.Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(keyItem.tonicName) minor")
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                    .offset(x: 85.0 * cos(rad), y: 85.0 * sin(rad))
                }

                VStack(spacing: 2) {
                    Text(theoryKey.name)
                        .font(.title2.weight(.bold))
                        .foregroundColor(palette.onSurface)
                    Text(theoryKey.minor ? "minor" : "major")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(palette.onSurfaceVariant)
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: 296)

            Text("\(sig.text) · Relative \(theoryKey.minor ? "major \(theoryKey.relativeMajor.name)" : "minor \(theoryKey.relativeMinor.name)")")
                .font(.caption)
                .foregroundColor(palette.onSurfaceVariant)
                .frame(maxWidth: .infinity, alignment: .center)

            Divider()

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
                    .accessibilityLabel("Play \(dc.name), \(dc.roman)")
                    .contextMenu {
                        Button { playChordNamed(dc.name) } label: { Label("Play", systemImage: "play.fill") }
                        Button {
                            setProgression(progression + [dc.roman])
                        } label: { Label("Add \(dc.roman) to the progression", systemImage: "plus") }
                        Button { state.openChordInLibrary(dc.name) } label: { Label("Show the fingering", systemImage: "music.note") }
                    }
                }
            }
        }
    }

    // MARK: - Progression builder
    private var progressionCard: some View {
        let chords = progression.map { Theory.resolve(theoryKey, $0) }
        let canPlay = progression.contains { Theory.resolveOptional(theoryKey, $0) != nil }
        return CollapsibleCard(
            title: "Progression builder",
            summary: chords.isEmpty ? "Build a chord progression" : chords.joined(separator: " – "),
            icon: "music.quarternote.3",
            initiallyExpanded: true
        ) {
            HStack(spacing: 8) {
                Menu {
                    ForEach(Theory.progressions.filter { $0.minor == theoryKey.minor }) { idea in
                        Button("\(idea.name) (\(idea.steps.joined(separator: " – ")))") { setProgression(idea.steps) }
                    }
                } label: {
                    chip("Start from", icon: "wand.and.stars", trailing: "chevron.down")
                }
                Spacer()
                tempoControl
                playButton(canPlay: canPlay)
            }

            if progression.isEmpty {
                Text("Nothing yet. Add chords, or start from one of the ideas.")
                    .font(.subheadline)
                    .foregroundColor(palette.onSurfaceVariant)
            }

            FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                ForEach(Array(progression.enumerated()), id: \.offset) { index, numeral in
                    progressionChord(index: index, numeral: numeral, chord: chords[index])
                }
                Menu {
                    ForEach(Theory.diatonic(theoryKey, sevenths: showSevenths), id: \.degree) { chord in
                        Button("\(chord.name) (\(chord.roman))") { setProgression(progression + [chord.roman]) }
                    }
                } label: {
                    chip("Add", icon: "plus", height: 44)
                }
                .accessibilityLabel("Add a chord")
            }

            if !progression.isEmpty {
                Text("Each chord plays for four beats. The numerals stay when you change the key, so you can hear the same progression in any key.")
                    .font(.caption)
                    .foregroundColor(palette.onSurfaceVariant)
                HStack(spacing: 8) {
                    Button {
                        startSession(chords)
                    } label: {
                        Label("Start a session with these", systemImage: "square.and.pencil")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background(palette.primaryContainer)
                            .foregroundColor(palette.onPrimaryContainer)
                            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(!canPlay)
                    Button("Clear") { setProgression([]) }
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(palette.primary)
                        .padding(.horizontal, 8)
                }
            }
        }
    }

    private var tempoControl: some View {
        let bpm = state.settings.bpm
        return HStack(spacing: 2) {
            tempoButton("minus", "Slower", by: -4)
            Text("\(bpm) BPM")
                .font(.subheadline.monospacedDigit())
                .foregroundColor(palette.onSurface)
                .lineLimit(1)
                .fixedSize()
            tempoButton("plus", "Faster", by: 4)
        }
    }

    private func tempoButton(_ icon: String, _ label: String, by step: Int) -> some View {
        Button {
            state.settingsStore.update { $0.bpm = max(30, min(300, $0.bpm + step)) }
        } label: {
            Image(systemName: icon)
                .font(.caption.weight(.bold))
                .foregroundColor(palette.primary)
                .frame(width: 32, height: 36)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    private func playButton(canPlay: Bool) -> some View {
        Button {
            if player.isPlaying { player.stop() } else { playProgression() }
        } label: {
            Image(systemName: player.isPlaying ? "stop.fill" : "play.fill")
                .font(.subheadline.weight(.bold))
                .frame(width: 40, height: 40)
                .background(palette.primary)
                .foregroundColor(palette.onPrimary)
                .clipShape(SwiftUI.Circle())
        }
        .buttonStyle(.plain)
        .disabled(!canPlay)
        .opacity(canPlay ? 1 : 0.4)
        .accessibilityLabel(player.isPlaying ? "Stop the progression" : "Play the progression")
    }

    private func progressionChord(index: Int, numeral: String, chord: String) -> some View {
        let isHeard = player.isPlaying && player.place?.bar == index
        let ink = isHeard ? palette.onPrimary : palette.onSecondaryContainer
        return HStack(spacing: 0) {
            Button {
                playChordNamed(chord)
            } label: {
                VStack(spacing: 1) {
                    Text(numeral).font(.caption2).opacity(0.8)
                    Text(chord).font(.subheadline.weight(.bold))
                }
                .foregroundColor(ink)
                .frame(minWidth: 34, minHeight: 44)
                .padding(.leading, 10)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Chord \(index + 1), \(chord)")

            Button {
                guard progression.indices.contains(index) else { return }
                var shorter = progression
                shorter.remove(at: index)
                setProgression(shorter)
            } label: {
                Image(systemName: "xmark")
                    .font(.caption2.weight(.bold))
                    .foregroundColor(ink.opacity(0.75))
                    .frame(width: 30, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Remove chord \(index + 1), \(chord)")
        }
        .background(isHeard ? palette.primary : palette.secondaryContainer)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
    }

    private func chip(_ text: String, icon: String, trailing: String? = nil, height: CGFloat = 36) -> some View {
        HStack(spacing: 5) {
            Image(systemName: icon).accessibilityHidden(true)
            Text(text).lineLimit(1)
            if let trailing { Image(systemName: trailing).font(.caption2).accessibilityHidden(true) }
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 10)
        .frame(minHeight: height)
        .background(palette.surfaceContainerHigh)
        .foregroundColor(palette.onSurface)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
    }

    // MARK: - What chord is this?
    private var listenCard: some View {
        CollapsibleCard(
            title: "What chord is this?",
            summary: heard.chord ?? "Listens and names it",
            icon: "ear",
            initiallyExpanded: true
        ) {
            Text("Play a chord and let it ring. The bars show which notes are heard.")
                .font(.caption)
                .foregroundColor(palette.onSurfaceVariant)

            HStack(alignment: .bottom, spacing: 4) {
                ForEach(0..<12, id: \.self) { i in
                    let strength = isListening ? heard.strengths[i] : 0
                    let isStrong = strength > 0.45
                    VStack(spacing: 4) {
                        RoundedRectangle(cornerRadius: 3)
                            .fill(isStrong ? palette.primary : palette.wave)
                            .frame(maxWidth: .infinity)
                            .frame(height: CGFloat(max(4, min(52, strength * 52))))
                            .animation(.easeOut(duration: 0.1), value: strength)
                        Text(Self.noteNames[i])
                            .font(.system(size: 11, weight: isStrong ? .bold : .regular))
                            .foregroundColor(isStrong ? palette.primary : palette.onSurfaceVariant)
                    }
                }
            }
            .frame(height: 72, alignment: .bottom)
            .accessibilityHidden(true)

            if let earError {
                Text(earError).font(.subheadline).foregroundColor(palette.error)
            }

            HStack(spacing: 12) {
                Button {
                    if isListening { stopListening() } else { startListening() }
                } label: {
                    Label(isListening ? "Stop listening" : "Listen", systemImage: isListening ? "stop.fill" : "mic.fill")
                        .font(.subheadline.weight(.bold))
                        .lineLimit(1)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 40)
                        .background(isListening ? palette.record : palette.primary)
                        .foregroundColor(isListening ? palette.onRecord : palette.onPrimary)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)

                if let chord = heard.chord {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(chord)
                            .font(.title2.weight(.bold))
                            .foregroundColor(palette.onSurface)
                        Text(ChordNotes.of(chord).joined(separator: " "))
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                            .lineLimit(1)
                    }
                    .accessibilityElement(children: .combine)
                    Spacer(minLength: 0)
                    Button("Fingering") { state.openChordInLibrary(chord) }
                        .font(.subheadline.weight(.semibold))
                        .buttonStyle(.bordered)
                } else if isListening {
                    Text("Listening…").font(.subheadline).foregroundColor(palette.onSurfaceVariant)
                }
            }
        }
    }

    // MARK: - Actions
    private func selectKey(_ key: MusicKey) {
        theoryKey = key
        state.settingsStore.update { $0.theoryKey = key.name }
        playChordNamed(key.name)
    }

    private func setProgression(_ numerals: [String]) {
        state.settingsStore.update { $0.progression = numerals }
    }

    private func playChordNamed(_ name: String) {
        let events = TheoryPlayback.chord(name)
        if !events.isEmpty { SoundPreview.shared.playEvents(events, sound: state.settings.keySound) }
    }

    private func playProgression() {
        // Only what can be played has a bar, but the bars are counted with the others.
        let known = progression.indices.filter { Theory.resolveOptional(theoryKey, progression[$0]) != nil }
        let chords = known.map { Theory.resolve(theoryKey, progression[$0]) }
        let bpm = state.settings.bpm
        let bar = TheoryPlayback.barSec(bpm: bpm)
        player.play(TheoryPlayback.progression(chords, bpm: bpm), sound: state.settings.keySound) { second in
            guard !known.isEmpty else { return nil }
            return TabPosition(section: 0, bar: known[min(known.count - 1, max(0, Int(second / bar)))], step: 0)
        }
    }

    private func startListening() {
        earError = nil
        guard !state.isRecording else {
            earError = "The microphone is used for the recording right now."
            return
        }
        micHub.askPermission { granted in
            // The user may have gone on to another screen before answering.
            guard isShown else { return }
            guard granted else {
                earError = AudioMicHub.deniedMessage
                return
            }
            heard = ChordEar.Heard()
            ear.reset()
            let ear = ear
            earError = micHub.start(
                owner: Self.earOwner,
                bufferSize: 4096,
                onPreempted: { DispatchQueue.main.async { heard = ChordEar.Heard() } },
                onSamples: { samples, rate in
                    ear.hear(samples, rate: rate) { now in
                        DispatchQueue.main.async { if isListening { heard = now } }
                    }
                }
            )
        }
    }

    private func stopListening() {
        micHub.stop(owner: Self.earOwner)
        ear.reset()
        heard = ChordEar.Heard()
    }

    private func startSession(_ chords: [String]) {
        player.stop()
        let line = chords.map { "[\($0)]" }.joined(separator: "    ")
        var used: [String] = []
        for chord in chords where !used.contains(chord) { used.append(chord) }
        let idea = Idea(
            title: "Progression in \(theoryKey.name)",
            lyrics: "\(line)\n\n\(line)\n",
            bpm: state.settings.bpm,
            musicalKey: theoryKey.name,
            chordSet: used.joined(separator: " ")
        )
        state.repository.upsertIdea(idea)
        state.activeIdeaId = idea.id
        state.navPath = [.idea(idea.id)]
    }
}
