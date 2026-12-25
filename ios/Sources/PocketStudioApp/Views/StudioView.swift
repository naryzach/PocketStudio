import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct StudioView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.horizontalSizeClass) var sizeClass
    @ObservedObject private var player = TakePlayer.shared

    public let initialIdeaId: String?

    @State private var selectedIdeaId: String? = nil
    @State private var isSongBuilder: Bool = false
    @State private var speedIndex: Int = 2
    @State private var isMetronomeClicking: Bool = false
    @State private var metronomeTimer: Timer? = nil
    @State private var lastTapTimes: [Date] = []
    @State private var isRenderingMix: Bool = false
    @State private var bannerMessage: String? = nil
    @State private var undoClipsSnapshot: [SongClip]? = nil

    // Song Builder state (hoisted above orientation branches so timeline scroll survives rotation)
    @State private var snapMode: Snap = .bar
    @State private var playheadMs: Int64 = 0
    @State private var zoomScale: Double = 0.055 // pts per ms
    @State private var showBars: Bool = true
    @State private var selectedClipId: String? = nil
    @State private var addingClipToTrack: SongTrack? = nil
    @State private var editingTrack: SongTrack? = nil
    @State private var showAddTrackSheet: Bool = false
    @State private var showInsertSilenceSheet: Bool = false
    @State private var savedScrollBar: Int = 0
    @State private var isLandscapeLayout: Bool = false

    private let speeds: [Float] = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0]
    private let speedLabels = ["½×", "¾×", "1×", "1¼×", "1½×", "2×"]

    public init(initialIdeaId: String? = nil, isSongBuilder: Bool? = nil) {
        self.initialIdeaId = initialIdeaId
        let initialMode = isSongBuilder ?? (ProcessInfo.processInfo.environment["STUDIO_MODE"] == "builder")
        self._isSongBuilder = State(initialValue: initialMode)
    }

    private var idea: Idea? {
        if let id = selectedIdeaId ?? initialIdeaId {
            return state.repository.ideas.first(where: { $0.id == id && $0.deletedAt == nil })
        }
        return state.activeIdea
    }

    private var activeIdeas: [Idea] {
        state.repository.ideas.filter { $0.deletedAt == nil }.sorted { $0.updatedAt > $1.updatedAt }
    }

    public var body: some View {
        VStack(spacing: 0) {
            if let idea = idea {
                if !isSongBuilder {
                    sessionPickerHeader(idea)
                    studioToolBar(idea)
                    mixerContent(idea)
                } else {
                    if !isLandscapeLayout {
                        sessionPickerHeader(idea)
                    }
                    songBuilderContent(idea)
                }
            } else {
                VStack(spacing: 12) {
                    Image(systemName: "slider.horizontal.3")
                        .font(.system(size: 48))
                        .foregroundColor(palette.onSurfaceVariant)
                    Text("Nothing to mix yet")
                        .font(.headline)
                        .foregroundColor(palette.onSurface)
                    Text("Record something in a session first, then open Studio to mix and edit it.")
                        .font(.subheadline)
                        .foregroundColor(palette.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 32)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(isSongBuilder ? (isLandscapeLayout && idea != nil ? "Song builder · \(idea!.title)" : "Song builder") : "Studio")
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
                            Image(systemName: isSongBuilder ? "slider.horizontal.3" : "rectangle.split.3x1")
                            Text(isSongBuilder ? "Mixer" : "Song builder")
                        }
                        .font(.subheadline.weight(.semibold))
                    }
                }
            }
        }
        .overlay(alignment: .bottom) {
            if let msg = bannerMessage {
                HStack(spacing: 12) {
                    Text(msg)
                        .font(.subheadline.weight(.medium))
                        .foregroundColor(palette.onPrimary)
                    if let snapshot = undoClipsSnapshot, let idea = idea {
                        Button("Undo") {
                            state.repository.replaceClips(for: idea.id, with: snapshot)
                            undoClipsSnapshot = nil
                            withAnimation { bannerMessage = nil }
                        }
                        .font(.subheadline.weight(.bold))
                        .foregroundColor(palette.primaryContainer)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(palette.primary)
                .clipShape(Capsule())
                .shadow(radius: 6)
                .padding(.bottom, 16)
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .sheet(item: $addingClipToTrack) { track in
            if let idea = idea {
                addClipSheet(idea: idea, track: track)
            }
        }
        .sheet(item: $editingTrack) { track in
            trackSettingsSheet(track: track)
        }
        .sheet(isPresented: $showAddTrackSheet) {
            if let idea = idea {
                addTrackSheet(idea: idea)
            }
        }
        .sheet(isPresented: $showInsertSilenceSheet) {
            if let idea = idea {
                InsertSilenceSheet(
                    atMs: playheadMs,
                    bpm: idea.bpm > 0 ? idea.bpm : state.settings.bpm
                ) { durationMs in
                    performInsertSilence(idea: idea, durationMs: durationMs)
                }
            }
        }
        .onAppear {
            if selectedIdeaId == nil {
                selectedIdeaId = initialIdeaId ?? state.activeIdeaId
            }
            ensureDefaultTracksIfNeeded()
        }
        .onDisappear {
            stopMetronome()
            player.stop()
        }
    }

    // MARK: - Session Picker & Studio Tool Bar
    private func sessionPickerHeader(_ idea: Idea) -> some View {
        Menu {
            ForEach(activeIdeas) { item in
                let count = state.repository.takes.filter { $0.ideaId == item.id }.count
                Button {
                    selectedIdeaId = item.id
                    state.activeIdeaId = item.id
                    selectedClipId = nil
                } label: {
                    HStack {
                        Text("\(item.title)  ·  \(count) take\(count == 1 ? "" : "s")")
                        if item.id == idea.id { Image(systemName: "checkmark") }
                    }
                }
            }
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Working on")
                        .font(.caption2)
                        .foregroundColor(palette.onSurfaceVariant)
                    Text(idea.title)
                        .font(.subheadline.weight(.bold))
                        .foregroundColor(palette.onSurface)
                        .lineLimit(1)
                }
                Spacer()
                Image(systemName: "chevron.down")
                    .font(.caption.weight(.semibold))
                    .foregroundColor(palette.onSurfaceVariant)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(palette.surfaceContainerLow)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
            .padding(.horizontal, 16)
            .padding(.top, 8)
        }
        .buttonStyle(.plain)
    }

    /// Studio tool bar matching Android: Record / Piano / Pads / Loops (+ MIDI Out).
    private func studioToolBar(_ idea: Idea) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Button {
                    state.push(.record(ideaId: idea.id))
                } label: {
                    Label("Record", systemImage: "mic.fill")
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(palette.record)
                        .foregroundColor(palette.onRecord)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)

                StudioChip("Piano", icon: "pianokeys") {
                    state.push(.piano(idea.id))
                }
                StudioChip("Pads", icon: "square.grid.4x3.fill") {
                    state.push(.pads(idea.id))
                }
                StudioChip("Loops", icon: "repeat") {
                    state.push(.loops(idea.id))
                }
                StudioChip("MIDI Out", icon: "antenna.radiowaves.left.and.right") {
                    state.push(.midiController)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
        }
    }

    // MARK: - Mixer Content
    private func mixerContent(_ idea: Idea) -> some View {
        ScrollView {
            if sizeClass == .regular {
                HStack(alignment: .top, spacing: 18) {
                    VStack(spacing: 14) {
                        masterMixCard(idea)
                        CollapsibleCard(title: "Metronome", summary: "Practice to a click", icon: "metronome", initiallyExpanded: true) {
                            metronomePanel(idea)
                        }
                    }
                    .frame(maxWidth: 400)

                    sessionLayersCard(idea)
                        .frame(maxWidth: .infinity)
                }
                .padding(16)
            } else {
                VStack(spacing: 14) {
                    masterMixCard(idea)
                    sessionLayersCard(idea)
                    CollapsibleCard(title: "Metronome", summary: "Practice to a click", icon: "metronome", initiallyExpanded: false) {
                        metronomePanel(idea)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 24)
            }
        }
    }

    private func masterMixCard(_ idea: Idea) -> some View {
        let mixTakes = state.repository.takes.filter { $0.ideaId == idea.id && $0.inMix }
        let mixPlayerId = "mix-\(idea.id)"
        let playingMix = player.currentId == mixPlayerId && player.isPlaying

        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Mix & Master")
                    .font(.headline)
                    .foregroundColor(palette.onSurface)
                Spacer()
                Button {
                    if playingMix {
                        player.pause()
                    } else {
                        renderAndPlayMix(idea: idea)
                    }
                } label: {
                    HStack(spacing: 5) {
                        if isRenderingMix {
                            ProgressView().controlSize(.mini)
                        } else {
                            Image(systemName: playingMix ? "pause.fill" : "play.fill")
                        }
                        Text(playingMix ? "Pause mix" : "Play mix")
                    }
                    .font(.caption.weight(.bold))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(palette.primary)
                    .foregroundColor(palette.onPrimary)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
                .disabled(mixTakes.isEmpty || isRenderingMix)

                Button {
                    saveMixAsTake(idea: idea)
                } label: {
                    Text("Bounce")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(palette.secondaryContainer)
                        .foregroundColor(palette.onSecondaryContainer)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)
                .disabled(mixTakes.isEmpty || isRenderingMix)
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Master Level").font(.caption.weight(.medium)).foregroundColor(palette.onSurface)
                    Spacer()
                    Text("\(idea.mixMaster)%").font(.caption.monospacedDigit()).foregroundColor(palette.onSurfaceVariant)
                }
                Slider(value: Binding(
                    get: { Float(idea.mixMaster) },
                    set: { var u = idea; u.mixMaster = Int($0); state.repository.upsertIdea(u) }
                ), in: 0...150)
                .tint(palette.primary)
            }

            HStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Bass: \(idea.mixBass > 0 ? "+\(idea.mixBass)" : "\(idea.mixBass)") dB")
                        .font(.caption2).foregroundColor(palette.onSurfaceVariant)
                    Slider(value: Binding(
                        get: { Float(idea.mixBass) },
                        set: { var u = idea; u.mixBass = Int($0); state.repository.upsertIdea(u) }
                    ), in: -12...12, step: 1)
                    .tint(palette.primary)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text("Treble: \(idea.mixTreble > 0 ? "+\(idea.mixTreble)" : "\(idea.mixTreble)") dB")
                        .font(.caption2).foregroundColor(palette.onSurfaceVariant)
                    Slider(value: Binding(
                        get: { Float(idea.mixTreble) },
                        set: { var u = idea; u.mixTreble = Int($0); state.repository.upsertIdea(u) }
                    ), in: -12...12, step: 1)
                    .tint(palette.primary)
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Room Reverb").font(.caption.weight(.medium)).foregroundColor(palette.onSurface)
                    Spacer()
                    Text("\(idea.reverb)%").font(.caption.monospacedDigit()).foregroundColor(palette.onSurfaceVariant)
                }
                Slider(value: Binding(
                    get: { Float(idea.reverb) },
                    set: { var u = idea; u.reverb = Int($0); state.repository.upsertIdea(u) }
                ), in: 0...100)
                .tint(palette.primary)
            }

            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("Practice Speed").font(.caption.weight(.medium)).foregroundColor(palette.onSurface)
                    Spacer()
                    Text(speedLabels[speedIndex]).font(.caption.weight(.bold)).foregroundColor(palette.primary)
                }
                Picker("Speed", selection: $speedIndex) {
                    ForEach(0..<speeds.count, id: \.self) { i in
                        Text(speedLabels[i]).tag(i)
                    }
                }
                .pickerStyle(.segmented)
                .onChange(of: speedIndex) { idx in
                    player.rate = speeds[idx]
                }
            }
        }
        .padding(14)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
    }

    private func sessionLayersCard(_ idea: Idea) -> some View {
        let sessionTakes = state.repository.takes.filter { $0.ideaId == idea.id }
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Layers (\(sessionTakes.count))")
                    .font(.headline)
                    .foregroundColor(palette.onSurface)
                Spacer()
                Button {
                    state.push(.record(ideaId: idea.id))
                } label: {
                    Label("Add Layer", systemImage: "plus")
                        .font(.caption.weight(.bold))
                }
                .buttonStyle(.bordered)
            }

            if sessionTakes.isEmpty {
                VStack(spacing: 10) {
                    Text("No layers in this session yet.")
                        .font(.subheadline)
                        .foregroundColor(palette.onSurfaceVariant)
                    Text("Record audio, tap out beats on Pads, play Piano, or add a Loop above.")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 20)
            } else {
                ForEach(sessionTakes) { take in
                    let isPlayingThis = player.currentId == take.id && player.isPlaying
                    let hasNotes = !take.notesJson.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && take.notesJson != "[]"
                    VStack(spacing: 8) {
                        HStack(spacing: 10) {
                            Button {
                                player.toggle(id: take.id, url: state.repository.audioFileURL(fileName: take.fileName))
                            } label: {
                                Image(systemName: isPlayingThis ? "pause.circle.fill" : "play.circle.fill")
                                    .font(.title2)
                                    .foregroundColor(palette.primary)
                            }
                            .buttonStyle(.plain)

                            VStack(alignment: .leading, spacing: 2) {
                                Text(take.label.isEmpty ? "Take" : take.label)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundColor(palette.onSurface)
                                Text(formatClock(take.durationMs) + (take.noteSound.isEmpty ? "" : " · \(KeySound.byName(take.noteSound).label)"))
                                    .font(.caption2)
                                    .foregroundColor(palette.onSurfaceVariant)
                            }

                            Spacer()

                            if hasNotes {
                                Button {
                                    state.push(.midiEditor(takeId: take.id))
                                } label: {
                                    Image(systemName: "pencil")
                                        .font(.caption.weight(.bold))
                                        .padding(7)
                                        .background(palette.primaryContainer)
                                        .foregroundColor(palette.onPrimaryContainer)
                                        .clipShape(SwiftUI.Circle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("Edit notes")
                            }

                            Toggle("In Mix", isOn: Binding(
                                get: { take.inMix },
                                set: { var u = take; u.inMix = $0; state.repository.upsertTake(u) }
                            ))
                            .labelsHidden()
                            .tint(palette.primary)
                        }

                        HStack(spacing: 14) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Vol: \(Int(take.volume * 100))%").font(.caption2).foregroundColor(palette.onSurfaceVariant)
                                Slider(value: Binding(
                                    get: { take.volume },
                                    set: { var u = take; u.volume = $0; state.repository.upsertTake(u) }
                                ), in: 0...1.5)
                                .tint(palette.primary)
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Pan: \(take.pan == 0 ? "C" : (take.pan < 0 ? "L\(Int(-take.pan * 100))" : "R\(Int(take.pan * 100))"))")
                                    .font(.caption2).foregroundColor(palette.onSurfaceVariant)
                                Slider(value: Binding(
                                    get: { take.pan },
                                    set: { var u = take; u.pan = $0; state.repository.upsertTake(u) }
                                ), in: -1.0...1.0)
                                .tint(palette.primary)
                            }
                        }
                    }
                    .padding(12)
                    .background(palette.surfaceContainerHigh)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                }
            }
        }
        .padding(14)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
    }

    // MARK: - Metronome Panel
    private func metronomePanel(_ idea: Idea) -> some View {
        let bpm = idea.bpm > 0 ? idea.bpm : state.settings.bpm
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                HStack(spacing: 10) {
                    Button {
                        var u = idea; u.bpm = max(40, bpm - 1); state.repository.upsertIdea(u)
                    } label: {
                        Image(systemName: "minus")
                            .frame(width: 32, height: 32)
                            .background(palette.surfaceContainerHigh)
                            .clipShape(SwiftUI.Circle())
                    }
                    VStack(spacing: 0) {
                        Text("\(bpm)")
                            .font(.title2.weight(.bold).monospacedDigit())
                            .foregroundColor(palette.onSurface)
                        Text("BPM").font(.caption2).foregroundColor(palette.onSurfaceVariant)
                    }
                    .frame(minWidth: 52)
                    Button {
                        var u = idea; u.bpm = min(240, bpm + 1); state.repository.upsertIdea(u)
                    } label: {
                        Image(systemName: "plus")
                            .frame(width: 32, height: 32)
                            .background(palette.surfaceContainerHigh)
                            .clipShape(SwiftUI.Circle())
                    }
                }

                Spacer()

                Button {
                    registerTapTempo(idea: idea)
                } label: {
                    Label("Tap", systemImage: "hand.tap.fill")
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(palette.secondaryContainer)
                        .foregroundColor(palette.onSecondaryContainer)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)

                Button {
                    toggleMetronome(bpm: bpm)
                } label: {
                    Image(systemName: isMetronomeClicking ? "stop.fill" : "play.fill")
                        .font(.subheadline.weight(.bold))
                        .frame(width: 38, height: 38)
                        .background(isMetronomeClicking ? palette.record : palette.primary)
                        .foregroundColor(isMetronomeClicking ? palette.onRecord : palette.onPrimary)
                        .clipShape(SwiftUI.Circle())
                }
                .buttonStyle(.plain)
            }

            Slider(value: Binding(
                get: { Float(bpm) },
                set: { var u = idea; u.bpm = Int($0); state.repository.upsertIdea(u) }
            ), in: 40...240, step: 1)
            .tint(palette.primary)
        }
    }

    private func registerTapTempo(idea: Idea) {
        let now = Date()
        lastTapTimes.append(now)
        if lastTapTimes.count > 4 { lastTapTimes.removeFirst() }
        if lastTapTimes.count >= 2 {
            let intervals = zip(lastTapTimes, lastTapTimes.dropFirst()).map { $1.timeIntervalSince($0) }
            let avg = intervals.reduce(0, +) / Double(intervals.count)
            if avg > 0.2 && avg < 2.0 {
                var u = idea
                u.bpm = max(40, min(240, Int(round(60.0 / avg))))
                state.repository.upsertIdea(u)
            }
        }
        SoundPreview.shared.playClick(accent: true)
    }

    private func toggleMetronome(bpm: Int) {
        if isMetronomeClicking {
            stopMetronome()
        } else {
            isMetronomeClicking = true
            var beat = 0
            let interval = 60.0 / Double(max(30, bpm))
            SoundPreview.shared.playClick(accent: true)
            beat = 1
            metronomeTimer = Timer.scheduledTimer(withTimeInterval: interval, repeats: true) { _ in
                let isAccent = beat % 4 == 0
                beat += 1
                Task { @MainActor in
                    SoundPreview.shared.playClick(accent: isAccent)
                }
            }
        }
    }

    private func stopMetronome() {
        isMetronomeClicking = false
        metronomeTimer?.invalidate()
        metronomeTimer = nil
    }

    // MARK: - Song Builder Content (Full Editing + Insert Silence + Scroll Preservation)
    private func songBuilderContent(_ idea: Idea) -> some View {
        let bpm = idea.bpm > 0 ? idea.bpm : state.settings.bpm
        let tracks = state.repository.songTracks.filter { $0.ideaId == idea.id }.sorted { $0.sortOrder < $1.sortOrder }
        let clips = state.repository.songClips.filter { $0.ideaId == idea.id }
        let takes = state.repository.takes.filter { $0.ideaId == idea.id }
        let takeById = Dictionary(uniqueKeysWithValues: takes.map { ($0.id, $0) })
        let durations = Dictionary(uniqueKeysWithValues: takes.map { ($0.id, $0.durationMs) })
        let lengthMs = SongLogic.lengthMs(clips: clips, durations: durations)
        let songPlayerId = "song-\(idea.id)"
        let playingSong = player.currentId == songPlayerId && player.isPlaying
        let activePosMs = playingSong ? player.positionMs : playheadMs
        let selectedClip = clips.first(where: { $0.id == selectedClipId })

        return GeometryReader { geo in
            let landscape = geo.size.width > geo.size.height
            VStack(spacing: 0) {
                // Song Builder Transport Bar
                HStack(spacing: 8) {
                    Button {
                        playheadMs = 0
                        if playingSong { player.seek(ms: 0) }
                    } label: {
                        Image(systemName: "backward.end.fill")
                            .font(.subheadline)
                            .foregroundColor(palette.onSurface)
                            .frame(width: 32, height: 32)
                    }

                    Button {
                        if playingSong {
                            player.pause()
                        } else {
                            renderAndPlaySong(idea: idea, tracks: tracks, clips: clips, takeById: takeById)
                        }
                    } label: {
                        Group {
                            if isRenderingMix {
                                ProgressView().tint(palette.onPrimary)
                            } else {
                                Image(systemName: playingSong ? "pause.fill" : "play.fill")
                                    .foregroundColor(palette.onPrimary)
                            }
                        }
                        .frame(width: 36, height: 36)
                        .background(palette.primary)
                        .clipShape(SwiftUI.Circle())
                    }
                    .disabled(clips.isEmpty || isRenderingMix)

                    // Bar.Beat / Clock toggle pill
                    Button {
                        showBars.toggle()
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: showBars ? "music.note" : "clock")
                                .font(.caption2)
                                .foregroundColor(palette.primary)
                            Text(
                                showBars
                                ? "\(SongLogic.formatBarBeat(ms: activePosMs, bpm: bpm)) / \(SongLogic.formatTotalBars(ms: lengthMs, bpm: bpm).replacingOccurrences(of: " bars", with: "b").replacingOccurrences(of: " bar", with: "b"))"
                                : "\(formatClock(activePosMs)) / \(formatClock(lengthMs))"
                            )
                            .font(.caption.monospacedDigit().weight(.semibold))
                            .foregroundColor(palette.onSurface)
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 6)
                        .background(palette.surfaceVariant)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    // Snap Menu
                    Menu {
                        ForEach(Snap.allCases, id: \.self) { s in
                            Button {
                                snapMode = s
                            } label: {
                                HStack {
                                    Text(s.label)
                                    if s == snapMode { Image(systemName: "checkmark") }
                                }
                            }
                        }
                    } label: {
                        Text(snapMode.label)
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 6)
                            .background(palette.surfaceContainerHigh)
                            .foregroundColor(palette.onSurface)
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }

                    // Zoom
                    Button { zoomScale = max(0.015, zoomScale * 0.78) } label: {
                        Image(systemName: "minus.magnifyingglass").font(.caption)
                    }
                    Button { zoomScale = min(0.25, zoomScale * 1.28) } label: {
                        Image(systemName: "plus.magnifyingglass").font(.caption)
                    }

                    // More Menu: Insert Silence, Add Track, Save Mixdown
                    Menu {
                        Button {
                            showAddTrackSheet = true
                        } label: {
                            Label("Add track lane", systemImage: "plus.rectangle.on.rectangle")
                        }
                        Button {
                            showInsertSilenceSheet = true
                        } label: {
                            Label("Insert silent break...", systemImage: "space")
                        }
                        Divider()
                        Button {
                            saveSongArrangementAsTake(idea: idea, tracks: tracks, clips: clips, takeById: takeById)
                        } label: {
                            Label("Render & save as take", systemImage: "square.and.arrow.down")
                        }
                        .disabled(clips.isEmpty)
                    } label: {
                        Image(systemName: "ellipsis.circle")
                            .font(.title3)
                            .foregroundColor(palette.primary)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(palette.surfaceContainerLow)

                // Timeline (header column + horizontally scrollable tracks, preserving scroll bar across rotation)
                let totalMs = max(Int64(32_000), lengthMs + 16_000)
                let barMs = SongLogic.barMs(bpm)
                let barCount = max(8, Int(ceil(Double(totalMs) / barMs)))
                let barWidth = CGFloat(barMs * zoomScale)
                let timelineWidth = max(geo.size.width - 104, CGFloat(barCount) * barWidth)

                ScrollViewReader { proxy in
                    ScrollView(.vertical) {
                        HStack(alignment: .top, spacing: 0) {
                            // Fixed Track Headers
                            VStack(spacing: 0) {
                                // Corner above track headers
                                HStack {
                                    Text("Tracks")
                                        .font(.caption2.weight(.bold))
                                        .foregroundColor(palette.onSurfaceVariant)
                                    Spacer()
                                    Button {
                                        showAddTrackSheet = true
                                    } label: {
                                        Image(systemName: "plus")
                                            .font(.caption.weight(.bold))
                                            .foregroundColor(palette.primary)
                                    }
                                }
                                .padding(.horizontal, 8)
                                .frame(width: 98, height: 30)
                                .background(palette.surfaceContainer)

                                ForEach(tracks) { track in
                                    let laneColor = InstrumentColors.layerColor(track.colorIndex)
                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack(spacing: 4) {
                                            RoundedRectangle(cornerRadius: 2)
                                                .fill(laneColor)
                                                .frame(width: 4, height: 22)
                                            Text(track.name)
                                                .font(.caption.weight(.semibold))
                                                .foregroundColor(track.muted ? palette.onSurfaceVariant : palette.onSurface)
                                                .lineLimit(1)
                                            Spacer()
                                        }
                                        HStack(spacing: 6) {
                                            Button {
                                                var u = track; u.muted.toggle(); state.repository.upsertTrack(u)
                                            } label: {
                                                Image(systemName: track.muted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                                                    .font(.system(size: 11))
                                                    .foregroundColor(track.muted ? palette.error : palette.primary)
                                            }
                                            Button {
                                                addingClipToTrack = track
                                            } label: {
                                                Image(systemName: "plus.circle")
                                                    .font(.system(size: 12))
                                                    .foregroundColor(palette.primary)
                                            }
                                            Button {
                                                editingTrack = track
                                            } label: {
                                                Image(systemName: "slider.horizontal.3")
                                                    .font(.system(size: 11))
                                                    .foregroundColor(palette.onSurfaceVariant)
                                            }
                                        }
                                    }
                                    .padding(.horizontal, 6)
                                    .frame(width: 98, height: 64)
                                    .background(palette.surfaceContainerLow)
                                    .overlay(alignment: .bottom) {
                                        Rectangle().fill(palette.outlineVariant.opacity(0.5)).frame(height: 0.5)
                                    }
                                }
                            }

                            // Horizontally scrollable ruler + track lanes
                            ScrollView(.horizontal) {
                                ZStack(alignment: .topLeading) {
                                    VStack(alignment: .leading, spacing: 0) {
                                        // Bar Ruler (tap to move playhead)
                                        HStack(spacing: 0) {
                                            ForEach(0..<barCount, id: \.self) { bar in
                                                VStack(alignment: .leading, spacing: 2) {
                                                    Text("\(bar + 1)")
                                                        .font(.system(size: 10, weight: .bold).monospacedDigit())
                                                        .foregroundColor(palette.onSurfaceVariant)
                                                        .padding(.leading, 4)
                                                    Spacer()
                                                }
                                                .frame(width: barWidth, height: 30, alignment: .leading)
                                                .overlay(alignment: .leading) {
                                                    Rectangle().fill(palette.outlineVariant).frame(width: 1)
                                                }
                                                .id("bar-\(bar)")
                                                .contentShape(Rectangle())
                                                .onTapGesture {
                                                    let raw = Int64(Double(bar) * barMs)
                                                    let snapPts = SongLogic.segmentEndPoints(clips: clips, durations: durations)
                                                    playheadMs = SongLogic.snap(ms: raw, bpm: bpm, mode: snapMode, snapPoints: snapPts)
                                                    savedScrollBar = bar
                                                    if playingSong { player.seek(ms: playheadMs) }
                                                }
                                            }
                                        }
                                        .background(palette.surfaceContainer)

                                        // Track Lanes
                                        ForEach(tracks) { track in
                                            let trackClips = clips.filter { $0.trackId == track.id }
                                            let laneColor = InstrumentColors.layerColor(track.colorIndex)
                                            ZStack(alignment: .leading) {
                                                Rectangle()
                                                    .fill(track.muted ? palette.surfaceVariant.opacity(0.45) : palette.background)
                                                    .frame(width: timelineWidth, height: 64)
                                                    .overlay(alignment: .bottom) {
                                                        Rectangle().fill(palette.outlineVariant.opacity(0.5)).frame(height: 0.5)
                                                    }
                                                    .contentShape(Rectangle())
                                                    .onTapGesture { loc in
                                                        let rawMs = Int64(Double(loc.x) / zoomScale)
                                                        let snapPts = SongLogic.segmentEndPoints(clips: clips, durations: durations)
                                                        playheadMs = SongLogic.snap(ms: rawMs, bpm: bpm, mode: snapMode, snapPoints: snapPts)
                                                        savedScrollBar = max(0, Int(Double(playheadMs) / barMs))
                                                        selectedClipId = nil
                                                    }

                                                ForEach(trackClips) { clip in
                                                    let take = takeById[clip.takeId]
                                                    let dur = durations[clip.takeId] ?? 2000
                                                    let played = SongLogic.playedMs(clip: clip, takeDurationMs: dur)
                                                    let x = CGFloat(Double(clip.startMs) * zoomScale)
                                                    let w = max(32, CGFloat(Double(played) * zoomScale))
                                                    let isSelected = selectedClipId == clip.id

                                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                        .fill(laneColor.opacity(track.muted ? 0.4 : 0.9))
                                                        .overlay(
                                                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                                .stroke(isSelected ? palette.onSurface : Color.white.opacity(0.25), lineWidth: isSelected ? 2 : 1)
                                                        )
                                                        .overlay(alignment: .leading) {
                                                            VStack(alignment: .leading, spacing: 2) {
                                                                Text(take?.label ?? "Clip")
                                                                    .font(.caption2.weight(.bold))
                                                                    .foregroundColor(.white)
                                                                    .lineLimit(1)
                                                                Text(formatClock(played))
                                                                    .font(.system(size: 9).monospacedDigit())
                                                                    .foregroundColor(.white.opacity(0.85))
                                                            }
                                                            .padding(.horizontal, 6)
                                                        }
                                                        .frame(width: w, height: 52)
                                                        .offset(x: x)
                                                        .onTapGesture {
                                                            selectedClipId = isSelected ? nil : clip.id
                                                        }
                                                }
                                            }
                                            .frame(width: timelineWidth, height: 64)
                                        }
                                    }

                                    // Playhead vertical line
                                    let playheadX = CGFloat(Double(activePosMs) * zoomScale)
                                    Rectangle()
                                        .fill(palette.record)
                                        .frame(width: 2, height: CGFloat(30 + tracks.count * 64))
                                        .offset(x: playheadX)
                                        .allowsHitTesting(false)
                                }
                            }
                        }
                    }
                    .onChange(of: landscape) { newVal in
                        isLandscapeLayout = newVal
                        // Restore saved bar scroll position after rotation
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) {
                            proxy.scrollTo("bar-\(savedScrollBar)", anchor: .leading)
                        }
                    }
                    .onAppear {
                        isLandscapeLayout = landscape
                    }
                }

                // Selected Clip Editing Bar
                if let clip = selectedClip {
                    clipInspectorBar(clip: clip, allClips: clips, durations: durations, bpm: bpm)
                }
            }
        }
    }

    private func clipInspectorBar(clip: SongClip, allClips: [SongClip], durations: [String: Int64], bpm: Int) -> some View {
        let dur = durations[clip.takeId] ?? 4000
        let stepMs: Int64 = snapMode == .bar ? Int64(round(SongLogic.barMs(bpm))) : (snapMode == .free ? 100 : Int64(round(SongLogic.beatMs(bpm))))
        let fusePartner = SongLogic.findFusePartner(clip: clip, allClips: allClips, durations: durations)
        let canSplit = SongLogic.split(clip: clip, atMs: playheadMs, takeDurationMs: dur, newId: "probe") != nil

        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Button {
                    var u = clip
                    u.startMs = max(0, clip.startMs - stepMs)
                    state.repository.upsertClip(u)
                } label: { Label("◀", systemImage: "arrow.left") }

                Button {
                    var u = clip
                    u.startMs = clip.startMs + stepMs
                    state.repository.upsertClip(u)
                } label: { Label("▶", systemImage: "arrow.right") }

                Button("Snap End") {
                    if let target = SongLogic.findTargetSegmentEnd(clip: clip, allClips: allClips, durations: durations) {
                        var u = clip
                        u.startMs = target
                        state.repository.upsertClip(u)
                    }
                }

                Button("Trim L+") {
                    let trimmed = SongLogic.trimStart(clip: clip, newSrcStartMs: clip.srcStartMs + 250, takeDurationMs: dur)
                    state.repository.upsertClip(trimmed)
                }

                Button("Trim R-") {
                    let curEnd = SongLogic.srcEnd(clip: clip, takeDurationMs: dur)
                    let trimmed = SongLogic.trimEnd(clip: clip, newSrcEndMs: curEnd - 250, takeDurationMs: dur)
                    state.repository.upsertClip(trimmed)
                }

                Button("Split") {
                    if let (first, second) = SongLogic.split(clip: clip, atMs: playheadMs, takeDurationMs: dur, newId: UUID().uuidString) {
                        state.repository.upsertClips([first, second])
                        selectedClipId = second.id
                        showBanner("Split clip at \(SongLogic.formatBarBeat(ms: playheadMs, bpm: bpm))")
                    }
                }
                .disabled(!canSplit)

                if let partner = fusePartner {
                    Button("Fuse") {
                        let (merged, deleteId) = SongLogic.fuse(clip, partner, takeDurationMs: dur)
                        state.repository.upsertClip(merged)
                        state.repository.deleteClip(id: deleteId)
                        selectedClipId = merged.id
                        showBanner("Fused adjacent segments")
                    }
                }

                Button("Duplicate") {
                    var dup = clip
                    dup.id = UUID().uuidString
                    dup.startMs = SongLogic.endMs(clip: clip, takeDurationMs: dur)
                    state.repository.upsertClip(dup)
                    selectedClipId = dup.id
                }

                Button(role: .destructive) {
                    state.repository.deleteClip(id: clip.id)
                    selectedClipId = nil
                } label: {
                    Image(systemName: "trash")
                }
            }
            .font(.caption.weight(.semibold))
            .buttonStyle(.bordered)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
        }
        .background(palette.surfaceContainer)
    }

    // MARK: - Song Builder Sheets & Actions
    private func addClipSheet(idea: Idea, track: SongTrack) -> some View {
        let takes = state.repository.takes.filter { $0.ideaId == idea.id }
        return NavigationStack {
            List {
                if takes.isEmpty {
                    Text("No takes in this session yet. Record or add a loop first.")
                        .foregroundColor(palette.onSurfaceVariant)
                } else {
                    ForEach(takes) { take in
                        Button {
                            let clip = SongClip(
                                ideaId: idea.id,
                                trackId: track.id,
                                takeId: take.id,
                                startMs: playheadMs
                            )
                            state.repository.upsertClip(clip)
                            selectedClipId = clip.id
                            addingClipToTrack = nil
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(take.label).font(.headline).foregroundColor(palette.onSurface)
                                    Text(formatClock(take.durationMs)).font(.caption).foregroundColor(palette.onSurfaceVariant)
                                }
                                Spacer()
                                Image(systemName: "plus.circle.fill").foregroundColor(palette.primary)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Add clip to \(track.name)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Cancel") { addingClipToTrack = nil }
                }
            }
        }
    }

    private func addTrackSheet(idea: Idea) -> some View {
        let existing = state.repository.songTracks.filter { $0.ideaId == idea.id }
        return NavigationStack {
            List {
                ForEach(Array(InstrumentColors.layerNames.enumerated()), id: \.offset) { idx, name in
                    Button {
                        let track = SongTrack(
                            ideaId: idea.id,
                            name: name,
                            colorIndex: idx,
                            sortOrder: existing.count
                        )
                        state.repository.upsertTrack(track)
                        showAddTrackSheet = false
                    } label: {
                        HStack(spacing: 12) {
                            SwiftUI.Circle()
                                .fill(InstrumentColors.layerColor(idx))
                                .frame(width: 14, height: 14)
                            Text(name).foregroundColor(palette.onSurface)
                        }
                    }
                }
            }
            .navigationTitle("Add Track Lane")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Cancel") { showAddTrackSheet = false }
                }
            }
        }
    }

    private func trackSettingsSheet(track: SongTrack) -> some View {
        NavigationStack {
            Form {
                Section("Track") {
                    TextField("Name", text: Binding(
                        get: { state.repository.songTracks.first(where: { $0.id == track.id })?.name ?? track.name },
                        set: { var u = track; u.name = $0; state.repository.upsertTrack(u) }
                    ))
                    VStack(alignment: .leading) {
                        let curVol = state.repository.songTracks.first(where: { $0.id == track.id })?.volume ?? track.volume
                        Text("Volume: \(Int(curVol * 100))%")
                        Slider(value: Binding(
                            get: { curVol },
                            set: { var u = track; u.volume = $0; state.repository.upsertTrack(u) }
                        ), in: 0...1.5)
                    }
                }
                Section {
                    Button("Delete Track & Clips", role: .destructive) {
                        state.repository.deleteTrack(id: track.id)
                        editingTrack = nil
                    }
                }
            }
            .navigationTitle("Track Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Done") { editingTrack = nil }
                }
            }
        }
    }

    private func ensureDefaultTracksIfNeeded() {
        guard let idea = idea else { return }
        let existing = state.repository.songTracks.filter { $0.ideaId == idea.id }
        if existing.isEmpty {
            let defaults = [("Vocals", 0), ("Guitar", 1), ("Drums", 4)]
            for (idx, item) in defaults.enumerated() {
                state.repository.upsertTrack(SongTrack(ideaId: idea.id, name: item.0, colorIndex: item.1, sortOrder: idx))
            }
        }
    }

    private func performInsertSilence(idea: Idea, durationMs: Int64) {
        let existing = state.repository.songClips.filter { $0.ideaId == idea.id }
        let takes = state.repository.takes.filter { $0.ideaId == idea.id }
        let durations = Dictionary(uniqueKeysWithValues: takes.map { ($0.id, $0.durationMs) })
        let updated = SongLogic.insertSilence(
            clips: existing,
            atMs: playheadMs,
            durationMs: durationMs,
            durations: durations,
            newId: { UUID().uuidString }
        )
        guard !updated.isEmpty else {
            showBanner("No clips after playhead to shift.")
            return
        }
        undoClipsSnapshot = existing
        state.repository.upsertClips(updated)
        let secText = String(format: "%.2g s", Double(durationMs) / 1000.0)
        showBanner("Inserted \(secText) silent break", keepUndo: true)
    }

    // MARK: - Mixdown Rendering
    private func renderAndPlayMix(idea: Idea) {
        let mixTakes = state.repository.takes.filter { $0.ideaId == idea.id && $0.inMix }
        guard !mixTakes.isEmpty else { return }
        isRenderingMix = true
        let sources = mixTakes.map { t in
            MixSource(
                url: state.repository.audioFileURL(fileName: t.fileName),
                volume: t.volume, pan: t.pan, offsetMs: t.offsetMs,
                bassDb: t.bass, trebleDb: t.treble, reverbPercent: t.reverb
            )
        }
        let outURL = FileManager.default.temporaryDirectory.appendingPathComponent("mix_\(idea.id).wav")
        let tone = MixTone(masterPercent: idea.mixMaster, bassDb: idea.mixBass, trebleDb: idea.mixTreble)
        let reverb = idea.reverb
        let rate = speeds[speedIndex]
        Task.detached(priority: .userInitiated) {
            let ok = Mixdown.render(sources: sources, outURL: outURL, reverbPercent: reverb, tone: tone)
            await MainActor.run {
                self.isRenderingMix = false
                if ok {
                    self.player.rate = rate
                    self.player.load(id: "mix-\(idea.id)", url: outURL)
                    self.player.play()
                } else {
                    self.showBanner("Nothing playable in the mix.")
                }
            }
        }
    }

    private func saveMixAsTake(idea: Idea) {
        let mixTakes = state.repository.takes.filter { $0.ideaId == idea.id && $0.inMix }
        guard !mixTakes.isEmpty else { return }
        isRenderingMix = true
        let sources = mixTakes.map { t in
            MixSource(
                url: state.repository.audioFileURL(fileName: t.fileName),
                volume: t.volume, pan: t.pan, offsetMs: t.offsetMs,
                bassDb: t.bass, trebleDb: t.treble, reverbPercent: t.reverb
            )
        }
        let fileName = "mixdown_\(UUID().uuidString).wav"
        let outURL = state.repository.audioFileURL(fileName: fileName)
        let tone = MixTone(masterPercent: idea.mixMaster, bassDb: idea.mixBass, trebleDb: idea.mixTreble)
        let reverb = idea.reverb
        Task.detached(priority: .userInitiated) {
            let ok = Mixdown.render(sources: sources, outURL: outURL, reverbPercent: reverb, tone: tone)
            let info = ok ? Wav.info(url: outURL) : nil
            let peaks = ok ? Wav.peaks(url: outURL, buckets: 128) : []
            let sizeBytes = (try? FileManager.default.attributesOfItem(atPath: outURL.path)[.size] as? NSNumber)?.int64Value ?? 0
            await MainActor.run {
                self.isRenderingMix = false
                guard ok else { self.showBanner("Couldn't render mixdown."); return }
                let take = Take(
                    ideaId: idea.id,
                    fileName: fileName,
                    label: "Mixdown",
                    durationMs: info?.durationMs ?? 0,
                    sizeBytes: sizeBytes,
                    sampleRate: Mixdown.rate,
                    channels: 2,
                    peaks: StudioRepository.encodePeaks(peaks),
                    inMix: false
                )
                self.state.repository.addTake(take)
                self.showBanner("Saved Mixdown take")
            }
        }
    }

    private func buildSongSources(tracks: [SongTrack], clips: [SongClip], takeById: [String: Take]) -> [MixSource] {
        let trackById = Dictionary(uniqueKeysWithValues: tracks.map { ($0.id, $0) })
        return clips.compactMap { clip in
            guard let track = trackById[clip.trackId], !track.muted,
                  let take = takeById[clip.takeId] else { return nil }
            return MixSource(
                url: state.repository.audioFileURL(fileName: take.fileName),
                volume: clip.volume * track.volume * take.volume,
                pan: take.pan,
                offsetMs: Int(clip.startMs),
                bassDb: take.bass,
                trebleDb: take.treble,
                reverbPercent: take.reverb,
                srcStartMs: clip.srcStartMs,
                srcEndMs: clip.srcEndMs,
                edgeFadeMs: 8
            )
        }
    }

    private func renderAndPlaySong(idea: Idea, tracks: [SongTrack], clips: [SongClip], takeById: [String: Take]) {
        let sources = buildSongSources(tracks: tracks, clips: clips, takeById: takeById)
        guard !sources.isEmpty else { showBanner("No unmuted clips to play."); return }
        isRenderingMix = true
        let outURL = FileManager.default.temporaryDirectory.appendingPathComponent("song_\(idea.id).wav")
        let tone = MixTone(masterPercent: idea.mixMaster, bassDb: idea.mixBass, trebleDb: idea.mixTreble)
        let reverb = idea.reverb
        let startAt = playheadMs
        Task.detached(priority: .userInitiated) {
            let ok = Mixdown.render(sources: sources, outURL: outURL, reverbPercent: reverb, tone: tone)
            await MainActor.run {
                self.isRenderingMix = false
                if ok {
                    self.player.load(id: "song-\(idea.id)", url: outURL)
                    self.player.seek(ms: startAt)
                    self.player.play()
                } else {
                    self.showBanner("Couldn't render song arrangement.")
                }
            }
        }
    }

    private func saveSongArrangementAsTake(idea: Idea, tracks: [SongTrack], clips: [SongClip], takeById: [String: Take]) {
        let sources = buildSongSources(tracks: tracks, clips: clips, takeById: takeById)
        guard !sources.isEmpty else { return }
        isRenderingMix = true
        let fileName = "song_\(UUID().uuidString).wav"
        let outURL = state.repository.audioFileURL(fileName: fileName)
        let tone = MixTone(masterPercent: idea.mixMaster, bassDb: idea.mixBass, trebleDb: idea.mixTreble)
        let reverb = idea.reverb
        Task.detached(priority: .userInitiated) {
            let ok = Mixdown.render(sources: sources, outURL: outURL, reverbPercent: reverb, tone: tone)
            let info = ok ? Wav.info(url: outURL) : nil
            let peaks = ok ? Wav.peaks(url: outURL, buckets: 128) : []
            let sizeBytes = (try? FileManager.default.attributesOfItem(atPath: outURL.path)[.size] as? NSNumber)?.int64Value ?? 0
            await MainActor.run {
                self.isRenderingMix = false
                guard ok else { self.showBanner("Couldn't save arrangement."); return }
                let take = Take(
                    ideaId: idea.id,
                    fileName: fileName,
                    label: "Song Arrangement",
                    durationMs: info?.durationMs ?? 0,
                    sizeBytes: sizeBytes,
                    sampleRate: Mixdown.rate,
                    channels: 2,
                    peaks: StudioRepository.encodePeaks(peaks),
                    inMix: false
                )
                self.state.repository.addTake(take)
                self.showBanner("Saved Song Arrangement as take")
            }
        }
    }

    private func showBanner(_ text: String, keepUndo: Bool = false) {
        if !keepUndo { undoClipsSnapshot = nil }
        withAnimation { bannerMessage = text }
        Task {
            try? await Task.sleep(nanoseconds: keepUndo ? 5_000_000_000 : 2_400_000_000)
            await MainActor.run {
                if bannerMessage == text {
                    withAnimation {
                        bannerMessage = nil
                        undoClipsSnapshot = nil
                    }
                }
            }
        }
    }
}

