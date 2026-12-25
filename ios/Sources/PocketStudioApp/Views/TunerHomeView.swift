import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Real live pitch tuner powered by `AudioMicHub` -> `Yin.detect` + `TuneStreak` + Custom Tuning Editor.
public struct TunerHomeView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var micHub = AudioMicHub.shared

    private static let micOwner = "tuner"

    @State private var currentTuning: Tuning = Tunings.presets[0]
    @State private var lastStringTuningId: String = Tunings.defaultId
    @State private var markTunedStrings: Bool = true
    @State private var lockedStringIndex: Int? = nil
    @State private var tunedMarks: Set<Int> = []
    @State private var showTuningPicker = false
    @State private var micError: String? = nil

    @State private var detectedFrequency: Float = 0.0
    @State private var detectedCents: Float = 0.0
    @State private var detectedMidi: Int = 40
    @State private var hasSignal: Bool = false

    @State private var ringBuffer = [Float](repeating: 0.0, count: 4096)
    @State private var ringFilled: Int = 0
    @State private var streak = TuneStreak(needed: 4)

    public init() {}

    private var isListening: Bool {
        micHub.activeOwner == Self.micOwner && micHub.isListening
    }

    private var targetStringIndex: Int? {
        if currentTuning.isChromatic { return nil }
        if let locked = lockedStringIndex { return locked }
        if currentTuning.notes.isEmpty || !hasSignal || detectedFrequency <= 0 { return nil }
        return Tunings.nearestString(tuning: currentTuning, hz: detectedFrequency)
    }

    private var targetMidi: Int? {
        if let idx = targetStringIndex, idx < currentTuning.notes.count {
            return currentTuning.notes[idx]
        }
        return nil
    }

    private var effectiveCents: Float {
        guard hasSignal && detectedFrequency > 0 else { return 0 }
        if let tMidi = targetMidi {
            return Tunings.cents(hz: detectedFrequency, midi: tMidi)
        }
        return detectedCents
    }

    private var isInTune: Bool {
        hasSignal && abs(effectiveCents) <= 5.0
    }

    private var guidanceText: String {
        if let err = micError { return err }
        if !isListening { return "Tap Listen to start the microphone" }
        if !hasSignal {
            if let tMidi = targetMidi, lockedStringIndex != nil {
                return "Play the \(Tunings.label(tMidi, flats: currentTuning.flats)) string"
            }
            return "Play a note..."
        }
        if isInTune {
            return "In tune"
        } else if abs(effectiveCents) > 50 {
            return effectiveCents > 0 ? "Well above it. Tune down." : "Well below it. Tune up."
        } else if effectiveCents > 0 {
            return "A little sharp. Tune down."
        } else {
            return "A little flat. Tune up."
        }
    }

    public var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                // Top Tuning Selector Card
                Button {
                    showTuningPicker = true
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(currentTuning.isChromatic ? currentTuning.name : "\(currentTuning.group) · \(currentTuning.name)")
                                .font(.headline)
                                .foregroundColor(palette.onSurface)
                            Text(currentTuning.summary)
                                .font(.caption)
                                .foregroundColor(palette.onSurfaceVariant)
                        }
                        Spacer()
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                    }
                    .padding(14)
                    .background(palette.surfaceContainerLow)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 16)
                .padding(.top, 4)

                // Chips: Listen toggle, Any note, Mark tuned strings
                FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                    StudioChip(
                        isListening ? "Listening" : "Listen",
                        selected: isListening,
                        icon: isListening ? "waveform" : "mic.fill"
                    ) {
                        if isListening { stopListening() } else { startListening() }
                    }

                    StudioChip(
                        "Any note",
                        selected: currentTuning.isChromatic,
                        icon: currentTuning.isChromatic ? "checkmark" : nil
                    ) {
                        if currentTuning.isChromatic {
                            currentTuning = Tunings.find(id: lastStringTuningId, custom: state.repository.customTunings)
                        } else {
                            lastStringTuningId = currentTuning.id
                            currentTuning = Tunings.chromatic
                            lockedStringIndex = nil
                            tunedMarks.removeAll()
                        }
                        persistTuning()
                    }

                    if !currentTuning.isChromatic {
                        StudioChip(
                            "Mark tuned",
                            selected: markTunedStrings,
                            icon: markTunedStrings ? "checkmark" : nil
                        ) {
                            markTunedStrings.toggle()
                            state.settingsStore.update { $0.tunerMarkTuned = markTunedStrings }
                        }
                    }
                }
                .padding(.horizontal, 16)

                // Large Note Display
                VStack(spacing: 4) {
                    let noteDisplayName: String = {
                        if let tMidi = targetMidi {
                            return Tunings.noteName(tMidi, flats: currentTuning.flats)
                        } else if hasSignal {
                            return Tunings.noteName(detectedMidi, flats: currentTuning.flats)
                        } else {
                            return "—"
                        }
                    }()

                    Text(noteDisplayName)
                        .font(.system(size: 92, weight: .light, design: .rounded))
                        .foregroundColor(isInTune ? palette.good : palette.onSurface)
                        .animation(.easeInOut(duration: 0.14), value: isInTune)

                    Text(guidanceText)
                        .font(.title3.weight(isInTune ? .semibold : .regular))
                        .foregroundColor(micError != nil ? palette.error : (isInTune ? palette.good : palette.onSurfaceVariant))
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 16)
                }
                .padding(.vertical, 6)

                // Cents Meter Needle
                centsMeterView
                    .padding(.horizontal, 20)

                // Frequency / Note / Cents readout
                HStack(spacing: 8) {
                    if hasSignal && detectedFrequency > 0 {
                        let noteLabel = targetMidi != nil
                            ? Tunings.label(targetMidi!, flats: currentTuning.flats)
                            : Tunings.label(detectedMidi, flats: currentTuning.flats)
                        Text(String(format: "%.1f Hz", detectedFrequency))
                        Text("·")
                        Text(noteLabel)
                        Text("·")
                        Text(String(format: "%+.0f cents", effectiveCents))
                    } else {
                        Text("440 Hz reference · \(isListening ? "Mic active" : "Mic paused")")
                    }
                }
                .font(.subheadline.monospacedDigit())
                .foregroundColor(palette.onSurfaceVariant)

                // Strings Row
                if !currentTuning.isChromatic {
                    VStack(spacing: 10) {
                        HStack(spacing: 8) {
                            ForEach(Array(currentTuning.notes.enumerated()), id: \.offset) { i, midi in
                                let isTarget = targetStringIndex == i
                                let isMarked = markTunedStrings && tunedMarks.contains(i)
                                let isLocked = lockedStringIndex == i

                                Button {
                                    if lockedStringIndex == i {
                                        lockedStringIndex = nil
                                    } else {
                                        lockedStringIndex = i
                                        SoundPreview.shared.playEvents([NoteEvent(at: 0, len: 1.5, midi: midi, vel: 0.85, timbre: .pluck)])
                                    }
                                } label: {
                                    VStack(spacing: 3) {
                                        Text(Tunings.noteName(midi, flats: currentTuning.flats))
                                            .font(.title3.weight(.bold))
                                            .foregroundColor(palette.onSurface)

                                        Text(isLocked ? "held" : (isMarked ? "tuned" : Tunings.label(midi, flats: currentTuning.flats)))
                                            .font(.system(size: 10, weight: .semibold))
                                            .foregroundColor(isMarked ? palette.good : (isLocked ? palette.primary : palette.onSurfaceVariant))
                                    }
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 10)
                                    .background(
                                        isMarked ? palette.good.opacity(0.22) :
                                        (isTarget ? palette.primaryContainer : palette.surfaceContainerLow)
                                    )
                                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous)
                                            .stroke(isLocked ? palette.primary : Color.clear, lineWidth: 2)
                                    )
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if markTunedStrings && !tunedMarks.isEmpty {
                            HStack {
                                Text("\(tunedMarks.count) of \(currentTuning.notes.count) tuned")
                                    .font(.subheadline.weight(.bold))
                                    .foregroundColor(palette.good)
                                Spacer()
                                Button("Start over") {
                                    tunedMarks.removeAll()
                                    streak.reset()
                                }
                                .font(.caption)
                                .foregroundColor(palette.onSurfaceVariant)
                            }
                            .padding(.horizontal, 4)
                        }

                        Text(lockedStringIndex != nil
                             ? "Holding one string. Tap it again to follow sound."
                             : "Follows the string you play. Tap a string to hold and hear it.")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                            .multilineTextAlignment(.center)
                    }
                    .padding(.horizontal, 16)
                } else {
                    Text("Chromatic mode: shows whatever note you play, for any instrument.")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }
            }
            .padding(.vertical, 8)
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Tuner")
        .sheet(isPresented: $showTuningPicker) {
            TuningSheetView(
                selectedId: currentTuning.id,
                onSelect: { chosen in
                    currentTuning = chosen
                    if !chosen.isChromatic { lastStringTuningId = chosen.id }
                    lockedStringIndex = nil
                    tunedMarks.removeAll()
                    streak.reset()
                    persistTuning()
                    showTuningPicker = false
                }
            )
        }
        .onAppear {
            let s = state.settings
            currentTuning = Tunings.find(id: s.tuningId, custom: state.repository.customTunings)
            lastStringTuningId = s.lastStringTuningId
            markTunedStrings = s.tunerMarkTuned
            startListening()
        }
        .onDisappear {
            stopListening()
        }
    }

    private func persistTuning() {
        state.settingsStore.update {
            $0.tuningId = currentTuning.id
            if !currentTuning.isChromatic { $0.lastStringTuningId = currentTuning.id }
        }
    }

    private func startListening() {
        micError = nil
        streak.reset()
        ringFilled = 0
        let err = micHub.start(
            owner: Self.micOwner,
            onPreempted: {
                DispatchQueue.main.async {
                    self.hasSignal = false
                }
            },
            onSamples: { samples, rate in
                DispatchQueue.main.async {
                    self.consumeAudio(samples: samples, sampleRate: rate)
                }
            }
        )
        if let err = err {
            micError = err
        }
    }

    private func stopListening() {
        micHub.stop(owner: Self.micOwner)
        hasSignal = false
    }

    private func consumeAudio(samples: [Float], sampleRate: Int) {
        let winSize = ringBuffer.count
        if samples.count >= winSize {
            ringBuffer = Array(samples.suffix(winSize))
            ringFilled = winSize
        } else {
            let keep = winSize - samples.count
            ringBuffer.replaceSubrange(0..<keep, with: ringBuffer[samples.count..<winSize])
            ringBuffer.replaceSubrange(keep..<winSize, with: samples)
            ringFilled = min(winSize, ringFilled + samples.count)
        }

        guard ringFilled >= 2048 else { return }
        let level = Yin.rms(ringBuffer)
        if level < 0.008 {
            hasSignal = false
            return
        }

        if let hz = Yin.detect(samples: ringBuffer, sampleRate: sampleRate, minHz: 50, maxHz: 1200) {
            let reading = Notes.fromFrequency(hz)
            let midi = Int(round(69.0 + 12.0 * log(Double(hz) / 440.0) / log(2.0)))
            detectedFrequency = hz
            detectedCents = reading.cents
            detectedMidi = midi
            hasSignal = true

            if !currentTuning.isChromatic, markTunedStrings, let idx = targetStringIndex {
                let cents = Tunings.cents(hz: hz, midi: currentTuning.notes[idx])
                if streak.update(stringIndex: idx, inTune: abs(cents) <= 5.0) {
                    tunedMarks.insert(idx)
                }
            }
        }
    }

    private var centsMeterView: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let cy = h / 2
            let clamped = CGFloat(max(-50, min(50, effectiveCents)))
            let needleX = w * ((clamped + 50) / 100)

            ZStack(alignment: .topLeading) {
                RoundedRectangle(cornerRadius: 6)
                    .fill(palette.surfaceContainerHigh)
                    .frame(width: w, height: 12)
                    .position(x: w / 2, y: cy)

                RoundedRectangle(cornerRadius: 4)
                    .fill(palette.good.opacity(0.35))
                    .frame(width: w * 0.10, height: 12)
                    .position(x: w / 2, y: cy)

                ForEach(-5...5, id: \.self) { step in
                    let tickX = w * CGFloat(step + 5) / 10.0
                    let isCenter = step == 0
                    Rectangle()
                        .fill(isCenter ? palette.onSurface : palette.outlineVariant)
                        .frame(width: isCenter ? 2 : 1, height: isCenter ? 20 : 12)
                        .position(x: tickX, y: cy + (isCenter ? 14 : 10))
                }

                if hasSignal {
                    RoundedRectangle(cornerRadius: 2)
                        .fill(isInTune ? palette.good : palette.record)
                        .frame(width: 4, height: 42)
                        .position(x: needleX, y: cy)
                        .animation(.easeOut(duration: 0.08), value: needleX)
                }
            }
        }
        .frame(height: 54)
    }
}

