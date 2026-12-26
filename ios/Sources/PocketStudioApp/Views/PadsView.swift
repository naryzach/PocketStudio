import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Sixteen pads for drums, chords or notes, to record into a session.
public struct PadsView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @StateObject private var synth = LiveSynth()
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

    /// The pads that are held, and what each of them plays: the notes may be others by the time it is let go.
    @State private var held: [Int: Sounding] = [:]
    @State private var lastPad: Pads.Pad? = nil
    @State private var showTypeChords: Bool = false
    @State private var showTempoSheet: Bool = false
    @State private var isSaving = false
    @State private var bannerMessage: String? = nil
    @State private var initialized: Bool = false

    private struct Sounding {
        let notes: [Int]
        let channel: Int
    }

    public init(ideaId: String) { self.ideaId = ideaId }

    private var idea: Idea? { state.repository.idea(id: ideaId) }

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
                            down: Set(held.keys),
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
                            down: Set(held.keys),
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
                MidiOutButton()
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
                    .allowsHitTesting(false)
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
            SoundPreview.shared.stopTune()
            synth.sound = activeSound
            synth.start()
            prepareBacking()
        }
        .onChange(of: bank) { newBank in
            letGo()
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
            letGo()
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
            .accessibilityLabel(synth.backingPlaying ? "Pause the session" : "Play the session")

            Button {
                if synth.recording {
                    stopAndSaveRecording()
                } else {
                    startRecording()
                }
            } label: {
                Image(systemName: synth.recording ? "stop.fill" : "record.circle")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundColor(palette.onRecord)
                    .frame(width: 42, height: 42)
                    .background(palette.record)
                    .clipShape(SwiftUI.Circle())
            }
            .disabled(isSaving)
            .accessibilityLabel(synth.recording ? "Stop recording" : "Record")

            VStack(alignment: .leading, spacing: 1) {
                Text(counting ? "\(synth.countIn)" : (synth.recording ? formatClockTenths(synth.recordedMs) : formatClock(synth.backingMs)))
                    .font(.headline.monospacedDigit())
                    .foregroundColor(synth.recording ? palette.record : palette.onSurface)
                Text(counting ? "Count-in" : (synth.recording ? "Recording" : isSaving ? "Saving…" : (synth.hasBacking ? "With the session" : "Nothing to play along with")))
                    .font(.caption)
                    .foregroundColor(palette.onSurfaceVariant)
                    .lineLimit(2)
            }

            Spacer(minLength: 4)

            Button {
                showTempoSheet = true
            } label: {
                let sBpm = idea?.bpm ?? 0
                let suffix = (sBpm > 0 && sBpm != bpm) ? " (session \(sBpm))" : ""
                Text("\(bpm) BPM\(suffix)")
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                    .padding(.horizontal, 10)
                    .frame(minHeight: 36)
                    .background(palette.surfaceContainerHigh)
                    .foregroundColor(palette.onSurface)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(synth.recording)
        }
        .padding(.horizontal, 14)
        .padding(.top, 6)
        .overlay(alignment: .bottom) {
            if let problem = synth.failed {
                Text(problem).font(.caption).foregroundColor(palette.error).offset(y: 14)
            }
        }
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
                        Button("Type your own…") { showTypeChords = true }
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
                                .frame(width: 34, height: 34)
                                .background(palette.surfaceContainerHigh)
                                .clipShape(SwiftUI.Circle())
                        }
                        .accessibilityLabel("Octave down")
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
                                .frame(width: 34, height: 34)
                                .background(palette.surfaceContainerHigh)
                                .clipShape(SwiftUI.Circle())
                        }
                        .accessibilityLabel("Octave up")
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
                .font(.subheadline.weight(.medium))
                .lineLimit(1)
            Image(systemName: trailing)
                .font(.caption2)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 7)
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
        let accentColor = !held.isEmpty ? palette.primary : palette.onSurfaceVariant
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

    // MARK: - Playing
    private func padDown(index: Int, velocity: Float) {
        guard pads.indices.contains(index), let pad = pads[index], held[index] == nil else { return }
        let sounding = Sounding(notes: pad.midis, channel: bank == .drums ? 10 : midi.channel)
        held[index] = sounding
        lastPad = pad
        let rep = Pads.periodMs(bpm: bpm, perBeat: repeatPerBeat)
        let midiVel = max(1, min(127, Int(velocity * 127.0)))
        for note in sounding.notes {
            if !midi.muteLocalAudio { synth.noteOn(midi: note, velocity: velocity, repeatMs: rep) }
            midi.sendNoteOn(note: note, velocity: midiVel, channel: sounding.channel)
        }
    }

    private func padUp(index: Int) {
        guard let sounding = held.removeValue(forKey: index) else { return }
        for note in sounding.notes {
            // Another pad that is still held may play the same note.
            guard !held.values.contains(where: { $0.channel == sounding.channel && $0.notes.contains(note) }) else { continue }
            synth.noteOff(midi: note)
            midi.sendNoteOff(note: note, channel: sounding.channel)
        }
    }

    private func letGo() {
        for index in held.keys { padUp(index: index) }
        synth.releaseAll()
    }

    // MARK: - Backing and recording
    private func prepareBacking() {
        Task {
            guard let idea else { return }
            let mix = await state.render(state.mixSources(of: ideaId), of: idea, as: "pads_backing")
            synth.loadBacking(url: mix)
        }
    }

    private func startRecording() {
        let fileName = "pads_\(UUID().uuidString).wav"
        let url = state.repository.audioFileURL(fileName: fileName)
        let countIn = clickEnabled ? state.settings.countInBeats : 0
        let clickBpm = clickEnabled ? bpm : 0
        synth.sound = activeSound
        if !synth.startRecording(url: url, clickBpm: clickBpm, countInBeats: countIn) {
            showBanner("The recording could not be started. Is the phone full?")
        }
    }

    private func stopAndSaveRecording() {
        guard let url = synth.stopRecording() else { return }
        let rawNotes = synth.lastNotes
        guard !rawNotes.isEmpty else {
            try? FileManager.default.removeItem(at: url)
            showBanner("Nothing was played, so nothing is saved.")
            return
        }

        let settled = Pads.settle(notes: rawNotes, bpm: bpm, perBeat: snapPerBeat)
        let sound = activeSound
        let tempo = bpm
        let label: String
        switch bank {
        case .drums: label = "Drum pads"
        case .chords: label = "Chord pads"
        case .notes: label = "\(sound.label) pads"
        }
        let lengthMs = Pads.wholeBarsMs(spanMs: Int64(MidiTools.lengthMs(settled)), bpm: tempo)

        isSaving = true
        Task {
            // Written again from the notes, now that they are on the beat and fill whole bars.
            let isWritten = await Task.detached(priority: .userInitiated) { () -> Bool in
                let samples = Synth.render(
                    events: MidiTools.toEvents(settled),
                    rate: Synth.rate,
                    tailSec: 0.8,
                    sound: sound,
                    lengthSec: Double(lengthMs) / 1000.0,
                    liveGain: MidiRender.liveGain
                )
                let new = url.appendingPathExtension("part")
                do {
                    let writer = try WavWriter(url: new, sampleRate: Synth.rate, channels: 1)
                    try writer.write(samples: samples)
                    try writer.close()
                    _ = try FileManager.default.replaceItemAt(url, withItemAt: new)
                    return true
                } catch {
                    try? FileManager.default.removeItem(at: new)
                    return false
                }
            }.value
            // If that fails, for instance on a full phone, what was recorded is still there, just as it was played.
            await state.keepPlayed(url, notes: isWritten ? settled : rawNotes, sound: sound, label: label, lengthMs: isWritten ? lengthMs : nil, in: ideaId)
            state.repository.updateIdea(id: ideaId) { if $0.bpm <= 0 { $0.bpm = tempo } }
            isSaving = false
            showBanner("Saved in the session as \(label)")
            prepareBacking()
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

/// The pads. How far from its middle a pad is hit makes it louder or softer.
public struct PadGridView: View {
    @Environment(\.studioPalette) private var palette
    let pads: [Pads.Pad?]
    let down: Set<Int>
    let dynamics: Bool
    let onDown: (Int, Float) -> Void
    let onUp: (Int) -> Void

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
            .overlay(
                TouchSurface(itemAt: { point in
                    let col = Int(point.x / (cellW + gap)), row = Int(point.y / (cellH + gap))
                    guard point.x >= 0, point.y >= 0, col < Pads.cols, row < Pads.rows else { return nil }
                    let index = row * Pads.cols + col
                    return index < pads.count && pads[index] != nil ? index : nil
                }, onDown: { index, point in
                    let x = (point.x - CGFloat(index % Pads.cols) * (cellW + gap)) / max(1, cellW)
                    let y = (point.y - CGFloat(index / Pads.cols) * (cellH + gap)) / max(1, cellH)
                    let fromMiddle = Float(min(1, max(abs(x - 0.5), abs(y - 0.5)) * 2))
                    onDown(index, Pads.velocity(fromMiddle: fromMiddle, dynamics: dynamics))
                }, onUp: onUp)
                .accessibilityHidden(true)
            )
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
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(pad.sub.isEmpty ? pad.label : "\(pad.label), \(pad.sub)")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction {
                onDown(index, Pads.velocity(fromMiddle: 0, dynamics: dynamics))
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { onUp(index) }
            }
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
