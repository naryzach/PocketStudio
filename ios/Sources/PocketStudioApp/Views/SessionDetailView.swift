import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct SessionDetailView: View {
    @EnvironmentObject var state: AppState
    let ideaId: String

    @State private var currentTab: DetailTab = .takes
    @State private var showDetailsBar = false

    public enum DetailTab: String, CaseIterable {
        case takes = "Takes"
        case lyrics = "Lyrics"
        case music = "Music"
        case notes = "Notes"
    }

    private var idea: Idea? {
        return state.repository.ideas.first(where: { $0.id == ideaId })
    }

    public var body: some View {
        VStack(spacing: 0) {
            if let idea = idea {
                // Collapsible Details Bar
                detailsBar(idea)

                // Tab Selector
                Picker("Tab", selection: $currentTab) {
                    ForEach(DetailTab.allCases, id: \.self) { tab in
                        Text(tab.rawValue).tag(tab)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)

                // Tab Content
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
                        .foregroundColor(.secondary)
                    Text("Session not found")
                        .font(.headline)
                        .foregroundColor(.secondary)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .navigationTitle(idea?.title ?? "Session")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                NavigationLink(destination: StudioView(initialIdeaId: idea?.id)) {
                    HStack(spacing: 4) {
                        Image(systemName: "slider.horizontal.3")
                        Text("Studio")
                    }
                    .font(.subheadline)
                }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    withAnimation {
                        showDetailsBar.toggle()
                    }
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
                HStack(spacing: 16) {
                    HStack {
                        Text("BPM:").font(.caption).foregroundColor(.secondary)
                        TextField("BPM", value: Binding(
                            get: { idea.bpm },
                            set: { var u = idea; u.bpm = $0; state.repository.upsertIdea(u) }
                        ), format: .number)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 70)
                    }

                    HStack {
                        Text("Key:").font(.caption).foregroundColor(.secondary)
                        TextField("Key", text: Binding(
                            get: { idea.musicalKey },
                            set: { var u = idea; u.musicalKey = $0; state.repository.upsertIdea(u) }
                        ))
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 70)
                    }

                    HStack {
                        Text("Capo:").font(.caption).foregroundColor(.secondary)
                        TextField("Capo", value: Binding(
                            get: { idea.capo },
                            set: { var u = idea; u.capo = $0; state.repository.upsertIdea(u) }
                        ), format: .number)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 60)
                    }
                }

                HStack {
                    Text("Tags:").font(.caption).foregroundColor(.secondary)
                    TextField("comma, separated, tags", text: Binding(
                        get: { idea.tagsCsv },
                        set: { var u = idea; u.tagsCsv = $0; state.repository.upsertIdea(u) }
                    ))
                    .textFieldStyle(.roundedBorder)
                }
            }
            .padding(14)
            .background(Color(uiColor: .secondarySystemBackground))
            .transition(.move(edge: .top).combined(with: .opacity))
        }
    }
}

// MARK: - Subview: Takes
struct TakesTabView: View {
    @EnvironmentObject var state: AppState
    let idea: Idea

    private var takes: [Take] {
        return state.repository.takes.filter { $0.ideaId == idea.id }
    }

    var body: some View {
        if takes.isEmpty {
            VStack(spacing: 14) {
                Image(systemName: "mic.slash")
                    .font(.system(size: 48))
                    .foregroundColor(.secondary)
                Text("No recordings in this session yet.")
                    .font(.headline)
                    .foregroundColor(.secondary)
                Button {
                    state.selectedTab = .record
                } label: {
                    Label("Record a Take", systemImage: "mic.fill")
                        .font(.headline)
                }
                .buttonStyle(.borderedProminent)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            List {
                Section {
                    NavigationLink(destination: StudioView(initialIdeaId: idea.id)) {
                        Label("Open Studio & Song Builder", systemImage: "slider.horizontal.3")
                            .font(.subheadline)
                            .bold()
                            .foregroundColor(.accentColor)
                    }
                }

                Section(header: Text("Recorded Takes (\(takes.count))")) {
                    ForEach(takes) { take in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Button {
                                    SoundPreview.shared.playDrum(36)
                                } label: {
                                    Image(systemName: "play.circle.fill")
                                        .font(.title2)
                                        .foregroundColor(.accentColor)
                                }
                                .buttonStyle(.plain)

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(take.label.isEmpty ? "Take" : take.label)
                                        .font(.headline)
                                    Text(formatDuration(take.durationMs))
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }

                                Spacer()

                                Toggle("In Mix", isOn: Binding(
                                    get: { take.inMix },
                                    set: {
                                        var u = take
                                        u.inMix = $0
                                        state.repository.addTake(u)
                                    }
                                ))
                                .labelsHidden()
                            }

                            HStack {
                                Text("Volume")
                                    .font(.caption2)
                                    .foregroundColor(.secondary)
                                Slider(value: Binding(
                                    get: { take.volume },
                                    set: {
                                        var u = take
                                        u.volume = $0
                                        state.repository.addTake(u)
                                    }
                                ), in: 0...1.5)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                    .onDelete { indexSet in
                        for i in indexSet {
                            state.repository.deleteTake(id: takes[i].id)
                        }
                    }
                }
            }
        }
    }

    private func formatDuration(_ ms: Int64) -> String {
        let seconds = ms / 1000
        let m = seconds / 60
        let s = seconds % 60
        return String(format: "%d:%02d", m, s)
    }
}

// MARK: - Subview: Lyrics
struct LyricsTabView: View {
    @EnvironmentObject var state: AppState
    let idea: Idea

