import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct SessionsView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.horizontalSizeClass) var sizeClass

    @State private var searchText = ""
    @State private var showFavoritesOnly = false
    @State private var selectedTag: String? = nil
    @State private var showSettings = false
    @State private var showTrash = false
    @State private var showMidiController = false
    @State private var selectedIdea: Idea? = nil

    public init() {}

    private var allIdeas: [Idea] {
        state.repository.ideas
    }

    private var activeIdeas: [Idea] {
        return allIdeas.filter { $0.deletedAt == nil }
            .filter { !showFavoritesOnly || $0.favorite }
            .filter { tag in
                guard let t = selectedTag else { return true }
                return tag.tagsCsv.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.contains(t)
            }
            .filter {
                searchText.isEmpty ||
                $0.title.localizedCaseInsensitiveContains(searchText) ||
                $0.lyrics.localizedCaseInsensitiveContains(searchText) ||
                $0.notes.localizedCaseInsensitiveContains(searchText) ||
                $0.tagsCsv.localizedCaseInsensitiveContains(searchText)
            }
            .sorted(by: { $0.updatedAt > $1.updatedAt })
    }

    private var availableTags: [(tag: String, count: Int)] {
        var counts: [String: Int] = [:]
        for idea in allIdeas where idea.deletedAt == nil {
            for tag in idea.tagsCsv.split(separator: ",") {
                let trimmed = tag.trimmingCharacters(in: .whitespaces)
                if !trimmed.isEmpty {
                    counts[trimmed, default: 0] += 1
                }
            }
        }
        return counts.map { ($0.key, $0.value) }.sorted { $0.tag < $1.tag }
    }

    private var storageSummary: (count: Int, bytes: Int64) {
        let takes = state.repository.takes
        let totalBytes = takes.reduce(0) { $0 + $1.sizeBytes }
        return (takes.count, totalBytes)
    }

    public var body: some View {
        ScrollView {
            VStack(spacing: 12) {
                // Recording in-progress notice
                if state.isRecording {
                    Button {
                        state.selectedTab = .record
                    } label: {
                        HStack(spacing: 10) {
                            SwiftUI.Circle()
                                .fill(Color.red)
                                .frame(width: 10, height: 10)
                            Text("A recording is in progress. Tap to return to it.")
                                .font(.subheadline)
                                .foregroundColor(.red)
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.caption)
                                .foregroundColor(.red)
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(Color.red.opacity(0.12))
                        .cornerRadius(10)
                    }
                    .buttonStyle(.plain)
                    .padding(.horizontal, 16)
                    .padding(.top, 4)
                }

                // Filter chips: Favorites and Tags
                if !availableTags.isEmpty || showFavoritesOnly || allIdeas.contains(where: { $0.favorite }) {
                    filterChipsBar
                }

                // Empty State or List / Grid
                if activeIdeas.isEmpty {
                    emptyStateView
                        .padding(.top, 40)
                } else {
                    if sizeClass == .regular {
                        // iPad multi-column responsive grid
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 320), spacing: 16)], spacing: 16) {
                            ForEach(activeIdeas) { idea in
                                ideaCard(idea)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                    } else {
                        // iPhone vertical list
                        LazyVStack(spacing: 12) {
                            ForEach(activeIdeas) { idea in
                                ideaCard(idea)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                    }

                    // Storage summary footer
                    if storageSummary.count > 0 {
                        Text("\(storageSummary.count) recording\(storageSummary.count == 1 ? "" : "s") · \(formatBytes(storageSummary.bytes)) on this device")
                            .font(.caption)
                            .foregroundColor(.secondary)
                            .frame(maxWidth: .infinity, alignment: .center)
                            .padding(.vertical, 12)
                    }
                }
            }
        }
        .searchable(text: $searchText, prompt: "Search titles, lyrics, notes, tags")
        .navigationTitle("Sessions")
        .navigationDestination(isPresented: Binding(
            get: { selectedIdea != nil },
            set: { if !$0 { selectedIdea = nil } }
        )) {
            if let idea = selectedIdea {
                SessionDetailView(ideaId: idea.id)
            }
        }
        .onAppear {
            if ProcessInfo.processInfo.environment["INITIAL_VIEW"] == "detail" {
                selectedIdea = activeIdeas.first
            }
        }
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button {
                    showSettings = true
                } label: {
                    Image(systemName: "gearshape")
                }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                HStack(spacing: 12) {
                    Button {
                        showMidiController = true
                    } label: {
                        Image(systemName: "antenna.radiowaves.left.and.right")
                    }
                    .accessibilityLabel("MIDI Out")

                    Button {
                        showTrash = true
                    } label: {
                        Image(systemName: "trash")
                    }

                    Button {
                        let newIdea = state.createNewIdea()
                        selectedIdea = newIdea
                    } label: {
                        Image(systemName: "plus")
                            .font(.system(size: 16, weight: .bold))
                    }
                }
            }
        }
        .sheet(isPresented: $showSettings) {
            NavigationStack {
                SettingsView()
            }
        }
        .sheet(isPresented: $showMidiController) {
            NavigationStack {
                MidiControllerView()
            }
        }
        .sheet(isPresented: $showTrash) {
            TrashView()
        }
    }

    // MARK: - Filter Chips Bar
    private var filterChipsBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                // Favorites chip
                Button {
                    showFavoritesOnly.toggle()
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: showFavoritesOnly ? "star.fill" : "star")
                            .font(.caption)
                            .foregroundColor(showFavoritesOnly ? .yellow : .primary)
                        Text("Favorites")
                            .font(.subheadline)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(showFavoritesOnly ? Color.accentColor.opacity(0.18) : Color(uiColor: .tertiarySystemGroupedBackground))
                    .foregroundColor(showFavoritesOnly ? .accentColor : .primary)
                    .cornerRadius(16)
                    .overlay(
                        RoundedRectangle(cornerRadius: 16)
                            .stroke(showFavoritesOnly ? Color.accentColor : Color.clear, lineWidth: 1)
                    )
                }

                // Tag chips
                ForEach(availableTags, id: \.tag) { item in
                    let isSelected = selectedTag == item.tag
                    Button {
                        selectedTag = isSelected ? nil : item.tag
                    } label: {
                        Text("#\(item.tag)  \(item.count)")
                            .font(.subheadline)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(isSelected ? Color.accentColor.opacity(0.18) : Color(uiColor: .tertiarySystemGroupedBackground))
                            .foregroundColor(isSelected ? .accentColor : .primary)
                            .cornerRadius(16)
                            .overlay(
                                RoundedRectangle(cornerRadius: 16)
                                    .stroke(isSelected ? Color.accentColor : Color.clear, lineWidth: 1)
                            )
                    }
                }
            }
            .padding(.horizontal, 16)
        }
    }

    // MARK: - Idea Card
    private func ideaCard(_ idea: Idea) -> some View {
        let takes = state.repository.takes.filter { $0.ideaId == idea.id }
        let totalMs = takes.reduce(0) { $0 + $1.durationMs }
        let lyricsPreview = Chords.stripChords(idea.lyrics).replacingOccurrences(of: "\n", with: " ").trimmingCharacters(in: .whitespaces)

        return Button {
            state.activeIdeaId = idea.id
            selectedIdea = idea
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                // Header: Title & Favorite Button
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(idea.title)
                            .font(.headline)
                            .foregroundColor(.primary)
                            .lineLimit(1)

                        Text(metaDescription(takeCount: takes.count, totalMs: totalMs, bpm: idea.bpm, key: idea.musicalKey, updatedAt: idea.updatedAt))
                            .font(.caption)
                            .foregroundColor(.secondary)
                            .lineLimit(1)
                    }

                    Spacer()

                    Button {
                        var updated = idea
                        updated.favorite.toggle()
                        state.repository.upsertIdea(updated)
                    } label: {
                        Image(systemName: idea.favorite ? "star.fill" : "star")
                            .foregroundColor(idea.favorite ? .yellow : .secondary.opacity(0.5))
                            .font(.system(size: 18))
                            .padding(4)
                    }
                    .buttonStyle(.plain)
                }

                // Mini Waveform
                miniWaveformView(takes: takes)

                // Lyrics Preview
                if !lyricsPreview.isEmpty {
                    Text(lyricsPreview)
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                }

                // Tag badges
                if !idea.tagsCsv.isEmpty {
                    HStack(spacing: 6) {
                        ForEach(idea.tagsCsv.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }, id: \.self) { t in
                            if !t.isEmpty {
                                Text("#\(t)")
                                    .font(.caption2)
                                    .bold()
                                    .foregroundColor(.accentColor)
                            }
                        }
                    }
                }
            }
            .padding(14)
            .background(Color(uiColor: .secondarySystemGroupedBackground))
            .cornerRadius(12)
            .shadow(color: Color.black.opacity(0.04), radius: 3, y: 1)
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button {
                var updated = idea
                updated.favorite.toggle()
                state.repository.upsertIdea(updated)
            } label: {
                Label(idea.favorite ? "Unfavorite" : "Favorite", systemImage: idea.favorite ? "star.slash" : "star")
            }

            Button(role: .destructive) {
                state.repository.deleteIdea(id: idea.id, permanently: false)
            } label: {
                Label("Move to Trash", systemImage: "trash")
            }
        }
    }

    // MARK: - Mini Waveform Preview
    private func miniWaveformView(takes: [Take]) -> some View {
        HStack(spacing: 3) {
            let barCount = 28
            ForEach(0..<barCount, id: \.self) { i in
                let height: CGFloat = takes.isEmpty ? 4 : CGFloat(6 + ((i * 17 + (takes.count * 13)) % 22))
                RoundedRectangle(cornerRadius: 1.5)
                    .fill(takes.isEmpty ? Color.secondary.opacity(0.2) : Color.accentColor.opacity(0.6))
                    .frame(height: height)
            }
        }
        .frame(height: 24, alignment: .center)
    }

    // MARK: - Empty State
    private var emptyStateView: some View {
        VStack(spacing: 12) {
            Image(systemName: "music.note.list")
                .font(.system(size: 48))
                .foregroundColor(.secondary)
            Text(searchText.isEmpty && selectedTag == nil && !showFavoritesOnly ? "No sessions yet" : "Nothing matches")
                .font(.headline)
            Text(searchText.isEmpty && selectedTag == nil && !showFavoritesOnly ?
                 "Tap the red circle to record audio, or the '+' icon to create a new session." :
                 "Try a different search or clear the filters.")
                .font(.subheadline)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 32)
        }
        .frame(maxWidth: .infinity)
    }

    // MARK: - Helpers
    private func metaDescription(takeCount: Int, totalMs: Int64, bpm: Int, key: String, updatedAt: Int64) -> String {
        var parts: [String] = []
        if takeCount == 0 {
            parts.append("No recordings")
        } else {
            let sec = totalMs / 1000
            let duration = String(format: "%d:%02d", sec / 60, sec % 60)
            parts.append("\(takeCount) take\(takeCount == 1 ? "" : "s") · \(duration)")
        }
        if bpm > 0 {
            parts.append("\(bpm) BPM")
        }
        if !key.isEmpty {
            parts.append(key)
        }
        let date = Date(timeIntervalSince1970: Double(updatedAt) / 1000)
        let formatter = RelativeDateTimeFormatter()
        formatter.unitsStyle = .short
        parts.append(formatter.localizedString(for: date, relativeTo: Date()))
        return parts.joined(separator: " · ")
    }

    private func formatBytes(_ bytes: Int64) -> String {
        let formatter = ByteCountFormatter()
        formatter.allowedUnits = [.useMB, .useKB, .useBytes]
        formatter.countStyle = .file
        return formatter.string(fromByteCount: bytes)
    }
}