// MARK: - Tuning Sheet Picker + Custom Tuning Editor
public struct TuningSheetView: View {
    @Environment(\.dismiss) var dismiss
    @Environment(\.studioPalette) private var palette
    @EnvironmentObject var state: AppState

    let selectedId: String
    let onSelect: (Tuning) -> Void

    @State private var showEditor = false
    @State private var editingCustom: CustomTuning? = nil

    public var body: some View {
        NavigationStack {
            List {
                Section {
                    let chrom = Tunings.chromatic
                    tuningRow(chrom, subtitle: "Tuning for any instrument")
                }

                ForEach(Tunings.groups, id: \.self) { group in
                    let items = Tunings.presets.filter { $0.group == group && !$0.isChromatic }
                    if !items.isEmpty {
                        Section(header: Text(group)) {
                            ForEach(items) { tuning in
                                tuningRow(tuning, subtitle: tuning.summary)
                            }
                        }
                    }
                }

                Section(header: Text("My Tunings")) {
                    ForEach(state.repository.customTunings) { c in
                        let t = c.toTuning()
                        HStack {
                            tuningRow(t, subtitle: t.summary)
                            Button {
                                editingCustom = c
                                showEditor = true
                            } label: {
                                Image(systemName: "pencil")
                                    .foregroundColor(palette.primary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    Button {
                        editingCustom = nil
                        showEditor = true
                    } label: {
                        Label("New custom tuning", systemImage: "plus")
                            .foregroundColor(palette.primary)
                    }
                }
            }
            .navigationTitle("Pick a tuning")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Close") { dismiss() }
                }
            }
            .sheet(isPresented: $showEditor) {
                CustomTuningEditorSheet(existing: editingCustom)
            }
        }
    }

    private func tuningRow(_ tuning: Tuning, subtitle: String) -> some View {
        Button {
            onSelect(tuning)
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(tuning.name)
                        .font(.headline)
                        .foregroundColor(palette.onSurface)
                    Text(subtitle)
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                }
                Spacer()
                if selectedId == tuning.id {
                    Image(systemName: "checkmark")
                        .foregroundColor(palette.primary)
                        .bold()
                }
            }
        }
    }
}

