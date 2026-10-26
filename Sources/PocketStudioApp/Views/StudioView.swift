import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct StudioView: View {
    @EnvironmentObject var state: AppState
    @State private var speedIndex: Int = 2
    @State private var showSongBuilder = false
    @State private var showInstrument = false

    private let speeds = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0]
    private let speedLabels = ["½×", "¾×", "1×", "1¼×", "1½×", "2×"]

    public init() {}

    private var idea: Idea? { state.activeIdea }

    public var body: some View {
        ScrollView {
            VStack(spacing: 20) {
                if let idea = idea {
                    // Top quick actions: Song Builder & Instrument
                    HStack(spacing: 12) {
                        Button {
                            showSongBuilder = true
                        } label: {
                            Label("Song Builder", systemImage: "square.split.2x1")
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                        }
                        .buttonStyle(.borderedProminent)

                        Button {
                            showInstrument = true
                        } label: {
                            Label("Piano / Kit", systemImage: "pianokeys")
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                        }
                        .buttonStyle(.bordered)
                    }
                    .padding(.horizontal)

                    // Master & Tone Controls Card
                    VStack(alignment: .leading, spacing: 14) {
                        Text("Master & Mix Options")
                            .font(.headline)

                        // Master Volume
                        VStack(alignment: .leading) {
                            HStack {
                                Text("Level")
                                Spacer()
                                Text("\(idea.mixMaster)%")
                                    .font(.caption).foregroundColor(.secondary)
                            }
                            Slider(value: Binding(
                                get: { Float(idea.mixMaster) },
                                set: { var u = idea; u.mixMaster = Int($0); state.repository.upsertIdea(u) }
                            ), in: 0...150)
                        }

                        // Bass & Treble Knobs
                        HStack(spacing: 20) {
                            VStack {
                                Text("Bass: \(idea.mixBass) dB").font(.caption)
                                Slider(value: Binding(
                                    get: { Float(idea.mixBass) },
                                    set: { var u = idea; u.mixBass = Int($0); state.repository.upsertIdea(u) }
                                ), in: -12...12, step: 1)
                            }
                            VStack {
                                Text("Treble: \(idea.mixTreble) dB").font(.caption)
                                Slider(value: Binding(
                                    get: { Float(idea.mixTreble) },
                                    set: { var u = idea; u.mixTreble = Int($0); state.repository.upsertIdea(u) }
                                ), in: -12...12, step: 1)
                            }
                        }

                        // Reverb Slider
                        VStack(alignment: .leading) {
                            HStack {
                                Text("Reverb")
                                Spacer()
                                Text("\(idea.reverb)%")
                                    .font(.caption).foregroundColor(.secondary)
                            }
                            Slider(value: Binding(
                                get: { Float(idea.reverb) },
                                set: { var u = idea; u.reverb = Int($0); state.repository.upsertIdea(u) }
                            ), in: 0...100)
                        }

                        // Clinging speed slider
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text("Speed (keeps pitch)")
                                Spacer()
                                Text(speedLabels[speedIndex])
                                    .font(.caption).bold().foregroundColor(.accentColor)
                            }
                            Picker("Speed", selection: $speedIndex) {
                                ForEach(0..<speeds.count, id: \.self) { i in
                                    Text(speedLabels[i]).tag(i)
                                }
                            }
                            .pickerStyle(.segmented)
                        }
                    }
                    .padding()
                    .background(Color(uiColor: .secondarySystemBackground))
                    .cornerRadius(12)
                    .padding(.horizontal)

                    // Track list for this session
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Session Layers")
                            .font(.headline)
                            .padding(.horizontal)

                        let sessionTakes = state.repository.takes.filter { $0.ideaId == idea.id }
                        if sessionTakes.isEmpty {
                            Text("No layers in this session yet.")
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                                .padding(.horizontal)
                        } else {
                            ForEach(sessionTakes) { take in
                                HStack {
                                    VStack(alignment: .leading) {
                                        Text(take.label)
                                            .font(.subheadline).bold()
                                        Text("Pan: \(Int(take.pan * 100))% · Bass: \(take.bass) dB")
                                            .font(.caption2).foregroundColor(.secondary)
                                    }
                                    Spacer()
                                    Toggle("", isOn: Binding(
                                        get: { take.inMix },
                                        set: { var u = take; u.inMix = $0; state.repository.addTake(u) }
                                    ))
                                    .labelsHidden()
                                }
                                .padding()
                                .background(Color(uiColor: .secondarySystemBackground))
                                .cornerRadius(8)
                                .padding(.horizontal)
                            }
                        }
                    }
                } else {
                    Text("Select or create a session to open the Studio.")
                        .foregroundColor(.secondary)
                        .padding()
                }
            }
            .padding(.vertical)
        }
        .navigationTitle("Studio")
        .sheet(isPresented: $showSongBuilder) {
            NavigationStack {
                SongBuilderView()
            }
        }
        .sheet(isPresented: $showInstrument) {
            NavigationStack {
                InstrumentView()
            }
        }
    }
}

public struct SongBuilderView: View {
    @Environment(\.dismiss) var dismiss

    public var body: some View {
        VStack(spacing: 20) {
            Text("Song Builder Timeline")
                .font(.headline)
            Text("Arrange layers along a timeline of bars and beats with precision snapping.")
                .font(.subheadline)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal)

            Spacer()
        }
        .padding()
        .navigationTitle("Song Builder")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { dismiss() }
            }
        }
    }
}

public struct InstrumentView: View {
    @Environment(\.dismiss) var dismiss
    @State private var selectedSound = "Grand Piano"
    private let sounds = ["Grand Piano", "Bright Piano", "Soft Piano", "Electric Piano", "Warm Pad", "Lead Synth", "Organ", "Drum Kit"]

    public var body: some View {
        VStack(spacing: 16) {
            Picker("Sound", selection: $selectedSound) {
                ForEach(sounds, id: \.self) { s in
                    Text(s).tag(s)
                }
            }
            .pickerStyle(.menu)
            .padding()

            if selectedSound == "Drum Kit" {
                // Drum Kit Pads
                VStack(spacing: 8) {
                    HStack(spacing: 8) {
                        ForEach(DrumKit.top) { pad in
                            drumPad(pad)
                        }
                    }
                    HStack(spacing: 8) {
                        ForEach(DrumKit.bottom) { pad in
                            drumPad(pad)
                        }
                    }
                }
                .padding()
            } else {
                // Interactive Piano Keys representation
                Text("Interactive 3-Octave Keys")
                    .font(.caption)
                    .foregroundColor(.secondary)
                HStack(spacing: 2) {
                    ForEach(0..<14) { k in
                        Rectangle()
                            .fill(Color.white)
                            .border(Color.black.opacity(0.3), width: 1)
                            .frame(width: 22, height: 100)
                    }
                }
                .padding()
            }

            Spacer()
        }
        .navigationTitle("Piano & Drum Kit")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { dismiss() }
            }
        }
    }

    private func drumPad(_ pad: DrumKit.Pad) -> some View {
        Button {
            // Hit pad
        } label: {
            VStack {
                Text(pad.label)
                    .font(.caption2)
                    .bold()
            }
            .frame(maxWidth: .infinity, minHeight: 60)
            .background(Color.accentColor.opacity(0.2))
            .cornerRadius(8)
        }
    }
}
