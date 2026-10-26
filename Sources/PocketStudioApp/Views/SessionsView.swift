import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct SessionsView: View {
    @EnvironmentObject var state: AppState
    @State private var searchText = ""
    @State private var showFavoritesOnly = false
    @State private var showSettings = false
    @State private var selectedIdea: Idea? = nil

    public init() {}

    private var activeIdeas: [Idea] {
        return state.repository.ideas.filter { $0.deletedAt == nil }
            .filter { !showFavoritesOnly || $0.favorite }
            .filter { searchText.isEmpty || $0.title.localizedCaseInsensitiveContains(searchText) || $0.lyrics.localizedCaseInsensitiveContains(searchText) }
            .sorted(by: { $0.updatedAt > $1.updatedAt })
    }

    public var body: some View {
        List {
            Section {
                ForEach(activeIdeas) { idea in
                    Button {
                        state.activeIdeaId = idea.id
                        selectedIdea = idea
                    } label: {
                        ideaRow(idea)
                    }
                    .swipeActions(edge: .trailing) {
                        Button(role: .destructive) {
                            state.repository.deleteIdea(id: idea.id, permanently: false)
                        } label: {
                            Label("Trash", systemImage: "trash")
                        }
                    }
                    .swipeActions(edge: .leading) {
                        Button {
                            var updated = idea
                            updated.favorite.toggle()
                            state.repository.upsertIdea(updated)
                        } label: {
                            Label("Favorite", systemImage: idea.favorite ? "star.slash" : "star.fill")
                        }
                        .tint(.yellow)
                    }
                }
            }
        }
        .searchable(text: $searchText, prompt: "Search ideas, lyrics, tags")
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
                        showFavoritesOnly.toggle()
                    } label: {
                        Image(systemName: showFavoritesOnly ? "star.fill" : "star")
                            .foregroundColor(showFavoritesOnly ? .yellow : .accentColor)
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
    }

    private func ideaRow(_ idea: Idea) -> some View {
        let takesCount = state.repository.takes.filter { $0.ideaId == idea.id }.count
        let preview = Chords.stripChords(idea.lyrics).trimmingCharacters(in: .whitespacesAndNewlines)

        return VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(idea.title.isEmpty ? "Untitled Idea" : idea.title)
                    .font(.headline)
                    .foregroundColor(.primary)
                if idea.favorite {
                    Image(systemName: "star.fill")
                        .foregroundColor(.yellow)
                        .font(.caption)
                }
                Spacer()
                if idea.bpm > 0 {
                    Text("\(idea.bpm) BPM")
                        .font(.caption2)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(Color.secondary.opacity(0.15))
                        .cornerRadius(4)
                }
                if !idea.musicalKey.isEmpty {
                    Text(idea.musicalKey)
                        .font(.caption2)
                        .bold()
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(Color.accentColor.opacity(0.15))
                        .cornerRadius(4)
                }
            }

            if !preview.isEmpty {
                Text(preview)
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                    .lineLimit(2)
            }

            HStack {
                Label("\(takesCount) takes", systemImage: "waveform")
                    .font(.caption)
                    .foregroundColor(.secondary)
                Spacer()
                Text(dateString(idea.updatedAt))
                    .font(.caption2)
                    .foregroundColor(.secondary)
            }
        }
        .padding(.vertical, 4)
    }

    private func dateString(_ millis: Int64) -> String {
        let date = Date(timeIntervalSince1970: Double(millis) / 1000.0)
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        formatter.timeStyle = .none
        return formatter.string(from: date)
    }
}
