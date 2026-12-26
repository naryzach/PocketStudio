import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct SessionsView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.horizontalSizeClass) var sizeClass

    @State private var searchText = ""
    @State private var showFavoritesOnly = false
    @State private var pickedTag: String? = nil

    public init() {}

    private var allIdeas: [Idea] { state.repository.ideas }

    /// The last session with the picked tag may be gone, and its chip with it.
    private var selectedTag: String? {
        availableTags.contains { $0.tag == pickedTag } ? pickedTag : nil
    }

    private var activeIdeas: [Idea] {
        let selectedTag = selectedTag
        return allIdeas.filter { $0.deletedAt == nil }
            .filter { !showFavoritesOnly || $0.favorite }
            .filter { idea in
                guard let t = selectedTag else { return true }
                return Self.tags(of: idea).contains(t)
            }
            .filter {
                searchText.isEmpty ||
                $0.title.localizedCaseInsensitiveContains(searchText) ||
                $0.lyrics.localizedCaseInsensitiveContains(searchText) ||
                $0.notes.localizedCaseInsensitiveContains(searchText) ||
                $0.tagsCsv.localizedCaseInsensitiveContains(searchText)
            }
            .sorted { $0.updatedAt > $1.updatedAt }
    }

    private var availableTags: [(tag: String, count: Int)] {
        var counts: [String: Int] = [:]
        for idea in allIdeas where idea.deletedAt == nil {
            for tag in Self.tags(of: idea) { counts[tag, default: 0] += 1 }
        }
        return counts.map { ($0.key, $0.value) }.sorted { $0.tag < $1.tag }
    }

    private var storageSummary: (count: Int, bytes: Int64) {
        let takes = state.repository.takes
        return (takes.count, takes.reduce(0) { $0 + $1.sizeBytes })
    }

    public var body: some View {
        ScrollView {
            VStack(spacing: 12) {
                if state.isRecording {
                    Button {
                        state.push(.record(ideaId: nil))
                    } label: {
                        HStack(spacing: 10) {
                            SwiftUI.Circle()
                                .fill(palette.record)
                                .frame(width: 10, height: 10)
                            Text("A recording is in progress. Tap to return to it.")
                                .font(.subheadline.weight(.semibold))
                                .foregroundColor(palette.record)
                                .multilineTextAlignment(.leading)
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.caption)
                                .foregroundColor(palette.record)
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(palette.recordContainer)
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .padding(.horizontal, 16)
                    .padding(.top, 4)
                }

                if !availableTags.isEmpty || showFavoritesOnly || allIdeas.contains(where: { $0.favorite }) {
                    filterChipsBar
                }

                if activeIdeas.isEmpty {
                    emptyStateView
                        .padding(.top, 44)
                } else {
                    if sizeClass == .regular {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 320), spacing: 14)], spacing: 14) {
                            ForEach(activeIdeas) { idea in ideaCard(idea) }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 6)
                    } else {
                        LazyVStack(spacing: 12) {
                            ForEach(activeIdeas) { idea in ideaCard(idea) }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 6)
                    }

                    if storageSummary.count > 0 {
                        Text("\(storageSummary.count) recording\(storageSummary.count == 1 ? "" : "s") · \(formatBytes(storageSummary.bytes)) on this device")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                            .frame(maxWidth: .infinity, alignment: .center)
                            .padding(.vertical, 12)
                    }
                }
            }
        }
        .background(palette.background.ignoresSafeArea())
        .searchable(text: $searchText, prompt: "Search titles, lyrics, notes, tags")
        .navigationTitle("Sessions")
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button {
                    state.push(.settings)
                } label: {
                    Image(systemName: "gearshape")
                }
                .accessibilityLabel("Settings")
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                HStack(spacing: 14) {
                    Button {
                        state.push(.midiController)
                    } label: {
                        Image(systemName: "antenna.radiowaves.left.and.right")
                    }
                    .accessibilityLabel("MIDI Out")

                    Button {
                        state.push(.trash)
                    } label: {
                        Image(systemName: "trash")
                    }
                    .accessibilityLabel("Trash")

                    Button {
                        let newIdea = state.createNewIdea()
                        state.push(.idea(newIdea.id))
                    } label: {
                        Image(systemName: "plus")
                            .font(.system(size: 16, weight: .bold))
                    }
                    .accessibilityLabel("New Session")
                }
            }
        }
    }

    private var filterChipsBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                StudioChip("Favorites", selected: showFavoritesOnly, icon: showFavoritesOnly ? "star.fill" : "star") {
                    showFavoritesOnly.toggle()
                }

                ForEach(availableTags, id: \.tag) { item in
                    let isSelected = selectedTag == item.tag
                    StudioChip("#\(item.tag)  \(item.count)", selected: isSelected) {
                        pickedTag = isSelected ? nil : item.tag
                    }
                }
            }
            .padding(.horizontal, 16)
        }
    }

    private func ideaCard(_ idea: Idea) -> some View {
        let takes = state.repository.takes.filter { $0.ideaId == idea.id }
        let totalMs = takes.reduce(0) { $0 + $1.durationMs }
        let lyricsPreview = Chords.stripChords(idea.lyrics).replacingOccurrences(of: "\n", with: " ").trimmingCharacters(in: .whitespaces)
        let peaks = takes.first.map { StudioRepository.decodePeaks($0.peaks) } ?? []
        let tags = Self.tags(of: idea)

        return Button {
            state.activeIdeaId = idea.id
            state.push(.idea(idea.id))
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(idea.title.isEmpty ? "Untitled" : idea.title)
                        .font(.headline)
                        .foregroundColor(palette.onSurface)
                        .lineLimit(1)

                    Text(metaDescription(takeCount: takes.count, totalMs: totalMs, bpm: idea.bpm, key: idea.musicalKey, updatedAt: idea.updatedAt))
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .lineLimit(1)
                }
                .padding(.trailing, 36)

                if !peaks.isEmpty {
                    miniWaveform(peaks)
                }

                if !lyricsPreview.isEmpty {
                    Text(lyricsPreview)
                        .font(.subheadline)
                        .foregroundColor(palette.onSurfaceVariant)
                        .lineLimit(1)
                }

                if !tags.isEmpty {
                    Text(tags.map { "#\($0)" }.joined(separator: "  "))
                        .font(.caption2.weight(.bold))
                        .foregroundColor(palette.primary)
                        .lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(palette.surfaceContainerLow)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous)
                    .stroke(palette.outlineVariant.opacity(0.45), lineWidth: 0.5)
            )
            .accessibilityElement(children: .combine)
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button {
                toggleFavorite(idea)
            } label: {
                Label(idea.favorite ? "Unfavorite" : "Favorite", systemImage: idea.favorite ? "star.slash" : "star")
            }

            Button {
                state.activeIdeaId = idea.id
                state.push(.studio(idea.id))
            } label: {
                Label("Open in Studio", systemImage: "slider.horizontal.3")
            }

            Button(role: .destructive) {
                state.repository.deleteIdea(id: idea.id, permanently: false)
            } label: {
                Label("Move to Trash", systemImage: "trash")
            }
        }
        // Beside the card and not inside it, as a button in a button is hard to hit and VoiceOver can't find it.
        .overlay(alignment: .topTrailing) {
            Button {
                toggleFavorite(idea)
            } label: {
                Image(systemName: idea.favorite ? "star.fill" : "star")
                    .foregroundColor(idea.favorite ? palette.warn : palette.onSurfaceVariant.opacity(0.6))
                    .font(.system(size: 18))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(idea.favorite ? "Unfavorite \(idea.title)" : "Favorite \(idea.title)")
            .padding(4)
        }
    }

    private func toggleFavorite(_ idea: Idea) {
        state.repository.updateIdea(id: idea.id) { $0.favorite.toggle() }
    }

    private static func tags(of idea: Idea) -> [String] {
        var seen = Set<String>()
        return idea.tagsCsv.split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty && seen.insert($0).inserted }
    }

    private func miniWaveform(_ peaks: [Float]) -> some View {
        Canvas { context, size in
            let bars = Waveform.bars(peaks, count: 48)
            let step = size.width / CGFloat(bars.count)
            for (i, amp) in bars.enumerated() {
                let tall = max(3, CGFloat(amp) * size.height)
                let bar = CGRect(x: CGFloat(i) * step + 1, y: (size.height - tall) / 2, width: max(1, step - 2), height: tall)
                context.fill(Path(roundedRect: bar, cornerRadius: 1.5), with: .color(palette.wavePlayed.opacity(0.75)))
            }
        }
        .frame(height: 24)
        .accessibilityHidden(true)
    }

    private var emptyStateView: some View {
        VStack(spacing: 12) {
            Image(systemName: "music.note.list")
                .font(.system(size: 46))
                .foregroundColor(palette.onSurfaceVariant)
            Text(searchText.isEmpty && selectedTag == nil && !showFavoritesOnly ? "No sessions yet" : "Nothing matches")
                .font(.headline)
                .foregroundColor(palette.onSurface)
            Text(searchText.isEmpty && selectedTag == nil && !showFavoritesOnly
                 ? "Tap the red circle to record audio, or '+' to create a new session."
                 : "Try a different search or clear the filters.")
                .font(.subheadline)
                .foregroundColor(palette.onSurfaceVariant)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 32)
        }
        .frame(maxWidth: .infinity)
    }

    private func metaDescription(takeCount: Int, totalMs: Int64, bpm: Int, key: String, updatedAt: Int64) -> String {
        var parts: [String] = []
        if takeCount == 0 {
            parts.append("No recordings")
        } else {
            parts.append("\(takeCount) take\(takeCount == 1 ? "" : "s") · \(formatClock(totalMs))")
        }
        if bpm > 0 { parts.append("\(bpm) BPM") }
        if !key.isEmpty { parts.append(key) }
        // Right after a change this would say "in 0 seconds".
        let date = Date(timeIntervalSince1970: Double(updatedAt) / 1000)
        parts.append(date.timeIntervalSinceNow > -60 ? "just now" : Self.ago.localizedString(for: date, relativeTo: Date()))
        return parts.joined(separator: " · ")
    }

    private static let ago: RelativeDateTimeFormatter = {
        let formatter = RelativeDateTimeFormatter()
        formatter.unitsStyle = .short
        return formatter
    }()

    private func formatBytes(_ bytes: Int64) -> String {
        let formatter = ByteCountFormatter()
        formatter.allowedUnits = [.useMB, .useKB, .useBytes]
        formatter.countStyle = .file
        return formatter.string(fromByteCount: bytes)
    }
}