    @State private var lyricsText: String = ""

    var body: some View {
        VStack(spacing: 0) {
            // Capo and Transpose Bar
            HStack(spacing: 12) {
                Button {
                    let transposed = Chords.transposeText(lyricsText, semitones: -1)
                    lyricsText = transposed
                    let newKey = Chords.transpose(idea.musicalKey.isEmpty ? "C" : idea.musicalKey, semitones: -1)
                    var u = idea; u.musicalKey = newKey; state.repository.upsertIdea(u)
                    save()
                } label: {
                    Text("♭ Down")
                        .font(.caption).bold()
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(Color.secondary.opacity(0.15))
                        .cornerRadius(6)
                }

                Button {
                    let transposed = Chords.transposeText(lyricsText, semitones: 1)
                    lyricsText = transposed
                    let newKey = Chords.transpose(idea.musicalKey.isEmpty ? "C" : idea.musicalKey, semitones: 1)
                    var u = idea; u.musicalKey = newKey; state.repository.upsertIdea(u)
                    save()
                } label: {
                    Text("♯ Up")
                        .font(.caption).bold()
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(Color.secondary.opacity(0.15))
                        .cornerRadius(6)
                }

                let chords = Chords.chordsIn(lyricsText)
                if !chords.isEmpty {
                    let suggested = Chords.suggestCapo(chords)
                    Text("Best Capo: \(suggested)")
                        .font(.caption)
                        .foregroundColor(.secondary)
                }

                Spacer()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(Color(uiColor: .tertiarySystemBackground))

            // Chord Palette
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Chords.keyChords(idea.musicalKey.isEmpty ? "C" : idea.musicalKey), id: \.self) { c in
                        Button("[\(c)]") {
                            lyricsText += " [\(c)]"
                            save()
                        }
                        .font(.caption)
                        .bold()
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(Color.accentColor.opacity(0.15))
                        .cornerRadius(6)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 6)
            }

            TextEditor(text: $lyricsText)
                .font(.system(.body, design: .monospaced))
                .padding(12)
                .onChange(of: lyricsText) { _ in
                    save()
                }
        }
        .onAppear {
            self.lyricsText = idea.lyrics
        }
    }

    private func save() {
        var u = idea
        u.lyrics = lyricsText
        state.repository.upsertIdea(u)
    }
}

// MARK: - Subview: Music (Tablature & Score)
struct MusicTabView: View {
    @EnvironmentObject var state: AppState
    let idea: Idea

    @State private var mode: NotationMode = .tab
    @State private var tabDoc: TabDoc = TabDoc.blank()
    @State private var score: Score = Score(bars: [ScoreBar()])
    @State private var showAsciiAlert = false
    @State private var asciiOutput = ""

    enum NotationMode: String, CaseIterable {
        case tab = "Guitar Tab"
        case score = "Sheet Music"
    }

    var body: some View {
        VStack(spacing: 12) {
            Picker("Notation", selection: $mode) {
                ForEach(NotationMode.allCases, id: \.self) { m in
                    Text(m.rawValue).tag(m)
                }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            .padding(.top, 8)

            if mode == .tab {
                tabEditorView
            } else {
                scoreEditorView
            }
        }
        .onAppear {
            loadNotation()
        }
    }

    private var tabEditorView: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text("6-String Tablature")
                        .font(.headline)
                    Spacer()
                    Button {
                        // Play sample chord
                        SoundPreview.shared.playChord(midis: [40, 47, 52, 55, 59, 64])
                    } label: {
                        Label("Play Tab", systemImage: "play.fill")
                            .font(.caption)
                    }
                    .buttonStyle(.bordered)

                    Button {
                        asciiOutput = tabDoc.toAscii()
                        UIPasteboard.general.string = asciiOutput
                        showAsciiAlert = true
                    } label: {
                        Label("Copy ASCII", systemImage: "doc.on.doc")
                            .font(.caption)
                    }
                    .buttonStyle(.bordered)
                }
                .padding(.horizontal, 16)

