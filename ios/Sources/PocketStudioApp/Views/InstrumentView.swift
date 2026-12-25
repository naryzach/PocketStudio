import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Full-featured Virtual Piano & Overhead Acoustic Drum Kit powered by `LiveSynth`,
/// using Android's exact Ivory/Ebony/ScoreLit/TabLit & DrumKit colors, with session recording & MIDI Out chip.
public struct InstrumentView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var synth: LiveSynth
    @ObservedObject private var midi = MidiOutputEngine.shared

    let ideaId: String?

    @State private var selectedSound: KeySound = .grand
    @State private var octaveShift: Int = 0
    @State private var activeNotes: Set<Int> = []
    @State private var hitDrumMidi: Int? = nil
    @State private var showMidiOut: Bool = false
    @State private var clickEnabled: Bool = false
    @State private var bannerMessage: String? = nil
    @State private var initialized: Bool = false

    public init(ideaId: String? = nil, synth: LiveSynth? = nil) {
        self.ideaId = ideaId
        self._synth = ObservedObject(wrappedValue: synth ?? LiveSynth())
    }

    private var idea: Idea? {
        guard let id = ideaId ?? state.activeIdeaId else { return state.activeIdea }
        return state.repository.ideas.first(where: { $0.id == id })
    }

    public var body: some View {
        VStack(spacing: 12) {
            // Transport + Sound Selector Header
            HStack(spacing: 10) {
                Menu {
                    ForEach(["Piano", "Synth", "Drums"], id: \.self) { group in
                        Section(group) {
                            ForEach(KeySound.allCases.filter { $0.group == group }) { s in
                                Button {
                                    selectedSound = s
                                    synth.sound = s
                                    state.settingsStore.update { $0.keySound = s }
                                } label: {
                                    HStack {
                                        Text(s.label)
                                        if s == selectedSound { Image(systemName: "checkmark") }
                                    }
                                }
                            }
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: selectedSound == .drums ? "circle.grid.3x3.fill" : "pianokeys")
                            .font(.caption)
                        Text(selectedSound.label)
                            .font(.subheadline.weight(.semibold))
                            .lineLimit(1)
                        Image(systemName: "chevron.down")
                            .font(.caption2)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(palette.surfaceContainerHigh)
                    .foregroundColor(palette.onSurface)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                }
                .disabled(synth.recording)

                Spacer()

                if idea != nil {
                    // Backing Play
                    Button {
                        if synth.backingPlaying { synth.pauseBacking() } else { synth.playBacking() }
                    } label: {
                        Image(systemName: synth.backingPlaying ? "pause.fill" : "play.fill")
                            .font(.caption.weight(.bold))
                            .frame(width: 34, height: 34)
                            .background(palette.surfaceContainerHigh)
                            .foregroundColor(synth.hasBacking ? palette.primary : palette.onSurfaceVariant.opacity(0.4))
                            .clipShape(SwiftUI.Circle())
                    }
                    .disabled(!synth.hasBacking || synth.recording)

                    // Record to session
                    Button {
                        if synth.recording { stopAndSave() } else { startRecording() }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: synth.recording ? "stop.fill" : "mic.fill")
                                .font(.caption.weight(.bold))
                            if synth.recording {
                                Text(synth.countIn > 0 ? "\(synth.countIn)" : formatClockTenths(synth.recordedMs))
                                    .font(.caption.monospacedDigit().weight(.bold))
                            }
                        }
                        .padding(.horizontal, synth.recording ? 10 : 0)
                        .frame(minWidth: 36, minHeight: 36)
                        .background(palette.record)
                        .foregroundColor(palette.onRecord)
                        .clipShape(Capsule())
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)

            // Secondary row: Octave + Click + MIDI Out chip
            HStack(spacing: 8) {
                if selectedSound != .drums {
                    HStack(spacing: 6) {
                        Button {
                            if octaveShift > -2 { octaveShift -= 1 }
                        } label: {
                            Image(systemName: "chevron.left")
                                .font(.caption.weight(.bold))
                                .frame(width: 28, height: 28)
                                .background(palette.surfaceContainerHigh)
                                .clipShape(SwiftUI.Circle())
                        }
                        Text("C\(3 + octaveShift)–B\(4 + octaveShift)")
                            .font(.caption.monospacedDigit().weight(.semibold))
                            .foregroundColor(palette.onSurfaceVariant)
                        Button {
                            if octaveShift < 2 { octaveShift += 1 }
                        } label: {
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.bold))
                                .frame(width: 28, height: 28)
                                .background(palette.surfaceContainerHigh)
                                .clipShape(SwiftUI.Circle())
                        }
                    }
                }

                StudioChip("Click", selected: clickEnabled, icon: clickEnabled ? "checkmark" : nil) {
                    if !synth.recording { clickEnabled.toggle() }
                }

                Spacer()

                Button {
                    showMidiOut = true
                } label: {
                    HStack(spacing: 4) {
                        SwiftUI.Circle()
                            .fill(midi.wifiConnected || !midi.coreMidiDestinations.isEmpty ? palette.good : palette.onSurfaceVariant.opacity(0.45))
                            .frame(width: 7, height: 7)
                        Text("MIDI Out")
                            .font(.caption.weight(.semibold))
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.surfaceContainerHigh)
                    .foregroundColor(palette.onSurface)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 16)

            if selectedSound == .drums {
                acousticDrumKitView
                    .padding(.horizontal, 12)
                    .padding(.bottom, 12)
            } else {
                pianoKeyboardView
                    .padding(.bottom, 12)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(selectedSound == .drums ? "Drum kit" : "Piano")
        .navigationBarTitleDisplayMode(.inline)
        .overlay(alignment: .bottom) {
            if let msg = bannerMessage {
                Text(msg)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(palette.onPrimary)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(palette.primary)
                    .clipShape(Capsule())
                    .padding(.bottom, 18)
            }
        }
        .sheet(isPresented: $showMidiOut) {
            NavigationStack { MidiControllerView() }
        }
        .onAppear {
            if !initialized {
                initialized = true
                selectedSound = state.settings.keySound
            }
            TakePlayer.shared.stop()
            synth.sound = selectedSound
            synth.start()
            prepareBacking()
        }
        .onDisappear {
            if synth.recording { stopAndSave() }
            synth.stop()
        }
    }

    // MARK: - Piano Keyboard (Exact Ivory #FAF8F2 & Ebony #1C1C1E)
    private var pianoKeyboardView: some View {
        let baseMidi = 48 + (octaveShift * 12)
        let whiteOffsets = [0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19, 21, 23]
        let blackKeys: [(pitch: Int, whiteIdx: Int)] = [
            (1, 0), (3, 1), (6, 3), (8, 4), (10, 5),
            (13, 7), (15, 8), (18, 10), (20, 11), (22, 12)
        ]

        return GeometryReader { geo in
            let keyWidth = max(44, (geo.size.width - 32) / 10.0)
            let keyHeight = min(280, max(160, geo.size.height - 20))
            let blackW = keyWidth * 0.64
            let blackH = keyHeight * 0.60

            ScrollView(.horizontal, showsIndicators: false) {
                ZStack(alignment: .topLeading) {
                    HStack(spacing: 2) {
                        ForEach(whiteOffsets, id: \.self) { offset in
                            let note = baseMidi + offset
                            let isDown = activeNotes.contains(note)
                            let isC = offset % 12 == 0
                            ZStack(alignment: .bottom) {
                                RoundedRectangle(cornerRadius: 6, style: .continuous)
                                    .fill(isDown ? palette.primaryContainer : InstrumentColors.ivory)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 6, style: .continuous)
                                            .stroke(InstrumentColors.keyLine.opacity(0.6), lineWidth: 1)
                                    )
                                Text(Tunings.label(note))
                                    .font(.system(size: isC ? 12 : 10, weight: isC ? .bold : .regular))
                                    .foregroundColor(isC ? InstrumentColors.ebony : Color(hex: 0x6E6E68))
                                    .padding(.bottom, 10)
                            }
                            .frame(width: keyWidth, height: keyHeight)
                            .gesture(
                                DragGesture(minimumDistance: 0)
                                    .onChanged { _ in pressKey(note) }
                                    .onEnded { _ in releaseKey(note) }
                            )
                        }
                    }

                    ForEach(blackKeys, id: \.pitch) { item in
                        let note = baseMidi + item.pitch
                        let isDown = activeNotes.contains(note)
                        let xOff = CGFloat(item.whiteIdx) * (keyWidth + 2) + keyWidth - (blackW * 0.5)
                        RoundedRectangle(cornerRadius: 4, style: .continuous)
                            .fill(isDown ? palette.primary : InstrumentColors.ebony)
                            .overlay(
                                RoundedRectangle(cornerRadius: 4, style: .continuous)
                                    .stroke(Color.black.opacity(0.5), lineWidth: 1)
                            )
                            .shadow(color: Color.black.opacity(0.28), radius: 2, y: 2)
                            .frame(width: blackW, height: blackH)
                            .offset(x: xOff, y: 0)
                            .gesture(
                                DragGesture(minimumDistance: 0)
                                    .onChanged { _ in pressKey(note) }
                                    .onEnded { _ in releaseKey(note) }
                            )
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
            }
        }
    }

    // MARK: - Overhead Acoustic Drum Kit (Android `DrumKitView.kt` colors)
    private var acousticDrumKitView: some View {
        VStack(spacing: 12) {
            // Top row: Crash, Hi-Hats, Ride, Clap
            HStack(spacing: 10) {
                cymbalPiece(midi: 49, label: "Crash")
                cymbalPiece(midi: 46, label: "Open Hat")
                cymbalPiece(midi: 42, label: "Closed Hat")
                cymbalPiece(midi: 51, label: "Ride")
            }

            // Middle row: Toms + Clap pad
            HStack(spacing: 12) {
                drumShell(midi: 50, label: "Tom 1", shellColor: InstrumentColors.kitTom)
                drumShell(midi: 47, label: "Tom 2", shellColor: InstrumentColors.kitTom)
                drumShell(midi: 43, label: "Floor", shellColor: InstrumentColors.kitFloorTom)
                clapPiece(midi: 39, label: "Clap")
            }

            // Bottom row: Snare & Kick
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
        let isHit = hitDrumMidi == midi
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
        .frame(maxWidth: .infinity, minHeight: 82, maxHeight: 105)
        .scaleEffect(isHit ? 0.94 : 1.0)
        .animation(.spring(response: 0.12, dampingFraction: 0.6), value: isHit)
        .gesture(DragGesture(minimumDistance: 0).onChanged { _ in strikeDrum(midi) }.onEnded { _ in releaseDrum(midi) })
    }

    private func drumShell(midi: Int, label: String, shellColor: Color) -> some View {
        let isHit = hitDrumMidi == midi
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
        .frame(maxWidth: .infinity, minHeight: 86, maxHeight: 112)
        .scaleEffect(isHit ? 0.94 : 1.0)
        .animation(.spring(response: 0.12, dampingFraction: 0.6), value: isHit)
        .gesture(DragGesture(minimumDistance: 0).onChanged { _ in strikeDrum(midi) }.onEnded { _ in releaseDrum(midi) })
    }

    private func kickPiece(midi: Int, label: String) -> some View {
        let isHit = hitDrumMidi == midi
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
        .frame(maxWidth: .infinity, minHeight: 88, maxHeight: 112)
        .scaleEffect(isHit ? 0.95 : 1.0)
        .animation(.spring(response: 0.12, dampingFraction: 0.6), value: isHit)
        .gesture(DragGesture(minimumDistance: 0).onChanged { _ in strikeDrum(midi) }.onEnded { _ in releaseDrum(midi) })
    }

    private func clapPiece(midi: Int, label: String) -> some View {
        let isHit = hitDrumMidi == midi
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
        .frame(maxWidth: .infinity, minHeight: 74, maxHeight: 96)
        .scaleEffect(isHit ? 0.94 : 1.0)
        .animation(.spring(response: 0.12, dampingFraction: 0.6), value: isHit)
        .gesture(DragGesture(minimumDistance: 0).onChanged { _ in strikeDrum(midi) }.onEnded { _ in releaseDrum(midi) })
    }

    // MARK: - Note Triggers & Recording
    private func pressKey(_ note: Int) {
        guard !activeNotes.contains(note) else { return }
        activeNotes.insert(note)
        if !midi.muteLocalAudio {
            synth.noteOn(midi: note, velocity: 0.85)
        }
        midi.sendNoteOn(note: note)
    }

    private func releaseKey(_ note: Int) {
        guard activeNotes.contains(note) else { return }
        activeNotes.remove(note)
        synth.noteOff(midi: note)
        midi.sendNoteOff(note: note)
    }

    private func strikeDrum(_ midiNote: Int) {
        guard hitDrumMidi != midiNote else { return }
        hitDrumMidi = midiNote
        if !midi.muteLocalAudio {
            synth.noteOn(midi: midiNote, velocity: 0.92)
        }
        midi.sendNoteOn(note: midiNote, channel: 10)
    }

    private func releaseDrum(_ midiNote: Int) {
        if hitDrumMidi == midiNote { hitDrumMidi = nil }
        synth.noteOff(midi: midiNote)
        midi.sendNoteOff(note: midiNote, channel: 10)
    }

    private func prepareBacking() {
        guard let idea = idea else { return }
        let mixTakes = state.repository.takes.filter { $0.ideaId == idea.id && $0.inMix }
        guard !mixTakes.isEmpty else {
            synth.loadBacking(url: nil)
            return
        }
        let sources = mixTakes.map { t in
            MixSource(
                url: state.repository.audioFileURL(fileName: t.fileName),
                volume: t.volume, pan: t.pan, offsetMs: t.offsetMs,
                bassDb: t.bass, trebleDb: t.treble, reverbPercent: t.reverb
            )
        }
        let outURL = FileManager.default.temporaryDirectory.appendingPathComponent("piano_backing_\(idea.id).wav")
        let reverb = idea.reverb
        let tone = MixTone(masterPercent: idea.mixMaster, bassDb: idea.mixBass, trebleDb: idea.mixTreble)
        Task.detached(priority: .userInitiated) {
            let ok = Mixdown.render(sources: sources, outURL: outURL, reverbPercent: reverb, tone: tone)
            await MainActor.run { self.synth.loadBacking(url: ok ? outURL : nil) }
        }
    }

    private func startRecording() {
        let fileName = "keys_\(UUID().uuidString).wav"
        let url = state.repository.audioFileURL(fileName: fileName)
        let bpm = (idea?.bpm ?? 0) > 0 ? (idea?.bpm ?? 100) : state.settings.bpm
        synth.sound = selectedSound
        _ = synth.startRecording(url: url, clickBpm: clickEnabled ? bpm : 0, countInBeats: clickEnabled ? state.settings.countInBeats : 0)
    }

    private func stopAndSave() {
        guard let url = synth.stopRecording() else { return }
        let notes = synth.lastNotes
        guard !notes.isEmpty, let idea = idea else {
            try? FileManager.default.removeItem(at: url)
            return
        }
        let info = Wav.info(url: url)
        let peaks = Wav.peaks(url: url, buckets: 128)
        let sizeBytes = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0
        let take = Take(
            ideaId: idea.id,
            fileName: url.lastPathComponent,
            label: selectedSound.label,
            durationMs: info?.durationMs ?? Int64(MidiTools.lengthMs(notes)),
            sizeBytes: sizeBytes,
            sampleRate: Synth.rate,
            channels: 1,
            peaks: StudioRepository.encodePeaks(peaks),
            volume: 1.0,
            inMix: true,
            notesJson: MidiCodec.encode(notes),
            noteSound: selectedSound.rawValue
        )
        state.repository.addTake(take)
        showBanner("Saved \(selectedSound.label) take")
        prepareBacking()
    }

    private func showBanner(_ text: String) {
        withAnimation { bannerMessage = text }
        Task {
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            await MainActor.run {
                if bannerMessage == text { withAnimation { bannerMessage = nil } }
            }
        }
    }
}
