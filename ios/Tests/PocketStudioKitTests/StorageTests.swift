import Foundation
import Testing
@testable import PocketStudioKit

/// A folder that is gone after the test.
private final class TestFolder {
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("PocketStudioTests-\(UUID().uuidString)", isDirectory: true)

    init() { try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true) }
    deinit { try? FileManager.default.removeItem(at: url) }

    func has(_ path: String) -> Bool { FileManager.default.fileExists(atPath: url.appendingPathComponent(path).path) }
    func names(_ path: String = "") -> [String] { ((try? FileManager.default.contentsOfDirectory(atPath: url.appendingPathComponent(path).path)) ?? []).sorted() }
}

private func writeTone(to url: URL, ms: Int, rate: Int = 8000, close: Bool = true) throws {
    let writer = try WavWriter(url: url, sampleRate: rate, channels: 1)
    try writer.write(samples: (0..<(rate * ms / 1000)).map { Int16(sin(Double($0) * 0.3) * 12000) })
    if close { try writer.close() }
}

@Suite("Library")
struct LibraryTests {
    private let folder = TestFolder()

    @Test("What is saved is there again after a restart, with everything that belongs to it")
    func survivesRestart() {
        let first = StudioRepository(baseDirectory: folder.url)
        #expect(first.isFirstStart)
        first.upsertIdea(Idea(id: "i", title: "Song", bpm: 92))
        first.upsertTake(Take(id: "t", ideaId: "i", fileName: "a.wav", label: "Chorus", volume: 0.5, inMix: true))
        first.addMarker(Marker(id: "m", takeId: "t", positionMs: 1200, label: "Here"))
        first.upsertCustomTuning(CustomTuning(id: "u", name: "Mine", notes: [40, 45, 50]))

        let second = StudioRepository(baseDirectory: folder.url)
        #expect(!second.isFirstStart)
        #expect(second.problem == nil)
        #expect(second.idea(id: "i")?.bpm == 92)
        #expect(second.take(id: "t")?.volume == 0.5)
        #expect(second.markers.map(\.label) == ["Here"])
        #expect(second.customTunings.map(\.name) == ["Mine"])
    }

    @Test("A damaged library is kept, and the copy from the last good start is used")
    func damagedLibrary() throws {
        StudioRepository(baseDirectory: folder.url).upsertIdea(Idea(id: "i", title: "Song"))
        _ = StudioRepository(baseDirectory: folder.url) // makes the copy
        try Data("{ nonsense".utf8).write(to: folder.url.appendingPathComponent("library.json"))

        let third = StudioRepository(baseDirectory: folder.url)
        #expect(third.ideas.map(\.title) == ["Song"])
        guard case .restoredFromCopy(let file)? = third.problem else {
            Issue.record("It should say that the copy is in use")
            return
        }
        #expect(folder.has(file))
    }

    @Test("A library that can't be read is never written over")
    func unreadableLibrary() throws {
        let library = folder.url.appendingPathComponent("library.json")
        // A folder in place of the file can't be read, whoever runs the test.
        try FileManager.default.createDirectory(at: library, withIntermediateDirectories: true)
        let repository = StudioRepository(baseDirectory: folder.url)
        #expect(repository.isBlocked)
        repository.upsertIdea(Idea(id: "i", title: "New"))
        repository.flush()
        var isFolder: ObjCBool = false
        #expect(FileManager.default.fileExists(atPath: library.path, isDirectory: &isFolder) && isFolder.boolValue)
    }

    @Test("Something wrong in one take doesn't cost the rest of the library")
    func lenientManifest() throws {
        let text = """
        {"format":9,"exportedAt":1,"new":true,"ideas":[
          {"id":"a","title":"First","createdAt":1,"updatedAt":2,"takes":[{"id":5},{"id":"t","fileName":"t.wav","label":"Good"}]},
          7,
          {"id":"b","title":"Second"}
        ]}
        """
        let manifest = try ManifestCodec.decode(text)
        #expect(manifest.ideas.map(\.title) == ["First", "Second"])
        #expect(manifest.ideas[0].takes.map(\.label) == ["Good"])
    }

    @Test("Merging adds what is missing and changes nothing that is there")
    func merge() {
        let old = StudioRepository(baseDirectory: folder.url.appendingPathComponent("old"))
        old.upsertIdea(Idea(id: "i", title: "Old name"))
        old.upsertIdea(Idea(id: "j", title: "Only in the backup"))
        old.upsertTake(Take(id: "t", ideaId: "j", fileName: "t.wav"))
        let new = StudioRepository(baseDirectory: folder.url.appendingPathComponent("new"))
        new.upsertIdea(Idea(id: "i", title: "New name"))

        let added = new.merge(old.manifest())
        #expect(added.ideas == 1 && added.takes == 1)
        #expect(new.idea(id: "i")?.title == "New name")
        #expect(new.idea(id: "j")?.title == "Only in the backup")
        let again = new.merge(old.manifest())
        #expect(again.ideas == 0 && again.takes == 0)
    }

    @Test("A recording leaves the phone with its last take, not before")
    func deletedTakes() throws {
        let repository = StudioRepository(baseDirectory: folder.url)
        try writeTone(to: repository.audioFileURL(fileName: "a.wav"), ms: 100)
        try writeTone(to: repository.audioFileURL(fileName: "b.wav"), ms: 100)
        repository.upsertIdea(Idea(id: "i", title: "Song"))
        repository.upsertTake(Take(id: "1", ideaId: "i", fileName: "a.wav"))
        repository.upsertTake(Take(id: "2", ideaId: "i", fileName: "a.wav"))
        repository.deleteTake(id: "1")
        #expect(folder.has("audio/a.wav"))
        // The notes were changed, and the take plays a new file.
        repository.updateTake(id: "2") { $0.fileName = "b.wav" }
        #expect(!folder.has("audio/a.wav"))
        #expect(folder.has("audio/b.wav"))

        repository.deleteIdea(id: "i")
        #expect(folder.has("audio/b.wav"), "The trash still needs it")
        repository.deleteIdea(id: "i", permanently: true)
        #expect(!folder.has("audio/b.wav"))
        #expect(repository.takes.isEmpty)
    }

