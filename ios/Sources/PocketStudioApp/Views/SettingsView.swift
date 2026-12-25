import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Full Settings view wired to real persisted `AppSettings` via `state.settingsStore`.
public struct SettingsView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette

    @State private var webDavPass: String = ""
    @State private var backupStatus: String? = nil

    public init() {}

    private var trashedCount: Int {
        state.repository.ideas.filter { $0.deletedAt != nil }.count
    }

    public var body: some View {
        List {
            // Appearance
            Section("Appearance") {
                Picker("Theme", selection: Binding(
                    get: { state.settings.theme },
                    set: { mode in state.settingsStore.update { $0.theme = mode } }
                )) {
                    ForEach(ThemeMode.allCases) { mode in
                        Text(mode.label).tag(mode)
                    }
                }
                .pickerStyle(.segmented)
            }

            // Audio & Recording
            Section("Audio & Recording") {
                Picker("Sample Rate", selection: Binding(
                    get: { state.settings.sampleRate },
                    set: { rate in state.settingsStore.update { $0.sampleRate = rate } }
                )) {
                    Text("48 kHz (Studio)").tag(48000)
                    Text("44.1 kHz (CD)").tag(44100)
                }

                Stepper("Default BPM: \(state.settings.bpm)", value: Binding(
                    get: { state.settings.bpm },
                    set: { v in state.settingsStore.update { $0.bpm = v } }
                ), in: 40...240)

                Stepper("Count-in beats: \(state.settings.countInBeats)", value: Binding(
                    get: { state.settings.countInBeats },
                    set: { v in state.settingsStore.update { $0.countInBeats = v } }
                ), in: 0...8)

                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Overdub Latency Offset")
                        Spacer()
                        Text("\(state.settings.latencyMs) ms")
                            .font(.caption.monospacedDigit())
                            .foregroundColor(palette.onSurfaceVariant)
                    }
                    Slider(value: Binding(
                        get: { Double(state.settings.latencyMs) },
                        set: { v in state.settingsStore.update { $0.latencyMs = Int(v) } }
                    ), in: -100...250, step: 5)
                    .tint(palette.primary)
                }

                Toggle("Keep screen on while recording", isOn: Binding(
                    get: { state.settings.keepScreenOn },
                    set: { v in state.settingsStore.update { $0.keepScreenOn = v } }
                ))
            }

            // Instruments & Notation
            Section("Instruments & Notation") {
                Picker("Default Sound", selection: Binding(
                    get: { state.settings.keySound },
                    set: { s in state.settingsStore.update { $0.keySound = s } }
                )) {
                    ForEach(KeySound.allCases) { s in
                        Text(s.label).tag(s)
                    }
                }

                Toggle("Light keys while music plays", isOn: Binding(
                    get: { state.settings.showNotesOnKeys },
                    set: { v in state.settingsStore.update { $0.showNotesOnKeys = v } }
                ))
            }

            // Backup (Local Folder + WebDAV)
            Section("Backup") {
                Picker("Auto-backup", selection: Binding(
                    get: { state.settings.autoBackup },
                    set: { v in state.settingsStore.update { $0.autoBackup = v } }
                )) {
                    ForEach(AutoBackup.allCases) { a in
                        Text(a.label).tag(a)
                    }
                }

                Toggle("Wi-Fi only", isOn: Binding(
                    get: { state.settings.wifiOnly },
                    set: { v in state.settingsStore.update { $0.wifiOnly = v } }
                ))

                Toggle("Local folder backup", isOn: Binding(
                    get: { state.settings.folder.enabled },
                    set: { v in
                        state.settingsStore.update {
                            $0.folder.enabled = v
                            if $0.folder.path.isEmpty {
                                $0.folder.path = state.repository.baseDirectory.appendingPathComponent("Backups").path
                                $0.folder.label = "PocketStudio/Backups"
                            }
                        }
                    }
                ))

                Toggle("WebDAV server", isOn: Binding(
                    get: { state.settings.webDav.enabled },
                    set: { v in state.settingsStore.update { $0.webDav.enabled = v } }
                ))

                if state.settings.webDav.enabled {
                    TextField("WebDAV URL (e.g. https://nas/dav)", text: Binding(
                        get: { state.settings.webDav.url },
                        set: { v in state.settingsStore.update { $0.webDav.url = v } }
                    ))
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)

                    TextField("Folder", text: Binding(
                        get: { state.settings.webDav.folder },
                        set: { v in state.settingsStore.update { $0.webDav.folder = v } }
                    ))
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)

                    TextField("Username", text: Binding(
                        get: { state.settings.webDav.user },
                        set: { v in state.settingsStore.update { $0.webDav.user = v } }
                    ))
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)

                    SecureField("Password", text: $webDavPass)
                }

                Button {
                    runLocalBackup()
                } label: {
                    Label("Back Up Library Now", systemImage: "externaldrive.badge.checkmark")
                        .foregroundColor(palette.primary)
                }

                if let status = backupStatus {
                    Text(status)
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                }
            }

            // Trash
            Section("Trash") {
                Button {
                    state.push(.trash)
                } label: {
                    HStack {
                        Text("View Trash")
                            .foregroundColor(palette.onSurface)
                        Spacer()
                        Text("\(trashedCount) session\(trashedCount == 1 ? "" : "s")")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                        Image(systemName: "chevron.right")
                            .font(.caption2)
                            .foregroundColor(palette.onSurfaceVariant)
                    }
                }
            }

            // Storage & About
            Section("Storage & About") {
                HStack {
                    Text("Total Sessions")
                    Spacer()
                    Text("\(state.repository.ideas.filter { $0.deletedAt == nil }.count)")
                        .foregroundColor(palette.onSurfaceVariant)
                }
                HStack {
                    Text("Total Takes")
                    Spacer()
                    Text("\(state.repository.takes.count)")
                        .foregroundColor(palette.onSurfaceVariant)
                }
                HStack {
                    Text("Version")
                    Spacer()
                    Text("0.4.1")
                        .foregroundColor(palette.onSurfaceVariant)
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func runLocalBackup() {
        state.repository.save()
        let backupDir = state.repository.baseDirectory.appendingPathComponent("Backups", isDirectory: true)
        try? FileManager.default.createDirectory(at: backupDir, withIntermediateDirectories: true)
        let stamp = ISO8601DateFormatter().string(from: Date()).replacingOccurrences(of: ":", with: "-")
        let dest = backupDir.appendingPathComponent("library-\(stamp).json")
        let src = state.repository.baseDirectory.appendingPathComponent("library.json")
        if let data = try? Data(contentsOf: src) {
            try? data.write(to: dest, options: .atomic)
            let now = Int64(Date().timeIntervalSince1970 * 1000)
            state.settingsStore.update {
                $0.folder.lastAt = now
                $0.folder.lastOk = true
                $0.folder.lastMessage = "Saved \(dest.lastPathComponent)"
            }
            backupStatus = "Backed up manifest to Backups/\(dest.lastPathComponent)"
        } else {
            backupStatus = "Library saved."
        }
    }
}
