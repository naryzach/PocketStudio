import Foundation
import CryptoKit

/// The two places the library can be copied to. Both can be in use at once.
public enum BackupTarget: String, CaseIterable, Identifiable, Sendable {
    case folder, webdav
    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .folder: return "iCloud Drive or a folder"
        case .webdav: return "NAS (WebDAV)"
        }
    }
}

/// Copies the library to the chosen places and brings it back.
///
/// Only recordings that aren't there yet are sent, and the list of ideas goes last, so that a list never speaks of
/// recordings that didn't arrive. Restoring only adds what is missing on the phone.
public final class BackupService: @unchecked Sendable {
    public enum Outcome: Equatable, Sendable {
        case saved(sent: Int, bytes: Int64, missing: Int, ideas: Int)
        case unchanged
        case failed(String)

        public var text: String {
            switch self {
            case .unchanged: return "Nothing is new since the last backup."
            case .failed(let reason): return reason
            case .saved(let sent, let bytes, let missing, let ideas):
                let size = ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
                let what = sent == 0 ? "All recordings were there already" : "Sent \(sent) recording\(sent == 1 ? "" : "s") (\(size))"
                let gone = missing == 0 ? "" : ", \(missing) missing on this phone"
                return "\(what)\(gone). \(ideas) session\(ideas == 1 ? "" : "s") in the list."
            }
        }
    }

    public struct RestoreReport: Equatable, Sendable {
        public var ideas = 0
        public var takes = 0
        public var recordings = 0
        public var failed = 0

        public var text: String {
            if ideas == 0, takes == 0, recordings == 0, failed == 0 { return "Everything in that backup is on this phone already." }
            var text = "Added \(ideas) session\(ideas == 1 ? "" : "s") and \(takes) take\(takes == 1 ? "" : "s"), with \(recordings) recording\(recordings == 1 ? "" : "s")."
            if failed > 0 { text += " \(failed) recording\(failed == 1 ? "" : "s") could not be fetched. Restore again to try once more." }
            return text
        }
    }

    static let keptLists = 15

    private let repository: StudioRepository
    private let settings: SettingsStore
    private let secrets: SecretStore
    private let connect: ((BackupTarget, AppSettings, String) throws -> BackupDestination)?

    /// - Parameter connect: takes the place of the real destinations in tests.
    public init(
        repository: StudioRepository,
        settings: SettingsStore,
        secrets: SecretStore = Keychain(),
        connect: ((BackupTarget, AppSettings, String) throws -> BackupDestination)? = nil
    ) {
        self.repository = repository
        self.settings = settings
        self.secrets = secrets
        self.connect = connect
    }

    public var password: String { secrets.read(SecretKeys.webDavPassword) ?? "" }

    @discardableResult
    public func setPassword(_ password: String) -> Bool { secrets.write(SecretKeys.webDavPassword, password) }

    public func destination(_ target: BackupTarget, settings: AppSettings, password: String? = nil) throws -> BackupDestination {
        let password = password ?? self.password
        if let connect { return try connect(target, settings, password) }
        switch target {
        case .folder:
            guard settings.folder.isSetUp else { throw BackupError.notSetUp }
            return FolderDestination(bookmark: settings.folder.bookmark, path: settings.folder.path, label: settings.folder.label)
        case .webdav:
            guard settings.webDav.isSetUp else { throw BackupError.notSetUp }
            return try WebDavDestination(
                address: settings.webDav.url, user: settings.webDav.user, password: password, folder: settings.webDav.folder,
                trustedCertSha256: settings.webDav.trustedCertSha256
            )
        }
    }

    public static func active(_ settings: AppSettings) -> [BackupTarget] {
        (settings.folder.isActive ? [.folder] : []) + (settings.webDav.isActive ? [.webdav] : [])
    }

    // MARK: - When

    /// Whether an automatic backup should run now. It is asked when the app opens, and after something changed.
    public static func isDue(_ settings: AppSettings, nowMs: Int64) -> Bool {
        guard settings.autoBackup != .off else { return false }
        return active(settings).contains { target in
            let (at, ok) = target == .folder
                ? (settings.folder.lastAt, settings.folder.lastOk)
                : (settings.webDav.lastAt, settings.webDav.lastOk)
            // A clock that was set back must not hold off the backups for ever.
            guard at > 0, nowMs >= at else { return true }
            let minutes = (nowMs - at) / 60_000
            if !ok { return minutes >= 15 }
            return settings.autoBackup == .daily ? minutes >= 20 * 60 : minutes >= 3
        }
    }

