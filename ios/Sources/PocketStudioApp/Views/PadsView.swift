import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// 16-Pad Grid instrument matching Android v0.4.0 `PadsScreen.kt` + `PadGrid.kt` + MIDI Out chip.
public struct PadsView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var synth: LiveSynth
    @ObservedObject private var midi = MidiOutputEngine.shared

    let ideaId: String

    @State private var bank: Pads.Bank = .drums
    @State private var chordOption: ChordOption = ChordOption(label: "Key chords", chords: [])
    @State private var chordSound: KeySound = .pad
    @State private var noteSound: KeySound = .lead
    @State private var tonic: Int = 0
    @State private var scaleId: String = "major"
    @State private var octave: Int = 3

    @State private var clickEnabled: Bool = true
    @State private var snapPerBeat: Int = 4
    @State private var repeatPerBeat: Int = 0
    @State private var dynamics: Bool = true
    @State private var bpm: Int = 100

    @State private var downPads: Set<Int> = []
    @State private var lastPad: Pads.Pad? = nil
    @State private var showTypeChords: Bool = false
    @State private var showTempoSheet: Bool = false
    @State private var showMidiOut: Bool = false
    @State private var bannerMessage: String? = nil
    @State private var initialized: Bool = false

    public init(ideaId: String, synth: LiveSynth? = nil) {
        self.ideaId = ideaId
        self._synth = ObservedObject(wrappedValue: synth ?? LiveSynth())
    }

    private var idea: Idea? {
        state.repository.ideas.first(where: { $0.id == ideaId })
    }

    private var musicKey: MusicKey {
        if let raw = idea?.musicalKey, let k = MusicKey.parse(raw) { return k }
        return MusicKey(tonic: 0, minor: false)
    }

    private var activeScale: ScaleDef {
        Scales.find(scaleId)
    }

    private var activeSound: KeySound {
        switch bank {
        case .drums: return .drums
        case .chords: return chordSound
        case .notes: return noteSound
        }
    }

    private var chordOptions: [ChordOption] {
        var list = [ChordOption(label: "The chords of \(musicKey.name)", chords: [])]
        if let idea = idea {
            list.append(contentsOf: ChordSources.options(idea: idea, key: musicKey))
        }
        return list
    }

    private var pads: [Pads.Pad?] {
        switch bank {
        case .drums:
            return Pads.drums()
        case .chords:
            if chordOption.chords.isEmpty {
                return Pads.keyChords(musicKey)
            } else {
                return Pads.listChords(chordOption.chords, key: musicKey)
            }
        case .notes:
            let minorThird = activeScale.intervals.count > 2 && activeScale.intervals[2] == 3
            let flats = MusicKey(tonic: tonic, minor: minorThird).flats
            return Pads.notePads(tonic: tonic, scale: activeScale, octave: octave, flats: flats)
        }
    }

    public var body: some View {
        GeometryReader { geo in
            let isLandscape = geo.size.width > geo.size.height
            Group {
                if isLandscape {
                    HStack(spacing: 10) {
                        ScrollView {
                            VStack(alignment: .leading, spacing: 10) {
                                transportBar
                                padWindow(compact: true)
                                controlsSection
                            }
                            .padding(.vertical, 8)
                        }
                        .frame(width: min(geo.size.width * 0.42, 340))

                        PadGridView(
                            pads: pads,
                            down: downPads,
                            dynamics: dynamics,
                            onDown: padDown,
                            onUp: padUp
                        )
                        .padding(8)
                    }
                } else {
                    VStack(spacing: 8) {
                        transportBar
                        controlsSection
                        padWindow(compact: false)
                        PadGridView(
                            pads: pads,
                            down: downPads,
                            dynamics: dynamics,
                            onDown: padDown,
                            onUp: padUp
                        )
                        .frame(maxHeight: min(geo.size.width * 1.06, geo.size.height * 0.56))
                        .padding(.horizontal, 10)
                        .padding(.bottom, 10)
                    }
                }
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Pads")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    showMidiOut = true
                } label: {
                    HStack(spacing: 4) {
                        SwiftUI.Circle()
                            .fill(midi.wifiConnected || !midi.coreMidiDestinations.isEmpty ? palette.good : palette.onSurfaceVariant.opacity(0.5))
                            .frame(width: 7, height: 7)
                        Text("MIDI Out")
                            .font(.caption.weight(.semibold))
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(palette.surfaceContainerHigh)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .overlay(alignment: .bottom) {
            if let msg = bannerMessage {
                Text(msg)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(palette.onPrimary)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(palette.primary)
                    .clipShape(Capsule())
                    .padding(.bottom, 16)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .sheet(isPresented: $showTypeChords) {
            TypeChordsSheet(initial: chordOption.chords.joined(separator: " "), label: "One chord a pad") { typed in
                let parsed = ChordSources.parseTyped(typed)
                if !parsed.isEmpty {
                    chordOption = ChordOption(label: "Typed in", chords: parsed)
                }
            }
        }
        .sheet(isPresented: $showTempoSheet) {
            PadTempoSheet(bpm: bpm, sessionBpm: idea?.bpm ?? 0) { newBpm in
                bpm = newBpm
            }
        }
        .sheet(isPresented: $showMidiOut) {
            NavigationStack {
                MidiControllerView()
            }
        }
        .onAppear {
            if !initialized {
                initialized = true
                let ps = state.settings.pads
                bank = ps.bank
                chordSound = ps.chordSound
                noteSound = ps.noteSound
                clickEnabled = ps.click
                snapPerBeat = ps.snap
                repeatPerBeat = ps.repeatRate
                dynamics = ps.dynamics
                tonic = musicKey.tonic
                scaleId = musicKey.minor ? "minor" : "major"
                let sessionBpm = idea?.bpm ?? 0
                bpm = sessionBpm > 0 ? max(Loops.minBpm, min(Loops.maxBpm, sessionBpm)) : max(Loops.minBpm, min(Loops.maxBpm, state.settings.bpm))
                chordOption = ChordOption(label: "The chords of \(musicKey.name)", chords: [])
            }
            TakePlayer.shared.stop()
            synth.sound = activeSound
            synth.start()
            prepareBacking()
        }
        .onChange(of: bank) { newBank in
            synth.releaseAll()
            downPads.removeAll()
            synth.sound = activeSound
            state.settingsStore.update { $0.pads.bank = newBank }
        }
        .onChange(of: chordSound) { newVal in
            synth.sound = activeSound
            state.settingsStore.update { $0.pads.chordSound = newVal }
        }
        .onChange(of: noteSound) { newVal in
            synth.sound = activeSound
            state.settingsStore.update { $0.pads.noteSound = newVal }
        }
        .onDisappear {
            if synth.recording {
                stopAndSaveRecording()
            }
            synth.stop()
        }
    }

    // MARK: - Transport
    private var transportBar: some View {
        let counting = synth.recording && synth.countIn > 0
        return HStack(spacing: 10) {
            Button {
                if synth.backingPlaying { synth.pauseBacking() } else { synth.playBacking() }
            } label: {
                Image(systemName: synth.backingPlaying ? "pause.fill" : "play.fill")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(synth.hasBacking ? palette.onPrimaryContainer : palette.onSurfaceVariant.opacity(0.4))
                    .frame(width: 42, height: 42)
                    .background(palette.surfaceContainerHigh)
                    .clipShape(SwiftUI.Circle())
            }
            .disabled(!synth.hasBacking || synth.recording)

            Button {
                if synth.recording {
                    stopAndSaveRecording()
                } else {
                    startRecording()
                }
            } label: {
                Image(systemName: synth.recording ? "stop.fill" : "mic.fill")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundColor(palette.onRecord)
                    .frame(width: 42, height: 42)
                    .background(palette.record)
                    .clipShape(SwiftUI.Circle())
            }

            VStack(alignment: .leading, spacing: 1) {
                Text(counting ? "\(synth.countIn)" : (synth.recording ? formatClockTenths(synth.recordedMs) : formatClock(synth.backingMs)))
                    .font(.headline.monospacedDigit())
                    .foregroundColor(synth.recording ? palette.record : palette.onSurface)
                Text(counting ? "Count-in" : (synth.recording ? "Recording" : (synth.hasBacking ? "Backing ready" : "No backing")))
                    .font(.caption2)
                    .foregroundColor(palette.onSurfaceVariant)
            }

            Spacer()

            Button {
                showTempoSheet = true
            } label: {
                let sBpm = idea?.bpm ?? 0
                let suffix = (sBpm > 0 && sBpm != bpm) ? " (session \(sBpm))" : ""
                Text("\(bpm) BPM\(suffix)")
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.surfaceContainerHigh)
                    .foregroundColor(palette.onSurface)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(synth.recording)
        }
        .padding(.horizontal, 14)
        .padding(.top, 6)
    }

    // MARK: - Controls
    private var controlsSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Picker("Bank", selection: $bank) {
                ForEach(Pads.Bank.allCases) { b in
                    Text(b.label).tag(b)
                }
            }
            .pickerStyle(.segmented)
            .disabled(synth.recording)

            if bank == .chords {
                FlowLayout(horizontalSpacing: 8, verticalSpacing: 6) {
                    Menu {
                        ForEach(chordOptions) { option in
                            Button {
                                chordOption = option
                            } label: {
                                Text(option.chords.isEmpty ? option.label : "\(option.label) — \(option.chords.joined(separator: " "))")
                            }
                        }
                        Divider()
                        Button("Type your own...") { showTypeChords = true }
                    } label: {
                        chipLabel(chordOption.label, trailing: "chevron.down")
                    }
                    .disabled(synth.recording)

                    soundMenu(current: chordSound) { chordSound = $0 }
                }
            } else if bank == .notes {
                let minorThird = activeScale.intervals.count > 2 && activeScale.intervals[2] == 3
                let flats = MusicKey(tonic: tonic, minor: minorThird).flats
                let allMidis = pads.compactMap { $0 }.flatMap { $0.midis }
                FlowLayout(horizontalSpacing: 8, verticalSpacing: 6) {
                    Menu {
                        ForEach(0..<12, id: \.self) { pc in
                            Button(Spelling.name(pc, flats: MusicKey(tonic: pc, minor: false).flats)) {
                                tonic = pc
                            }
                        }
                    } label: {
                        chipLabel("Key: \(Spelling.name(tonic, flats: flats))", trailing: "chevron.down")
                    }
                    .disabled(synth.recording)

                    Menu {
                        ForEach(Scales.all) { s in
                            Button(s.name) {
                                scaleId = s.id
                                octave = min(octave, Pads.highestOctave(tonic: tonic, scale: s))
                            }
                        }
                    } label: {
                        chipLabel(activeScale.name, trailing: "chevron.down")
                    }
                    .disabled(synth.recording)

                    soundMenu(current: noteSound) { noteSound = $0 }

                    HStack(spacing: 4) {
                        Button {
                            if octave > 0 { octave -= 1 }
                        } label: {
                            Image(systemName: "chevron.down")
                                .frame(width: 28, height: 28)
                                .background(palette.surfaceContainerHigh)
                                .clipShape(SwiftUI.Circle())
                        }
                        .disabled(synth.recording || octave <= 0)

                        if let lo = allMidis.min(), let hi = allMidis.max() {
                            Text("\(Tunings.label(lo))–\(Tunings.label(hi))")
                                .font(.caption.monospacedDigit())
                                .foregroundColor(palette.onSurfaceVariant)
                        }

                        Button {
                            let maxOct = Pads.highestOctave(tonic: tonic, scale: activeScale)
                            if octave < maxOct { octave += 1 }
                        } label: {
                            Image(systemName: "chevron.up")
                                .frame(width: 28, height: 28)
                                .background(palette.surfaceContainerHigh)
                                .clipShape(SwiftUI.Circle())
                        }
                        .disabled(synth.recording || octave >= Pads.highestOctave(tonic: tonic, scale: activeScale))
                    }
                }
            }

            // Performance chips: Click, Snap, Repeat, Touch dynamics
            FlowLayout(horizontalSpacing: 8, verticalSpacing: 6) {
                StudioChip("Click", selected: clickEnabled, icon: clickEnabled ? "checkmark" : nil) {
                    guard !synth.recording else { return }
                    clickEnabled.toggle()
                    state.settingsStore.update { $0.pads.click = clickEnabled }
                }

                Menu {
                    ForEach([0, 2, 4], id: \.self) { n in
                        Button(stepName(n)) {
                            snapPerBeat = n
                            state.settingsStore.update { $0.pads.snap = n }
                        }
                    }
                } label: {
                    chipLabel("Snap: \(stepName(snapPerBeat))", trailing: "chevron.down")
                }
                .disabled(synth.recording)

                Menu {
                    ForEach([0, 2, 4, 8], id: \.self) { n in
                        Button(stepName(n)) {
                            repeatPerBeat = n
                            state.settingsStore.update { $0.pads.repeatRate = n }
                        }
                    }
                } label: {
                    chipLabel("Repeat: \(stepName(repeatPerBeat))", trailing: "chevron.down")
                }

                StudioChip("Touch dynamics", selected: dynamics, icon: dynamics ? "checkmark" : nil) {
                    dynamics.toggle()
                    state.settingsStore.update { $0.pads.dynamics = dynamics }
                }
            }
        }
        .padding(.horizontal, 14)
    }

    private func soundMenu(current: KeySound, onPick: @escaping (KeySound) -> Void) -> some View {
        Menu {
            ForEach(KeySound.melodic) { sound in
                Button {
                    onPick(sound)
                } label: {
                    HStack {
                        Text(sound.label)
                        if sound == current { Image(systemName: "checkmark") }
                    }
                }
            }
        } label: {
            chipLabel(current.label, trailing: "chevron.down")
        }
        .disabled(synth.recording)
    }

    private func chipLabel(_ text: String, trailing: String) -> some View {
        HStack(spacing: 4) {
            Text(text)
                .font(.caption.weight(.medium))
                .lineLimit(1)
            Image(systemName: trailing)
                .font(.caption2)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(palette.surfaceContainerHigh)
        .foregroundColor(palette.onSurface)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous)
                .stroke(palette.outlineVariant, lineWidth: 0.75)
        )
    }

    private func padWindow(compact: Bool) -> some View {
        let keysText: String
        if let pad = lastPad {
            keysText = bank == .drums ? "Drum kit" : pad.midis.map { Tunings.label($0) }.joined(separator: " ")
        } else {
            keysText = bank.blurb
        }
        let accentColor = !downPads.isEmpty ? palette.primary : palette.onSurfaceVariant
        return Group {
            if compact {
                HStack(spacing: 10) {
                    Text(lastPad?.label ?? "-")
                        .font(.title3.weight(.bold))
                        .foregroundColor(accentColor)
                        .lineLimit(1)
                    Text(keysText)
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .lineLimit(1)
                    Spacer()
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
            } else {
                VStack(alignment: .leading, spacing: 2) {
                    Text(lastPad?.label ?? "-")
                        .font(.title2.weight(.bold))
                        .foregroundColor(accentColor)
                        .lineLimit(1)
                    Text(keysText)
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
            }
        }
        .background(palette.surfaceContainerHigh)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
        .padding(.horizontal, 14)
    }

    // MARK: - Pad Events
    private func padDown(index: Int, velocity: Float) {
        guard index >= 0, index < pads.count, let pad = pads[index] else { return }
        downPads.insert(index)
        lastPad = pad
        let rep = Pads.periodMs(bpm: bpm, perBeat: repeatPerBeat)
        let ch = bank == .drums ? 10 : midi.channel
        let midiVel = max(1, min(127, Int(velocity * 127.0)))
        for m in pad.midis {
            if !midi.muteLocalAudio {
                synth.noteOn(midi: m, velocity: velocity, repeatMs: rep)
            }
            midi.sendNoteOn(note: m, velocity: midiVel, channel: ch)
        }
    }

    private func padUp(index: Int) {
        guard downPads.contains(index) else { return }
        downPads.remove(index)
        guard index >= 0, index < pads.count, let pad = pads[index] else { return }
        let ch = bank == .drums ? 10 : midi.channel
        for m in pad.midis {
            synth.noteOff(midi: m)
            midi.sendNoteOff(note: m, channel: ch)
        }
    }

    // MARK: - Backing & Recording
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
                volume: t.volume,
                pan: t.pan,
                offsetMs: t.offsetMs,
                bassDb: t.bass,
                trebleDb: t.treble,
                reverbPercent: t.reverb
            )
        }
        let outURL = FileManager.default.temporaryDirectory.appendingPathComponent("pads_backing_\(idea.id).wav")
        let reverb = idea.reverb
        let tone = MixTone(masterPercent: idea.mixMaster, bassDb: idea.mixBass, trebleDb: idea.mixTreble)
        Task.detached(priority: .userInitiated) {
            let ok = Mixdown.render(sources: sources, outURL: outURL, reverbPercent: reverb, tone: tone)
            await MainActor.run {
                self.synth.loadBacking(url: ok ? outURL : nil)
            }
        }
    }

    private func startRecording() {
        let fileName = "pads_\(UUID().uuidString).wav"
        let url = state.repository.audioFileURL(fileName: fileName)
        let countIn = clickEnabled ? state.settings.countInBeats : 0
        let clickBpm = clickEnabled ? bpm : 0
        synth.sound = activeSound
        if !synth.startRecording(url: url, clickBpm: clickBpm, countInBeats: countIn) {
            showBanner("Couldn't start pad recording.")
        }
    }

    private func stopAndSaveRecording() {
        guard let url = synth.stopRecording() else { return }
        let rawNotes = synth.lastNotes
        guard !rawNotes.isEmpty else {
            try? FileManager.default.removeItem(at: url)
            showBanner("Nothing was played.")
            return
        }

        let settled = Pads.settle(notes: rawNotes, bpm: bpm, perBeat: snapPerBeat)
        let sound = activeSound
        let currentBpm = bpm
        let currentBank = bank
        let currentIdea = idea

        Task.detached(priority: .userInitiated) {
            let spanMs = Int64(MidiTools.lengthMs(settled))
            let barRoundedMs = Pads.wholeBarsMs(spanMs: spanMs, bpm: currentBpm)
            let pcm = Synth.render(
                events: MidiTools.toEvents(settled),
                rate: Synth.rate,
                tailSec: 0.8,
                sound: sound,
                lengthSec: Double(barRoundedMs) / 1000.0,
                liveGain: MidiRender.liveGain
            )
            if let writer = try? WavWriter(url: url, sampleRate: Synth.rate, channels: 1) {
                try? writer.write(samples: pcm)
                try? writer.close()
            }
            let peaks = Wav.peaks(url: url, buckets: 128)
            let sizeBytes = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0

            await MainActor.run {
                guard let idea = currentIdea else { return }
                let label: String
                switch currentBank {
                case .drums: label = "Drum pads"
                case .chords: label = "Chord pads"
                case .notes: label = "\(sound.label) pads"
                }
                let take = Take(
                    ideaId: idea.id,
                    fileName: url.lastPathComponent,
                    label: label,
                    durationMs: barRoundedMs,
                    sizeBytes: sizeBytes,
                    sampleRate: Synth.rate,
                    channels: 1,
                    peaks: StudioRepository.encodePeaks(peaks),
                    volume: 1.0,
                    inMix: true,
                    notesJson: MidiCodec.encode(settled),
                    noteSound: sound.rawValue
                )
                self.state.repository.addTake(take)
                if idea.bpm <= 0 {
                    var updated = idea
                    updated.bpm = currentBpm
                    self.state.repository.upsertIdea(updated)
                }
                self.showBanner("Saved \(label) to session")
                self.prepareBacking()
            }
        }
    }

    private func stepName(_ perBeat: Int) -> String {
        switch perBeat {
        case 2: return "8ths"
        case 4: return "16ths"
        case 8: return "32nds"
        default: return "Off"
        }
    }

    private func showBanner(_ text: String) {
        withAnimation { bannerMessage = text }
        Task {
            try? await Task.sleep(nanoseconds: 2_200_000_000)
            await MainActor.run {
                if bannerMessage == text {
                    withAnimation { bannerMessage = nil }
                }
            }
        }
    }
}

