import Foundation

/// The files and folders of the Android app's backup, so both apps can use the same place:
/// `audio/<recording>` and `library/library-<time>.json`.
public enum BackupNames {
    public static let audioFolder = "audio"
    public static let libraryFolder = "library"
    static let writeTest = ".pocketstudio-write-test"
    private static let prefix = "library-"
    private static let ending = ".json"
    private static let hidden = ".pocketstudio-"

    private static func stampFormatter() -> DateFormatter {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.calendar = Calendar(identifier: .gregorian)
        f.dateFormat = "yyyyMMdd-HHmmss"
        return f
    }

    public static func library(for date: Date = Date()) -> String {
        prefix + stampFormatter().string(from: date) + ending
    }

    /// Whether it is just a name, and no way into another folder.
    static func isPlain(_ name: String) -> Bool {
        !name.isEmpty && name != "." && name != ".." && !name.contains("/") && !name.contains("\\")
    }

    public static func isLibrary(_ name: String) -> Bool {
        name.hasPrefix(prefix) && name.hasSuffix(ending) && isPlain(name)
    }

    /// The name while the file is still on its way. Both apps pass over it.
    /// Not `.part`: Nextcloud refuses names that end like that.
    static func unfinished(_ name: String) -> String { hidden + name + ".tmp" }
    static func isUnfinished(_ name: String) -> Bool {
        name.hasPrefix(hidden) && (name.hasSuffix(".tmp") || name.hasSuffix(".part")) && isPlain(name)
    }
    static func isHidden(_ name: String) -> Bool { name.hasPrefix(hidden) }

    /// When a library list was saved, from its name.
    public static func date(of name: String) -> Date? {
        guard isLibrary(name) else { return nil }
        return stampFormatter().date(from: String(name.dropFirst(prefix.count).dropLast(ending.count)))
    }

    static func mimeType(for name: String) -> String {
        switch (name as NSString).pathExtension.lowercased() {
        case "wav": return "audio/x-wav"
        case "m4a", "aac": return "audio/mp4"
        case "mp3": return "audio/mpeg"
        case "flac": return "audio/flac"
        case "ogg", "opus": return "audio/ogg"
        case "json": return "application/json"
        default: return "application/octet-stream"
        }
    }
}
