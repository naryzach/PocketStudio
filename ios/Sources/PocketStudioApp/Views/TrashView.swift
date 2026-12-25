import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct TrashView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) var dismiss

    public init() {}

    private var trashedIdeas: [Idea] {
        return state.repository.ideas.filter { $0.deletedAt != nil }
            .sorted(by: { ($0.deletedAt ?? 0) > ($1.deletedAt ?? 0) })
    }

    public var body: some View {
        NavigationStack {
            Group {
                if trashedIdeas.isEmpty {
                    VStack(spacing: 12) {
                        Image(systemName: "trash")
                            .font(.system(size: 48))
                            .foregroundColor(.secondary)
                        Text("Trash is empty")
                            .font(.headline)
                            .foregroundColor(.secondary)
                        Text("Sessions you move to trash will appear here.")
                            .font(.subheadline)
                            .foregroundColor(.secondary)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    List {
                        ForEach(trashedIdeas) { idea in
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(idea.title)
                                        .font(.headline)
                                    Spacer()
                                    if idea.bpm > 0 {
                                        Text("\(idea.bpm) BPM")
                                            .font(.caption2)
                                            .padding(.horizontal, 6)
                                            .padding(.vertical, 2)
                                            .background(Color.secondary.opacity(0.15))
                                            .cornerRadius(4)
                                    }
                                }
                                if !idea.lyrics.isEmpty {
                                    Text(Chords.stripChords(idea.lyrics))
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                        .lineLimit(1)
                                }
                                HStack(spacing: 16) {
                                    Button {
                                        state.repository.restoreIdea(id: idea.id)
                                    } label: {
                                        Label("Restore", systemImage: "arrow.uturn.backward")
                                            .font(.caption)
                                    }
                                    .buttonStyle(.bordered)

                                    Button(role: .destructive) {
                                        state.repository.deleteIdea(id: idea.id, permanently: true)
                                    } label: {
                                        Label("Delete forever", systemImage: "trash.fill")
                                            .font(.caption)
                                    }
                                    .buttonStyle(.borderedProminent)
                                    .tint(.red)
                                }
                                .padding(.top, 4)
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
            }
            .navigationTitle("Trash")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Done") {
                        dismiss()
                    }
                }
            }
        }
    }
}
