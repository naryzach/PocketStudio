import Foundation
import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

@MainActor
public final class AppState: ObservableObject {
    @Published public var repository: StudioRepository
    @Published public var selectedTab: AppTab = .sessions
    @Published public var activeIdeaId: String? = nil
    @Published public var isRecording: Bool = false
    @Published public var isPlaying: Bool = false

    public enum AppTab: Hashable, CaseIterable {
        case sessions
        case tuner
        case record
        case chords
        case theory
    }

    public init() {
        let repo = StudioRepository(baseDirectory: StudioRepository.defaultLocation())
        self.repository = repo
        if repo.ideas.isEmpty {
            // Seed a starter idea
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
    }

    public var activeIdea: Idea? {
        guard let id = activeIdeaId else { return repository.ideas.first }
        return repository.ideas.first(where: { $0.id == id })
    }

    public func createNewIdea() -> Idea {
        let count = repository.ideas.count + 1
        let newIdea = Idea(title: "Idea #\(count)", bpm: 120, musicalKey: "C")
        repository.upsertIdea(newIdea)
        self.activeIdeaId = newIdea.id
        return newIdea
    }
}
