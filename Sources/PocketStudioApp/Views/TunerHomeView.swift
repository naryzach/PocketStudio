import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct TunerHomeView: View {
    @State private var currentTuning: Tuning = Tunings.presets[0]
    @State private var detectedReading: NoteReading? = NoteReading(frequency: 440.0, name: "A", octave: 4, cents: 0.0)
    @State private var anyNoteMode = false
    @State private var showTuningPicker = false

    public init() {}

    public var body: some View {
        ScrollView {
            VStack(spacing: 24) {
                // Top Tuning Selector Button
                Button {
                    showTuningPicker = true
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(currentTuning.name)
                                .font(.headline)
                            Text(currentTuning.detail)
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                        Spacer()
                        Image(systemName: "chevron.down")
                            .foregroundColor(.secondary)
                    }
                    .padding()
                    .background(Color(uiColor: .secondarySystemBackground))
                    .cornerRadius(12)
                }
                .padding(.horizontal)
                .padding(.top, 8)

                // Large Note Reading & Needle
                if let reading = detectedReading {
                    VStack(spacing: 8) {
                        Text(reading.label)
                            .font(.system(size: 72, weight: .bold, design: .rounded))
                            .foregroundColor(reading.inTune ? .green : .primary)

                        Text(String(format: "%.1f Hz", reading.frequency))
                            .font(.subheadline)
                            .foregroundColor(.secondary)

                        // Gauge Needle
                        ZStack {
                            Capsule()
                                .fill(Color.secondary.opacity(0.2))
                                .frame(width: 240, height: 8)

                            // Center in-tune notch
                            Rectangle()
                                .fill(Color.green)
                                .frame(width: 4, height: 16)

                            // Indicator
                            SwiftUI.Circle()
                                .fill(reading.inTune ? Color.green : Color.accentColor)
                                .frame(width: 20, height: 20)
                                .offset(x: CGFloat(reading.cents.clamped(to: -50...50) * 2.2))
                        }
                        .padding(.top, 16)

                        Text(centsString(reading.cents))
                            .font(.caption)
                            .foregroundColor(reading.inTune ? .green : .secondary)
                            .padding(.top, 6)
                    }
                    .padding(.vertical, 16)
                } else {
                    Text("Play a string or note...")
                        .font(.title2)
                        .foregroundColor(.secondary)
                        .padding(.vertical, 32)
                }

                // String indicators if not chromatic
                if !currentTuning.isChromatic {
                    HStack(spacing: 12) {
                        ForEach(Array(currentTuning.notes.enumerated()), id: \.offset) { idx, note in
                            VStack(spacing: 4) {
                                Text(Tunings.noteName(note, flats: currentTuning.flats))
                                    .font(.headline)
                                Text("\(Tunings.label(note, flats: currentTuning.flats))")
                                    .font(.caption2)
                                    .foregroundColor(.secondary)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(Color.secondary.opacity(0.12))
                            .cornerRadius(8)
                        }
                    }
                    .padding(.horizontal)
                }

                // Mode toggle
                Toggle("Any note (Chromatic)", isOn: $anyNoteMode)
                    .padding(.horizontal)
                    .padding(.bottom, 20)
            }
        }
        .navigationTitle("Tuner")
        .sheet(isPresented: $showTuningPicker) {
            NavigationStack {
                List {
                    ForEach(Tunings.groups, id: \.self) { grp in
                        Section(header: Text(grp)) {
                            ForEach(Tunings.presets.filter { $0.group == grp }) { t in
                                Button {
                                    currentTuning = t
                                    showTuningPicker = false
                                } label: {
                                    HStack {
                                        VStack(alignment: .leading) {
                                            Text(t.name).foregroundColor(.primary)
                                            Text(t.detail).font(.caption).foregroundColor(.secondary)
                                        }
                                        Spacer()
                                        if currentTuning.id == t.id {
                                            Image(systemName: "checkmark")
                                                .foregroundColor(.accentColor)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .navigationTitle("Select Tuning")
                .toolbar {
                    ToolbarItem(placement: .navigationBarTrailing) {
                        Button("Done") { showTuningPicker = false }
                    }
                }
            }
        }
    }

    private func centsString(_ cents: Float) -> String {
        if abs(cents) < 0.5 { return "In tune" }
        return cents > 0 ? String(format: "+%.1f cents sharp", cents) : String(format: "%.1f cents flat", cents)
    }
}

private extension Comparable {
    func clamped(to limits: ClosedRange<Self>) -> Self {
        return min(max(self, limits.lowerBound), limits.upperBound)
    }
}
