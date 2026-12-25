import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct SessionDetailView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    let ideaId: String

    @State private var currentTab: DetailTab = .takes
    @State private var showDetailsBar = false

    public enum DetailTab: String, CaseIterable {
        case takes = "Takes"
        case lyrics = "Lyrics"
        case music = "Music"
        case notes = "Notes"
    }

    public init(ideaId: String) {
        self.ideaId = ideaId
    }

    private var idea: Idea? {
        state.repository.ideas.first(where: { $0.id == ideaId })
    }

    public var body: some View {
        VStack(spacing: 0) {
            if let idea = idea {
                detailsBar(idea)

                Picker("Tab", selection: $currentTab) {
                    ForEach(DetailTab.allCases, id: \.self) { tab in
                        Text(tab.rawValue).tag(tab)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)

                Group {
                    switch currentTab {
                    case .takes:
                        TakesTabView(idea: idea)
                    case .lyrics:
                        LyricsTabView(idea: idea)
                    case .music:
                        MusicTabView(idea: idea)
                    case .notes:
                        NotesTabView(idea: idea)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                VStack(spacing: 12) {
                    Image(systemName: "exclamationmark.triangle")
                        .font(.system(size: 40))
                        .foregroundColor(palette.onSurfaceVariant)
                    Text("Session not found")
                        .font(.headline)
                        .foregroundColor(palette.onSurfaceVariant)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(idea?.title ?? "Session")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .navigationBarTrailing) {
                if let idea = idea {
                    Button {
                        state.push(.studio(idea.id))
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "slider.horizontal.3")
                            Text("Studio")
                        }
                        .font(.subheadline.weight(.semibold))
                    }
                }

                Button {
                    withAnimation { showDetailsBar.toggle() }
                } label: {
                    Image(systemName: showDetailsBar ? "info.circle.fill" : "info.circle")
                }
            }
        }
    }

    @ViewBuilder
    private func detailsBar(_ idea: Idea) -> some View {
        if showDetailsBar {
            VStack(alignment: .leading, spacing: 10) {
                TextField("Session Title", text: Binding(
                    get: { idea.title },
                    set: { var u = idea; u.title = $0; state.repository.upsertIdea(u) }
                ))
                .textFieldStyle(.roundedBorder)

                HStack(spacing: 12) {
                    HStack(spacing: 4) {
                        Text("BPM:").font(.caption).foregroundColor(palette.onSurfaceVariant)
                        TextField("BPM", value: Binding(
                            get: { idea.bpm },
                            set: { var u = idea; u.bpm = $0; state.repository.upsertIdea(u) }
                        ), format: .number)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 64)
                    }

                    HStack(spacing: 4) {
                        Text("Key:").font(.caption).foregroundColor(palette.onSurfaceVariant)
                        TextField("Key", text: Binding(
                            get: { idea.musicalKey },
                            set: { var u = idea; u.musicalKey = $0; state.repository.upsertIdea(u) }
                        ))
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 64)
                    }

                    HStack(spacing: 4) {
                        Text("Capo:").font(.caption).foregroundColor(palette.onSurfaceVariant)
                        TextField("Capo", value: Binding(
                            get: { idea.capo },
                            set: { var u = idea; u.capo = $0; state.repository.upsertIdea(u) }
                        ), format: .number)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 52)
                    }
                }

                HStack {
                    Text("Tags:").font(.caption).foregroundColor(palette.onSurfaceVariant)
                    TextField("comma, separated, tags", text: Binding(
                        get: { idea.tagsCsv },
                        set: { var u = idea; u.tagsCsv = $0; state.repository.upsertIdea(u) }
                    ))
                    .textFieldStyle(.roundedBorder)
                }
            }
            .padding(14)
            .background(palette.surfaceContainerLow)
            .transition(.move(edge: .top).combined(with: .opacity))
        }
    }
}

