import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Full Settings view wired to real persisted `AppSettings` via `state.settingsStore`.
public struct SettingsView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette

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
                    .accessibilityLabel("Overdub latency offset")
                    .accessibilityValue("\(state.settings.latencyMs) milliseconds")
                    Text("Raise it if your overdubs come in late when you play them with the backing.")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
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
                .tint(palette.primary)
                // The menu keeps the color it was made with, so another theme needs a new one.
                .id(palette.primary)

                Toggle("Light keys while music plays", isOn: Binding(
                    get: { state.settings.showNotesOnKeys },
                    set: { v in state.settingsStore.update { $0.showNotesOnKeys = v } }
                ))
            }

            Section("Backup") {
                Button {
                    state.push(.backup)
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Backup & restore")
                                .foregroundColor(palette.onSurface)
                            Text(backupSummary.text)
                                .font(.caption)
                                .foregroundColor(backupSummary.isProblem ? palette.error : palette.onSurfaceVariant)
                        }
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.caption2)
                            .foregroundColor(palette.onSurfaceVariant)
                            .accessibilityHidden(true)
                    }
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
                            .accessibilityHidden(true)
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
                    Text(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "–")
                        .foregroundColor(palette.onSurfaceVariant)
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var backupSummary: (text: String, isProblem: Bool) {
        let active = BackupService.active(state.settings)
        if active.isEmpty { return ("Off. Your recordings are only on this phone.", false) }
        let (folder, webDav) = (state.settings.folder, state.settings.webDav)
        let runs = active.map { $0 == .folder ? (folder.lastAt, folder.lastOk) : (webDav.lastAt, webDav.lastOk) }
        if runs.contains(where: { $0.0 > 0 && !$0.1 }) { return ("The last backup didn't work.", true) }
        guard let last = runs.map(\.0).max(), last > 0 else { return ("No backup has run yet.", false) }
        let date = Date(timeIntervalSince1970: Double(last) / 1000)
        return ("Last backup \(date.formatted(date: .abbreviated, time: .shortened))", false)
    }
}
