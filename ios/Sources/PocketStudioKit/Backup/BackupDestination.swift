import Foundation

public struct BackupFile: Identifiable, Equatable, Sendable {
    public var id: String { name }
    public let name: String
    public let sizeBytes: Int64

    public init(name: String, sizeBytes: Int64) {
        self.name = name
        self.sizeBytes = sizeBytes
    }

    /// What the user reads instead of the file name.
    public var label: String { BackupNames.date(of: name)?.formatted(date: .abbreviated, time: .shortened) ?? name }
}

public enum BackupError: LocalizedError, Equatable {
    case notSetUp
    case signIn(String)
    /// The server showed a certificate that nobody vouches for. The user can look at it and accept it.
    case certificate(String)
    case failed(String)

    public var errorDescription: String? {
        switch self {
        case .notSetUp: return "Choose where the backups should go first."
        case .signIn(let m), .certificate(let m), .failed(let m): return m
        }
    }
}

/// A place for the recordings and the library lists. `folder` is one of the two names in `BackupNames`.
public protocol BackupDestination: Sendable {
    /// Where the backups go, as the user would say it.
    var label: String { get }
    /// Checks that backups can be written there.
    func check() async throws
    /// What is in the folder. Nothing when it isn't there yet.
    func list(_ folder: String) async throws -> [BackupFile]
    func upload(_ file: URL, as name: String, to folder: String) async throws
    func download(_ name: String, from folder: String, to file: URL) async throws
    func delete(_ name: String, from folder: String) async throws
    /// Removes what is left of uploads that broke off.
    func tidy(_ folder: String) async
}

/// A folder from the Files app: on the phone, in iCloud Drive or on a file server.
public final class FolderDestination: BackupDestination, @unchecked Sendable {
    private let bookmark: Data?
    private let path: String
    public let label: String

    public init(bookmark: Data?, path: String, label: String) {
        self.bookmark = bookmark
        self.path = path
        self.label = label
    }

    public static func bookmark(for folder: URL) throws -> Data {
        let opened = folder.startAccessingSecurityScopedResource()
        defer { if opened { folder.stopAccessingSecurityScopedResource() } }
        return try folder.bookmarkData(options: [], includingResourceValuesForKeys: nil, relativeTo: nil)
    }

    private func withFolder<T>(_ body: (URL) throws -> T) throws -> T {
        let folder: URL
        if let bookmark {
            var stale = false
            guard let url = try? URL(resolvingBookmarkData: bookmark, options: [], relativeTo: nil, bookmarkDataIsStale: &stale) else {
                throw BackupError.failed("The backup folder is gone. Choose it again.")
            }
            folder = url
        } else if !path.isEmpty {
            folder = URL(fileURLWithPath: path)
        } else {
            throw BackupError.notSetUp
        }
        let opened = folder.startAccessingSecurityScopedResource()
        defer { if opened { folder.stopAccessingSecurityScopedResource() } }
        var isFolder: ObjCBool = false
        guard FileManager.default.fileExists(atPath: folder.path, isDirectory: &isFolder), isFolder.boolValue else {
            throw BackupError.failed("The backup folder can't be reached. Choose it again.")
        }
        return try body(folder)
    }

    public func check() async throws {
        try withFolder { folder in
            let probe = folder.appendingPathComponent(BackupNames.writeTest)
            try Data("ok".utf8).write(to: probe)
            try? FileManager.default.removeItem(at: probe)
        }
    }

    public func upload(_ file: URL, as name: String, to folder: String) async throws {
        try withFolder { root in
            let files = FileManager.default
            let folder = root.appendingPathComponent(folder, isDirectory: true)
            try files.createDirectory(at: folder, withIntermediateDirectories: true)
            let part = folder.appendingPathComponent(BackupNames.unfinished(name))
            let target = folder.appendingPathComponent(name)
            try? files.removeItem(at: part)
            do {
                try files.copyItem(at: file, to: part)
                if files.fileExists(atPath: target.path) {
                    _ = try files.replaceItemAt(target, withItemAt: part)
                } else {
                    try files.moveItem(at: part, to: target)
                }
            } catch {
                try? files.removeItem(at: part)
                throw error
            }
        }
    }

    private func contents(of folder: String, in root: URL) throws -> [URL] {
        let folder = root.appendingPathComponent(folder, isDirectory: true)
        guard FileManager.default.fileExists(atPath: folder.path) else { return [] }
        return try FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.fileSizeKey])
    }

    public func list(_ folder: String) async throws -> [BackupFile] {
        try withFolder { root in
            try contents(of: folder, in: root).compactMap { url in
                var name = url.lastPathComponent
                // iCloud took the file off this phone, and left a note with its name. It is still backed up.
                let isAway = name.hasPrefix(".") && name.hasSuffix(".icloud")
                if isAway { name = String(name.dropFirst().dropLast(".icloud".count)) }
                guard !BackupNames.isHidden(name) else { return nil }
                let size = isAway ? 0 : Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
                return BackupFile(name: name, sizeBytes: size)
            }
        }
    }

    public func download(_ name: String, from folder: String, to file: URL) async throws {
        guard BackupNames.isPlain(name) else { throw BackupError.failed("That is not a backup.") }
        try withFolder { root in
            let source = root.appendingPathComponent(folder, isDirectory: true).appendingPathComponent(name)
            var problem: NSError?
            var result: Result<Void, Error> = .success(())
            // Fetches it from iCloud first if it isn't on the phone.
            NSFileCoordinator().coordinate(readingItemAt: source, options: .withoutChanges, error: &problem) { url in
                result = Result {
                    try? FileManager.default.removeItem(at: file)
                    try FileManager.default.copyItem(at: url, to: file)
                }
            }
            if let problem { throw problem }
            try result.get()
        }
    }

    public func delete(_ name: String, from folder: String) async throws {
        guard BackupNames.isPlain(name) else { return }
        try withFolder { root in
            try FileManager.default.removeItem(at: root.appendingPathComponent(folder, isDirectory: true).appendingPathComponent(name))
        }
    }

    public func tidy(_ folder: String) async {
        try? withFolder { root in
            for url in try contents(of: folder, in: root) where BackupNames.isUnfinished(url.lastPathComponent) {
                try? FileManager.default.removeItem(at: url)
            }
        }
    }
}
