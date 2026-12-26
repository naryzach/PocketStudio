import SwiftUI
import UniformTypeIdentifiers
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Where the library is copied to, when, and how it comes back.
public struct BackupView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette

    @State private var address = ""
    @State private var user = ""
    @State private var password = ""
    @State private var folderOnServer = "PocketStudio"
    @State private var showsFolderPicker = false
    @State private var notice: (text: String, isProblem: Bool)? = nil
    /// The certificate of a server that nobody vouches for, waiting for the user's decision.
    @State private var certificate: String? = nil
    @State private var found: (target: BackupTarget, files: [BackupFile])? = nil
    @State private var restoring: BackupFile? = nil

    public init() {}

    private var settings: AppSettings { state.settings }
    private var isBusy: Bool { state.job != nil }
    private var active: [BackupTarget] { BackupService.active(settings) }

    public var body: some View {
        Form {
            if let job = state.job { Section { JobRow(job) } }
            if let notice {
                Section {
                    Text(notice.text)
                        .font(.subheadline)
                        .foregroundColor(notice.isProblem ? palette.error : palette.onSurface)
                }
            }

            Section {
                Button("Back up now") { backUpNow() }
                    .disabled(active.isEmpty || isBusy)
            } footer: {
                Text(active.isEmpty
                     ? "Your recordings are only on this phone. Choose a place below."
                     : "Recordings that are there already are not sent again.")
            }

            folderSection
            serverSection
            whenSection
            restoreSection
        }
        .scrollDismissesKeyboard(.interactively)
        .scrollContentBackground(.hidden)
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Backup")
        .navigationBarTitleDisplayMode(.inline)
        .alert("Trust this server?", isPresented: Binding(get: { certificate != nil }, set: { if !$0 { certificate = nil } }), presenting: certificate) { print in
            Button("Trust it") { connect(trusting: print) }
            Button("Cancel", role: .cancel) {}
        } message: { print in
            Text("Nobody vouches for its certificate, which is normal for a home server. Only go on if this is your server's fingerprint:\n\n\(print)")
        }
        .confirmationDialog(
            restoring.map { "Backup from \($0.label)" } ?? "",
            isPresented: Binding(get: { restoring != nil }, set: { if !$0 { restoring = nil } }),
            titleVisibility: .visible,
            presenting: restoring
        ) { file in
            Button("Add what is missing here") { restore(file) }
            Button("Cancel", role: .cancel) {}
        } message: { _ in
            Text("Nothing on this phone is changed or deleted.")
        }
        .onAppear {
            address = settings.webDav.url
            user = settings.webDav.user
            password = state.backups.password
            folderOnServer = settings.webDav.folder.isEmpty ? "PocketStudio" : settings.webDav.folder
        }
        .fileImporter(isPresented: $showsFolderPicker, allowedContentTypes: [.folder], allowsMultipleSelection: false) { result in
            choose(result)
        }
    }

    // MARK: - Places

    @ViewBuilder
    private func status(at: Int64, ok: Bool, message: String) -> some View {
        if at > 0 {
            let when = Date(timeIntervalSince1970: Double(at) / 1000).formatted(date: .abbreviated, time: .shortened)
            Text("\(ok ? "Last backup" : "Failed on") \(when). \(message)")
                .font(.caption)
                .foregroundColor(ok ? palette.onSurfaceVariant : palette.error)
        }
    }

    private var folderSection: some View {
        Section {
            if settings.folder.isSetUp {
                Toggle("Back up to \(settings.folder.label)", isOn: Binding(
                    get: { settings.folder.enabled },
                    set: { on in state.settingsStore.update { $0.folder.enabled = on } }
                ))
                status(at: settings.folder.lastAt, ok: settings.folder.lastOk, message: settings.folder.lastMessage)
            }
            Button(settings.folder.isSetUp ? "Choose another folder" : "Choose a folder") { showsFolderPicker = true }
                .disabled(isBusy)
        } header: {
            Text("iCloud Drive or a folder")
        } footer: {
            Text("Any folder of the Files app works. One on this phone doesn't help when the phone is lost.")
        }
    }

    private var serverSection: some View {
        Section {
            if settings.webDav.isSetUp {
                Toggle("Back up to this server", isOn: Binding(
                    get: { settings.webDav.enabled },
                    set: { on in state.settingsStore.update { $0.webDav.enabled = on } }
                ))
                status(at: settings.webDav.lastAt, ok: settings.webDav.lastOk, message: settings.webDav.lastMessage)
            }
            TextField(String("https://nas.example.com:8443"), text: $address)
                .accessibilityLabel("Server address")
                .keyboardType(.URL)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            TextField("Username", text: $user)
                .accessibilityLabel("Username")
                .textContentType(.username)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            SecureField("Password", text: $password)
                .accessibilityLabel("Password")
            TextField("Folder on server", text: $folderOnServer)
                .accessibilityLabel("Folder on server")
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if address.lowercased().hasPrefix("http://") {
                Text("This address isn't encrypted (http), so your password could be read on the way. Use https.")
                    .font(.caption)
                    .foregroundColor(palette.error)
            }
            Button("Test connection & save") { connect() }
                .disabled(address.isEmpty || isBusy)
        } header: {
            Text("NAS or WebDAV server")
        } footer: {
            Text("Synology, QNAP, TrueNAS, Nextcloud, SFTPGo and others. The Android app can use the same folder.")
        }
    }

    private var whenSection: some View {
        Section {
            Picker("When", selection: Binding(
                get: { settings.autoBackup },
                set: { when in state.settingsStore.update { $0.autoBackup = when } }
            )) {
                ForEach(AutoBackup.allCases) { Text($0.label).tag($0) }
            }
            .pickerStyle(.navigationLink)
            Toggle("Only on Wi-Fi", isOn: Binding(
                get: { settings.wifiOnly },
                set: { on in state.settingsStore.update { $0.wifiOnly = on } }
            ))
        } header: {
            Text("Automatic backups")
        } footer: {
            if settings.autoBackup != .off {
                Text("iOS doesn't let an app start by itself at a set time. Pocket Studio makes the backup when you open it or save a recording.")
            }
        }
    }

    // MARK: - Restoring

    @ViewBuilder
    private var restoreSection: some View {
        let places = BackupTarget.allCases.filter { $0 == .folder ? settings.folder.isSetUp : settings.webDav.isSetUp }
        if !places.isEmpty {
            Section("Restore") {
                ForEach(places) { place in
                    Button("Show backups: \(place.label)") { show(place) }
                        .disabled(isBusy)
                    if let found, found.target == place {
                        if found.files.isEmpty {
                            Text("There are no backups yet.")
                                .foregroundColor(palette.onSurfaceVariant)
                        }
                        ForEach(found.files) { file in
                            Button { restoring = file } label: {
                                Label(file.label, systemImage: "clock.arrow.circlepath")
                            }
                            .disabled(isBusy)
                        }
                    }
                }
            }
        }
    }

    private func show(_ place: BackupTarget) {
        notice = nil
        Task {
            do {
                let files = try await state.run("Looking for backups…") { [backups = state.backups] _ in try await backups.lists(in: place) }
                found = (place, files)
            } catch {
                notice = (BackupService.reason(error), true)
            }
        }
    }

    private func restore(_ file: BackupFile) {
        guard let place = found?.target else { return }
        notice = nil
        Task {
            do {
                let report = try await state.run("Restoring…") { [backups = state.backups] tell in
                    try await backups.restore(file, from: place, progress: tell)
                }
                notice = (report.text, report.failed > 0)
            } catch {
                notice = (BackupService.reason(error), true)
            }
        }
    }

    // MARK: - Setting up and backing up

    private func choose(_ result: Result<[URL], Error>) {
        do {
            guard let folder = try result.get().first else { return }
            let bookmark = try FolderDestination.bookmark(for: folder)
            state.settingsStore.update {
                $0.folder = FolderTarget(enabled: true, bookmark: bookmark, label: folder.lastPathComponent)
            }
            found = nil
            notice = ("Backups go to \(folder.lastPathComponent) now.", false)
        } catch {
            notice = ("That folder can't be used. \(error.localizedDescription)", true)
        }
    }

    private func connect(trusting: String? = nil) {
        Keyboard.close()
        notice = nil
        var next = settings
        let typed = address.trimmingCharacters(in: .whitespacesAndNewlines)
        next.webDav = WebDavTarget(
            enabled: true,
            url: typed,
            user: user.trimmingCharacters(in: .whitespacesAndNewlines),
            folder: folderOnServer.trimmingCharacters(in: .whitespacesAndNewlines),
            // A certificate that was accepted for one server says nothing about another one.
            trustedCertSha256: trusting ?? (typed == settings.webDav.url ? settings.webDav.trustedCertSha256 : "")
        )
        let chosen = next
        let password = password
        Task {
            do {
                let label = try await state.run("Trying the server…") { [backups = state.backups] _ in
                    let place = try backups.destination(.webdav, settings: chosen, password: password)
                    try await place.check()
                    return place.label
                }
                guard state.backups.setPassword(password) else {
                    notice = ("The connection works, but the password could not be stored in the keychain.", true)
                    return
                }
                state.settingsStore.update { $0.webDav = chosen.webDav }
                found = nil
                notice = ("Connected. Backups go to \(label).", false)
            } catch BackupError.certificate(let reason) {
                do {
                    certificate = try await PinnedTls.fetchFingerprint(of: WebDavDestination.parse(chosen.webDav.url))
                } catch {
                    notice = (reason, true)
                }
            } catch {
                notice = (BackupService.reason(error), true)
            }
        }
    }

    private func backUpNow() {
        notice = nil
        Task {
            do {
                let outcomes = try await state.run("Backing up…") { [backups = state.backups] tell in await backups.run(progress: tell) }
                let failed = outcomes.values.contains { if case .failed = $0 { return true } else { return false } }
                notice = (
                    BackupTarget.allCases.compactMap { place in outcomes[place].map { "\(place.label): \($0.text)" } }.joined(separator: "\n"),
                    failed
                )
                found = nil
            } catch {
                notice = (BackupService.reason(error), true)
            }
        }
    }
}
