import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// The notes of a scale on the instrument, and practice that listens whether they are played.
struct ScalesCard: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject private var micHub = AudioMicHub.shared

    /// The key on the circle of fifths. The scale goes along with it.
    let theoryKey: MusicKey

    private static let owner = "scale-practice"

    private enum Instrument: String, CaseIterable { case guitar = "Strings", piano = "Piano" }

    @State private var root = "C"
    @State private var scaleId = "major"
    @State private var instrument = Instrument.guitar
    @State private var upAndDown = false
    @State private var isShown = false

    @State private var practice: ScalePractice?
    /// How many notes of the practice are done. ScalePractice is a class, so SwiftUI does not see it change.
    @State private var done = 0
    @State private var wrong: Int?
    @State private var problem: String?
    @State private var follower = PitchFollower()

    private var scale: ScaleDef { Scales.find(scaleId) }
    private var rootPitch: Int { Spelling.pitchClass(root) }
    private var title: String { "\(root) \(scale.name)" }
    private var isPracticing: Bool { practice != nil && micHub.activeOwner == Self.owner && micHub.isListening }

    /// The strings of the tuning in use. The chromatic one has none.
    private var tuning: Tuning {
        let chosen = Tunings.find(id: state.settings.tuningId, custom: state.repository.customTunings)
        return chosen.isChromatic ? Tunings.find(id: Tunings.defaultId, custom: []) : chosen
    }

    var body: some View {
        let names = Dictionary(zip(Scales.pitchClasses(root: rootPitch, scale: scale), Scales.names(root: root, scale: scale)), uniquingKeysWith: { first, _ in first })
        CollapsibleCard(title: "Scales", summary: title, icon: "pianokeys", initiallyExpanded: true) {
            choice

            Text("\(scale.blurb): \(Scales.names(root: root, scale: scale).joined(separator: " "))")
                .font(.subheadline)
                .foregroundColor(palette.onSurface)

            FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                StudioChip("Hear it", icon: "play.fill") { play() }
                StudioChip(isPracticing ? "Stop practice" : "Practice", selected: isPracticing, icon: isPracticing ? "stop.fill" : "mic.fill") {
                    if isPracticing { endPractice() } else { startPractice() }
                }
                StudioChip("Up and down", selected: upAndDown, icon: upAndDown ? "checkmark" : nil) { upAndDown.toggle() }
            }

            if let problem {
                Text(problem).font(.subheadline).foregroundColor(palette.error)
            }
            if let practice { progress(of: practice, names: names) }

            Picker("Instrument", selection: $instrument) {
                ForEach(Instrument.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented)

            switch instrument {
            case .guitar: fretboard(names)
            case .piano: piano(names)
            }
        }
        .onAppear {
            isShown = true
            follow(theoryKey)
        }
        .onDisappear {
            isShown = false
            endPractice()
        }
        .onChange(of: scenePhase) { if $0 == .background { endPractice() } }
        .onChange(of: theoryKey) { follow($0) }
        .onChange(of: root) { _ in scaleChanged() }
        .onChange(of: scaleId) { _ in scaleChanged() }
        .onChange(of: upAndDown) { _ in scaleChanged() }
    }

    private var choice: some View {
        HStack(spacing: 8) {
            Menu {
                ForEach(Spelling.roots, id: \.self) { name in
                    Button(name) { root = name }
                }
            } label: {
                menuLabel(root)
            }
            .accessibilityLabel("Root, \(root)")
            Menu {
                ForEach(Scales.all) { scale in
                    Button(scale.name) { scaleId = scale.id }
                }
            } label: {
                menuLabel(scale.name)
            }
            .accessibilityLabel("Scale, \(scale.name)")
            Spacer(minLength: 0)
        }
    }

    private func menuLabel(_ text: String) -> some View {
        HStack(spacing: 5) {
            Text(text).font(.subheadline.weight(.semibold)).lineLimit(1)
            Image(systemName: "chevron.down").font(.caption2)
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 36)
        .background(palette.surfaceContainerHigh)
        .foregroundColor(palette.onSurface)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
    }

    private func progress(of practice: ScalePractice, names: [Int: String]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if practice.isDone {
                Label("You played all of it!", systemImage: "checkmark.circle.fill")
                    .font(.subheadline.weight(.bold))
                    .foregroundColor(palette.good)
            } else if let next = practice.nextTarget {
                HStack {
                    Text("Play \(names[next] ?? "")")
                        .font(.headline)
                        .foregroundColor(palette.primary)
                    Spacer()
                    if let wrong {
                        Text("That was \(names[wrong] ?? Spelling.name(wrong, flats: Spelling.prefersFlats(root)))")
                            .font(.subheadline.weight(.semibold))
                            .foregroundColor(palette.warn)
                    }
                    Text("\(done) of \(practice.targets.count)")
                        .font(.caption.monospacedDigit())
                        .foregroundColor(palette.onSurfaceVariant)
                }
            }
            FlowLayout(horizontalSpacing: 5, verticalSpacing: 5) {
                ForEach(practice.targets.indices, id: \.self) { i in
                    let isDone = i < done
                    let isNext = i == done
                    Text(names[practice.targets[i]] ?? "")
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 5)
                        .background(isDone ? palette.good.opacity(0.25) : isNext ? palette.primary : palette.surfaceContainerLow)
                        .foregroundColor(isDone ? palette.good : isNext ? palette.onPrimary : palette.onSurfaceVariant)
                        .clipShape(Capsule())
                }
            }
            .accessibilityHidden(true)
        }
        .padding(10)
        .background(palette.surfaceContainerHigh)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
    }

    // MARK: - The instruments

    private func fretboard(_ names: [Int: String]) -> some View {
        let strings = Array(tuning.notes.reversed())
        return VStack(alignment: .leading, spacing: 4) {
            // Thirteen columns do not fit a phone in a size that can be read, so the board scrolls.
            ScrollView(.horizontal, showsIndicators: false) {
                VStack(spacing: 0) {
                    ForEach(strings.indices, id: \.self) { string in
                        HStack(spacing: 0) {
                            ForEach(0...12, id: \.self) { fret in
                                fretCell(midi: strings[string] + fret, fret: fret, thickness: 1 + CGFloat(string) * 0.3, names: names)
                            }
                        }
                    }
                    HStack(spacing: 0) {
                        ForEach(0...12, id: \.self) { fret in
                            Text("\(fret)")
                                .font(.system(size: 11, weight: [3, 5, 7, 9, 12].contains(fret) ? .bold : .regular))
                                .foregroundColor(palette.onSurfaceVariant)
                                .frame(width: Self.fretWidth, height: 18)
                        }
                    }
                    .accessibilityHidden(true)
                }
            }
            Text("\(tuning.name), lowest string at the bottom")
                .font(.caption)
                .foregroundColor(palette.onSurfaceVariant)
        }
    }

    private static let fretWidth: CGFloat = 38

    private func fretCell(midi: Int, fret: Int, thickness: CGFloat, names: [Int: String]) -> some View {
        let pitch = midi % 12
        let name = names[pitch]
        let isRoot = pitch == rootPitch
        return Button {
            SoundPreview.shared.playEvents([NoteEvent(at: 0, len: 1.0, midi: midi, vel: 0.8, timbre: .pluck)])
        } label: {
            ZStack {
                (fret == 0 ? palette.surfaceVariant : palette.surfaceContainerLow)
                Rectangle().fill(palette.outline.opacity(0.6)).frame(height: thickness)
                if let name {
                    Text(name)
                        .font(.system(size: 11, weight: .bold))
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                        .foregroundColor(isRoot ? palette.onPrimary : palette.onSecondary)
                        .frame(width: 25, height: 25)
                        .background(isRoot ? palette.primary : palette.secondary)
                        .clipShape(SwiftUI.Circle())
                }
            }
            .frame(width: Self.fretWidth, height: 31)
            .overlay(alignment: .trailing) {
                Rectangle().fill(palette.outlineVariant).frame(width: fret == 0 ? 3 : 1)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Tunings.label(midi))
        .accessibilityHidden(name == nil)
    }

    private func piano(_ names: [Int: String]) -> some View {
        var marks: [Int: KeyboardView.KeyMarking] = [:]
        for midi in 60...84 {
            guard let name = names[midi % 12] else { continue }
            let isRoot = midi % 12 == rootPitch
            marks[midi] = .init(text: name, color: isRoot ? palette.primary : palette.secondary, ink: isRoot ? palette.onPrimary : palette.onSecondary)
        }
        return KeyboardView(lowest: 60, whiteKeys: 8, marks: marks, onDown: { midi in
            SoundPreview.shared.playMidi(midi, sound: state.settings.keySound)
        })
        .frame(height: 130)
    }

    // MARK: - Hearing and practicing

    private func follow(_ key: MusicKey) {
        root = key.tonicName
        if key.minor, scaleId == "major" { scaleId = "minor" }
        if !key.minor, scaleId == "minor" { scaleId = "major" }
    }

    private func scaleChanged() {
        if isPracticing { startPractice() } else { practice = nil }
    }

    private func play() {
        endPractice()
        let midis = Scales.runMidis(root: rootPitch, scale: scale, low: 60, down: upAndDown)
        SoundPreview.shared.playEvents(TheoryPlayback.run(midis), sound: state.settings.keySound)
    }

    private func startPractice() {
        problem = nil
        guard !state.isRecording else {
            problem = "The microphone is used for the recording right now."
            return
        }
        SoundPreview.shared.stopTune()
        micHub.askPermission { granted in
            // The user may have gone on to another screen before answering.
            guard isShown else { return }
            guard granted else {
                problem = AudioMicHub.deniedMessage
                return
            }
            let follower = follower
            follower.lowestHz = Tunings.lowestHz(of: tuning)
            follower.reset()
            problem = micHub.start(
                owner: Self.owner,
                onPreempted: { DispatchQueue.main.async { practice = nil } },
                onSamples: { samples, rate in
                    follower.hear(samples, rate: rate) { hz in
                        DispatchQueue.main.async { heard(hz) }
                    }
                }
            )
            done = 0
            wrong = nil
            practice = problem == nil ? ScalePractice(targets: Scales.run(root: rootPitch, scale: scale, down: upAndDown)) : nil
        }
    }

    private func endPractice() {
        micHub.stop(owner: Self.owner)
        follower.reset()
        practice = nil
    }

    private func heard(_ hz: Float?) {
        guard let practice, isPracticing else { return }
        var pitch: Int?
        if let hz, hz > 0 {
            let midi = 69 + 12 * log2(Double(hz) / 440)
            // In the middle between two notes it could be either.
            if abs(midi - midi.rounded()) <= 0.4 { pitch = Int(midi.rounded()) }
        }
        switch practice.hear(pitch) {
        case .right:
            done = practice.index
            wrong = nil
            // The result stays, only the microphone goes off.
            if practice.isDone { micHub.stop(owner: Self.owner) }
        case .wrong: wrong = practice.lastWrong
        case .none: break
        }
    }
}
