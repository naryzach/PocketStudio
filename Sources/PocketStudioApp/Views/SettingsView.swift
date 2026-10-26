import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct SettingsView: View {
    @Environment(\.dismiss) var dismiss
    @EnvironmentObject var state: AppState

    @State private var webDavUrl = ""
    @State private var webDavUser = ""
    @State private var webDavPass = ""
    @State private var showTrash = false

    public init() {}

    private var trashedIdeas: [Idea] {
        return state.repository.ideas.filter { $0.deletedAt != nil }
    }

    public var body: some View {
        List {
            Section("Audio & Recording") {
                Toggle("Keep screen on while recording", isOn: .constant(true))
                Toggle("Show notifications while recording/playing", isOn: .constant(true))
            }

            Section("Notation & Keys") {
                Toggle("Light keys while music plays", isOn: .constant(true))
            }

            Section("Backup") {
                TextField("WebDAV URL (e.g. https://nas/dav)", text: $webDavUrl)
                TextField("Username", text: $webDavUser)
                SecureField("Password", text: $webDavPass)
                Button("Backup Now") {
                    state.repository.save()
                }
            }

            Section("Trash") {
                Button {
                    showTrash = true
                } label: {
                    HStack {
                        Text("View Trash")
                        Spacer()
                        Text("\(trashedIdeas.count) ideas")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }
            }

            Section("Storage & About") {
                HStack {
                    Text("Total Ideas")
                    Spacer()
                    Text("\(state.repository.ideas.count)")
                        .foregroundColor(.secondary)
                }
                HStack {
                    Text("Total Takes")
                    Spacer()
                    Text("\(state.repository.takes.count)")
                        .foregroundColor(.secondary)
                }
                HStack {
                    Text("Version")
                    Spacer()
                    Text("1.0.0 (Swift iOS)")
                        .foregroundColor(.secondary)
                }
            }
        }
        .navigationTitle("Settings")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { dismiss() }
            }
        }
        .sheet(isPresented: $showTrash) {
            NavigationStack {
                TrashView()
            }
        }
    }
}

public struct TrashView: View {
    @Environment(\.dismiss) var dismiss
    @EnvironmentObject var state: AppState

    private var trashedIdeas: [Idea] {
        return state.repository.ideas.filter { $0.deletedAt != nil }
    }

    public var body: some View {
        List {
            if trashedIdeas.isEmpty {
                Text("Trash is empty.")
                    .foregroundColor(.secondary)
            } else {
                ForEach(trashedIdeas) { idea in
                    HStack {
                        VStack(alignment: .leading) {
                            Text(idea.title)
                                .font(.headline)
                        }
                        Spacer()
                        Button("Restore") {
                            state.repository.restoreIdea(id: idea.id)
                        }
                        .buttonStyle(.bordered)
                    }
                    .swipeActions(edge: .trailing) {
                        Button(role: .destructive) {
                            state.repository.deleteIdea(id: idea.id, permanently: true)
                        } label: {
                            Label("Delete", systemImage: "trash.fill")
                        }
                    }
                }
            }
        }
        .navigationTitle("Trash")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { dismiss() }
            }
        }
    }
}
