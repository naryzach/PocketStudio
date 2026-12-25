import Foundation
import SwiftUI
import Combine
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
    case trash
    case midiController
}

@MainActor
public final class AppState: ObservableObject {
    @Published public var repository: StudioRepository
    @Published public var settingsStore: SettingsStore
    @Published public var recorder: AudioRecorder
    @Published public var player: TakePlayer
    @Published public var liveSynth: LiveSynth

    @Published public var selectedTab: AppTab = .sessions
    @Published public var navPath: [AppRoute] = []
    @Published public var activeIdeaId: String? = nil
    @Published public var requestedChord: String? = nil
    @Published public var showStudioDirectly: Bool = false

    private var cancellables = Set<AnyCancellable>()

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
        let repo = StudioRepository(baseDirectory: StudioRepository.defaultLocation())
        let store = SettingsStore()
        let rec = AudioRecorder(hub: .shared)
        self.repository = repo
        self.settingsStore = store
        self.recorder = rec
        self.player = TakePlayer.shared
        self.liveSynth = LiveSynth()

        if repo.ideas.isEmpty {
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
        rec.objectWillChange
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in self?.objectWillChange.send() }
            .store(in: &cancellables)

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

    public var isRecording: Bool {
        recorder.isRecording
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
        let count = repository.ideas.filter { $0.deletedAt == nil }.count + 1
        let newIdea = Idea(title: "Idea #\(count)", bpm: settings.bpm, musicalKey: "C")
        repository.upsertIdea(newIdea)
        self.activeIdeaId = newIdea.id
        return newIdea
    }
}
