import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct StudioView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) var dismiss
    @Environment(\.horizontalSizeClass) var sizeClass

    public let initialIdeaId: String?

    @State private var selectedIdeaId: String? = nil
    @State private var isSongBuilder: Bool = false
    @State private var speedIndex: Int = 2
    @State private var showInstrument = false
    @State private var showMidiController = false
    @State private var snapMode: Snap = .bar
    @State private var isPlaying: Bool = false
    @State private var playheadMs: Int64 = 0
    @State private var zoomScale: Double = 0.05 // pixels per ms
    @State private var isMetronomeOpen: Bool = true
    @State private var isMetronomeClicking: Bool = false
    @State private var metronomeTimer: Timer? = nil
    @State private var lastTapTimes: [Date] = []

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
        .sheet(isPresented: $showMidiController) {
            NavigationStack {
                MidiControllerView()
            }
        }
        .onAppear {
            if selectedIdeaId == nil {
                selectedIdeaId = initialIdeaId ?? state.activeIdeaId
            }
        }
        .onDisappear {
            stopMetronome()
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
                HStack(spacing: 8) {
                    Button {
                        showMidiController = true
                    } label: {
                        Label("MIDI Out", systemImage: "antenna.radiowaves.left.and.right")
                            .font(.caption)
                            .bold()
                    }
                    .buttonStyle(.bordered)

                    Button {
                        showInstrument = true
                    } label: {
                        Label("Piano / Kit", systemImage: "pianokeys")
                            .font(.caption)
                            .bold()
                    }
                    .buttonStyle(.borderedProminent)
                }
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
            if sizeClass == .regular {
                // iPad 2-Column Side-by-Side layout
                HStack(alignment: .top, spacing: 20) {
                    VStack(spacing: 16) {
                        masterMixCard(idea)
                        metronomePanel(idea)
                    }
                    .frame(maxWidth: 420)

                    VStack(alignment: .leading, spacing: 14) {
                        sessionLayersCard(idea)
                    }
                    .frame(maxWidth: .infinity)
                }
                .padding(16)
            } else {
                // iPhone Single Column layout
                VStack(spacing: 18) {
                    masterMixCard(idea)
                    sessionLayersCard(idea)
                    DisclosureGroup("Metronome & Practice Click", isExpanded: $isMetronomeOpen) {
                        metronomePanel(idea)
                            .padding(.top, 8)
                    }
                    .padding()
                    .background(Color(uiColor: .secondarySystemBackground))
                    .cornerRadius(12)
                    .padding(.horizontal, 16)
                }
                .padding(.vertical, 12)
            }
        }
    }

    // MARK: - Master & Tone Controls Card
    private func masterMixCard(_ idea: Idea) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Master & Mix Options")
                    .font(.headline)
                Spacer()
                Button {
                    SoundPreview.shared.playMidi(60)
                } label: {
                    Image(systemName: "speaker.wave.2")
                        .font(.caption)
                }
            }

            // Master Volume
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Master Level")
                        .font(.subheadline)
                    Spacer()
                    Text("\(idea.mixMaster)%")
                        .font(.caption).bold().foregroundColor(.secondary)
                }
                Slider(value: Binding(
                    get: { Float(idea.mixMaster) },
                    set: { var u = idea; u.mixMaster = Int($0); state.repository.upsertIdea(u) }
                ), in: 0...150)
            }

            // Bass & Treble Knobs
            HStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Bass: \(idea.mixBass > 0 ? "+\(idea.mixBass)" : "\(idea.mixBass)") dB")
                        .font(.caption)
                    Slider(value: Binding(
                        get: { Float(idea.mixBass) },
                        set: { var u = idea; u.mixBass = Int($0); state.repository.upsertIdea(u) }
                    ), in: -12...12, step: 1)
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text("Treble: \(idea.mixTreble > 0 ? "+\(idea.mixTreble)" : "\(idea.mixTreble)") dB")
                        .font(.caption)
                    Slider(value: Binding(
                        get: { Float(idea.mixTreble) },
                        set: { var u = idea; u.mixTreble = Int($0); state.repository.upsertIdea(u) }
                    ), in: -12...12, step: 1)
                }
            }

            // Reverb Slider
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Reverb")
                        .font(.subheadline)
                    Spacer()
                    Text("\(idea.reverb)%")
                        .font(.caption).bold().foregroundColor(.secondary)
                }
                Slider(value: Binding(
                    get: { Float(idea.reverb) },
                    set: { var u = idea; u.reverb = Int($0); state.repository.upsertIdea(u) }
                ), in: 0...100)
            }

            // Speed factor
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("Practice Speed (pitch locked)")
                        .font(.subheadline)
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
        .padding(16)
        .background(Color(uiColor: .secondarySystemBackground))
        .cornerRadius(12)
        .padding(.horizontal, sizeClass == .regular ? 0 : 16)
    }

    // MARK: - Session Layers Card
    private func sessionLayersCard(_ idea: Idea) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Session Layers")
                    .font(.headline)
                Spacer()
                Button {
                    state.selectedTab = .record
                } label: {
                    Label("Add Layer", systemImage: "plus")
                        .font(.caption)
                        .bold()
                }
                .buttonStyle(.bordered)
            }

            let sessionTakes = state.repository.takes.filter { $0.ideaId == idea.id }
            if sessionTakes.isEmpty {
                VStack(spacing: 8) {
                    Text("No layers recorded in this session yet.")
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                    Button("Record a layer") {
                        state.selectedTab = .record
                    }
                    .buttonStyle(.borderedProminent)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 24)
            } else {
                ForEach(sessionTakes) { take in
                    VStack(spacing: 10) {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(take.label.isEmpty ? "Take" : take.label)
                                    .font(.subheadline).bold()
                                Text("Duration: \(formatMs(take.durationMs))")
                                    .font(.caption2).foregroundColor(.secondary)
                            }

                            Spacer()

                            Button {
                                SoundPreview.shared.playDrum(36)
                            } label: {
                                Image(systemName: "play.circle.fill")
                                    .font(.title3)
                                    .foregroundColor(.accentColor)
                            }

                            Toggle("In Mix", isOn: Binding(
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
                    .padding(12)
                    .background(Color(uiColor: .tertiarySystemBackground))
                    .cornerRadius(10)
                }
            }
        }
        .padding(16)
        .background(Color(uiColor: .secondarySystemBackground))
        .cornerRadius(12)
        .padding(.horizontal, sizeClass == .regular ? 0 : 16)
    }

    // MARK: - Metronome Panel
    private func metronomePanel(_ idea: Idea) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Metronome")
                    .font(.headline)
                Spacer()
                Button {
                    toggleMetronome(bpm: idea.bpm > 0 ? idea.bpm : 120)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: isMetronomeClicking ? "stop.fill" : "play.fill")
                        Text(isMetronomeClicking ? "Stop" : "Start Click")
                    }
                    .font(.caption)
                    .bold()
                }
                .buttonStyle(.borderedProminent)
                .tint(isMetronomeClicking ? .red : .accentColor)
            }

            // BPM Adjuster
            HStack(spacing: 12) {
                Button {
                    let cur = idea.bpm > 0 ? idea.bpm : 120
                    var u = idea; u.bpm = max(40, cur - 1); state.repository.upsertIdea(u)
                } label: {
                    Image(systemName: "minus")
                        .frame(width: 32, height: 32)
                        .background(Color(uiColor: .tertiarySystemBackground))
                        .clipShape(SwiftUI.Circle())
                }

                VStack(spacing: 2) {
                    Text("\(idea.bpm > 0 ? idea.bpm : 120)")
                        .font(.system(size: 28, weight: .bold, design: .rounded))
                    Text("BPM")
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }
                .frame(minWidth: 70)

                Button {
                    let cur = idea.bpm > 0 ? idea.bpm : 120
                    var u = idea; u.bpm = min(260, cur + 1); state.repository.upsertIdea(u)
                } label: {
                    Image(systemName: "plus")
                        .frame(width: 32, height: 32)
                        .background(Color(uiColor: .tertiarySystemBackground))
                        .clipShape(SwiftUI.Circle())
                }

                Spacer()

                // Tap Tempo button
                Button {
                    registerTapTempo(idea: idea)
                } label: {
                    VStack(spacing: 2) {
                        Image(systemName: "hand.tap.fill")
                            .font(.subheadline)
                        Text("Tap Tempo")
                            .font(.caption2)
                            .bold()
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(Color.accentColor.opacity(0.15))
                    .cornerRadius(8)
                }
            }

            Slider(value: Binding(
                get: { Float(idea.bpm > 0 ? idea.bpm : 120) },
                set: { var u = idea; u.bpm = Int($0); state.repository.upsertIdea(u) }
            ), in: 40...240, step: 1)
        }
        .padding(14)
        .background(Color(uiColor: .tertiarySystemGroupedBackground))
        .cornerRadius(10)
    }

    private func registerTapTempo(idea: Idea) {
        let now = Date()
        lastTapTimes.append(now)
        if lastTapTimes.count > 4 {
            lastTapTimes.removeFirst()
        }
        if lastTapTimes.count >= 2 {
            var intervals: [Double] = []
            for i in 1..<lastTapTimes.count {
                intervals.append(lastTapTimes[i].timeIntervalSince(lastTapTimes[i - 1]))
            }
            let avg = intervals.reduce(0, +) / Double(intervals.count)
            if avg > 0.2 && avg < 2.0 {
                let computedBpm = Int(round(60.0 / avg))
                var u = idea
                u.bpm = computedBpm
                state.repository.upsertIdea(u)
            }
        }
        SoundPreview.shared.playDrum(42) // quick tap click
    }

    private func toggleMetronome(bpm: Int) {
        if isMetronomeClicking {
            stopMetronome()
        } else {
            isMetronomeClicking = true
            let interval = 60.0 / Double(max(30, bpm))
            metronomeTimer = Timer.scheduledTimer(withTimeInterval: interval, repeats: true) { _ in
                SoundPreview.shared.playDrum(42)
            }
        }
    }

    private func stopMetronome() {
        isMetronomeClicking = false
        metronomeTimer?.invalidate()
        metronomeTimer = nil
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
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(Color(uiColor: .secondarySystemBackground))

            // Timeline View spanning full horizontal screen real estate
            ScrollView([.horizontal, .vertical]) {
                let takes = state.repository.takes.filter { $0.ideaId == idea.id }
                let totalMs: Int64 = max(60_000, (takes.map { $0.durationMs }.max() ?? 30_000) + 15_000)
                let timelineWidth = max(UIScreen.main.bounds.width - 32, CGFloat(Double(totalMs) * zoomScale))
                let barMs = SongLogic.barMs(idea.bpm > 0 ? idea.bpm : 120)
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
                            Button("Record a layer") {
                                state.selectedTab = .record
                            }
                            .buttonStyle(.bordered)
                        }
                        .frame(width: max(400, timelineWidth), height: 220)
                    } else {
                        ForEach(takes) { take in
                            ZStack(alignment: .leading) {
                                Rectangle()
                                    .fill(Color(uiColor: .secondarySystemBackground).opacity(0.5))
                                    .frame(width: timelineWidth, height: 64)
                                    .border(Color.secondary.opacity(0.15), width: 0.5)

                                // Clip representation
                                let clipWidth = max(50, CGFloat(Double(take.durationMs) * zoomScale))
                                RoundedRectangle(cornerRadius: 6)
                                    .fill(Color.accentColor.opacity(0.85))
                                    .frame(width: clipWidth, height: 52)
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
                                        .padding(.horizontal, 8)
                                    )
                                    .padding(.leading, 6)
                            }
                            .frame(height: 64)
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

// MARK: - Interactive Virtual Instruments
public struct InstrumentView: View {
    @Environment(\.dismiss) var dismiss
    @State private var selectedSound = "Grand Piano"
    @State private var octaveShift: Int = 0 // 0 = Octave 4, -1 = Octave 3, +1 = Octave 5
    @State private var pressedKey: Int? = nil
    @State private var hitPadMidi: Int? = nil

    private let sounds = ["Grand Piano", "Bright Piano", "Soft Piano", "Warm Pad", "Lead Synth", "Drum Kit"]

    public init() {}

    public var body: some View {
        VStack(spacing: 16) {
            // Instrument sound selector & Octave controls
            HStack(spacing: 12) {
                Picker("Sound", selection: $selectedSound) {
                    ForEach(sounds, id: \.self) { s in
                        Text(s).tag(s)
                    }
                }
                .pickerStyle(.menu)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(Color(uiColor: .secondarySystemBackground))
                .cornerRadius(8)

                Spacer()

                if selectedSound != "Drum Kit" {
                    HStack(spacing: 6) {
                        Button {
                            if octaveShift > -2 { octaveShift -= 1 }
                        } label: {
                            Text("-1 Oct")
                                .font(.caption).bold()
                        }
                        .buttonStyle(.bordered)

                        Text("Octave \(4 + octaveShift)")
                            .font(.caption)
                            .foregroundColor(.secondary)
                            .frame(width: 60)

                        Button {
                            if octaveShift < 2 { octaveShift += 1 }
                        } label: {
                            Text("+1 Oct")
                                .font(.caption).bold()
                        }
                        .buttonStyle(.bordered)
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)

            if selectedSound == "Drum Kit" {
                drumKitView
            } else {
                pianoKeyboardView
            }

            Spacer()
        }
        .navigationTitle(selectedSound == "Drum Kit" ? "Drum Kit" : "Virtual Piano")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { dismiss() }
            }
        }
    }

    // MARK: - Interactive Piano Keyboard
    private var pianoKeyboardView: some View {
        VStack(spacing: 12) {
            Text("Tap keys to play with Kelly-Lochbaum waveguide synthesis")
                .font(.caption)
                .foregroundColor(.secondary)

            // Two octaves of keys: 14 white keys and 10 black keys
            ScrollView(.horizontal, showsIndicators: false) {
                let baseMidi = 48 + (octaveShift * 12) // C3, C4, or C5
                let whiteKeyIndices = [0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19, 21, 23]
                let blackKeys: [(pitch: Int, whiteIdx: Int)] = [
                    (1, 0), (3, 1), (6, 3), (8, 4), (10, 5),
                    (13, 7), (15, 8), (18, 10), (20, 11), (22, 12)
                ]

                ZStack(alignment: .topLeading) {
                    // White keys row
                    HStack(spacing: 2) {
                        ForEach(0..<whiteKeyIndices.count, id: \.self) { idx in
                            let midi = baseMidi + whiteKeyIndices[idx]
                            let isPressed = pressedKey == midi
                            Button {
                                if !MidiOutputEngine.shared.muteLocalAudio {
                                    SoundPreview.shared.playMidi(midi, instrument: selectedSound)
                                }
                                MidiOutputEngine.shared.sendNoteOn(note: midi)
                                flashKey(midi)
                            } label: {
                                RoundedRectangle(cornerRadius: 4)
                                    .fill(isPressed ? Color.accentColor.opacity(0.3) : Color(uiColor: .systemBackground))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 4)
                                            .stroke(Color.secondary.opacity(0.4), lineWidth: 1)
                                    )
                                    .frame(width: 36, height: 160)
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    // Black keys row
                    ForEach(blackKeys, id: \.pitch) { item in
                        let midi = baseMidi + item.pitch
                        let isPressed = pressedKey == midi
                        let xOffset = CGFloat(item.whiteIdx) * 38.0 + 24.0
                        Button {
                            if !MidiOutputEngine.shared.muteLocalAudio {
                                SoundPreview.shared.playMidi(midi, instrument: selectedSound)
                            }
                            MidiOutputEngine.shared.sendNoteOn(note: midi)
                            flashKey(midi)
                        } label: {
                            RoundedRectangle(cornerRadius: 3)
                                .fill(isPressed ? Color.accentColor : Color.black)
                                .frame(width: 24, height: 100)
                        }
                        .buttonStyle(.plain)
                        .offset(x: xOffset, y: 0)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
            }
        }
    }

    private func flashKey(_ midi: Int) {
        pressedKey = midi
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.18) {
            MidiOutputEngine.shared.sendNoteOff(note: midi)
            if pressedKey == midi {
                pressedKey = nil
            }
        }
    }

    // MARK: - Interactive Drum Kit View
    private var drumKitView: some View {
        VStack(spacing: 14) {
            Text("Tap pads for synthesized acoustic drum hits")
                .font(.caption)
                .foregroundColor(.secondary)

            // Top Row
            HStack(spacing: 10) {
                ForEach(DrumKit.top) { pad in
                    drumPadButton(pad)
                }
            }
            .padding(.horizontal, 16)

            // Bottom Row
            HStack(spacing: 10) {
                ForEach(DrumKit.bottom) { pad in
                    drumPadButton(pad)
                }
            }
            .padding(.horizontal, 16)
        }
    }

    private func drumPadButton(_ pad: DrumKit.Pad) -> some View {
        let isHit = hitPadMidi == pad.midi
        return Button {
            if !MidiOutputEngine.shared.muteLocalAudio {
                SoundPreview.shared.playDrum(pad.midi)
            }
            MidiOutputEngine.shared.sendNoteOn(note: pad.midi, channel: 10)
            hitPadMidi = pad.midi
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) {
                MidiOutputEngine.shared.sendNoteOff(note: pad.midi, channel: 10)
                if hitPadMidi == pad.midi {
                    hitPadMidi = nil
                }
            }
        } label: {
            VStack(spacing: 6) {
                Text(pad.label)
                    .font(.caption)
                    .bold()
                    .foregroundColor(isHit ? .white : .primary)
                Text(pad.kind.rawValue)
                    .font(.system(size: 9))
                    .foregroundColor(isHit ? .white.opacity(0.8) : .secondary)
            }
            .frame(maxWidth: .infinity, minHeight: 74)
            .background(isHit ? Color.accentColor : Color(uiColor: .secondarySystemBackground))
            .cornerRadius(10)
            .shadow(color: Color.black.opacity(0.05), radius: 3, y: 1)
        }
        .buttonStyle(.plain)
    }
}
