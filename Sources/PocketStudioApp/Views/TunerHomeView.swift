import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct TunerHomeView: View {
    @EnvironmentObject var state: AppState

    @State private var currentTuning: Tuning = Tunings.presets[0]
    @State private var lastStringTuningId: String = Tunings.defaultId
    @State private var markTunedStrings: Bool = true
    @State private var lockedStringIndex: Int? = nil
    @State private var tunedMarks: Set<Int> = []
    @State private var showTuningPicker = false

    // Reading state (simulated or live audio pitch detection)
    @State private var detectedFrequency: Float = 82.4
    @State private var detectedCents: Float = 0.0
    @State private var detectedMidi: Int = 40
    @State private var isListening: Bool = true

    public init() {}

    private var targetStringIndex: Int? {
        if currentTuning.isChromatic { return nil }
        if let locked = lockedStringIndex { return locked }
        if currentTuning.notes.isEmpty { return nil }
        return Tunings.nearestString(tuning: currentTuning, hz: detectedFrequency)
    }

    private var targetMidi: Int? {
        if let idx = targetStringIndex, idx < currentTuning.notes.count {
            return currentTuning.notes[idx]
        }
        return nil
    }

    private var effectiveCents: Float {
        if let tMidi = targetMidi {
            return Tunings.cents(hz: detectedFrequency, midi: tMidi)
        }
        return detectedCents
    }

    private var isInTune: Bool {
        return abs(effectiveCents) <= 5.0
    }

    private var guidanceText: String {
        if targetMidi != nil && lockedStringIndex != nil && detectedFrequency == 0 {
            return "Play the \(Tunings.label(targetMidi!, flats: currentTuning.flats)) string"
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
            VStack(spacing: 18) {
                // Top Tuning Selector Card
                Button {
                    showTuningPicker = true
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(currentTuning.isChromatic ? currentTuning.name : "\(currentTuning.group) · \(currentTuning.name)")
                                .font(.headline)
                                .foregroundColor(.primary)
                            Text(currentTuning.summary)
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                        Spacer()
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    .padding(14)
                    .background(Color(uiColor: .secondarySystemBackground))
                    .cornerRadius(12)
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 16)
                .padding(.top, 4)

                // Filter Chips: Any note & Mark tuned strings
                HStack(spacing: 10) {
                    // Any note chip
                    Button {
                        if currentTuning.isChromatic {
                            currentTuning = Tunings.find(id: lastStringTuningId, custom: state.repository.customTunings)
                        } else {
                            lastStringTuningId = currentTuning.id
                            currentTuning = Tunings.chromatic
                            lockedStringIndex = nil
                            tunedMarks.removeAll()
                        }
                    } label: {
                        HStack(spacing: 4) {
                            if currentTuning.isChromatic {
                                Image(systemName: "checkmark")
                                    .font(.caption2)
                            }
                            Text("Any note")
                                .font(.subheadline)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(currentTuning.isChromatic ? Color.accentColor.opacity(0.18) : Color(uiColor: .tertiarySystemGroupedBackground))
                        .foregroundColor(currentTuning.isChromatic ? .accentColor : .primary)
                        .cornerRadius(16)
                        .overlay(
                            RoundedRectangle(cornerRadius: 16)
                                .stroke(currentTuning.isChromatic ? Color.accentColor : Color.clear, lineWidth: 1)
                        )
                    }

                    // Mark tuned strings chip
                    if !currentTuning.isChromatic {
                        Button {
                            markTunedStrings.toggle()
                        } label: {
                            HStack(spacing: 4) {
                                if markTunedStrings {
                                    Image(systemName: "checkmark")
                                        .font(.caption2)
                                }
                                Text("Mark tuned strings")
                                    .font(.subheadline)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(markTunedStrings ? Color.accentColor.opacity(0.18) : Color(uiColor: .tertiarySystemGroupedBackground))
                            .foregroundColor(markTunedStrings ? .accentColor : .primary)
                            .cornerRadius(16)
                            .overlay(
                                RoundedRectangle(cornerRadius: 16)
                                    .stroke(markTunedStrings ? Color.accentColor : Color.clear, lineWidth: 1)
                            )
                        }
                    }

                    Spacer()
                }
                .padding(.horizontal, 16)

                // Large Note Display
                VStack(spacing: 4) {
                    let noteDisplayName = (targetMidi != nil) ?
                        Tunings.noteName(targetMidi!, flats: currentTuning.flats) :
                        Tunings.noteName(detectedMidi, flats: currentTuning.flats)

                    Text(noteDisplayName)
                        .font(.system(size: 96, weight: .light, design: .rounded))
                        .foregroundColor(isInTune ? Color.green : Color.primary)
                        .animation(.easeInOut(duration: 0.15), value: isInTune)

                    Text(guidanceText)
                        .font(.title3)
                        .foregroundColor(isInTune ? Color.green : Color.secondary)
                        .bold(isInTune)
                }
                .padding(.vertical, 8)

                // Cents Meter Needle
                centsMeterView
                    .padding(.horizontal, 20)

                // Detailed Frequency / Cents Info
                HStack(spacing: 8) {
                    let noteLabel = (targetMidi != nil) ?
                        Tunings.label(targetMidi!, flats: currentTuning.flats) :
                        Tunings.label(detectedMidi, flats: currentTuning.flats)

                    Text(String(format: "%.1f Hz", detectedFrequency))
                    Text("·")
                    Text(noteLabel)
                    Text("·")
                    Text(String(format: "%+.0f cents", effectiveCents))
                }
                .font(.subheadline)
                .foregroundColor(.secondary)

                // Strings Row (when not chromatic)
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
                                        detectedFrequency = Tunings.frequency(midi)
                                        detectedMidi = midi
                                        // Play reference pitch
                                        SoundPreview.shared.playMidi(midi)
                                    }
                                } label: {
                                    VStack(spacing: 3) {
                                        Text(Tunings.noteName(midi, flats: currentTuning.flats))
                                            .font(.title3)
                                            .bold()
                                            .foregroundColor(.primary)

                                        Text(isLocked ? "held" : (isMarked ? "tuned" : Tunings.label(midi, flats: currentTuning.flats)))
                                            .font(.system(size: 10))
                                            .foregroundColor(isMarked ? Color.green : (isLocked ? Color.accentColor : Color.secondary))
                                    }
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 10)
                                    .background(
                                        isMarked ? Color.green.opacity(0.25) :
                                        (isTarget ? Color.accentColor.opacity(0.2) : Color(uiColor: .secondarySystemBackground))
                                    )
                                    .cornerRadius(10)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 10)
                                            .stroke(isLocked ? Color.accentColor : Color.clear, lineWidth: 2)
                                    )
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        // Tuned marks counter & reset
                        if markTunedStrings && !tunedMarks.isEmpty {
                            HStack {
                                Text("\(tunedMarks.count) of \(currentTuning.notes.count) tuned")
                                    .font(.subheadline)
                                    .bold()
                                    .foregroundColor(.green)
                                Spacer()
                                Button("Start over") {
                                    tunedMarks.removeAll()
                                }
                                .font(.caption)
                                .foregroundColor(.secondary)
                            }
                            .padding(.horizontal, 4)
                        }

                        Text(lockedStringIndex != nil ?
                             "Holding one string. Tap it again to follow sound." :
                             "Follows the string you play. Tap a string to hold and hear it.")
                            .font(.caption)
                            .foregroundColor(.secondary)
                            .multilineTextAlignment(.center)
                            .padding(.top, 4)
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 4)
                } else {
                    Text("Chromatic mode: shows whatever note you play, for any instrument.")
                        .font(.caption)
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                        .padding(.top, 8)
                }
            }
            .padding(.vertical, 8)
        }
        .navigationTitle("Tuner")
        .sheet(isPresented: $showTuningPicker) {
            TuningSheetView(
                selectedId: currentTuning.id,
                onSelect: { chosen in
                    currentTuning = chosen
                    if !chosen.isChromatic {
                        lastStringTuningId = chosen.id
                    }
                    lockedStringIndex = nil
                    tunedMarks.removeAll()
                    showTuningPicker = false
                }
            )
        }
        .onAppear {
            if let firstMidi = currentTuning.notes.first {
                detectedFrequency = Tunings.frequency(firstMidi)
                detectedMidi = firstMidi
                detectedCents = 0.0
                if markTunedStrings {
                    tunedMarks.insert(0)
                }
            }
        }
    }

    // MARK: - Cents Meter Needle
    private var centsMeterView: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let cy = h / 2
            let clamped = CGFloat(max(-50, min(50, effectiveCents)))
            let needleX = w * ((clamped + 50) / 100)

            ZStack(alignment: .topLeading) {
                // Background Track
                RoundedRectangle(cornerRadius: 6)
                    .fill(Color(uiColor: .tertiarySystemGroupedBackground))
                    .frame(width: w, height: 12)
                    .position(x: w / 2, y: cy)

                // Center in-tune target zone (-5 to +5 cents)
                RoundedRectangle(cornerRadius: 4)
                    .fill(Color.green.opacity(0.35))
                    .frame(width: w * 0.10, height: 12)
                    .position(x: w / 2, y: cy)

                // Calibration Ticks
                ForEach(-5...5, id: \.self) { step in
                    let tickX = w * CGFloat(step + 5) / 10.0
                    let isCenter = step == 0
                    Rectangle()
                        .fill(isCenter ? Color.primary : Color.secondary.opacity(0.4))
                        .frame(width: isCenter ? 2 : 1, height: isCenter ? 20 : 12)
                        .position(x: tickX, y: cy + (isCenter ? 14 : 10))
                }

                // Needle
                Rectangle()
                    .fill(isInTune ? Color.green : Color.red)
                    .frame(width: 4, height: 42)
                    .cornerRadius(2)
                    .position(x: needleX, y: cy)
                    .animation(.easeOut(duration: 0.1), value: needleX)
            }
        }
        .frame(height: 54)
    }
}