/// Insert Silent Break sheet supporting fractional seconds and bar/beat presets.
private struct InsertSilenceSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.studioPalette) private var palette
    let atMs: Int64
    let bpm: Int
    let onInsert: (Int64) -> Void

    @State private var secondsText: String = "2.0"

    private var parsedDurationMs: Int64? {
        guard let sec = Double(secondsText.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: ",", with: ".")),
              sec > 0.0 else { return nil }
        return Int64(round(sec * 1000.0))
    }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                Text("Insert silent break at \(SongLogic.formatBarBeat(ms: atMs, bpm: bpm)) (\(formatClock(atMs)))")
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(palette.onSurface)

                Text("Clips starting at or after this point shift forward; clips crossing it are split cleanly.")
                    .font(.caption)
                    .foregroundColor(palette.onSurfaceVariant)

                HStack {
                    Text("Seconds:")
                        .font(.subheadline)
                    TextField("e.g. 1.5", text: $secondsText)
                        .keyboardType(.decimalPad)
                        .textFieldStyle(.roundedBorder)
                }

                // Quick bar presets
                FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                    let barSec = SongLogic.barMs(bpm) / 1000.0
                    let beatSec = SongLogic.beatMs(bpm) / 1000.0
                    StudioChip("1 beat (\(String(format: "%.2fs", beatSec)))") {
                        secondsText = String(format: "%.2f", beatSec)
                    }
                    StudioChip("1 bar (\(String(format: "%.2fs", barSec)))") {
                        secondsText = String(format: "%.2f", barSec)
                    }
                    StudioChip("2 bars (\(String(format: "%.2fs", barSec * 2)))") {
                        secondsText = String(format: "%.2f", barSec * 2)
                    }
                    StudioChip("4 bars (\(String(format: "%.2fs", barSec * 4)))") {
                        secondsText = String(format: "%.2f", barSec * 4)
                    }
                }

                Spacer()
            }
            .padding(20)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("Insert Silent Break")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Insert") {
                        if let ms = parsedDurationMs {
                            onInsert(ms)
                            dismiss()
                        }
                    }
                    .bold()
                    .disabled(parsedDurationMs == nil)
                }
            }
        }
    }
}
