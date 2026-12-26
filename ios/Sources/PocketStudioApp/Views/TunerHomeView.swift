import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Shows which note is played, and how far it is from the string it should be.
public struct TunerHomeView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject private var micHub = AudioMicHub.shared

    private static let micOwner = "tuner"

    @State private var lockedStringIndex: Int? = nil
    @State private var tunedMarks: Set<Int> = []
    @State private var showTuningPicker = false
    @State private var micError: String? = nil
    @State private var isShown = false
    /// Off when the user stopped it.
    @State private var wantsToListen = true

    @State private var frequency: Float? = nil
    /// While a string is played for the user, the tuner would hear itself.
    @State private var deafUntil = Date.distantPast
    @State private var follower = PitchFollower()
    @State private var streak = TuneStreak(needed: 6)

    public init() {}

    private var tuning: Tuning { Tunings.find(id: state.settings.tuningId, custom: state.repository.customTunings) }
    private var marksStrings: Bool { state.settings.tunerMarkTuned }
    private var isListening: Bool { micHub.activeOwner == Self.micOwner && micHub.isListening }

    /// What the screen shows, worked out once for each reading.
    private struct Reading {
        var target: Int?
        var midi: Int?
        var cents: Float?
        var isInTune: Bool { cents.map { abs($0) <= 5 } ?? false }
    }

    private func reading(_ tuning: Tuning) -> Reading {
        var result = Reading()
        if !tuning.isChromatic {
            if let locked = lockedStringIndex, tuning.notes.indices.contains(locked) {
                result.target = locked
            } else if let frequency {
                result.target = Tunings.nearestString(tuning: tuning, hz: frequency)
            }
        }
        if let target = result.target {
            result.midi = tuning.notes[target]
        } else if let frequency {
            result.midi = Int((69 + 12 * log2(Double(frequency) / 440)).rounded())
        }
        if let midi = result.midi, let frequency { result.cents = Tunings.cents(hz: frequency, midi: midi) }
        return result
    }

    private func guidance(_ reading: Reading, _ tuning: Tuning) -> String {
        if state.isRecording { return "The microphone is busy with your recording." }
        if let micError { return micError }
        if !isListening { return "Tap Listen to turn the microphone on." }
        guard let cents = reading.cents else {
            if let midi = reading.midi { return "Play the \(Tunings.label(midi, flats: tuning.flats)) string" }
            return tuning.isChromatic ? "Play a note" : "Play a string"
        }
        if reading.isInTune { return "In tune" }
        if abs(cents) > 50 { return cents > 0 ? "Well above it. Tune down." : "Well below it. Tune up." }
        return cents > 0 ? "A little sharp. Tune down." : "A little flat. Tune up."
    }

    /// "+3 cents". Exactly in tune has no sign.
    private static func centsText(_ cents: Float) -> String {
        let rounded = Int(cents.rounded())
        return "\(rounded > 0 ? "+" : "")\(rounded) cents"
    }

    public var body: some View {
        let tuning = tuning
        let reading = reading(tuning)
        let hasProblem = micError != nil && !state.isRecording

        ScrollView {
            VStack(spacing: 16) {
                Button {
                    showTuningPicker = true
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(tuning.isChromatic ? tuning.name : "\(tuning.group) · \(tuning.name)")
                                .font(.headline)
                                .foregroundColor(palette.onSurface)
                            Text(tuning.summary)
                                .font(.caption)
                                .foregroundColor(palette.onSurfaceVariant)
                        }
                        .multilineTextAlignment(.leading)
                        Spacer()
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                            .accessibilityHidden(true)
                    }
                    .padding(14)
                    .background(palette.surfaceContainerLow)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
                }
                .buttonStyle(.plain)
                .accessibilityHint("Changes the tuning")
                .padding(.horizontal, 16)
                .padding(.top, 4)

                FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                    StudioChip(
                        isListening ? "Listening" : "Listen",
                        selected: isListening,
                        icon: isListening ? "waveform" : "mic.fill"
                    ) {
                        wantsToListen = !isListening
                        if isListening { stopListening() } else { startListening() }
                    }

                    StudioChip("Any note", selected: tuning.isChromatic, icon: tuning.isChromatic ? "checkmark" : nil) {
                        let last = state.settings.lastStringTuningId
                        choose(tuning.isChromatic ? (last == Tunings.chromatic.id ? Tunings.defaultId : last) : Tunings.chromatic.id)
                    }

                    if !tuning.isChromatic {
                        StudioChip("Mark tuned", selected: marksStrings, icon: marksStrings ? "checkmark" : nil) {
                            state.settingsStore.update { $0.tunerMarkTuned.toggle() }
                        }
                    }
                }
                .padding(.horizontal, 16)

                VStack(spacing: 4) {
                    Text(reading.midi.map { Tunings.noteName($0, flats: tuning.flats) } ?? "–")
                        .font(.system(size: 92, weight: .light, design: .rounded))
                        .foregroundColor(reading.isInTune ? palette.good : palette.onSurface)
                        .animation(.easeInOut(duration: 0.14), value: reading.isInTune)

                    Text(guidance(reading, tuning))
                        .font(.title3.weight(reading.isInTune ? .semibold : .regular))
                        .foregroundColor(hasProblem ? palette.error : (reading.isInTune ? palette.good : palette.onSurfaceVariant))
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 16)
                    if hasProblem, micHub.permissionDenied, let settings = URL(string: UIApplication.openSettingsURLString) {
                        Link("Open Settings", destination: settings)
                            .font(.headline)
                            .padding(.top, 4)
                    }
                }
                .padding(.vertical, 6)

                centsMeter(reading)
                    .padding(.horizontal, 20)

                Group {
                    if let frequency, let midi = reading.midi, let cents = reading.cents {
                        Text("\(String(format: "%.1f", frequency)) Hz  ·  \(Tunings.label(midi, flats: tuning.flats))  ·  \(Self.centsText(cents))")
                    } else {
                        Text("A4 = 440 Hz")
                    }
                }
                .font(.subheadline.monospacedDigit())
                .foregroundColor(palette.onSurfaceVariant)

                if tuning.isChromatic {
                    Text("Shows whatever note you play, for any instrument.")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                } else {
                    strings(tuning, reading)
                }
            }
            .padding(.vertical, 8)
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Tuner")
        .sheet(isPresented: $showTuningPicker) {
            TuningSheetView(selectedId: tuning.id) { chosen in
                choose(chosen)
                showTuningPicker = false
            }
            .environmentObject(state)
            .environment(\.studioPalette, palette)
        }
        .onAppear {
            isShown = true
            if wantsToListen { startListening() }
        }
        .onDisappear {
            isShown = false
            stopListening()
        }
        .onChange(of: scenePhase) { phase in
            // The microphone is not left on behind the user's back.
            if phase == .background { stopListening() }
            if phase == .active, isShown, wantsToListen, !isListening { startListening() }
        }
        .onChange(of: state.isRecording) { recording in
            if !recording, isShown, wantsToListen { startListening() }
        }
        .onChange(of: tuning) { tuning in
            follower.lowestHz = Tunings.lowestHz(of: tuning)
            lockedStringIndex = nil
            startOver()
        }
    }

    private func strings(_ tuning: Tuning, _ reading: Reading) -> some View {
        VStack(spacing: 10) {
            HStack(spacing: tuning.notes.count > 6 ? 5 : 8) {
                ForEach(tuning.notes.indices, id: \.self) { i in
                    let midi = tuning.notes[i]
                    let isMarked = marksStrings && tunedMarks.contains(i)
                    let isLocked = lockedStringIndex == i
                    let label = Tunings.label(midi, flats: tuning.flats)

                    Button {
                        if isLocked {
                            lockedStringIndex = nil
                        } else {
                            lockedStringIndex = i
                            play(midi)
                        }
                    } label: {
                        VStack(spacing: 3) {
                            Text(Tunings.noteName(midi, flats: tuning.flats))
                                .font(.title3.weight(.bold))
                                .foregroundColor(palette.onSurface)
                            Text(isLocked ? "held" : (isMarked ? "tuned" : label))
                                .font(.caption2.weight(.semibold))
                                .foregroundColor(isMarked ? palette.good : (isLocked ? palette.primary : palette.onSurfaceVariant))
                        }
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(isMarked ? palette.good.opacity(0.22) : (reading.target == i ? palette.primaryContainer : palette.surfaceContainerLow))
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous)
                                .stroke(isLocked ? palette.primary : Color.clear, lineWidth: 2)
                        )
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("String \(label)")
                    .accessibilityValue(isMarked ? "tuned" : "")
                    .accessibilityAddTraits(isLocked ? .isSelected : [])
                }
            }

            if marksStrings && !tunedMarks.isEmpty {
                HStack {
                    Text(tunedMarks.count >= tuning.notes.count ? "All \(tuning.notes.count) strings tuned" : "\(tunedMarks.count) of \(tuning.notes.count) tuned")
                        .font(.subheadline.weight(.bold))
                        .foregroundColor(palette.good)
                    Spacer()
                    Button("Start over", action: startOver)
                        .font(.subheadline)
                        .foregroundColor(palette.onSurfaceVariant)
                }
                .padding(.horizontal, 4)
            }

            Text(lockedStringIndex != nil
                 ? "Holding one string. Tap it again to follow the sound."
                 : "Follows the string you play. Tap a string to hold and hear it.")
                .font(.caption)
                .foregroundColor(palette.onSurfaceVariant)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 16)
    }

    private func choose(_ id: String) {
        state.settingsStore.update {
            $0.tuningId = id
            if id != Tunings.chromatic.id { $0.lastStringTuningId = id }
        }
    }

    private func startOver() {
        tunedMarks.removeAll()
        streak.reset()
    }

    private func play(_ midi: Int) {
        deafUntil = Date().addingTimeInterval(1.9)
        frequency = nil
        SoundPreview.shared.playEvents([NoteEvent(at: 0, len: 1.5, midi: midi, vel: 0.85, timbre: .pluck)], tailSec: 0.2)
    }

    private func startListening() {
        guard !state.isRecording else { return }
        micError = nil
        micHub.askPermission { granted in
            // The user may have gone on to another screen before answering.
            guard isShown, wantsToListen else { return }
            guard granted else {
                micError = AudioMicHub.deniedMessage
                return
            }
            streak.reset()
            follower.reset()
            let follower = follower
            follower.lowestHz = Tunings.lowestHz(of: tuning)
            micError = micHub.start(
                owner: Self.micOwner,
                onPreempted: { DispatchQueue.main.async { frequency = nil } },
                onSamples: { samples, rate in
                    follower.hear(samples, rate: rate) { hz in
                        DispatchQueue.main.async { heard(hz) }
                    }
                }
            )
        }
    }

    private func stopListening() {
        micHub.stop(owner: Self.micOwner)
        follower.reset()
        frequency = nil
    }

    private func heard(_ hz: Float?) {
        guard isListening, Date() >= deafUntil else { return }
        frequency = hz
        let reading = reading(tuning)
        guard let target = reading.target else { return streak.reset() }
        // A string counts as tuned once it has held for a few readings, and was not only on its way.
        if streak.update(stringIndex: target, inTune: reading.isInTune), marksStrings { tunedMarks.insert(target) }
    }

    private func centsMeter(_ reading: Reading) -> some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let cy = h / 2
            let clamped = CGFloat(max(-50, min(50, reading.cents ?? 0)))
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

                if reading.cents != nil {
                    RoundedRectangle(cornerRadius: 2)
                        .fill(reading.isInTune ? palette.good : palette.record)
                        .frame(width: 4, height: 42)
                        .position(x: needleX, y: cy)
                        .animation(.easeOut(duration: 0.08), value: needleX)
                }
            }
        }
        .frame(height: 54)
        .accessibilityHidden(true)
    }
}