/// 4×4 responsive tactile PadGrid with press squash, glow animation, bevel, and velocity dynamics.
public struct PadGridView: View {
    @Environment(\.studioPalette) private var palette
    let pads: [Pads.Pad?]
    let down: Set<Int>
    let dynamics: Bool
    let onDown: (Int, Float) -> Void
    let onUp: (Int) -> Void

    @State private var flashTimes: [Int: Date] = [:]

    public var body: some View {
        GeometryReader { geo in
            let gap: CGFloat = 6
            let cellW = (geo.size.width - gap * CGFloat(Pads.cols - 1)) / CGFloat(Pads.cols)
            let cellH = (geo.size.height - gap * CGFloat(Pads.rows - 1)) / CGFloat(Pads.rows)
            let radius = min(cellW, cellH) * 0.14

            VStack(spacing: gap) {
                ForEach(0..<Pads.rows, id: \.self) { row in
                    HStack(spacing: gap) {
                        ForEach(0..<Pads.cols, id: \.self) { col in
                            let index = row * Pads.cols + col
                            let pad = index < pads.count ? pads[index] : nil
                            padCell(pad: pad, index: index, width: cellW, height: cellH, radius: radius)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func padCell(pad: Pads.Pad?, index: Int, width: CGFloat, height: CGFloat, radius: CGFloat) -> some View {
        if let pad = pad {
            let isDown = down.contains(index)
            let base = InstrumentColors.padColor(pad.tone)
            ZStack {
                // Darker 3D base bevel underneath
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .fill(base.opacity(0.6))
                    .overlay(
                        RoundedRectangle(cornerRadius: radius, style: .continuous)
                            .fill(Color.black.opacity(0.32))
                    )
                    .offset(y: 3)

                // Top pad surface
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .fill(base)
                    .overlay(
                        RoundedRectangle(cornerRadius: radius, style: .continuous)
                            .fill(Color.white.opacity(isDown ? 0.45 : 0.0))
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: max(2, radius * 0.72), style: .continuous)
                            .stroke(Color.white.opacity(0.22), lineWidth: 1)
                            .padding(3)
                    )

                VStack(spacing: 2) {
                    Text(pad.label)
                        .font(.system(size: min(width, height) * 0.23, weight: .bold))
                        .foregroundColor(isDown ? InstrumentColors.ebony : .white)
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                        .minimumScaleFactor(0.55)
                        .padding(.horizontal, 4)
                    if !pad.sub.isEmpty {
                        Text(pad.sub)
                            .font(.system(size: min(width, height) * 0.14, weight: .medium))
                            .foregroundColor((isDown ? InstrumentColors.ebony : .white).opacity(0.85))
                            .lineLimit(1)
                    }
                }
            }
            .frame(width: max(20, width), height: max(20, height))
            .scaleEffect(isDown ? 0.95 : 1.0)
            .animation(.spring(response: 0.12, dampingFraction: 0.65), value: isDown)
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        if !down.contains(index) {
                            let nx = max(0, min(1, value.location.x / max(1, width)))
                            let ny = max(0, min(1, value.location.y / max(1, height)))
                            let fromMiddle = Float(max(abs(nx - 0.5), abs(ny - 0.5)) * 2.0)
                            let vel = Pads.velocity(fromMiddle: fromMiddle, dynamics: dynamics)
                            flashTimes[index] = Date()
                            onDown(index, vel)
                        }
                    }
                    .onEnded { _ in
                        onUp(index)
                    }
            )
        } else {
            RoundedRectangle(cornerRadius: radius, style: .continuous)
                .stroke(palette.onSurface.opacity(0.14), lineWidth: 1.5)
                .frame(width: max(20, width), height: max(20, height))
        }
    }
}

private struct PadTempoSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.studioPalette) private var palette
    @State private var value: Double
    let sessionBpm: Int
    let onSet: (Int) -> Void

    init(bpm: Int, sessionBpm: Int, onSet: @escaping (Int) -> Void) {
        self._value = State(initialValue: Double(bpm))
        self.sessionBpm = sessionBpm
        self.onSet = onSet
    }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 14) {
                Text("\(Int(value.rounded())) BPM")
                    .font(.title2.weight(.bold).monospacedDigit())
                    .foregroundColor(palette.primary)

                Slider(value: $value, in: Double(Loops.minBpm)...Double(Loops.maxBpm), step: 1)
                    .tint(palette.primary)

                Text(
                    sessionBpm > 0
                    ? "The session is at \(sessionBpm) BPM. Playing at another tempo will not line up with the layers already in it."
                    : "The session has no tempo yet. It takes this one when you keep what you play."
                )
                .font(.caption)
                .foregroundColor(palette.onSurfaceVariant)

                if sessionBpm > 0 && sessionBpm != Int(value.rounded()) {
                    Button("Match session (\(sessionBpm) BPM)") {
                        value = Double(max(Loops.minBpm, min(Loops.maxBpm, sessionBpm)))
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(palette.primary)
                }

                Spacer()
            }
            .padding(20)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("Tempo of the click")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Set") {
                        onSet(Int(value.rounded()))
                        dismiss()
                    }
                    .bold()
                }
            }
        }
    }
}