                // Tablature Grid View
                VStack(spacing: 4) {
                    let stringNames = TabDoc.stringNames // e, B, G, D, A, E
                    ForEach(0..<6, id: \.self) { stringIdx in
                        HStack(spacing: 4) {
                            Text(stringNames[stringIdx])
                                .font(.system(size: 11, weight: .bold, design: .monospaced))
                                .frame(width: 16)

                            ZStack(alignment: .center) {
                                Rectangle()
                                    .fill(Color.secondary.opacity(0.4))
                                    .frame(height: 1)

                                HStack(spacing: 10) {
                                    ForEach(0..<8, id: \.self) { step in
                                        Button {
                                            cycleFret(string: stringIdx, step: step)
                                        } label: {
                                            let cellText = currentCellText(string: stringIdx, step: step)
                                            Text(cellText.isEmpty ? "—" : cellText)
                                                .font(.system(size: 11, weight: .bold, design: .monospaced))
                                                .frame(width: 22, height: 22)
                                                .background(cellText.isEmpty ? Color.clear : Color.accentColor)
                                                .foregroundColor(cellText.isEmpty ? .secondary : .white)
                                                .clipShape(SwiftUI.Circle())
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(14)
                .background(Color(uiColor: .secondarySystemBackground))
                .cornerRadius(12)
                .padding(.horizontal, 16)

                // ASCII Preview
                VStack(alignment: .leading, spacing: 6) {
                    Text("ASCII Export Preview")
                        .font(.caption)
                        .bold()
                        .foregroundColor(.secondary)
                    Text(tabDoc.toAscii())
                        .font(.system(size: 10, design: .monospaced))
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color(uiColor: .tertiarySystemBackground))
                        .cornerRadius(8)
                }
                .padding(.horizontal, 16)
            }
            .padding(.vertical, 8)
        }
        .alert("ASCII Tab Copied", isPresented: $showAsciiAlert) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Tablature copied to clipboard.")
        }
    }

    private var scoreEditorView: some View {
        VStack(spacing: 16) {
            HStack {
                Text("Grand Staff (Treble & Bass)")
                    .font(.headline)
                Spacer()
                Button {
                    SoundPreview.shared.playChord(midis: [60, 64, 67])
                } label: {
                    Label("Play Score", systemImage: "play.fill")
                        .font(.caption)
                }
                .buttonStyle(.bordered)
            }
            .padding(.horizontal, 16)

            // Staff representation
            VStack(spacing: 24) {
                // Treble Clef Lines
                VStack(spacing: 8) {
                    HStack {
                        Image(systemName: "music.note")
                            .foregroundColor(.accentColor)
                        Text("Treble Clef")
                            .font(.caption2)
                            .bold()
                        Spacer()
                    }
                    ForEach(0..<5, id: \.self) { _ in
                        Rectangle()
                            .fill(Color.primary.opacity(0.6))
                            .frame(height: 1)
                    }
                }

                // Bass Clef Lines
                VStack(spacing: 8) {
                    HStack {
                        Image(systemName: "music.quarternote.3")
                            .foregroundColor(.accentColor)
                        Text("Bass Clef")
                            .font(.caption2)
                            .bold()
                        Spacer()
                    }
                    ForEach(0..<5, id: \.self) { _ in
                        Rectangle()
                            .fill(Color.primary.opacity(0.6))
                            .frame(height: 1)
                    }
                }
            }
            .padding(16)
            .background(Color(uiColor: .secondarySystemBackground))
            .cornerRadius(12)
            .padding(.horizontal, 16)

            Spacer()
        }
        .padding(.vertical, 8)
    }

    private func currentCellText(string: Int, step: Int) -> String {
        guard let firstBar = tabDoc.sections.first?.bars.first else { return "" }
        return firstBar.cell(string: string, step: step)
    }

    private func cycleFret(string: Int, step: Int) {
        let current = currentCellText(string: string, step: step)
        let next: String
        switch current {
        case "": next = "0"
        case "0": next = "2"
        case "2": next = "3"
        case "3": next = "5"
        default: next = ""
        }
        tabDoc = tabDoc.setCell(section: 0, bar: 0, string: string, step: step, text: next)
        saveTab()
        if !next.isEmpty, let f = Int(next) {
            let openMidis = [64, 59, 55, 50, 45, 40]
            SoundPreview.shared.playMidi(openMidis[string] + f)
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
    let idea: Idea

    @State private var notesText: String = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Session Notes & Ideas")
                .font(.headline)
                .padding(.horizontal, 16)
                .padding(.top, 8)

            TextEditor(text: $notesText)
                .padding(12)
                .background(Color(uiColor: .secondarySystemBackground))
                .cornerRadius(10)
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
                .onAppear {
                    self.notesText = idea.notes
                }
                .onChange(of: notesText) { _ in
                    var u = idea
                    u.notes = notesText
                    state.repository.upsertIdea(u)
                }
        }
    }
}
