import Foundation

public enum ThemeMode: String, CaseIterable, Codable, Identifiable, Sendable {
    case system = "SYSTEM"
    case light = "LIGHT"
    case dark = "DARK"

    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .system: return "System"
        case .light: return "Light"
        case .dark: return "Dark"
        }
    }
}

public enum AutoBackup: String, CaseIterable, Codable, Identifiable, Sendable {
    case off = "OFF"
    case afterRecording = "AFTER_RECORDING"
    case daily = "DAILY"

    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .off: return "Only when I tap Back up"
        case .afterRecording: return "Soon after I record or edit"
        case .daily: return "Once a day"
        }
    }
}

public struct FolderTarget: Codable, Equatable, Sendable {
    public var enabled: Bool
    public var path: String
    /// The permission to use a folder from the Files app, which also survives a restart.
    public var bookmark: Data?
    public var label: String
    public var lastAt: Int64
    public var lastOk: Bool
    public var lastMessage: String
    /// Tells whether anything changed since the last backup there.
    public var lastFingerprint: String

    public init(
        enabled: Bool = false,
        path: String = "",
        bookmark: Data? = nil,
        label: String = "",
        lastAt: Int64 = 0,
        lastOk: Bool = false,
        lastMessage: String = "",
        lastFingerprint: String = ""
    ) {
        self.enabled = enabled
        self.path = path
        self.bookmark = bookmark
        self.label = label
        self.lastAt = lastAt
        self.lastOk = lastOk
        self.lastMessage = lastMessage
        self.lastFingerprint = lastFingerprint
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        enabled = c.value(.enabled, or: false)
        path = c.value(.path, or: "")
        bookmark = c.optional(.bookmark)
        label = c.value(.label, or: "")
        lastAt = c.value(.lastAt, or: 0)
        lastOk = c.value(.lastOk, or: false)
        lastMessage = c.value(.lastMessage, or: "")
        lastFingerprint = c.value(.lastFingerprint, or: "")
    }

    public var isSetUp: Bool { bookmark != nil || !path.isEmpty }
    public var isActive: Bool { enabled && isSetUp }
}

public struct WebDavTarget: Codable, Equatable, Sendable {
    public var enabled: Bool
    public var url: String
    public var user: String
    public var folder: String
    /// The fingerprint of a certificate the user looked at and accepted.
    public var trustedCertSha256: String
    public var lastAt: Int64
    public var lastOk: Bool
    public var lastMessage: String
    /// Tells whether anything changed since the last backup there.
    public var lastFingerprint: String

    public init(
        enabled: Bool = false,
        url: String = "",
        user: String = "",
        folder: String = "PocketStudio",
        trustedCertSha256: String = "",
        lastAt: Int64 = 0,
        lastOk: Bool = false,
        lastMessage: String = "",
        lastFingerprint: String = ""
    ) {
        self.enabled = enabled
        self.url = url
        self.user = user
        self.folder = folder
        self.trustedCertSha256 = trustedCertSha256
        self.lastAt = lastAt
        self.lastOk = lastOk
        self.lastMessage = lastMessage
        self.lastFingerprint = lastFingerprint
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        enabled = c.value(.enabled, or: false)
        url = c.value(.url, or: "")
        user = c.value(.user, or: "")
        folder = c.value(.folder, or: "PocketStudio")
        trustedCertSha256 = c.value(.trustedCertSha256, or: "")
        lastAt = c.value(.lastAt, or: 0)
        lastOk = c.value(.lastOk, or: false)
        lastMessage = c.value(.lastMessage, or: "")
        lastFingerprint = c.value(.lastFingerprint, or: "")
    }

    public var isSetUp: Bool { !url.isEmpty }
    public var isActive: Bool { enabled && isSetUp }
}

public struct PadSettings: Codable, Equatable, Sendable {
    public var bank: Pads.Bank
    public var chordSound: KeySound
    public var noteSound: KeySound
    public var click: Bool
    public var snap: Int
    public var repeatRate: Int
    public var dynamics: Bool

    public init(
        bank: Pads.Bank = .drums,
        chordSound: KeySound = .pad,
        noteSound: KeySound = .lead,
        click: Bool = true,
        snap: Int = 4,
        repeatRate: Int = 0,
        dynamics: Bool = true
    ) {
        self.bank = bank
        self.chordSound = chordSound
        self.noteSound = noteSound
        self.click = click
        self.snap = snap
        self.repeatRate = repeatRate
        self.dynamics = dynamics
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fresh = PadSettings()
        bank = c.value(.bank, or: fresh.bank)
        chordSound = c.value(.chordSound, or: fresh.chordSound)
        noteSound = c.value(.noteSound, or: fresh.noteSound)
        click = c.value(.click, or: fresh.click)
        snap = c.value(.snap, or: fresh.snap)
        repeatRate = c.value(.repeatRate, or: fresh.repeatRate)
        dynamics = c.value(.dynamics, or: fresh.dynamics)
    }
}