    // MARK: - Backing up

    private static func fingerprint(_ manifest: LibraryManifest) -> String {
        var manifest = manifest
        manifest.exportedAt = 0
        guard let text = try? ManifestCodec.encode(manifest) else { return "" }
        return SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    /// Backs up to every place that is switched on, or only to `target`. What happened is noted in the settings.
    public func run(
        only target: BackupTarget? = nil,
        onlyIfChanged: Bool = false,
        now: Date = Date(),
        progress: @escaping @Sendable (String) -> Void = { _ in }
    ) async -> [BackupTarget: Outcome] {
        var outcomes: [BackupTarget: Outcome] = [:]
        let chosen = await MainActor.run { settings.current }
        let manifest = repository.manifest(now: Int64(now.timeIntervalSince1970 * 1000))
        let print = Self.fingerprint(manifest)
        for place in Self.active(chosen) where target == nil || target == place {
            let last = place == .folder ? (chosen.folder.lastOk, chosen.folder.lastFingerprint) : (chosen.webDav.lastOk, chosen.webDav.lastFingerprint)
            if onlyIfChanged, last.0, !print.isEmpty, last.1 == print {
                outcomes[place] = .unchanged
                await note(place, now, ok: true, text: nil, print: print)
                continue
            }
            do {
                let result = try await backUp(manifest, to: destination(place, settings: chosen), now: now, progress: progress)
                outcomes[place] = result
                await note(place, now, ok: true, text: result.text, print: print)
            } catch {
                let reason = Self.reason(error)
                outcomes[place] = .failed(reason)
                await note(place, now, ok: false, text: reason, print: nil)
            }
        }
        return outcomes
    }

    @MainActor
    private func note(_ place: BackupTarget, _ now: Date, ok: Bool, text: String?, print: String?) {
        let at = Int64(now.timeIntervalSince1970 * 1000)
        settings.update { s in
            switch place {
            case .folder:
                s.folder.lastAt = at
                s.folder.lastOk = ok
                if let text { s.folder.lastMessage = text }
                if let print { s.folder.lastFingerprint = print }
            case .webdav:
                s.webDav.lastAt = at
                s.webDav.lastOk = ok
                if let text { s.webDav.lastMessage = text }
                if let print { s.webDav.lastFingerprint = print }
            }
        }
    }

    private static func size(of file: URL) -> Int64? {
        (try? FileManager.default.attributesOfItem(atPath: file.path)[.size] as? NSNumber)?.int64Value
    }

    private func sizes(_ place: BackupDestination, _ folder: String) async throws -> [String: Int64] {
        Dictionary(try await place.list(folder).map { ($0.name, $0.sizeBytes) }, uniquingKeysWith: { first, _ in first })
    }

    private func backUp(
        _ manifest: LibraryManifest, to place: BackupDestination, now: Date, progress: @Sendable (String) -> Void
    ) async throws -> Outcome {
        guard !repository.isBlocked else {
            throw BackupError.failed("Your library could not be read, so there is nothing to back up. Close the app completely and open it again.")
        }
        progress("Looking at \(place.label)…")
        let there = try await sizes(place, BackupNames.audioFolder)
        var toSend: [(take: TakeDto, file: URL, size: Int64)] = []
        var missing = 0
        var seen = Set<String>()
        for take in manifest.ideas.flatMap(\.takes) where seen.insert(take.fileName).inserted {
            let file = repository.audioFileURL(fileName: take.fileName)
            guard BackupNames.isPlain(take.fileName), let size = Self.size(of: file) else {
                missing += 1
                continue
            }
            // Some places don't tell the size and say 0.
            if let known = there[take.fileName], known == size || known == 0 { continue }
            toSend.append((take, file, size))
        }
        for (index, item) in toSend.enumerated() {
            try Task.checkCancellation()
            progress("Sending \(index + 1) of \(toSend.count): \(item.take.label.isEmpty ? "recording" : item.take.label)")
            try await place.upload(item.file, as: item.take.fileName, to: BackupNames.audioFolder)
        }
        if !toSend.isEmpty {
            let after = try await sizes(place, BackupNames.audioFolder)
            let bad = toSend.filter { item in
                guard let arrived = after[item.take.fileName] else { return true }
                return arrived > 0 && arrived != item.size
            }
            guard bad.isEmpty else {
                throw BackupError.failed("\(bad.count) recording\(bad.count == 1 ? "" : "s") didn't arrive complete. Run the backup again.")
            }
            await place.tidy(BackupNames.audioFolder)
        }

        try Task.checkCancellation()
        progress("Saving the list of your sessions…")
        let name = BackupNames.library(for: now)
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: file) }
        let data = Data(try ManifestCodec.encode(manifest).utf8)
        try data.write(to: file)
        try await place.upload(file, as: name, to: BackupNames.libraryFolder)
        let lists = try await place.list(BackupNames.libraryFolder).filter { BackupNames.isLibrary($0.name) }
        guard let arrived = lists.first(where: { $0.name == name }), arrived.sizeBytes == 0 || arrived.sizeBytes == Int64(data.count) else {
            throw BackupError.failed("The list of your sessions didn't arrive complete. Run the backup again.")
        }
        for old in lists.sorted(by: { $0.name > $1.name }).dropFirst(Self.keptLists) where old.name != name {
            try? await place.delete(old.name, from: BackupNames.libraryFolder)
        }
        return .saved(sent: toSend.count, bytes: toSend.reduce(0) { $0 + $1.size }, missing: missing, ideas: manifest.ideas.count)
    }

    public static func reason(_ error: Error) -> String {
        error is CancellationError
            ? "The backup broke off. Keep Pocket Studio open until it is done. What was sent is kept."
            : error.localizedDescription
    }

    // MARK: - Restoring

    /// The library lists of a place, the newest first.
    public func lists(in target: BackupTarget) async throws -> [BackupFile] {
        let chosen = await MainActor.run { settings.current }
        return try await destination(target, settings: chosen).list(BackupNames.libraryFolder)
            .filter { BackupNames.isLibrary($0.name) }
            .sorted { $0.name > $1.name }
    }

    public func restore(
        _ backup: BackupFile, from target: BackupTarget, progress: @escaping @Sendable (String) -> Void = { _ in }
    ) async throws -> RestoreReport {
        guard !repository.isBlocked else {
            throw BackupError.failed("Your library could not be read. Close the app completely and open it again before you restore.")
        }
        let chosen = await MainActor.run { settings.current }
        let place = try destination(target, settings: chosen)
        progress("Reading the list…")
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: file) }
        try await place.download(backup.name, from: BackupNames.libraryFolder, to: file)
        guard let manifest = try? ManifestCodec.decode(String(decoding: Data(contentsOf: file), as: UTF8.self)) else {
            throw BackupError.failed("That backup can't be read. Take an older one.")
        }

        var report = RestoreReport()
        let added = await MainActor.run { repository.merge(manifest) }
        report.ideas = added.ideas
        report.takes = added.takes
        repository.flush()

        let needed = manifest.ideas.flatMap(\.takes).filter {
            BackupNames.isPlain($0.fileName) && !FileManager.default.fileExists(atPath: repository.audioFileURL(fileName: $0.fileName).path)
        }
        for (index, take) in needed.enumerated() {
            try Task.checkCancellation()
            progress("Fetching \(index + 1) of \(needed.count): \(take.label.isEmpty ? "recording" : take.label)")
            let target = repository.audioFileURL(fileName: take.fileName)
            let part = target.appendingPathExtension("part")
            do {
                try await place.download(take.fileName, from: BackupNames.audioFolder, to: part)
                guard take.sizeBytes <= 0 || Self.size(of: part) == take.sizeBytes else {
                    throw BackupError.failed("It arrived at the wrong size.")
                }
                try FileManager.default.moveItem(at: part, to: target)
                report.recordings += 1
            } catch {
                try? FileManager.default.removeItem(at: part)
                if error is CancellationError { throw error }
                report.failed += 1
            }
        }
        return report
    }
}
