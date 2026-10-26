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
                .padding(.horizontal)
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
                Text("Idea not found")
                    .foregroundColor(.secondary)
            }
        }
        .navigationTitle(idea?.title ?? "Session")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                NavigationLink(destination: StudioView(initialIdeaId: idea?.id)) {
                    Image(systemName: "slider.horizontal.3")
                }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    showDetailsBar.toggle()
                } label: {
                    Image(systemName: showDetailsBar ? "info.circle.fill" : "info.circle")
                }
            }
        }
    }

    @ViewBuilder
    private func detailsBar(_ idea: Idea) -> some View {
        if showDetailsBar {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 16) {
                    HStack {
                        Text("BPM:").font(.caption).foregroundColor(.secondary)
                        TextField("BPM", value: Binding(
                            get: { idea.bpm },
                            set: { var u = idea; u.bpm = $0; state.repository.upsertIdea(u) }
                        ), format: .number)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 60)
                    }

                    HStack {
                        Text("Key:").font(.caption).foregroundColor(.secondary)
                        TextField("Key", text: Binding(
                            get: { idea.musicalKey },
                            set: { var u = idea; u.musicalKey = $0; state.repository.upsertIdea(u) }
                        ))
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 60)
                    }

                    HStack {
                        Text("Capo:").font(.caption).foregroundColor(.secondary)
                        TextField("Capo", value: Binding(
                            get: { idea.capo },
                            set: { var u = idea; u.capo = $0; state.repository.upsertIdea(u) }
                        ), format: .number)
                        .textFieldStyle(.roundedBorder)
                        .frame(width: 50)
                    }
                }
            }
            .padding()
            .background(Color(uiColor: .secondarySystemBackground))
            .transition(.move(edge: .top).combined(with: .opacity))
        }
    }
}

// Subview: Takes
struct TakesTabView: View {
    @EnvironmentObject var state: AppState
    let idea: Idea

    private var takes: [Take] {
        return state.repository.takes.filter { $0.ideaId == idea.id }
    }

    var body: some View {
        if takes.isEmpty {
            VStack(spacing: 12) {
                Image(systemName: "mic.slash")
                    .font(.system(size: 40))
                    .foregroundColor(.secondary)
                Text("No takes recorded yet.")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                Button("Go to Record") {
                    state.selectedTab = .record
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

                Section {
                    ForEach(takes) { take in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(take.label.isEmpty ? "Take" : take.label)
                                .font(.headline)
                            Spacer()
                            Text(formatDuration(take.durationMs))
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                        HStack {
                            Toggle("In Mix", isOn: Binding(
                                get: { take.inMix },
                                set: {
                                    var u = take
                                    u.inMix = $0
                                    state.repository.addTake(u)
                                }
                            ))
                            .labelsHidden()

                            Text("In Mix")
                                .font(.caption)
                                .foregroundColor(.secondary)

                            Spacer()

                            Slider(value: Binding(
                                get: { take.volume },
                                set: {
                                    var u = take
                                    u.volume = $0
                                    state.repository.addTake(u)
                                }
                            ), in: 0...1.5)
                            .frame(width: 120)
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

// Subview: Lyrics
struct LyricsTabView: View {
    @EnvironmentObject var state: AppState
    let idea: Idea

    @State private var lyricsText: String = ""

    var body: some View {
        VStack(spacing: 0) {
            // Capo and Transpose Bar
            HStack(spacing: 16) {
                Button {
                    let transposed = Chords.transposeText(lyricsText, semitones: -1)
                    lyricsText = transposed
                    save()
                } label: {
                    Label("♭", systemImage: "arrow.down")
                        .labelStyle(.titleOnly)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(Color.secondary.opacity(0.15))
                        .cornerRadius(6)
                }

                Button {
                    let transposed = Chords.transposeText(lyricsText, semitones: 1)
                    lyricsText = transposed
                    save()
                } label: {
                    Label("♯", systemImage: "arrow.up")
                        .labelStyle(.titleOnly)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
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
            .padding(.horizontal)
            .padding(.vertical, 6)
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
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(Color.accentColor.opacity(0.12))
                        .cornerRadius(4)
                    }
                }
                .padding(.horizontal)
                .padding(.vertical, 6)
            }

            TextEditor(text: $lyricsText)
                .font(.system(.body, design: .monospaced))
                .padding(8)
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

// Subview: Music
struct MusicTabView: View {
    let idea: Idea

    var body: some View {
        VStack(spacing: 16) {
            Text("Sheet Music & Guitar Tab")
                .font(.headline)
            Text("Interactive grand staff and 6-string tablature editor.")
                .font(.subheadline)
                .foregroundColor(.secondary)
            Image(systemName: "music.quarternote.3")
                .font(.system(size: 60))
                .foregroundColor(.accentColor)
        }
        .padding()
    }
}

// Subview: Notes
struct NotesTabView: View {
    @EnvironmentObject var state: AppState
    let idea: Idea

    @State private var notesText: String = ""

    var body: some View {
        TextEditor(text: $notesText)
            .padding()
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
