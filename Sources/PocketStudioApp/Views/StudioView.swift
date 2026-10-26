import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct StudioView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) var dismiss
    public let initialIdeaId: String?

    @State private var selectedIdeaId: String? = nil
    @State private var isSongBuilder: Bool = false
    @State private var speedIndex: Int = 2
    @State private var showInstrument = false
    @State private var snapMode: Snap = .bar
    @State private var isPlaying: Bool = false
    @State private var playheadMs: Int64 = 0
    @State private var zoomScale: Double = 0.05 // pixels per ms

    private let speeds = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0]
    private let speedLabels = ["½×", "¾×", "1×", "1¼×", "1½×", "2×"]

    public init(initialIdeaId: String? = nil, isSongBuilder: Bool? = nil) {
        self.initialIdeaId = initialIdeaId
        let initialMode = isSongBuilder ?? (ProcessInfo.processInfo.environment["STUDIO_MODE"] == "builder")
        self._isSongBuilder = State(initialValue: initialMode)
    }

    private var idea: Idea? {
        if let id = selectedIdeaId ?? initialIdeaId {
            return state.repository.ideas.first(where: { $0.id == id })
        }
        return state.activeIdea
    }

    public var body: some View {
        VStack(spacing: 0) {
            // Session Picker Header Bar
            sessionHeader

            if let idea = idea {
                if isSongBuilder {
                    songBuilderContent(idea)
                } else {
                    mixerContent(idea)
                }
            } else {
                VStack(spacing: 12) {
                    Image(systemName: "slider.horizontal.3")
                        .font(.system(size: 48))
                        .foregroundColor(.secondary)
                    Text("Select or create a session to open Studio.")
                        .font(.headline)
                        .foregroundColor(.secondary)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .navigationTitle(isSongBuilder ? "Song builder" : "Studio")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                if idea != nil {
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            isSongBuilder.toggle()
                        }
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: isSongBuilder ? "slider.horizontal.3" : "square.split.2x1")
                            Text(isSongBuilder ? "Mixer" : "Song builder")
                        }
                    }
                }
            }
        }
        .sheet(isPresented: $showInstrument) {
            NavigationStack {
                InstrumentView()
            }
        }
        .onAppear {
            if selectedIdeaId == nil {
                selectedIdeaId = initialIdeaId ?? state.activeIdeaId
            }
        }
    }

    // MARK: - Session Header
    private var sessionHeader: some View {
        HStack {
            Menu {
                ForEach(state.repository.ideas) { item in
                    Button {
                        selectedIdeaId = item.id
                        state.activeIdeaId = item.id
                    } label: {
                        HStack {
                            Text(item.title)
                            if (selectedIdeaId ?? idea?.id) == item.id {
                                Image(systemName: "checkmark")
                            }
                        }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "music.note.list")
                        .font(.caption)
                    Text(idea?.title ?? "Choose Session")
                        .font(.subheadline)
                        .bold()
                        .lineLimit(1)
                    Image(systemName: "chevron.down")
                        .font(.caption2)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(Color(uiColor: .secondarySystemBackground))
                .cornerRadius(8)
            }

            Spacer()

            if !isSongBuilder {
                Button {
                    showInstrument = true
                } label: {
                    Label("Piano / Kit", systemImage: "pianokeys")
                        .font(.caption)
                }
                .buttonStyle(.bordered)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .background(Color(uiColor: .systemBackground))
        .overlay(alignment: .bottom) {
            Divider()
        }
    }

    // MARK: - Mixer Content
    private func mixerContent(_ idea: Idea) -> some View {
        ScrollView {
            VStack(spacing: 18) {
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
                        VStack(alignment: .leading) {
                            Text("Bass: \(idea.mixBass) dB").font(.caption)
                            Slider(value: Binding(
                                get: { Float(idea.mixBass) },
                                set: { var u = idea; u.mixBass = Int($0); state.repository.upsertIdea(u) }
                            ), in: -12...12, step: 1)
                        }
                        VStack(alignment: .leading) {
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

                    // Speed factor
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
                        VStack(spacing: 8) {
                            Text("No layers recorded in this session yet.")
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                            Button("Record a layer") {
                                state.selectedTab = .record
                            }
                            .buttonStyle(.bordered)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 20)
                    } else {
                        ForEach(sessionTakes) { take in
                            VStack(spacing: 8) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(take.label.isEmpty ? "Take" : take.label)
                                            .font(.subheadline).bold()
                                        Text("Duration: \(formatMs(take.durationMs))")
                                            .font(.caption2).foregroundColor(.secondary)
                                    }
                                    Spacer()
                                    Toggle("", isOn: Binding(
                                        get: { take.inMix },
                                        set: { var u = take; u.inMix = $0; state.repository.addTake(u) }
                                    ))
                                    .labelsHidden()
                                }

                                HStack(spacing: 16) {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("Vol: \(Int(take.volume * 100))%").font(.caption2)
                                        Slider(value: Binding(
                                            get: { take.volume },
                                            set: { var u = take; u.volume = $0; state.repository.addTake(u) }
                                        ), in: 0...1.5)
                                    }
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("Pan: \(Int(take.pan * 100))%").font(.caption2)
                                        Slider(value: Binding(
                                            get: { take.pan },
                                            set: { var u = take; u.pan = $0; state.repository.addTake(u) }
                                        ), in: -1.0...1.0)
                                    }
                                }
                            }
                            .padding()
                            .background(Color(uiColor: .secondarySystemBackground))
                            .cornerRadius(10)
                            .padding(.horizontal)
                        }
                    }
                }
            }
            .padding(.vertical)
        }
    }

    // MARK: - Song Builder Content
    private func songBuilderContent(_ idea: Idea) -> some View {
        VStack(spacing: 0) {
            // Song Builder Toolbar: Transport & Snap
            HStack(spacing: 12) {
                // Play / Pause
                Button {
                    isPlaying.toggle()
                } label: {
                    Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                        .font(.headline)
                        .foregroundColor(.white)
                        .frame(width: 38, height: 38)
                        .background(Color.accentColor)
                        .clipShape(SwiftUI.Circle())
                }

                // Rewind
                Button {
                    playheadMs = 0
                } label: {
                    Image(systemName: "backward.end.fill")
                        .font(.subheadline)
                }
                .buttonStyle(.bordered)

                // Snap mode
                Menu {
                    Picker("Snap", selection: $snapMode) {
                        ForEach(Snap.allCases, id: \.self) { s in
                            Text(s.label).tag(s)
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(snapMode.label)
                            .font(.subheadline)
                            .lineLimit(1)
                            .fixedSize()
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.caption2)
                    }
                }
                .buttonStyle(.bordered)

                Spacer()

                // Zoom controls
                HStack(spacing: 4) {
                    Button {
                        zoomScale = max(0.01, zoomScale * 0.8)
                    } label: {
                        Image(systemName: "minus.magnifyingglass")
                    }
                    Button {
                        zoomScale = min(0.3, zoomScale * 1.25)
                    } label: {
                        Image(systemName: "plus.magnifyingglass")
                    }
                }
                .buttonStyle(.bordered)
            }
            .padding(.horizontal)
            .padding(.vertical, 8)
            .background(Color(uiColor: .secondarySystemBackground))

            // Timeline View
            ScrollView([.horizontal, .vertical]) {
                let takes = state.repository.takes.filter { $0.ideaId == idea.id }
                let totalMs: Int64 = max(60_000, (takes.map { $0.durationMs }.max() ?? 30_000) + 15_000)
                let timelineWidth = CGFloat(Double(totalMs) * zoomScale)
                let barMs = SongLogic.barMs(idea.bpm)
                let barCount = Int(ceil(Double(totalMs) / barMs))

                VStack(alignment: .leading, spacing: 0) {
                    // Ruler
                    ZStack(alignment: .bottomLeading) {
                        Rectangle()
                            .fill(Color(uiColor: .tertiarySystemBackground))
                            .frame(width: timelineWidth, height: 32)

                        ForEach(0..<barCount, id: \.self) { bar in
                            let x = CGFloat(Double(bar) * barMs * zoomScale)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(bar + 1)")
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundColor(.secondary)
                                Rectangle()
                                    .fill(Color.secondary.opacity(0.4))
                                    .frame(width: 1, height: 10)
                            }
                            .offset(x: x, y: 0)
                        }
                    }
                    .frame(height: 32)

                    Divider()

                    // Tracks & Clips
                    if takes.isEmpty {
                        VStack(spacing: 8) {
                            Text("No audio clips in this session yet.")
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                                .padding()
                        }
                        .frame(width: max(400, timelineWidth), height: 180)
                    } else {
                        ForEach(takes) { take in
                            ZStack(alignment: .leading) {
                                Rectangle()
                                    .fill(Color(uiColor: .secondarySystemBackground).opacity(0.5))
                                    .frame(width: timelineWidth, height: 56)
                                    .border(Color.secondary.opacity(0.15), width: 0.5)

                                // Clip representation
                                let clipWidth = max(40, CGFloat(Double(take.durationMs) * zoomScale))
                                RoundedRectangle(cornerRadius: 6)
                                    .fill(Color.accentColor.opacity(0.8))
                                    .frame(width: clipWidth, height: 46)
                                    .overlay(
                                        HStack {
                                            Text(take.label.isEmpty ? "Take" : take.label)
                                                .font(.caption)
                                                .bold()
                                                .foregroundColor(.white)
                                                .lineLimit(1)
                                            Spacer()
                                            Text(formatMs(take.durationMs))
                                                .font(.system(size: 9))
                                                .foregroundColor(.white.opacity(0.8))
                                        }
                                        .padding(.horizontal, 6)
                                    )
                                    .padding(.leading, 4)
                            }
                            .frame(height: 56)
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func formatMs(_ ms: Int64) -> String {
        let seconds = ms / 1000
        let m = seconds / 60
        let s = seconds % 60
        return String(format: "%d:%02d", m, s)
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
            // Hit drum pad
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