// MARK: - Tuning Sheet Picker View
public struct TuningSheetView: View {
    @Environment(\.dismiss) var dismiss
    @EnvironmentObject var state: AppState

    let selectedId: String
    let onSelect: (Tuning) -> Void

    public var body: some View {
        NavigationStack {
            List {
                // Chromatic option
                Section {
                    let chrom = Tunings.chromatic
                    Button {
                        onSelect(chrom)
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(chrom.name)
                                    .font(.headline)
                                    .foregroundColor(.primary)
                                Text("Tuning for any instrument")
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            }
                            Spacer()
                            if selectedId == chrom.id {
                                Image(systemName: "checkmark")
                                    .foregroundColor(.accentColor)
                                    .bold()
                            }
                        }
                    }
                }

                // Presets grouped by Instrument
                ForEach(Tunings.groups, id: \.self) { group in
                    let items = Tunings.presets.filter { $0.group == group && !$0.isChromatic }
                    if !items.isEmpty {
                        Section(header: Text(group)) {
                            ForEach(items) { tuning in
                                Button {
                                    onSelect(tuning)
                                } label: {
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(tuning.name)
                                                .font(.headline)
                                                .foregroundColor(.primary)
                                            Text(tuning.summary)
                                                .font(.caption)
                                                .foregroundColor(.secondary)
                                        }
                                        Spacer()
                                        if selectedId == tuning.id {
                                            Image(systemName: "checkmark")
                                                .foregroundColor(.accentColor)
                                                .bold()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Custom tunings if any
                let custom = state.repository.customTunings
                if !custom.isEmpty {
                    Section(header: Text("Mine")) {
                        ForEach(custom) { c in
                            let tuning = c.toTuning()
                            Button {
                                onSelect(tuning)
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(tuning.name)
                                            .font(.headline)
                                            .foregroundColor(.primary)
                                        Text(tuning.summary)
                                            .font(.caption)
                                            .foregroundColor(.secondary)
                                    }
                                    Spacer()
                                    if selectedId == tuning.id {
                                        Image(systemName: "checkmark")
                                            .foregroundColor(.accentColor)
                                            .bold()
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Pick a tuning")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Close") {
                        dismiss()
                    }
                }
            }
        }
    }
}
