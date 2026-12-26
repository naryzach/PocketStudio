import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Puts the takes of a session on a timeline, in lanes, to make a song of them.
struct SongBuilderView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var player = TakePlayer.shared
    let idea: Idea

    @State private var snapMode: Snap = .bar
    @State private var playheadMs: Int64 = 0
    /// Points for each millisecond.
    @State private var zoom = 0.055
    @State private var showsBars = true
    @State private var selectedClipId: String? = nil
    @State private var sheet: Sheet? = nil
    @State private var rendering: Task<Void, Never>? = nil
    @State private var isSaving = false
    @State private var renderedSong = ""
    @State private var undo: [[SongClip]] = []
    @State private var message: String? = nil

    private enum Sheet: Identifiable {
        case addClip(SongTrack), track(SongTrack), addTrack, silence

        var id: String {
            switch self {
            case .addClip(let track): return "clip \(track.id)"
            case .track(let track): return "track \(track.id)"
            case .addTrack: return "add"
            case .silence: return "silence"
            }
        }
    }

    private static let laneHeight: CGFloat = 68
    private static let rulerHeight: CGFloat = 32
    private static let headerWidth: CGFloat = 118

    private var bpm: Int { idea.bpm > 0 ? idea.bpm : state.settings.bpm }
    private var tracks: [SongTrack] { state.repository.songTracks.filter { $0.ideaId == idea.id }.sorted { $0.sortOrder < $1.sortOrder } }
    private var clips: [SongClip] { state.repository.songClips.filter { $0.ideaId == idea.id } }
    private var takes: [Take] { state.repository.takes.filter { $0.ideaId == idea.id } }

    private var isLoaded: Bool { player.currentId == "song" }
    private var isPlaying: Bool { isLoaded && player.isPlaying }

    var body: some View {
        let clips = clips
        let takes = Dictionary(takes.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let durations = takes.mapValues(\.durationMs)
        let length = SongLogic.lengthMs(clips: clips, durations: durations)

        VStack(spacing: 0) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 10) {
                    transport(clips, takes, length)
                    Spacer(minLength: 0)
                    tools(clips, takes)
                }
                VStack(spacing: 6) {
                    HStack(spacing: 10) {
                        transport(clips, takes, length)
                        Spacer(minLength: 0)
                    }
                    HStack(spacing: 10) {
                        tools(clips, takes)
                        Spacer(minLength: 0)
                    }
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(palette.surfaceContainerLow)

            timeline(clips, takes, durations, length)

            if clips.isEmpty {
                Text("Tap \(Image(systemName: "plus.circle")) on a lane to put a take there. It starts at the red line.")
                    .font(.subheadline)
                    .foregroundColor(palette.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                    .padding()
            }

            if let clip = clips.first(where: { $0.id == selectedClipId }) {
                inspector(clip, clips, durations)
            }
        }
        .sheet(item: $sheet) { sheet in
            Group {
                switch sheet {
                case .addClip(let track): addClipSheet(track)
                case .track(let track): TrackSheet(trackId: track.id)
                case .addTrack: addTrackSheet
                case .silence: InsertSilenceSheet(atMs: playheadMs, bpm: bpm, onInsert: insertSilence)
                }
            }
            .environmentObject(state)
            .environment(\.studioPalette, palette)
        }
        .alert("Song builder", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } }), presenting: message) { _ in
            Button("OK", role: .cancel) {}
        } message: { Text($0) }
        .onAppear(perform: addFirstTracks)
        .onDisappear {
            // The song must not start on another screen once it is mixed.
            rendering?.cancel()
            rendering = nil
        }
        .onChange(of: player.isPlaying) { playing in
            // After a pause it goes on from there, and the line stays where it stopped.
            if !playing, isLoaded, player.positionMs > 0 { playheadMs = player.positionMs }
        }
    }

    // MARK: - Changing the song

    /// Every change to the clips goes through here, so that all of them can be taken back.
    private func change(_ edit: (StudioRepository) -> Void) {
        let before = clips
        edit(state.repository)
        guard clips != before else { return }
        undo.append(before)
        if undo.count > 40 { undo.removeFirst() }
    }

    private func takeBack() {
        guard let last = undo.popLast() else { return }
        // A take or lane that was deleted since then can't come back with its clips.
        let tracks = Set(tracks.map(\.id)), takes = Set(takes.map(\.id))
        state.repository.replaceClips(for: idea.id, with: last.filter { tracks.contains($0.trackId) && takes.contains($0.takeId) })
        if !clips.contains(where: { $0.id == selectedClipId }) { selectedClipId = nil }
    }

    private func addFirstTracks() {
        guard tracks.isEmpty else { return }
        for (order, color) in [0, 1, 4].enumerated() {
            state.repository.upsertTrack(SongTrack(ideaId: idea.id, name: InstrumentColors.layerNames[color], colorIndex: color, sortOrder: order))
        }
    }

    private func insertSilence(_ duration: Int64) {
        let durations = Dictionary(takes.map { ($0.id, $0.durationMs) }, uniquingKeysWith: { first, _ in first })
        let moved = SongLogic.insertSilence(clips: clips, atMs: playheadMs, durationMs: duration, durations: durations, newId: { UUID().uuidString })
        guard !moved.isEmpty else {
            message = "There is nothing after the red line that could be moved."
            return
        }
        change { $0.upsertClips(moved) }
    }

    // MARK: - Transport

    @ViewBuilder
    private func transport(_ clips: [SongClip], _ takes: [String: Take], _ length: Int64) -> some View {
        let position = isPlaying ? player.positionMs : playheadMs
        icon("backward.end.fill", "Back to the start") { go(to: 0) }

        Button {
            isPlaying ? player.pause() : play(clips, takes)
        } label: {
            Group {
                if rendering != nil || isSaving {
                    ProgressView().tint(palette.onPrimary)
                } else {
                    Image(systemName: isPlaying ? "pause.fill" : "play.fill").foregroundColor(palette.onPrimary)
                }
            }
            .frame(width: 42, height: 42)
            .background(palette.primary)
            .clipShape(SwiftUI.Circle())
        }
        .buttonStyle(.plain)
        .disabled(clips.isEmpty || rendering != nil || isSaving)
        .opacity(clips.isEmpty ? 0.5 : 1)
        .accessibilityLabel(isPlaying ? "Pause the song" : "Play the song")

        Button {
            showsBars.toggle()
        } label: {
            HStack(spacing: 5) {
                Image(systemName: showsBars ? "music.note" : "clock")
                    .font(.caption2)
                    .foregroundColor(palette.primary)
                Text(showsBars
                    ? "\(SongLogic.formatBarBeat(ms: position, bpm: bpm)) / \(SongLogic.formatTotalBars(ms: length, bpm: bpm))"
                    : "\(formatClock(position)) / \(formatClock(length))")
                    .font(.subheadline.monospacedDigit().weight(.semibold))
                    .foregroundColor(palette.onSurface)
            }
            .lineLimit(1)
            .fixedSize()
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .background(palette.surfaceVariant)
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityHint(showsBars ? "Shows minutes and seconds" : "Shows bars and beats")
    }

    @ViewBuilder
    private func tools(_ clips: [SongClip], _ takes: [String: Take]) -> some View {
        Menu {
            Picker("Snap to", selection: $snapMode) {
                ForEach(Snap.allCases, id: \.self) { Text($0.label).tag($0) }
            }
        } label: {
            HStack(spacing: 4) {
                Text(snapMode.label)
                Image(systemName: "chevron.down").font(.caption2)
            }
            .font(.subheadline.weight(.semibold))
            .lineLimit(1)
            .fixedSize()
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
            .background(palette.surfaceContainerHigh)
            .foregroundColor(palette.onSurface)
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .accessibilityLabel("Snap to \(snapMode.label)")

        icon("minus.magnifyingglass", "Zoom out") { zoom = max(0.015, zoom * 0.78) }
        icon("plus.magnifyingglass", "Zoom in") { zoom = min(0.25, zoom * 1.28) }
        icon("arrow.uturn.backward", "Undo", takeBack)
            .disabled(undo.isEmpty)
            .opacity(undo.isEmpty ? 0.4 : 1)

        Menu {
            Button { sheet = .addTrack } label: { Label("Add a lane", systemImage: "plus.rectangle.on.rectangle") }
            Button { sheet = .silence } label: { Label("Insert a silent break…", systemImage: "space") }
                .disabled(clips.isEmpty)
            Divider()
            Button { save(clips, takes) } label: { Label("Save the song as a take", systemImage: "square.and.arrow.down") }
                .disabled(clips.isEmpty || isSaving)
        } label: {
            Image(systemName: "ellipsis.circle")
                .font(.title3)
                .foregroundColor(palette.primary)
                .frame(width: 38, height: 40)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("Song options")
    }

    private func icon(_ image: String, _ name: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: image)
                .font(.subheadline.weight(.medium))
                .foregroundColor(palette.onSurface)
                .frame(width: 38, height: 40)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
    }

    private func go(to ms: Int64) {
        playheadMs = ms
        if isLoaded { player.seek(ms: ms) }
    }

    // MARK: - Timeline

    private func timeline(_ clips: [SongClip], _ takes: [String: Take], _ durations: [String: Int64], _ length: Int64) -> some View {
        let tracks = tracks
        let barMs = SongLogic.barMs(bpm)
        let bars = max(8, Int(ceil(Double(max(32_000, length + 16_000)) / barMs)))
        let barWidth = CGFloat(barMs * zoom)
        let width = CGFloat(bars) * barWidth
        let position = isPlaying ? player.positionMs : playheadMs
        let playingBar = isPlaying ? Int(Double(position) / barMs) : nil

        func tapped(_ x: CGFloat) {
            let ends = SongLogic.segmentEndPoints(clips: clips, durations: durations)
            go(to: SongLogic.snap(ms: Int64(Double(max(0, x)) / zoom), bpm: bpm, mode: snapMode, snapPoints: ends))
            selectedClipId = nil
        }

        return ScrollView(.vertical) {
            HStack(alignment: .top, spacing: 0) {
                VStack(spacing: 0) {
                    HStack {
                        Text("Lanes")
                            .font(.caption.weight(.bold))
                            .foregroundColor(palette.onSurfaceVariant)
                        Spacer()
                        Button { sheet = .addTrack } label: {
                            Image(systemName: "plus")
                                .font(.caption.weight(.bold))
                                .foregroundColor(palette.primary)
                                .frame(width: 36, height: Self.rulerHeight)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Add a lane")
                    }
                    .padding(.leading, 8)
                    .frame(width: Self.headerWidth, height: Self.rulerHeight)
                    .background(palette.surfaceContainer)
                    ForEach(tracks) { header($0) }
                }

                ScrollViewReader { pages in
                    ScrollView(.horizontal) {
                        ZStack(alignment: .topLeading) {
                            VStack(alignment: .leading, spacing: 0) {
                                ruler(bars, barWidth)
                                    .contentShape(Rectangle())
                                    .onTapGesture(coordinateSpace: .local) { tapped($0.x) }
                                ForEach(tracks) { track in
                                    lane(track, clips.filter { $0.trackId == track.id }, takes, width, onTap: tapped)
                                }
                            }
                            Rectangle()
                                .fill(palette.record)
                                .frame(width: 2, height: Self.rulerHeight + CGFloat(tracks.count) * Self.laneHeight)
                                .offset(x: CGFloat(Double(position) * zoom))
                                .allowsHitTesting(false)
                                .accessibilityHidden(true)
                        }
                        .frame(width: width, alignment: .leading)
                    }
                    .onChange(of: playingBar) { bar in
                        // Stays with the music.
                        if let bar { withAnimation { pages.scrollTo(bar, anchor: .center) } }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func ruler(_ bars: Int, _ barWidth: CGFloat) -> some View {
        // Zoomed out, not every number has room.
        let every = max(1, Int(ceil(26 / barWidth)))
        return HStack(spacing: 0) {
            ForEach(0..<bars, id: \.self) { bar in
                Text(bar % every == 0 ? "\(bar + 1)" : "")
                    .font(.system(size: 11, weight: .bold).monospacedDigit())
                    .foregroundColor(palette.onSurfaceVariant)
                    .fixedSize()
                    .padding(.leading, 4)
                    .frame(width: barWidth, height: Self.rulerHeight, alignment: .leading)
                    .overlay(alignment: .leading) { Rectangle().fill(palette.outlineVariant).frame(width: 1) }
                    .id(bar)
            }
        }
        .background(palette.surfaceContainer)
        .accessibilityElement()
        .accessibilityLabel("Timeline")
        .accessibilityValue("Bar \(SongLogic.formatBarBeat(ms: playheadMs, bpm: bpm))")
        .accessibilityAdjustableAction { direction in
            let bar = Int64(SongLogic.barMs(bpm).rounded())
            switch direction {
            case .increment: go(to: playheadMs + bar)
            case .decrement: go(to: max(0, playheadMs - bar))
            @unknown default: break
            }
        }
    }

    private func header(_ track: SongTrack) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 5) {
                RoundedRectangle(cornerRadius: 2)
                    .fill(InstrumentColors.layerColor(track.colorIndex))
                    .frame(width: 4, height: 18)
                Text(track.name)
                    .font(.caption.weight(.semibold))
                    .foregroundColor(track.muted ? palette.onSurfaceVariant : palette.onSurface)
                    .lineLimit(1)
            }
            .padding(.top, 6)
            HStack(spacing: 0) {
                small(track.muted ? "speaker.slash.fill" : "speaker.wave.2.fill", track.muted ? "Unmute \(track.name)" : "Mute \(track.name)", track.muted ? palette.error : palette.primary) {
                    state.repository.updateTrack(id: track.id) { $0.muted.toggle() }
                }
                small("plus.circle", "Add a clip to \(track.name)", palette.primary) { sheet = .addClip(track) }
                small("slider.horizontal.3", "Settings of \(track.name)", palette.onSurfaceVariant) { sheet = .track(track) }
            }
        }
        .padding(.horizontal, 6)
        .frame(width: Self.headerWidth, height: Self.laneHeight, alignment: .topLeading)
        .background(palette.surfaceContainerLow)
        .overlay(alignment: .bottom) { Rectangle().fill(palette.outlineVariant.opacity(0.5)).frame(height: 0.5) }
    }

    private func small(_ image: String, _ name: String, _ color: Color, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: image)
                .font(.system(size: 14))
                .foregroundColor(color)
                .frame(width: 35, height: 38)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
    }

    private func lane(_ track: SongTrack, _ clips: [SongClip], _ takes: [String: Take], _ width: CGFloat, onTap: @escaping (CGFloat) -> Void) -> some View {
        ZStack(alignment: .leading) {
            Rectangle()
                .fill(track.muted ? palette.surfaceVariant.opacity(0.45) : palette.background)
                .overlay(alignment: .bottom) { Rectangle().fill(palette.outlineVariant.opacity(0.5)).frame(height: 0.5) }
                .contentShape(Rectangle())
                .onTapGesture(coordinateSpace: .local) { onTap($0.x) }
                .accessibilityHidden(true)
            ForEach(clips) { clip in
                let take = takes[clip.takeId]
                let played = SongLogic.playedMs(clip: clip, takeDurationMs: take?.durationMs ?? 0)
                let isSelected = selectedClipId == clip.id
                Button {
                    selectedClipId = isSelected ? nil : clip.id
                } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(take?.label ?? "Missing take").font(.caption.weight(.bold))
                        Text(formatClock(played)).font(.caption2.monospacedDigit())
                    }
                    .lineLimit(1)
                    .foregroundColor(.white)
                    .padding(.horizontal, 6)
                    .frame(width: max(28, CGFloat(Double(played) * zoom)), height: 54, alignment: .leading)
                    .background(InstrumentColors.layerColor(track.colorIndex).opacity(track.muted ? 0.4 : 0.92))
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .stroke(isSelected ? palette.onSurface : Color.white.opacity(0.25), lineWidth: isSelected ? 2 : 1)
                    )
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(take?.label ?? "Missing take") on \(track.name), at bar \(SongLogic.formatBarBeat(ms: clip.startMs, bpm: bpm))")
                .accessibilityAddTraits(isSelected ? .isSelected : [])
                .offset(x: CGFloat(Double(clip.startMs) * zoom))
            }
        }
        .frame(width: width, height: Self.laneHeight)
    }

    // MARK: - The selected clip

    private func inspector(_ clip: SongClip, _ clips: [SongClip], _ durations: [String: Int64]) -> some View {
        let duration = durations[clip.takeId] ?? 0
        let step: Int64 = snapMode == .bar ? Int64(SongLogic.barMs(bpm).rounded()) : snapMode == .free ? 100 : Int64(SongLogic.beatMs(bpm).rounded())
        let end = SongLogic.srcEnd(clip: clip, takeDurationMs: duration)
        let partner = SongLogic.findFusePartner(clip: clip, allClips: clips, durations: durations)
        let parts = SongLogic.split(clip: clip, atMs: playheadMs, takeDurationMs: duration, newId: "new")

        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 14) {
                pair("Move", ("arrow.left", "Move the clip left", { edit(clip) { $0.startMs = max(0, $0.startMs - step) } }),
                     ("arrow.right", "Move the clip right", { edit(clip) { $0.startMs += step } }))
                pair("Start", ("minus", "Start the clip earlier", { trimStart(clip, by: -250, duration) }),
                     ("plus", "Start the clip later", { trimStart(clip, by: 250, duration) }))
                pair("End", ("minus", "End the clip earlier", { trimEnd(clip, to: end - 250, duration) }),
                     ("plus", "End the clip later", { trimEnd(clip, to: end + 250, duration) }))

                Button("Join the one before") {
                    if let target = SongLogic.findTargetSegmentEnd(clip: clip, allClips: clips, durations: durations) { edit(clip) { $0.startMs = target } }
                }
                .disabled(clips.count < 2)

                Button("Split at the line") {
                    guard var (first, second) = parts else { return }
                    first.id = clip.id
                    second.id = UUID().uuidString
                    change { $0.upsertClips([first, second]) }
                    selectedClipId = second.id
                }
                .disabled(parts == nil)

                if let partner {
                    Button("Fuse") {
                        let (merged, gone) = SongLogic.fuse(clip, partner, takeDurationMs: duration)
                        change {
                            $0.upsertClip(merged)
                            $0.deleteClip(id: gone)
                        }
                        selectedClipId = merged.id
                    }
                }

                Button("Duplicate") {
                    var copy = clip
                    copy.id = UUID().uuidString
                    copy.startMs = SongLogic.endMs(clip: clip, takeDurationMs: duration)
                    change { $0.upsertClip(copy) }
                    selectedClipId = copy.id
                }

                Button(role: .destructive) {
                    change { $0.deleteClip(id: clip.id) }
                    selectedClipId = nil
                } label: { Label("Remove", systemImage: "trash") }
            }
            .font(.subheadline.weight(.semibold))
            .buttonStyle(.bordered)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
        }
        .background(palette.surfaceContainer.ignoresSafeArea(edges: .bottom))
    }

    private typealias Action = (image: String, name: String, run: () -> Void)

    private func pair(_ title: String, _ first: Action, _ second: Action) -> some View {
        HStack(spacing: 6) {
            Text(title)
                .font(.caption.weight(.semibold))
                .foregroundColor(palette.onSurfaceVariant)
                .accessibilityHidden(true)
            Button(action: first.run) { Image(systemName: first.image).frame(width: 18, height: 20) }.accessibilityLabel(first.name)
            Button(action: second.run) { Image(systemName: second.image).frame(width: 18, height: 20) }.accessibilityLabel(second.name)
        }
    }

    private func edit(_ clip: SongClip, _ edit: @escaping (inout SongClip) -> Void) {
        change { $0.updateClip(id: clip.id, edit) }
    }

    private func trimStart(_ clip: SongClip, by ms: Int64, _ duration: Int64) {
        // Earlier only as far as the take and the song have room.
        let by = max(ms, -clip.srcStartMs, -clip.startMs)
        change { $0.upsertClip(SongLogic.trimStart(clip: clip, newSrcStartMs: clip.srcStartMs + by, takeDurationMs: duration)) }
    }

    private func trimEnd(_ clip: SongClip, to end: Int64, _ duration: Int64) {
        change { $0.upsertClip(SongLogic.trimEnd(clip: clip, newSrcEndMs: end, takeDurationMs: duration)) }
    }

    // MARK: - Sheets

    private func addClipSheet(_ track: SongTrack) -> some View {
        NavigationStack {
            List {
                if takes.isEmpty {
                    Text("No takes in this session yet. Record something or add a loop first.")
                        .foregroundColor(palette.onSurfaceVariant)
                }
                ForEach(takes) { take in
                    Button {
                        let clip = SongClip(ideaId: idea.id, trackId: track.id, takeId: take.id, startMs: playheadMs)
                        change { $0.upsertClip(clip) }
                        selectedClipId = clip.id
                        sheet = nil
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(take.label.isEmpty ? "Take" : take.label).font(.headline).foregroundColor(palette.onSurface)
                                Text(formatClock(take.durationMs)).font(.caption).foregroundColor(palette.onSurfaceVariant)
                            }
                            Spacer()
                            Image(systemName: "plus.circle.fill").foregroundColor(palette.primary).accessibilityHidden(true)
                        }
                    }
                }
            }
            .navigationTitle("Add to \(track.name)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { sheet = nil } } }
        }
    }

    private var addTrackSheet: some View {
        NavigationStack {
            List(InstrumentColors.layerNames.indices, id: \.self) { i in
                Button {
                    let last = tracks.map(\.sortOrder).max() ?? -1
                    state.repository.upsertTrack(SongTrack(ideaId: idea.id, name: InstrumentColors.layerNames[i], colorIndex: i, sortOrder: last + 1))
                    sheet = nil
                } label: {
                    HStack(spacing: 12) {
                        SwiftUI.Circle().fill(InstrumentColors.layerColor(i)).frame(width: 14, height: 14)
                        Text(InstrumentColors.layerNames[i]).foregroundColor(palette.onSurface)
                    }
                }
            }
            .navigationTitle("Add a lane")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { sheet = nil } } }
        }
        .presentationDetents([.medium, .large])
    }

    // MARK: - Making the song

    private func sources(_ clips: [SongClip], _ takes: [String: Take]) -> [MixSource] {
        let lanes = Dictionary(tracks.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        return clips.compactMap { clip in
            guard let lane = lanes[clip.trackId], !lane.muted, let take = takes[clip.takeId] else { return nil }
            return MixSource(
                url: state.repository.audioFileURL(fileName: take.fileName),
                volume: clip.volume * lane.volume * take.volume,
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

    private func play(_ clips: [SongClip], _ takes: [String: Take]) {
        let sources = sources(clips, takes)
        guard !sources.isEmpty else {
            message = "Every lane with a clip is muted."
            return
        }
        let recipe = "\(sources) \(idea.mixMaster) \(idea.mixBass) \(idea.mixTreble) \(idea.reverb)"
        if isLoaded, renderedSong == recipe {
            player.seek(ms: playheadMs)
            return player.play()
        }
        let from = playheadMs
        rendering = Task {
            let song = await state.render(sources, of: idea, as: "song")
            guard !Task.isCancelled else { return }
            rendering = nil
            guard let song, player.load(id: "song", url: song) else {
                message = "The song could not be mixed."
                return
            }
            renderedSong = recipe
            player.seek(ms: from < player.durationMs ? from : 0)
            player.play()
        }
    }

    private func save(_ clips: [SongClip], _ takes: [String: Take]) {
        let sources = sources(clips, takes)
        guard !sources.isEmpty else {
            message = "Every lane with a clip is muted."
            return
        }
        isSaving = true
        Task {
            let song = await state.render(sources, of: idea, as: "song_take")
            var isSaved = false
            if let song { isSaved = await state.keep(song, in: idea.id, label: "Song") }
            isSaving = false
            message = isSaved ? "The song is saved as the take Song of this session. You can share it from there." : "The song could not be saved."
        }
    }
}

private struct TrackSheet: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let trackId: String
    @State private var asks = false

    var body: some View {
        let track = state.repository.songTracks.first { $0.id == trackId }
        NavigationStack {
            Form {
                if let track {
                    Section("Name") {
                        TextField("Name", text: Binding(
                            get: { track.name },
                            set: { new in state.repository.updateTrack(id: trackId) { $0.name = new } }
                        ))
                        .submitLabel(.done)
                    }
                    Section("Volume") {
                        HStack {
                            Slider(value: Binding(
                                get: { track.volume },
                                set: { new in state.repository.updateTrack(id: trackId) { $0.volume = new } }
                            ), in: 0...1.5, step: 0.05)
                            .accessibilityLabel("Volume")
                            Text("\(Int((track.volume * 100).rounded()))%").monospacedDigit().frame(width: 56, alignment: .trailing)
                        }
                    }
                    Section {
                        Button("Delete this lane", role: .destructive) { asks = true }
                    }
                }
            }
            .navigationTitle(track?.name ?? "Lane")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .confirmationDialog("Delete this lane?", isPresented: $asks, titleVisibility: .visible) {
                Button("Delete the lane and its clips", role: .destructive) {
                    state.repository.deleteTrack(id: trackId)
                    dismiss()
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("The takes themselves stay in the session.")
            }
        }
    }
}

private struct InsertSilenceSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.studioPalette) private var palette
    let atMs: Int64
    let bpm: Int
    let onInsert: (Int64) -> Void

    @State private var text = "2"

    /// Up to ten minutes.
    private var duration: Int64? {
        guard let seconds = Double(text.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")),
              seconds > 0, seconds <= 600 else { return nil }
        return Int64((seconds * 1000).rounded())
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack {
                        Text("Seconds")
                        TextField("Seconds", text: $text)
                            .keyboardType(.decimalPad)
                            .multilineTextAlignment(.trailing)
                    }
                    FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                        chip("1 beat", SongLogic.beatMs(bpm))
                        chip("1 bar", SongLogic.barMs(bpm))
                        chip("2 bars", SongLogic.barMs(bpm) * 2)
                        chip("4 bars", SongLogic.barMs(bpm) * 4)
                    }
                } header: {
                    Text("At bar \(SongLogic.formatBarBeat(ms: atMs, bpm: bpm)), \(formatClock(atMs))")
                } footer: {
                    Text(duration == nil ? "Type how long the break is, up to 600 seconds." : "What comes after the red line moves back by this much. A clip that is under the line is split there.")
                }
            }
            .navigationTitle("Silent break")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Insert") {
                        guard let duration else { return }
                        dismiss()
                        onInsert(duration)
                    }
                    .disabled(duration == nil)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func chip(_ name: String, _ ms: Double) -> some View {
        StudioChip(name) { text = String(format: "%.2f", ms / 1000) }
    }
}