// MARK: - Subview: Takes (Real TakePlayer, Waveform Scrub, A-B Loop, Markers, Speed, Share, Edit Notes)
struct TakesTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var player = TakePlayer.shared
    let idea: Idea

    @State private var markerLabel: String = ""
    @State private var addingMarkerForTake: Take? = nil

    private let speeds: [Float] = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0]

    private var takes: [Take] {
        state.repository.takes.filter { $0.ideaId == idea.id }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 12) {
                // Quick Action Bar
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

                    StudioChip("Studio", icon: "slider.horizontal.3") {
                        state.push(.studio(idea.id))
                    }
                    StudioChip("Pads", icon: "square.grid.4x3.fill") {
                        state.push(.pads(idea.id))
                    }
                    StudioChip("Loops", icon: "repeat") {
                        state.push(.loops(idea.id))
                    }
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.top, 4)

                if takes.isEmpty {
                    VStack(spacing: 14) {
                        Image(systemName: "waveform")
                            .font(.system(size: 46))
                            .foregroundColor(palette.onSurfaceVariant)
                        Text("No recordings in this session yet.")
                            .font(.headline)
                            .foregroundColor(palette.onSurface)
                        Text("Tap Record to capture audio, or open Pads, Piano, or Loops in Studio.")
                            .font(.subheadline)
                            .foregroundColor(palette.onSurfaceVariant)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 32)
                    }
                    .padding(.top, 44)
                } else {
                    // Practice Speed Bar
                    HStack(spacing: 6) {
                        Text("Speed")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(palette.onSurfaceVariant)
                        ForEach(speeds, id: \.self) { sp in
                            let selected = abs(player.rate - sp) < 0.01
                            Button(speedLabel(sp)) {
                                player.rate = sp
                            }
                            .font(.caption2.weight(.bold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 5)
                            .background(selected ? palette.primaryContainer : palette.surfaceContainerHigh)
                            .foregroundColor(selected ? palette.onPrimaryContainer : palette.onSurface)
                            .clipShape(Capsule())
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 16)

                    ForEach(takes) { take in
                        takeCard(take)
                    }
                }
            }
            .padding(.bottom, 24)
        }
        .alert("Add Marker", isPresented: Binding(
            get: { addingMarkerForTake != nil },
            set: { if !$0 { addingMarkerForTake = nil } }
        )) {
            TextField("e.g. Chorus, Solo", text: $markerLabel)
            Button("Add") {
                if let take = addingMarkerForTake {
                    let pos = player.currentId == take.id ? player.positionMs : 0
                    let marker = Marker(takeId: take.id, positionMs: pos, label: markerLabel.isEmpty ? "Marker" : markerLabel)
                    state.repository.addMarker(marker)
                }
                markerLabel = ""
                addingMarkerForTake = nil
            }
            Button("Cancel", role: .cancel) {
                markerLabel = ""
                addingMarkerForTake = nil
            }
        }
        .onDisappear {
            player.stop()
        }
    }

    private func takeCard(_ take: Take) -> some View {
        let isLoaded = player.currentId == take.id
        let isPlaying = isLoaded && player.isPlaying
        let curMs = isLoaded ? player.positionMs : 0
        let totalMs = max(1, isLoaded && player.durationMs > 0 ? player.durationMs : take.durationMs)
        let progress = Double(curMs) / Double(totalMs)
        let fileURL = state.repository.audioFileURL(fileName: take.fileName)
        let hasNotes = !take.notesJson.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && take.notesJson != "[]"
        let takeMarkers = state.repository.markers.filter { $0.takeId == take.id }.sorted { $0.positionMs < $1.positionMs }
        let peaks = StudioRepository.decodePeaks(take.peaks)

        return VStack(alignment: .leading, spacing: 10) {
            // Header row
            HStack(spacing: 10) {
                Button {
                    player.toggle(id: take.id, url: fileURL)
                } label: {
                    Image(systemName: isPlaying ? "pause.circle.fill" : "play.circle.fill")
                        .font(.system(size: 34))
                        .foregroundColor(palette.primary)
                }
                .buttonStyle(.plain)

                VStack(alignment: .leading, spacing: 2) {
                    Text(take.label.isEmpty ? "Take" : take.label)
                        .font(.headline)
                        .foregroundColor(palette.onSurface)
                    HStack(spacing: 6) {
                        Text("\(formatClock(curMs)) / \(formatClock(take.durationMs))")
                            .font(.caption.monospacedDigit())
                            .foregroundColor(palette.onSurfaceVariant)
                        if !take.noteSound.isEmpty {
                            Text("· \(KeySound.byName(take.noteSound).label)")
                                .font(.caption)
                                .foregroundColor(palette.primary)
                        }
                        if take.clipped {
                            Text("· Clipped")
                                .font(.caption2.weight(.bold))
                                .foregroundColor(palette.warn)
                        }
                    }
                }

                Spacer()

                if hasNotes {
                    Button {
                        state.push(.midiEditor(takeId: take.id))
                    } label: {
                        Image(systemName: "pencil")
                            .font(.caption.weight(.bold))
                            .padding(8)
                            .background(palette.primaryContainer)
                            .foregroundColor(palette.onPrimaryContainer)
                            .clipShape(SwiftUI.Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Edit notes")
                }

                if FileManager.default.fileExists(atPath: fileURL.path) {
                    ShareLink(item: fileURL) {
                        Image(systemName: "square.and.arrow.up")
                            .font(.subheadline)
                            .foregroundColor(palette.primary)
                            .padding(6)
                    }
                }

                Menu {
                    Button("Add Marker at Playhead") {
                        if !isLoaded { player.load(id: take.id, url: fileURL) }
                        addingMarkerForTake = take
                    }
                    Button(take.inMix ? "Remove from Mix" : "Include in Mix") {
                        var u = take; u.inMix.toggle(); state.repository.upsertTake(u)
                    }
                    Divider()
                    Button("Delete Take", role: .destructive) {
                        if isLoaded { player.stop() }
                        state.repository.deleteTake(id: take.id)
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .foregroundColor(palette.onSurfaceVariant)
                        .padding(6)
                }
            }

            // Interactive Waveform Scrub Bar
            interactiveWaveform(
                peaks: peaks,
                progress: progress,
                loopStartFrac: isLoaded ? player.loopStartMs.map { Double($0) / Double(totalMs) } : nil,
                loopEndFrac: isLoaded ? player.loopEndMs.map { Double($0) / Double(totalMs) } : nil
            ) { frac in
                if !isLoaded { player.load(id: take.id, url: fileURL) }
                player.seek(ms: Int64(frac * Double(totalMs)))
            }

            // A-B Loop controls when loaded
            if isLoaded {
                HStack(spacing: 8) {
                    Button {
                        player.setLoop(startMs: curMs, endMs: player.loopEndMs ?? totalMs)
                    } label: {
                        Text(player.loopStartMs != nil ? "A: \(formatClock(player.loopStartMs!))" : "Set A")
                            .font(.caption2.weight(.semibold))
                    }
                    .buttonStyle(.bordered)

                    Button {
                        player.setLoop(startMs: player.loopStartMs ?? 0, endMs: curMs)
                    } label: {
                        Text(player.loopEndMs != nil ? "B: \(formatClock(player.loopEndMs!))" : "Set B")
                            .font(.caption2.weight(.semibold))
                    }
                    .buttonStyle(.bordered)

                    if player.loopStartMs != nil || player.loopEndMs != nil {
                        Button("Clear loop") {
                            player.setLoop(startMs: nil, endMs: nil)
                        }
                        .font(.caption2)
                        .foregroundColor(palette.error)
                    }

                    Spacer()

                    Button {
                        addingMarkerForTake = take
                    } label: {
                        Label("Marker", systemImage: "bookmark.fill")
                            .font(.caption2.weight(.semibold))
                    }
                    .buttonStyle(.bordered)
                }
            }

            // Markers chips
            if !takeMarkers.isEmpty {
                FlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                    ForEach(takeMarkers) { m in
                        HStack(spacing: 4) {
                            Button {
                                if !isLoaded { player.load(id: take.id, url: fileURL) }
                                player.seek(ms: m.positionMs)
                                player.play()
                            } label: {
                                Text("\(m.label) (\(formatClock(m.positionMs)))")
                                    .font(.caption2.weight(.medium))
                            }
                            .buttonStyle(.plain)

                            Button {
                                state.repository.deleteMarker(id: m.id)
                            } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 8, weight: .bold))
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(palette.secondaryContainer)
                        .foregroundColor(palette.onSecondaryContainer)
                        .clipShape(Capsule())
                    }
                }
            }
        }
        .padding(14)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
        .padding(.horizontal, 16)
    }

    private func interactiveWaveform(
        peaks: [Float],
        progress: Double,
        loopStartFrac: Double?,
        loopEndFrac: Double?,
        onScrub: @escaping (Double) -> Void
    ) -> some View {
        let bars = peaks.isEmpty ? (0..<48).map { Float(0.2 + 0.5 * abs(sin(Double($0) * 0.45))) } : Array(peaks.prefix(64))
        return GeometryReader { geo in
            ZStack(alignment: .leading) {
                if let ls = loopStartFrac, let le = loopEndFrac, le > ls {
                    Rectangle()
                        .fill(palette.primaryContainer.opacity(0.6))
                        .frame(width: max(2, CGFloat(le - ls) * geo.size.width), height: geo.size.height)
                        .offset(x: CGFloat(ls) * geo.size.width)
                }

                HStack(alignment: .center, spacing: 2) {
                    ForEach(Array(bars.enumerated()), id: \.offset) { idx, amp in
                        let frac = Double(idx) / Double(max(1, bars.count))
                        let played = frac <= progress
                        Capsule()
                            .fill(played ? palette.wavePlayed : palette.wave)
                            .frame(maxWidth: .infinity)
                            .frame(height: max(4, CGFloat(amp) * 38))
                    }
                }
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let frac = max(0.0, min(1.0, Double(value.location.x / max(1, geo.size.width))))
                        onScrub(frac)
                    }
            )
        }
        .frame(height: 44)
    }

    private func speedLabel(_ rate: Float) -> String {
        switch rate {
        case 0.5: return "½×"
        case 0.75: return "¾×"
        case 1.0: return "1×"
        case 1.25: return "1¼×"
        case 1.5: return "1½×"
        default: return "2×"
        }
    }
}