private struct CustomTuningEditorSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.studioPalette) private var palette
    @EnvironmentObject var state: AppState

    let existing: CustomTuning?

    @State private var name: String = ""
    @State private var notes: [Int] = [40, 45, 50, 55, 59, 64]

    init(existing: CustomTuning?) {
        self.existing = existing
        _name = State(initialValue: existing?.name ?? "My Tuning")
        _notes = State(initialValue: existing?.notes ?? [40, 45, 50, 55, 59, 64])
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Name") {
                    TextField("Tuning name", text: $name)
                }

                Section("Strings (low to high)") {
                    ForEach(Array(notes.enumerated()), id: \.offset) { idx, midi in
                        HStack {
                            Text("String \(idx + 1)")
                                .foregroundColor(palette.onSurfaceVariant)
                            Spacer()
                            Stepper(Tunings.label(midi), value: Binding(
                                get: { notes[idx] },
                                set: { notes[idx] = max(24, min(88, $0)) }
                            ), in: 24...88)
                        }
                    }
                    HStack {
                        if notes.count < 8 {
                            Button("Add string") { notes.append((notes.last ?? 60) + 5) }
                        }
                        Spacer()
                        if notes.count > 2 {
                            Button("Remove last", role: .destructive) { notes.removeLast() }
                        }
                    }
                }

                if let existing = existing {
                    Section {
                        Button("Delete Tuning", role: .destructive) {
                            state.repository.deleteCustomTuning(id: existing.id)
                            dismiss()
                        }
                    }
                }
            }
            .navigationTitle(existing == nil ? "Custom Tuning" : "Edit Tuning")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Save") {
                        let custom = CustomTuning(
                            id: existing?.id ?? "custom-\(UUID().uuidString)",
                            name: name.trimmingCharacters(in: .whitespaces).isEmpty ? "Custom" : name,
                            notes: notes
                        )
                        state.repository.upsertCustomTuning(custom)
                        dismiss()
                    }
                    .bold()
                }
            }
        }
    }
}
