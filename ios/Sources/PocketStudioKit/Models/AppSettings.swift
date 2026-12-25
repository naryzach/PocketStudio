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
    public var label: String
    public var lastAt: Int64
    public var lastOk: Bool
    public var lastMessage: String

    public init(
        enabled: Bool = false,
        path: String = "",
        label: String = "",
        lastAt: Int64 = 0,
        lastOk: Bool = false,
        lastMessage: String = ""
    ) {
        self.enabled = enabled
        self.path = path
        self.label = label
        self.lastAt = lastAt
        self.lastOk = lastOk
        self.lastMessage = lastMessage
    }

    public var isActive: Bool { enabled && !path.isEmpty }
}

public struct WebDavTarget: Codable, Equatable, Sendable {
    public var enabled: Bool
    public var url: String
    public var user: String
    public var folder: String
    public var lastAt: Int64
    public var lastOk: Bool
    public var lastMessage: String

    public init(
        enabled: Bool = false,
        url: String = "",
        user: String = "",
        folder: String = "PocketStudio",
        lastAt: Int64 = 0,
        lastOk: Bool = false,
        lastMessage: String = ""
    ) {
        self.enabled = enabled
        self.url = url
        self.user = user
        self.folder = folder
        self.lastAt = lastAt
        self.lastOk = lastOk
        self.lastMessage = lastMessage
    }

    public var isActive: Bool { enabled && !url.isEmpty }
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