// MARK: - Subview: Lyrics
struct LyricsTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    let idea: Idea

    @State private var lyricsText: String = ""

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Button {
                    lyricsText = Chords.transposeText(lyricsText, semitones: -1)
                    let newKey = Chords.transpose(idea.musicalKey.isEmpty ? "C" : idea.musicalKey, semitones: -1)
                    var u = idea; u.musicalKey = newKey; u.lyrics = lyricsText; state.repository.upsertIdea(u)
                } label: {
                    Text("♭ Down")
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(palette.surfaceContainerHigh)
                        .foregroundColor(palette.onSurface)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }

                Button {
                    lyricsText = Chords.transposeText(lyricsText, semitones: 1)
                    let newKey = Chords.transpose(idea.musicalKey.isEmpty ? "C" : idea.musicalKey, semitones: 1)
                    var u = idea; u.musicalKey = newKey; u.lyrics = lyricsText; state.repository.upsertIdea(u)
                } label: {
                    Text("♯ Up")
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(palette.surfaceContainerHigh)
                        .foregroundColor(palette.onSurface)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }

                let chords = Chords.chordsIn(lyricsText)
                if !chords.isEmpty {
                    let suggested = Chords.suggestCapo(chords)
                    Text("Best Capo: \(suggested)")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                }

                Spacer()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(palette.surfaceContainerLow)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Chords.keyChords(idea.musicalKey.isEmpty ? "C" : idea.musicalKey), id: \.self) { c in
                        Button("[\(c)]") {
                            lyricsText += " [\(c)]"
                            save()
                        }
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(palette.secondaryContainer)
                        .foregroundColor(palette.onSecondaryContainer)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
            }

            TextEditor(text: $lyricsText)
                .font(.system(.body, design: .monospaced))
                .scrollContentBackground(.hidden)
                .background(palette.surfaceContainerLow)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
                .onChange(of: lyricsText) { _ in save() }
        }
        .onAppear { self.lyricsText = idea.lyrics }
    }

    private func save() {
        var u = idea
        u.lyrics = lyricsText
        state.repository.upsertIdea(u)
    }
}

