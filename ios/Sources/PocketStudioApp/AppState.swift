import Foundation
import SwiftUI
import Combine
import Network
#if canImport(UIKit)
import UIKit
#endif
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public enum AppRoute: Hashable {
    case idea(String)
    case studio(String, songBuilder: Bool = false)
    case record(ideaId: String?)
    case piano(String)
    case pads(String)
    case loops(String)
    case midiEditor(takeId: String)
    case settings
    case backup
    case trash
    case midiController
}

@MainActor
public final class AppState: ObservableObject {
    public let repository: StudioRepository
    public let settingsStore: SettingsStore
    public let recorder: AudioRecorder
    public let backups: BackupService

    /// Something the user has to know, wherever they are in the app.
    @Published public var notice: Notice?
    /// What takes a while right now, such as a backup.
    @Published public private(set) var job: String?
    @Published public private(set) var isRecording = false
    /// The session the running recording belongs to. Nil means a new one.
    private var recordingIdeaId: String?
    private var recordingOffsetMs = 0

    @Published public var selectedTab: AppTab = .sessions
    @Published public var navPath: [AppRoute] = []
    @Published public var activeIdeaId: String? = nil
    @Published public var requestedChord: String? = nil
    @Published public var showStudioDirectly: Bool = false

    private var cancellables = Set<AnyCancellable>()

    public struct Notice: Identifiable {
        public let id = UUID()
        public let title: String
        public let message: String
    }

    public enum AppTab: Hashable, CaseIterable {
        case sessions
        case tuner
        case chords
        case theory

        public var label: String {
            switch self {
            case .sessions: return "Sessions"
            case .tuner: return "Tuner"
            case .chords: return "Chords"
            case .theory: return "Theory"
            }
        }

        public var systemImage: String {
            switch self {
            case .sessions: return "music.note.list"
            case .tuner: return "tuningfork"
            case .chords: return "music.note"
            case .theory: return "graduationcap"
            }
        }
    }

