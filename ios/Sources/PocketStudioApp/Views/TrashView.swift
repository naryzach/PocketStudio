import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct TrashView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette

    public init() {}

    private var trashedIdeas: [Idea] {
        state.repository.ideas.filter { $0.deletedAt != nil }
            .sorted { ($0.deletedAt ?? 0) > ($1.deletedAt ?? 0) }
    }

    public var body: some View {
        Group {
            if trashedIdeas.isEmpty {
                VStack(spacing: 12) {
                    Image(systemName: "trash")
                        .font(.system(size: 46))
                        .foregroundColor(palette.onSurfaceVariant)
                    Text("Trash is empty")
                        .font(.headline)
                        .foregroundColor(palette.onSurface)
                    Text("Sessions you move to trash will appear here.")
                        .font(.subheadline)
                        .foregroundColor(palette.onSurfaceVariant)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List {
                    ForEach(trashedIdeas) { idea in
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(idea.title)
                                    .font(.headline)
                                    .foregroundColor(palette.onSurface)
                                Spacer()
                                if idea.bpm > 0 {
                                    Text("\(idea.bpm) BPM")
                                        .font(.caption2)
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(palette.surfaceContainerHigh)
                                        .clipShape(RoundedRectangle(cornerRadius: 4))
                                }
                            }
                            if !idea.lyrics.isEmpty {
                                Text(Chords.stripChords(idea.lyrics))
                                    .font(.caption)
                                    .foregroundColor(palette.onSurfaceVariant)
                                    .lineLimit(1)
                            }
                            HStack(spacing: 14) {
                                Button {
                                    state.repository.restoreIdea(id: idea.id)
                                } label: {
                                    Label("Restore", systemImage: "arrow.uturn.backward")
                                        .font(.caption.weight(.semibold))
                                }
                                .buttonStyle(.bordered)

                                Button(role: .destructive) {
                                    state.repository.deleteIdea(id: idea.id, permanently: true)
                                } label: {
                                    Label("Delete forever", systemImage: "trash.fill")
                                        .font(.caption.weight(.semibold))
                                }
                                .buttonStyle(.borderedProminent)
                                .tint(palette.error)
                            }
                            .padding(.top, 4)
                        }
                        .padding(.vertical, 4)
                    }
                }
                .scrollContentBackground(.hidden)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Trash")
        .navigationBarTitleDisplayMode(.inline)
    }
}