// MARK: - Tuning Sheet Picker + Custom Tuning Editor
public struct TuningSheetView: View {
    @Environment(\.dismiss) var dismiss
    @Environment(\.studioPalette) private var palette
    @EnvironmentObject var state: AppState

    let selectedId: String
    let onSelect: (String) -> Void

    @State private var editing: Edited? = nil

    private struct Edited: Identifiable {
        let id = UUID()
        let tuning: CustomTuning?
    }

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

                Section(header: Text("My tunings")) {
                    ForEach(state.repository.customTunings) { c in
                        let t = c.toTuning()
                        HStack {
                            tuningRow(t, subtitle: t.summary)
                            Button {
                                editing = Edited(tuning: c)
                            } label: {
                                Image(systemName: "pencil")
                                    .foregroundColor(palette.primary)
                                    .frame(width: 40, height: 40)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel("Edit \(c.name)")
                        }
                    }
                    Button {
                        editing = Edited(tuning: nil)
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
            .sheet(item: $editing) { edited in
                CustomTuningEditorSheet(existing: edited.tuning) { saved in
                    // A new one is there to be used.
                    if edited.tuning == nil { onSelect(saved) }
                }
                .environmentObject(state)
                .environment(\.studioPalette, palette)
            }
        }
    }

    private func tuningRow(_ tuning: Tuning, subtitle: String) -> some View {
        Button {
            onSelect(tuning.id)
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
                        .accessibilityHidden(true)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .accessibilityAddTraits(selectedId == tuning.id ? .isSelected : [])
    }
}

private struct CustomTuningEditorSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.studioPalette) private var palette
    @EnvironmentObject var state: AppState