public struct AppSettings: Codable, Equatable, Sendable {
    public var theme: ThemeMode
    public var sampleRate: Int
    public var bpm: Int
    public var metronome: Bool
    public var countInBeats: Int
    public var clickWhileRecording: Bool
    public var clickSyncMs: Int
    public var scrollSpeed: Int
    public var latencyMs: Int
    public var tuningId: String
    public var lastStringTuningId: String
    public var tunerMarkTuned: Bool
    public var keySound: KeySound
    public var showNotesOnKeys: Bool
    public var keepScreenOn: Bool
    public var theoryKey: String
    public var progression: [String]
    public var pads: PadSettings
    public var autoBackup: AutoBackup
    public var wifiOnly: Bool
    public var folder: FolderTarget
    public var webDav: WebDavTarget

    public init(
        theme: ThemeMode = .system,
        sampleRate: Int = 48000,
        bpm: Int = 100,
        metronome: Bool = false,
        countInBeats: Int = 4,
        clickWhileRecording: Bool = true,
        clickSyncMs: Int = 0,
        scrollSpeed: Int = 3,
        latencyMs: Int = 0,
        tuningId: String = Tunings.defaultId,
        lastStringTuningId: String = Tunings.defaultId,
        tunerMarkTuned: Bool = true,
        keySound: KeySound = .grand,
        showNotesOnKeys: Bool = true,
        keepScreenOn: Bool = true,
        theoryKey: String = "C",
        progression: [String] = ["I", "V", "vi", "IV"],
        pads: PadSettings = PadSettings(),
        autoBackup: AutoBackup = .off,
        wifiOnly: Bool = true,
        folder: FolderTarget = FolderTarget(),
        webDav: WebDavTarget = WebDavTarget()
    ) {
        self.theme = theme
        self.sampleRate = sampleRate
        self.bpm = bpm
        self.metronome = metronome
        self.countInBeats = countInBeats
        self.clickWhileRecording = clickWhileRecording
        self.clickSyncMs = clickSyncMs
        self.scrollSpeed = scrollSpeed
        self.latencyMs = latencyMs
        self.tuningId = tuningId
        self.lastStringTuningId = lastStringTuningId
        self.tunerMarkTuned = tunerMarkTuned
        self.keySound = keySound
        self.showNotesOnKeys = showNotesOnKeys
        self.keepScreenOn = keepScreenOn
        self.theoryKey = theoryKey
        self.progression = progression
        self.pads = pads
        self.autoBackup = autoBackup
        self.wifiOnly = wifiOnly
        self.folder = folder
        self.webDav = webDav
    }

    /// A setting that is missing or unknown gets its usual value, and the others stay as they are.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let fresh = AppSettings()
        theme = c.value(.theme, or: fresh.theme)
        sampleRate = c.value(.sampleRate, or: fresh.sampleRate)
        bpm = c.value(.bpm, or: fresh.bpm)
        metronome = c.value(.metronome, or: fresh.metronome)
        countInBeats = c.value(.countInBeats, or: fresh.countInBeats)
        clickWhileRecording = c.value(.clickWhileRecording, or: fresh.clickWhileRecording)
        clickSyncMs = c.value(.clickSyncMs, or: fresh.clickSyncMs)
        scrollSpeed = c.value(.scrollSpeed, or: fresh.scrollSpeed)
        latencyMs = c.value(.latencyMs, or: fresh.latencyMs)
        tuningId = c.value(.tuningId, or: fresh.tuningId)
        lastStringTuningId = c.value(.lastStringTuningId, or: fresh.lastStringTuningId)
        tunerMarkTuned = c.value(.tunerMarkTuned, or: fresh.tunerMarkTuned)
        keySound = c.value(.keySound, or: fresh.keySound)
        showNotesOnKeys = c.value(.showNotesOnKeys, or: fresh.showNotesOnKeys)
        keepScreenOn = c.value(.keepScreenOn, or: fresh.keepScreenOn)
        theoryKey = c.value(.theoryKey, or: fresh.theoryKey)
        progression = c.value(.progression, or: fresh.progression)
        pads = c.value(.pads, or: fresh.pads)
        autoBackup = c.value(.autoBackup, or: fresh.autoBackup)
        wifiOnly = c.value(.wifiOnly, or: fresh.wifiOnly)
        folder = c.value(.folder, or: fresh.folder)
        webDav = c.value(.webDav, or: fresh.webDav)
        bpm = max(30, min(300, bpm))
        countInBeats = max(0, min(16, countInBeats))
        latencyMs = max(-1_000, min(1_000, latencyMs))
    }

    public var anyBackupActive: Bool { folder.isActive || webDav.isActive }
}

public final class SettingsStore: ObservableObject {
    private static let key = "pocketstudio.app_settings.v1"
    private let defaults: UserDefaults

    @Published public var current: AppSettings {
        didSet { persist() }
    }

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        if let data = defaults.data(forKey: Self.key),
           let decoded = try? JSONDecoder().decode(AppSettings.self, from: data) {
            self.current = decoded
        } else {
            self.current = AppSettings()
        }
    }

    public func update(_ transform: (inout AppSettings) -> Void) {
        var next = current
        transform(&next)
        current = next
    }

    private func persist() {
        if let data = try? JSONEncoder().encode(current) {
            defaults.set(data, forKey: Self.key)
        }
    }
}