    @Test("A recording that was running when the app was closed is found again")
    func lostRecording() throws {
        let repository = StudioRepository(baseDirectory: folder.url)
        try writeTone(to: repository.audioFileURL(fileName: "take_1.wav"), ms: 700, close: false)
        try writeTone(to: repository.audioFileURL(fileName: "take_2.wav"), ms: 50)
        try writeTone(to: repository.audioFileURL(fileName: "take_3.wav"), ms: 700)
        try Data([1, 2]).write(to: repository.audioFileURL(fileName: "x.wav.part"))
        repository.upsertIdea(Idea(id: "i", title: "Song"))
        repository.upsertTake(Take(id: "t", ideaId: "i", fileName: "take_3.wav"))

        let lost = repository.findLostRecordings()
        #expect(lost.map(\.fileName) == ["take_1.wav"])
        #expect(lost.first?.durationMs == 700)
        #expect(!folder.has("audio/x.wav.part"))
        repository.keepLostRecordings(lost)
        #expect(repository.takes.count == 2)
        #expect(repository.findLostRecordings().isEmpty)
    }

    @Test("Settings from an older or newer version keep what can be read")
    func lenientSettings() throws {
        let text = #"{"bpm":132,"theme":"NEON","keySound":17,"wifiOnly":false,"webDav":{"url":"https://example.org","user":"me"},"later":[1]}"#
        let settings = try JSONDecoder().decode(AppSettings.self, from: Data(text.utf8))
        #expect(settings.bpm == 132)
        #expect(settings.theme == AppSettings().theme)
        #expect(settings.keySound == AppSettings().keySound)
        #expect(!settings.wifiOnly)
        #expect(settings.webDav.url == "https://example.org")
        #expect(settings.webDav.folder == WebDavTarget().folder)
    }
}

@Suite("Backup")
struct BackupTests {
    private struct NoSecrets: SecretStore {
        func read(_ key: String) -> String? { nil }
        func write(_ key: String, _ value: String?) -> Bool { false }
    }

    private let folder = TestFolder()

    @MainActor
    private func phone(_ name: String) -> (repository: StudioRepository, settings: SettingsStore, service: BackupService) {
        let defaults = UserDefaults(suiteName: "PocketStudioTests-\(UUID().uuidString)")!
        let repository = StudioRepository(baseDirectory: folder.url.appendingPathComponent(name))
        let settings = SettingsStore(defaults: defaults)
        let place = folder.url.appendingPathComponent("place")
        try? FileManager.default.createDirectory(at: place, withIntermediateDirectories: true)
        settings.update { $0.folder = FolderTarget(enabled: true, path: place.path, label: "Test") }
        return (repository, settings, BackupService(repository: repository, settings: settings, secrets: NoSecrets()))
    }

    @Test("A backup in a folder brings the sessions and the recordings to a new phone")
    @MainActor
    func folderAndBack() async throws {
        let old = phone("old")
        try writeTone(to: old.repository.audioFileURL(fileName: "a.wav"), ms: 300)
        let size = (try FileManager.default.attributesOfItem(atPath: old.repository.audioFileURL(fileName: "a.wav").path)[.size] as? NSNumber)?.int64Value ?? 0
        old.repository.upsertIdea(Idea(id: "i", title: "Song"))
        old.repository.upsertTake(Take(id: "t", ideaId: "i", fileName: "a.wav", label: "Chorus", sizeBytes: size))

        let outcome = await old.service.run()[.folder]
        #expect(old.settings.current.folder.lastOk, "\(String(describing: outcome))")
        #expect(folder.names("place/audio") == ["a.wav"])
        #expect(folder.names("place/library").count == 1)
        // Nothing has changed since.
        let second = await old.service.run(onlyIfChanged: true)[.folder]
        #expect(second == .unchanged)

        let new = phone("new")
        let lists = try await new.service.lists(in: .folder)
        #expect(lists.count == 1)
        let newest = try #require(lists.first)
        let report = try await new.service.restore(newest, from: .folder)
        #expect(report.ideas == 1 && report.takes == 1 && report.recordings == 1 && report.failed == 0)
        #expect(new.repository.idea(id: "i")?.title == "Song")
        #expect(FileManager.default.contentsEqual(
            atPath: old.repository.audioFileURL(fileName: "a.wav").path, andPath: new.repository.audioFileURL(fileName: "a.wav").path
        ))
    }

    @Test("A folder that is gone is reported, and nothing is lost")
    @MainActor
    func missingFolder() async {
        let old = phone("old"), nowhere = folder.url.appendingPathComponent("nowhere/at/all").path
        old.settings.update { $0.folder.path = nowhere }
        old.repository.upsertIdea(Idea(id: "i", title: "Song"))
        guard case .failed(let reason)? = await old.service.run()[.folder] else {
            Issue.record("It should have failed")
            return
        }
        #expect(!reason.isEmpty)
        #expect(!old.settings.current.folder.lastOk)
        #expect(old.repository.ideas.count == 1)
    }

    @Test("Names that lead out of the folder are refused")
    func plainNames() {
        #expect(BackupNames.isPlain("take_1.wav"))
        for bad in ["", "..", "../a.wav", "a/b.wav", "/etc/passwd"] { #expect(!BackupNames.isPlain(bad), "\(bad)") }
    }
}