    let existing: CustomTuning?
    let onSaved: (String) -> Void

    @State private var name: String
    @State private var notes: [Int]
    @State private var asksToDelete = false

    init(existing: CustomTuning?, onSaved: @escaping (String) -> Void) {
        self.existing = existing
        self.onSaved = onSaved
        _name = State(initialValue: existing?.name ?? "")
        _notes = State(initialValue: existing?.notes ?? [40, 45, 50, 55, 59, 64])
    }

    private var isChanged: Bool { name != existing?.name ?? "" || notes != existing?.notes ?? [40, 45, 50, 55, 59, 64] }

    var body: some View {
        let flats = existing?.flats ?? false
        NavigationStack {
            Form {
                Section("Name") {
                    TextField("My tuning", text: $name)
                        .submitLabel(.done)
                        .accessibilityLabel("Name of the tuning")
                }

                Section("Strings, low to high") {
                    ForEach(notes.indices, id: \.self) { i in
                        Stepper(value: Binding(
                            // A row that was just removed may still be asked.
                            get: { notes.indices.contains(i) ? notes[i] : Tunings.lowest },
                            set: { if notes.indices.contains(i) { notes[i] = $0 } }
                        ), in: Tunings.lowest...Tunings.highest) {
                            HStack {
                                Text("String \(i + 1)").foregroundColor(palette.onSurfaceVariant)
                                Spacer()
                                Text(notes.indices.contains(i) ? Tunings.label(notes[i], flats: flats) : "")
                                    .font(.headline.monospacedDigit())
                                    .padding(.trailing, 8)
                            }
                        }
                    }
                    if notes.count < 8 {
                        Button("Add a string") { notes.append(min(Tunings.highest, (notes.last ?? 60) + 5)) }
                    }
                    if notes.count > 1 {
                        Button("Remove the last string", role: .destructive) { notes.removeLast() }
                    }
                }

                if existing != nil {
                    Section {
                        Button("Delete this tuning", role: .destructive) { asksToDelete = true }
                    }
                }
            }
            .navigationTitle(existing == nil ? "New tuning" : "Edit tuning")
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(isChanged)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let typed = name.trimmingCharacters(in: .whitespacesAndNewlines)
                        let id = existing?.id ?? "custom-\(UUID().uuidString)"
                        state.repository.upsertCustomTuning(CustomTuning(id: id, name: typed.isEmpty ? "My tuning" : typed, notes: notes, flats: flats))
                        dismiss()
                        onSaved(id)
                    }
                    .bold()
                }
            }
            .confirmationDialog("Delete this tuning?", isPresented: $asksToDelete, titleVisibility: .visible) {
                Button("Delete", role: .destructive) {
                    if let existing { state.repository.deleteCustomTuning(id: existing.id) }
                    dismiss()
                }
                Button("Cancel", role: .cancel) {}
            }
        }
    }
}
