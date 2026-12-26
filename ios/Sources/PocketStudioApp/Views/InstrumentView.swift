import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// A piano and a drum kit to play on, and to record into a session.
public struct InstrumentView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @StateObject private var synth = LiveSynth()
    @ObservedObject private var midi = MidiOutputEngine.shared

    let ideaId: String

    @State private var sound = KeySound.grand
    @State private var octave = 0
    @State private var down: Set<Int> = []
    @State private var clicks = false
    @State private var message: String?
    @State private var isSetUp = false
    @State private var isSaving = false

    public init(ideaId: String) { self.ideaId = ideaId }

    private var idea: Idea? { state.repository.idea(id: ideaId) }
    private var bpm: Int {
        guard let own = idea?.bpm, own > 0 else { return state.settings.bpm }
        return own
    }

    public var body: some View {
        VStack(spacing: 10) {
            HStack(spacing: 10) {
                soundMenu
                Spacer()
                backingButton
                recordButton
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)

            HStack(spacing: 8) {
                if sound != .drums { octaveControl }
                StudioChip("Click", selected: clicks, icon: clicks ? "checkmark" : nil) { clicks.toggle() }
                    .disabled(synth.recording)
                Spacer(minLength: 0)
                MidiOutButton()
            }
            .padding(.horizontal, 16)

            if let problem = synth.failed {
                Text(problem)
                    .font(.subheadline)
                    .foregroundColor(palette.error)
                    .padding(.horizontal, 16)
            }

            if sound == .drums {
                drumKit
                    .padding(.horizontal, 12)
                    .padding(.bottom, 12)
                    .frame(maxHeight: .infinity, alignment: .top)
            } else {
                KeyboardView(lowest: 48 + octave * 12, down: down, onDown: press, onUp: release)
                    .frame(maxHeight: 330)
                    .padding(.horizontal, 10)
                    .padding(.bottom, 12)
                    .frame(maxHeight: .infinity, alignment: .top)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(sound == .drums ? "Drum kit" : "Piano")
        .navigationBarTitleDisplayMode(.inline)
        .overlay(alignment: .bottom) {
            if let message {
                Text(message)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(palette.onPrimary)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(palette.primary)
                    .clipShape(Capsule())
                    .padding(.bottom, 18)
                    .allowsHitTesting(false)
            }
        }
        .onAppear {
            if !isSetUp {
                isSetUp = true
                sound = state.settings.keySound
            }
            TakePlayer.shared.stop()
            SoundPreview.shared.stopTune()
            synth.sound = sound
            synth.start()
            prepareBacking()
        }
        .onDisappear {
            letGo()
            if synth.recording { stopAndSave() }
            synth.stop()
        }
    }

    // MARK: - Controls
    private var soundMenu: some View {
        Menu {
            ForEach(["Piano", "Synth", "Drums"], id: \.self) { group in
                Section(group) {
                    ForEach(KeySound.allCases.filter { $0.group == group }) { choice in
                        Button { choose(choice) } label: {
                            if choice == sound {
                                Label(choice.label, systemImage: "checkmark")
                            } else {
                                Text(choice.label)
                            }
                        }
                    }
                }
            }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: sound == .drums ? "circle.grid.3x3.fill" : "pianokeys").font(.subheadline)
                Text(sound.label).font(.subheadline.weight(.semibold)).lineLimit(1)
                Image(systemName: "chevron.down").font(.caption2)
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 40)
            .background(palette.surfaceContainerHigh)
            .foregroundColor(palette.onSurface)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
        }
        .disabled(synth.recording)
        .accessibilityLabel("Sound, \(sound.label)")
    }

    @ViewBuilder
    private var backingButton: some View {
        if synth.hasBacking {
            Button {
                if synth.backingPlaying { synth.pauseBacking() } else { synth.playBacking() }
            } label: {
                Image(systemName: synth.backingPlaying ? "pause.fill" : "play.fill")
                    .font(.subheadline.weight(.bold))
                    .frame(width: 40, height: 40)
                    .background(palette.surfaceContainerHigh)
                    .foregroundColor(palette.primary)
                    .clipShape(SwiftUI.Circle())
            }
            .disabled(synth.recording)
            .accessibilityLabel(synth.backingPlaying ? "Pause the session" : "Play the session")
        }
    }

    private var recordButton: some View {
        Button {
            if synth.recording { stopAndSave() } else { startRecording() }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: synth.recording ? "stop.fill" : "record.circle").font(.subheadline.weight(.bold))
                Text(synth.recording ? (synth.countIn > 0 ? "\(synth.countIn)" : formatClockTenths(synth.recordedMs)) : isSaving ? "Saving…" : "Record")
                    .font(.subheadline.monospacedDigit().weight(.bold))
                    .lineLimit(1)
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 40)
            .background(palette.record)
            .foregroundColor(palette.onRecord)
            .clipShape(Capsule())
        }
        .buttonStyle(.plain)
        .disabled(isSaving)
        .accessibilityLabel(synth.recording ? "Stop recording" : "Record")
    }

    private var octaveControl: some View {
        HStack(spacing: 2) {
            octaveButton("chevron.left", "Octave down", by: -1)
            Text("From C\(3 + octave)")
                .font(.subheadline.monospacedDigit())
                .foregroundColor(palette.onSurface)
                .fixedSize()
            octaveButton("chevron.right", "Octave up", by: 1)
        }
    }

    private func octaveButton(_ icon: String, _ label: String, by step: Int) -> some View {
        let isPossible = (-2...2).contains(octave + step)
        return Button {
            if isPossible { octave += step }
        } label: {
            Image(systemName: icon)
                .font(.subheadline.weight(.bold))
                .foregroundColor(isPossible ? palette.primary : palette.onSurfaceVariant.opacity(0.4))
                .frame(width: 34, height: 36)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!isPossible)
        .accessibilityLabel(label)
    }

    // MARK: - Drum kit, seen from above
    private var drumKit: some View {
        VStack(spacing: 12) {
            HStack(spacing: 10) {
                cymbalPiece(midi: 49, label: "Crash")
                cymbalPiece(midi: 46, label: "Open Hat")
                cymbalPiece(midi: 42, label: "Closed Hat")
                cymbalPiece(midi: 51, label: "Ride")
            }

            HStack(spacing: 12) {
                drumShell(midi: 50, label: "Tom 1", shellColor: InstrumentColors.kitTom)
                drumShell(midi: 47, label: "Tom 2", shellColor: InstrumentColors.kitTom)
                drumShell(midi: 43, label: "Floor", shellColor: InstrumentColors.kitFloorTom)
                clapPiece(midi: 39, label: "Clap")
            }

            HStack(spacing: 16) {
                drumShell(midi: 38, label: "Snare", shellColor: InstrumentColors.kitSnare)
                kickPiece(midi: 36, label: "Kick")
            }
        }
        .padding(14)
        .background(palette.onSurface.opacity(0.06))
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.lg, style: .continuous))
    }

    private func cymbalPiece(midi: Int, label: String) -> some View {
        let isHit = down.contains(midi)
        return ZStack {
            SwiftUI.Circle()
                .fill(
                    RadialGradient(
                        colors: [InstrumentColors.kitGoldLight, InstrumentColors.kitGoldDark],
                        center: .center,
                        startRadius: 4,
                        endRadius: 48
                    )
                )
                .overlay(SwiftUI.Circle().stroke(InstrumentColors.kitGoldRim, lineWidth: 2))
                .overlay(SwiftUI.Circle().fill(Color.white.opacity(isHit ? 0.45 : 0)))
            SwiftUI.Circle()
                .fill(InstrumentColors.kitGoldLight)
                .frame(width: 14, height: 14)
            Text(label)
                .font(.caption2.weight(.bold))
                .foregroundColor(InstrumentColors.kitInk)
                .offset(y: 22)
        }
        .frame(maxWidth: .infinity, minHeight: 40, maxHeight: 105)
        .scaleEffect(isHit ? 0.94 : 1.0)
        .animation(.spring(response: 0.12, dampingFraction: 0.6), value: isHit)
        .played(midi, name: label, onDown: press, onUp: release)
    }

    private func drumShell(midi: Int, label: String, shellColor: Color) -> some View {
        let isHit = down.contains(midi)
        return ZStack {
            SwiftUI.Circle()
                .fill(shellColor)
                .overlay(SwiftUI.Circle().stroke(InstrumentColors.kitMetalLight, lineWidth: 3))
            SwiftUI.Circle()
                .fill(InstrumentColors.kitCream)
                .padding(7)
                .overlay(SwiftUI.Circle().fill(Color.white.opacity(isHit ? 0.5 : 0)).padding(7))
            Text(label)
                .font(.caption.weight(.bold))
                .foregroundColor(InstrumentColors.kitInk)
        }
        .frame(maxWidth: .infinity, minHeight: 40, maxHeight: 112)
        .scaleEffect(isHit ? 0.94 : 1.0)
        .animation(.spring(response: 0.12, dampingFraction: 0.6), value: isHit)
        .played(midi, name: label, onDown: press, onUp: release)
    }

    private func kickPiece(midi: Int, label: String) -> some View {
        let isHit = down.contains(midi)
        return ZStack {
            RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous)
                .fill(InstrumentColors.kitKick)
                .overlay(
                    RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous)
                        .stroke(InstrumentColors.kitMetalLight, lineWidth: 3)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous)
                        .fill(Color.white.opacity(isHit ? 0.4 : 0))
                )
            VStack(spacing: 4) {
                Text(label)
                    .font(.headline.weight(.bold))
                    .foregroundColor(.white)
                RoundedRectangle(cornerRadius: 4)
                    .fill(InstrumentColors.kitMetal)
                    .frame(width: 28, height: 10)
            }
        }
        .frame(maxWidth: .infinity, minHeight: 40, maxHeight: 112)
        .scaleEffect(isHit ? 0.95 : 1.0)
        .animation(.spring(response: 0.12, dampingFraction: 0.6), value: isHit)
        .played(midi, name: label, onDown: press, onUp: release)
    }

    private func clapPiece(midi: Int, label: String) -> some View {
        let isHit = down.contains(midi)
        return ZStack {
            RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous)
                .fill(InstrumentColors.kitPad)
                .overlay(
                    RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous)
                        .fill(Color.white.opacity(isHit ? 0.45 : 0))
                )
            Text(label)
                .font(.caption.weight(.bold))
                .foregroundColor(.white)
        }
        .frame(maxWidth: .infinity, minHeight: 40, maxHeight: 96)
        .scaleEffect(isHit ? 0.94 : 1.0)
        .animation(.spring(response: 0.12, dampingFraction: 0.6), value: isHit)
        .played(midi, name: label, onDown: press, onUp: release)
    }

    // MARK: - Playing
    private func choose(_ choice: KeySound) {
        letGo()
        sound = choice
        synth.sound = choice
        state.settingsStore.update { $0.keySound = choice }
    }

    private func press(_ note: Int) {
        guard down.insert(note).inserted else { return }
        let isDrum = sound == .drums
        if !midi.muteLocalAudio { synth.noteOn(midi: note, velocity: isDrum ? 0.92 : 0.85) }
        midi.sendNoteOn(note: note, channel: isDrum ? 10 : nil)
    }

    private func release(_ note: Int) {
        guard down.remove(note) != nil else { return }
        synth.noteOff(midi: note)
        midi.sendNoteOff(note: note, channel: sound == .drums ? 10 : nil)
    }

    private func letGo() {
        for note in down { release(note) }
    }

    /// The rest of the session, to play along with.
    private func prepareBacking() {
        Task {
            guard let idea else { return }
            let mix = await state.render(state.mixSources(of: ideaId), of: idea, as: "keys_backing")
            synth.loadBacking(url: mix)
        }
    }

    private func startRecording() {
        let url = state.repository.audioFileURL(fileName: "keys_\(UUID().uuidString).wav")
        if !synth.startRecording(url: url, clickBpm: clicks ? bpm : 0, countInBeats: clicks ? state.settings.countInBeats : 0) {
            show("The recording could not be started. Is the phone full?")
        }
    }

    private func stopAndSave() {
        guard let url = synth.stopRecording() else { return }
        let notes = synth.lastNotes
        guard !notes.isEmpty else {
            try? FileManager.default.removeItem(at: url)
            show("Nothing was played, so nothing is saved.")
            return
        }
        let sound = sound
        isSaving = true
        Task {
            await state.keepPlayed(url, notes: notes, sound: sound, label: sound.label, in: ideaId)
            isSaving = false
            show("Saved in the session")
            prepareBacking()
        }
    }

    private func show(_ text: String) {
        withAnimation { message = text }
        Task {
            try? await Task.sleep(nanoseconds: 2_500_000_000)
            if message == text { withAnimation { message = nil } }
        }
    }
}