    public init() {
        #if DEBUG
        if ProcessInfo.processInfo.environment["START_EMPTY"] != nil {
            try? FileManager.default.removeItem(at: StudioRepository.defaultLocation())
            if let name = Bundle.main.bundleIdentifier { UserDefaults.standard.removePersistentDomain(forName: name) }
        }
        #endif
        let repo = StudioRepository(baseDirectory: StudioRepository.defaultLocation(), saveDelay: 0.6)
        let store = SettingsStore()
        let rec = AudioRecorder(hub: .shared)
        self.repository = repo
        self.settingsStore = store
        self.recorder = rec
        self.backups = BackupService(repository: repo, settings: store)

        // Earlier versions "backed up" to a folder inside the app itself, which goes when the app goes.
        if store.current.folder.bookmark == nil, store.current.folder.isSetUp {
            store.update { $0.folder = FolderTarget() }
        }

        if repo.isFirstStart {
            let starter = Idea(
                id: UUID().uuidString,
                title: "My First Song",
                lyrics: "[G]Walking down the [D]morning street\n[Em]Sunshine under[C]neath my feet",
                notes: "Acoustic guitar intro then soft drums in verse 2.",
                bpm: 120,
                musicalKey: "G"
            )
            repo.upsertIdea(starter)
        }

        // Forward nested ObservableObject changes so views observing AppState refresh automatically.
        repo.objectWillChange
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in self?.objectWillChange.send() }
            .store(in: &cancellables)
        store.objectWillChange
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in self?.objectWillChange.send() }
            .store(in: &cancellables)
        // Only whether it records: the level changes many times a second, and only the record screen shows it.
        rec.$isRecording
            .removeDuplicates()
            .sink { [weak self] on in
                self?.isRecording = on
                self?.keepScreenOn(on)
            }
            .store(in: &cancellables)
        rec.onEndedByItself = { [weak self] captured, reason in
            guard let self else { return }
            if let captured { self.saveRecording(captured) }
            self.notice = Notice(title: "The recording ended", message: reason + (captured == nil ? "" : " What was recorded until then is saved."))
        }
        repo.onProblem { [weak self] problem in
            self?.notice = Notice(title: problem.title, message: problem.message)
        }
        findLostRecordings()

        if let tabStr = ProcessInfo.processInfo.environment["INITIAL_TAB"]?.lowercased() {
            switch tabStr {
            case "tuner": self.selectedTab = .tuner
            case "chords": self.selectedTab = .chords
            case "theory": self.selectedTab = .theory
            case "record":
                self.selectedTab = .sessions
                self.navPath = [.record(ideaId: nil)]
            default: self.selectedTab = .sessions
            }
        }

        if let viewStr = ProcessInfo.processInfo.environment["INITIAL_VIEW"]?.lowercased() {
            if viewStr == "studio" {
                self.showStudioDirectly = true
            } else if viewStr == "detail", let first = repo.ideas.first(where: { $0.deletedAt == nil }) {
                self.navPath = [.idea(first.id)]
            }
        }
    }

    public var settings: AppSettings {
        settingsStore.current
    }

    public var isShowingBottomBar: Bool {
        navPath.isEmpty && !showStudioDirectly
    }

    public var activeIdea: Idea? {
        if let id = activeIdeaId, let found = repository.ideas.first(where: { $0.id == id && $0.deletedAt == nil }) {
            return found
        }
        return repository.ideas.first(where: { $0.deletedAt == nil })
    }

    public func push(_ route: AppRoute) {
        navPath.append(route)
    }

    public func pop() {
        if !navPath.isEmpty {
            navPath.removeLast()
        }
    }

    public func popToRoot() {
        navPath.removeAll()
    }

    public func openChordInLibrary(_ chord: String) {
        requestedChord = chord
        navPath.removeAll()
        selectedTab = .chords
    }

    public func createNewIdea() -> Idea {
        let newIdea = Idea(title: Self.nextTitle(after: repository.ideas.map(\.title)), bpm: settings.bpm, musicalKey: "C")
        repository.upsertIdea(newIdea)
        self.activeIdeaId = newIdea.id
        return repository.idea(id: newIdea.id) ?? newIdea
    }

    /// The number after the highest one in use, so that two sessions don't get the same name.
    static func nextTitle(after titles: [String]) -> String {
        let used = titles.compactMap { $0.hasPrefix("Idea #") ? Int($0.dropFirst("Idea #".count)) : nil }
        return "Idea #\((used.max() ?? 0) + 1)"
    }

    // MARK: - Leaving and coming back

    /// iOS may close the app at any time once it is off the screen, so everything has to be on disk by then.
    public func leftScreen() { repository.flush() }

    public func cameToFront() { backUpIfDue() }

    private func findLostRecordings() {
        let repository = repository
        Task.detached(priority: .utility) {
            let found = repository.findLostRecordings()
            guard !found.isEmpty else { return }
            await MainActor.run {
                repository.keepLostRecordings(found)
                self.notice = Notice(
                    title: "Recordings recovered",
                    message: "\(found.count == 1 ? "A recording was" : "\(found.count) recordings were") not saved the last time. You find \(found.count == 1 ? "it" : "them") in the session Recovered recordings."
                )
            }
        }
    }

    // MARK: - Recording

    /// The session that a recording on the record screen goes to.
    public func recordingTarget(_ asked: String?) -> Idea? {
        guard let id = recorder.isRecording ? recordingIdeaId : asked,
              let idea = repository.idea(id: id), idea.deletedAt == nil else { return nil }
        return idea
    }

    public func startRecording(ideaId: String?, countInBeats: Int, bpm: Int, click: Bool, backing: URL?) {
        guard !recorder.isRecording else { return }
        recordingIdeaId = ideaId
        recordingOffsetMs = backing == nil ? 0 : -settings.latencyMs
        let url = repository.audioFileURL(fileName: "take_\(UUID().uuidString).wav")
        recorder.start(to: url, countInBeats: countInBeats, bpm: bpm, clickWhileRecording: click, backingURL: backing)
    }

    /// Ends the recording and saves it. Returns the session it went to, or nil when nothing was recorded.
    public func finishRecording() -> String? {
        recorder.stop().map { saveRecording($0) }
    }

    @discardableResult
    private func saveRecording(_ captured: CapturedAudio) -> String {
        let idea = recordingIdeaId.flatMap { repository.idea(id: $0) }.flatMap { $0.deletedAt == nil ? $0 : nil } ?? createNewIdea()
        let number = repository.takes.filter { $0.ideaId == idea.id }.count + 1
        addTake(captured, to: idea.id, label: "Take \(number)", offsetMs: recordingOffsetMs)
        recordingIdeaId = nil
        recordingOffsetMs = 0
        return idea.id
    }

    public func addTake(_ captured: CapturedAudio, to ideaId: String, label: String, offsetMs: Int = 0, inMix: Bool = true) {
        let size = (try? FileManager.default.attributesOfItem(atPath: captured.url.path)[.size] as? NSNumber)?.int64Value ?? 0
        repository.addTake(Take(
            ideaId: ideaId,
            fileName: captured.url.lastPathComponent,
            label: label,
            durationMs: captured.durationMs,
            sizeBytes: size,
            sampleRate: captured.sampleRate,
            channels: captured.channels,
            peaks: StudioRepository.encodePeaks(captured.peaks),
            clipped: captured.clipped,
            volume: 1.0,
            inMix: inMix,
            offsetMs: offsetMs
        ))
        repository.flush()
        backUpIfDue()
    }

    private func keepScreenOn(_ on: Bool) {
        #if canImport(UIKit)
        UIApplication.shared.isIdleTimerDisabled = on && settings.keepScreenOn
        #endif
    }

    // MARK: - Work that takes a while

    /// Runs beside the screens, and goes on for a while when the app is left. `work` gets a way to say how far it is.
    public func run<T: Sendable>(
        _ title: String, _ work: @escaping @Sendable (@escaping @Sendable (String) -> Void) async throws -> T
    ) async throws -> T {
        guard job == nil else { throw BackupError.failed("Something else is still running. Wait until it is done.") }
        job = title
        defer { job = nil }
        let tell: @Sendable (String) -> Void = { text in
            Task { @MainActor [weak self] in
                if self?.job != nil { self?.job = text }
            }
        }
        let task = Task.detached(priority: .userInitiated) { try await work(tell) }
        #if canImport(UIKit)
        let more = UIApplication.shared.beginBackgroundTask(withName: title) { task.cancel() }
        defer { if more != .invalid { UIApplication.shared.endBackgroundTask(more) } }
        #endif
        return try await task.value
    }

    /// The automatic backup. What came of it is shown on the backup screen.
    private func backUpIfDue() {
        let settings = settings
        // Not while recording: the phone has better things to do then.
        guard job == nil, !recorder.isRecording, !repository.isBlocked,
              BackupService.isDue(settings, nowMs: Int64(Date().timeIntervalSince1970 * 1000)) else { return }
        Task {
            var targets = BackupService.active(settings)
            if targets.contains(.webdav) {
                let network = await Self.network()
                if !network.online || (settings.wifiOnly && network.costsMoney) { targets.removeAll { $0 == .webdav } }
            }
            guard !targets.isEmpty else { return }
            let chosen = targets
            _ = try? await run("Backing up…") { [backups] tell in
                for target in chosen { _ = await backups.run(only: target, onlyIfChanged: true, progress: tell) }
            }
        }
    }

    private static func network() async -> (online: Bool, costsMoney: Bool) {
        await withCheckedContinuation { done in
            let monitor = NWPathMonitor()
            monitor.pathUpdateHandler = { path in
                monitor.pathUpdateHandler = nil
                monitor.cancel()
                done.resume(returning: (path.status == .satisfied, path.isExpensive))
            }
            monitor.start(queue: DispatchQueue(label: "PocketStudio.network"))
        }
    }
}