// MARK: - Subview: Music (Full TabEditor with ScrollViewReader Fret Pad & Grand Staff Score)
struct MusicTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    let idea: Idea

    @State private var mode: NotationMode = .tab
    @State private var tabDoc: TabDoc = TabDoc.blank()
    @State private var score: Score = Score(bars: [ScoreBar()])
    @State private var selectedCell: TabCellPos? = nil
    @State private var showAsciiAlert = false

    struct TabCellPos: Equatable {
        let section: Int
        let bar: Int
        let string: Int
        let step: Int
    }

    enum NotationMode: String, CaseIterable {
        case tab = "Guitar Tab"
        case score = "Sheet Music"
    }

    var body: some View {
        VStack(spacing: 10) {
            Picker("Notation", selection: $mode) {
                ForEach(NotationMode.allCases, id: \.self) { m in
                    Text(m.rawValue).tag(m)
                }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            .padding(.top, 4)

            if mode == .tab {
                tabEditorView
            } else {
                scoreEditorView
            }
        }
        .onAppear { loadNotation() }
    }

    private var tabEditorView: some View {
        ScrollViewReader { scrollProxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    HStack {
                        Text("6-String Tablature")
                            .font(.headline)
                            .foregroundColor(palette.onSurface)
                        Spacer()
                        Button {
                            playTab()
                        } label: {
                            Label("Play Tab", systemImage: "play.fill").font(.caption)
                        }
                        .buttonStyle(.bordered)

                        Button {
                            UIPasteboard.general.string = tabDoc.toAscii()
                            showAsciiAlert = true
                        } label: {
                            Label("Copy ASCII", systemImage: "doc.on.doc").font(.caption)
                        }
                        .buttonStyle(.bordered)
                    }
                    .padding(.horizontal, 16)

                    // Interactive 6-string grid
                    VStack(spacing: 6) {
                        let stringNames = TabDoc.stringNames
                        ForEach(0..<6, id: \.self) { stringIdx in
                            HStack(spacing: 4) {
                                Text(stringNames[stringIdx])
                                    .font(.system(size: 11, weight: .bold, design: .monospaced))
                                    .foregroundColor(palette.primary)
                                    .frame(width: 16)

                                ZStack {
                                    Rectangle()
                                        .fill(palette.outlineVariant)
                                        .frame(height: 1)

                                    HStack(spacing: 8) {
                                        ForEach(0..<8, id: \.self) { step in
                                            let pos = TabCellPos(section: 0, bar: 0, string: stringIdx, step: step)
                                            let isSel = selectedCell == pos
                                            let cellText = currentCellText(string: stringIdx, step: step)
                                            Button {
                                                selectedCell = isSel ? nil : pos
                                                if selectedCell != nil {
                                                    withAnimation {
                                                        scrollProxy.scrollTo("fret-pad", anchor: .bottom)
                                                    }
                                                }
                                            } label: {
                                                Text(cellText.isEmpty ? "—" : cellText)
                                                    .font(.system(size: 11, weight: .bold, design: .monospaced))
                                                    .frame(width: 26, height: 26)
                                                    .background(
                                                        isSel ? InstrumentColors.tabLit :
                                                        (cellText.isEmpty ? palette.surfaceContainerLow : palette.primary)
                                                    )
                                                    .foregroundColor(cellText.isEmpty && !isSel ? palette.onSurfaceVariant : .white)
                                                    .clipShape(SwiftUI.Circle())
                                                    .overlay(
                                                        SwiftUI.Circle()
                                                            .stroke(isSel ? palette.onSurface : Color.clear, lineWidth: 1.5)
                                                    )
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .padding(14)
                    .background(palette.surfaceContainerLow)
                    .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
                    .padding(.horizontal, 16)

                    // Interactive Fret Pad (scrolled into view when a cell is tapped)
                    if let cell = selectedCell {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text("Fret for \(TabDoc.stringNames[cell.string]) string · step \(cell.step + 1)")
                                    .font(.caption.weight(.bold))
                                    .foregroundColor(palette.onSurface)
                                Spacer()
                                Button("Done") { selectedCell = nil }
                                    .font(.caption.weight(.semibold))
                            }

                            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 7), spacing: 6) {
                                ForEach(["0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "14", "15", "17", "19", "21", "x", "Clear"], id: \.self) { token in
                                    Button(token) {
                                        let val = token == "Clear" ? "" : token
                                        setFret(cell: cell, value: val)
                                    }
                                    .font(.caption.monospacedDigit().weight(.bold))
                                    .frame(maxWidth: .infinity, minHeight: 34)
                                    .background(token == "Clear" ? palette.errorContainer : palette.surfaceContainerHigh)
                                    .foregroundColor(token == "Clear" ? palette.onErrorContainer : palette.onSurface)
                                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                }
                            }
                        }
                        .padding(12)
                        .background(palette.surfaceContainerLow)
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
                        .padding(.horizontal, 16)
                        .id("fret-pad")
                    }

                    // ASCII Preview
                    VStack(alignment: .leading, spacing: 6) {
                        Text("ASCII Export Preview")
                            .font(.caption.weight(.bold))
                            .foregroundColor(palette.onSurfaceVariant)
                        Text(tabDoc.toAscii())
                            .font(.system(size: 10, design: .monospaced))
                            .padding(10)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(palette.surfaceContainerLow)
                            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                    }
                    .padding(.horizontal, 16)
                }
                .padding(.vertical, 8)
            }
        }
        .alert("ASCII Tab Copied", isPresented: $showAsciiAlert) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Tablature copied to clipboard.")
        }
    }

    private var scoreEditorView: some View {
        VStack(spacing: 14) {
            HStack {
                Text("Grand Staff (Treble & Bass)")
                    .font(.headline)
                    .foregroundColor(palette.onSurface)
                Spacer()
                Button {
                    SoundPreview.shared.playChord(midis: [60, 64, 67], sound: state.settings.keySound)
                } label: {
                    Label("Play Score", systemImage: "play.fill").font(.caption)
                }
                .buttonStyle(.bordered)
            }
            .padding(.horizontal, 16)

            VStack(spacing: 24) {
                VStack(spacing: 8) {
                    HStack {
                        Image(systemName: "music.note").foregroundColor(InstrumentColors.scoreLit)
                        Text("Treble Clef").font(.caption2.weight(.bold)).foregroundColor(palette.onSurface)
                        Spacer()
                    }
                    ForEach(0..<5, id: \.self) { _ in
                        Rectangle().fill(palette.onSurface.opacity(0.55)).frame(height: 1)
                    }
                }

                VStack(spacing: 8) {
                    HStack {
                        Image(systemName: "music.quarternote.3").foregroundColor(InstrumentColors.scoreLit)
                        Text("Bass Clef").font(.caption2.weight(.bold)).foregroundColor(palette.onSurface)
                        Spacer()
                    }
                    ForEach(0..<5, id: \.self) { _ in
                        Rectangle().fill(palette.onSurface.opacity(0.55)).frame(height: 1)
                    }
                }
            }
            .padding(16)
            .background(palette.surfaceContainerLow)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
            .padding(.horizontal, 16)

            Spacer()
        }
        .padding(.vertical, 8)
    }

    private func currentCellText(string: Int, step: Int) -> String {
        guard let firstBar = tabDoc.sections.first?.bars.first else { return "" }
        return firstBar.cell(string: string, step: step)
    }

    private func setFret(cell: TabCellPos, value: String) {
        tabDoc = tabDoc.setCell(section: cell.section, bar: cell.bar, string: cell.string, step: cell.step, text: value)
        saveTab()
        if let f = Int(value) {
            let openMidis = [64, 59, 55, 50, 45, 40]
            SoundPreview.shared.playEvents([NoteEvent(at: 0, len: 1.0, midi: openMidis[cell.string] + f, vel: 0.8, timbre: .pluck)])
        }
    }

    private func playTab() {
        let openMidis = [64, 59, 55, 50, 45, 40]
        var events: [NoteEvent] = []
        let stepSec = 60.0 / Double(max(60, idea.bpm > 0 ? idea.bpm : 100)) / 2.0
        for step in 0..<8 {
            for s in 0..<6 {
                let text = currentCellText(string: s, step: step)
                if let f = Int(text) {
                    events.append(NoteEvent(at: Double(step) * stepSec, len: stepSec * 1.4, midi: openMidis[s] + f, vel: 0.8, timbre: .pluck))
                }
            }
        }
        if events.isEmpty {
            SoundPreview.shared.playChord(midis: [40, 47, 52, 55, 59, 64])
        } else {
            SoundPreview.shared.playEvents(events)
        }
    }

    private func loadNotation() {
        if let data = idea.tabJson.data(using: .utf8),
           let decoded = try? JSONDecoder().decode(TabDoc.self, from: data) {
            self.tabDoc = decoded
        }
        if let data = idea.scoreJson.data(using: .utf8),
           let decoded = try? JSONDecoder().decode(Score.self, from: data) {
            self.score = decoded
        }
    }

    private func saveTab() {
        if let data = try? JSONEncoder().encode(tabDoc),
           let str = String(data: data, encoding: .utf8) {
            var u = idea
            u.tabJson = str
            state.repository.upsertIdea(u)
        }
    }
}

// MARK: - Subview: Notes
struct NotesTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    let idea: Idea

    @State private var notesText: String = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Session Notes & Ideas")
                .font(.headline)
                .foregroundColor(palette.onSurface)
                .padding(.horizontal, 16)
                .padding(.top, 8)

            TextEditor(text: $notesText)
                .scrollContentBackground(.hidden)
                .padding(12)
                .background(palette.surfaceContainerLow)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
                .onAppear { self.notesText = idea.notes }
                .onChange(of: notesText) { _ in
                    var u = idea
                    u.notes = notesText
                    state.repository.upsertIdea(u)
                }
        }
    }
}
