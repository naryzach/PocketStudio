import Foundation
import Combine

/// The user's library: one JSON file, and a folder with the recordings. Change it on the main thread.
public final class StudioRepository: ObservableObject, @unchecked Sendable {
    public let baseDirectory: URL
    public let audioDirectory: URL
    private let file: DataFile
    private let lock = NSLock()
    /// Neither a library nor a recording was there: the app was just installed.
    public private(set) var isFirstStart = false

    @Published public private(set) var ideas: [Idea] = []
    @Published public private(set) var takes: [Take] = []
    @Published public private(set) var markers: [Marker] = []
    @Published public private(set) var songTracks: [SongTrack] = []
    @Published public private(set) var songClips: [SongClip] = []
    @Published public private(set) var customChords: [CustomChord] = []
    @Published public private(set) var customTunings: [CustomTuning] = []
    @Published public private(set) var tags: [String: [String]] = [:]

    /// - Parameter saveDelay: how long to collect changes before writing. Call `flush()` when the app leaves the screen.
    public init(baseDirectory: URL, saveDelay: TimeInterval = 0) {
        self.baseDirectory = baseDirectory
        self.audioDirectory = baseDirectory.appendingPathComponent("audio", isDirectory: true)
        self.file = DataFile(url: baseDirectory.appendingPathComponent("library.json"), delay: saveDelay)

        try? FileManager.default.createDirectory(at: audioDirectory, withIntermediateDirectories: true)
        load()
    }

    /// What went wrong with the library file, now or later.
    public func onProblem(_ handler: @escaping (DataFile.Problem) -> Void) { file.onProblem(handler) }
    public var problem: DataFile.Problem? { file.problem }
    /// The library could not be read, so what is here is not the user's library.
    public var isBlocked: Bool { file.isBlocked }

    /// Returns when everything is on disk.
    public func flush() { file.flush() }

    public static func defaultLocation() -> URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first!
        return docs.appendingPathComponent("PocketStudio", isDirectory: true)
    }

    public func load() {
        guard let manifest = file.load({ try ManifestCodec.decode(String(decoding: $0, as: UTF8.self)) }) else {
            isFirstStart = file.problem == nil && audioFiles().isEmpty
            return
        }
        let rows = Rows(manifest)
        lock.lock()
        defer { lock.unlock() }
        ideas = rows.ideas
        takes = rows.takes
        markers = rows.markers
        songTracks = rows.songTracks
        songClips = rows.songClips
        tags = rows.tags
        customChords = rows.customChords
        customTunings = rows.customTunings
    }

    private func audioFiles() -> [URL] {
        (try? FileManager.default.contentsOfDirectory(at: audioDirectory, includingPropertiesForKeys: nil)) ?? []
    }

    /// The library as the app uses it.
    private struct Rows {
        var ideas: [Idea] = []
        var takes: [Take] = []
        var markers: [Marker] = []
        var songTracks: [SongTrack] = []
        var songClips: [SongClip] = []
        var tags: [String: [String]] = [:]
        var customChords: [CustomChord] = []
        var customTunings: [CustomTuning] = []

        init(_ manifest: LibraryManifest) {
            // The screens rely on every id being there only once.
            var seen = Set<String>()
            for idto in manifest.ideas where seen.insert(idto.id).inserted {
                let idea = Idea(
                    id: idto.id,
                    title: idto.title,
                    lyrics: idto.lyrics,
                    notes: idto.notes,
                    bpm: idto.bpm,
                    musicalKey: idto.musicalKey,
                    favorite: idto.favorite,
                    createdAt: idto.createdAt,
                    updatedAt: idto.updatedAt,
                    deletedAt: idto.deletedAt,
                    capo: idto.capo,
                    tabJson: idto.tab,
                    reverb: idto.reverb,
                    chordSet: idto.chordSet,
                    scoreJson: idto.score,
                    mixMaster: idto.mixMaster,
                    mixBass: idto.mixBass,
                    mixTreble: idto.mixTreble,
                    tagsCsv: idto.tags.joined(separator: ", ")
                )
                ideas.append(idea)
                tags[idto.id] = idto.tags

                for tdto in idto.takes where seen.insert("take " + tdto.id).inserted {
                    let take = Take(
                        id: tdto.id,
                        ideaId: idto.id,
                        fileName: tdto.fileName,
                        label: tdto.label,
                        note: tdto.note,
                        durationMs: tdto.durationMs,
                        sizeBytes: tdto.sizeBytes,
                        sampleRate: tdto.sampleRate,
                        channels: tdto.channels,
                        peaks: tdto.peaks,
                        clipped: tdto.clipped,
                        createdAt: tdto.createdAt,
                        volume: tdto.volume,
                        pan: tdto.pan,
                        inMix: tdto.inMix,
                        offsetMs: tdto.offsetMs,
                        bass: tdto.bass,
                        treble: tdto.treble,
                        reverb: tdto.reverb,
                        notesJson: tdto.notes,
                        noteSound: tdto.noteSound
                    )
                    takes.append(take)

                    for mdto in tdto.markers {
                        markers.append(Marker(id: mdto.id, takeId: tdto.id, positionMs: mdto.positionMs, label: mdto.label))
                    }
                }

                for trk in idto.songTracks where seen.insert("track " + trk.id).inserted {
                    songTracks.append(SongTrack(id: trk.id, ideaId: idto.id, name: trk.name, colorIndex: trk.colorIndex, volume: trk.volume, muted: trk.muted, sortOrder: trk.sortOrder))
                }

                for clp in idto.songClips where seen.insert("clip " + clp.id).inserted {
                    songClips.append(SongClip(id: clp.id, ideaId: idto.id, trackId: clp.trackId, takeId: clp.takeId, startMs: clp.startMs, srcStartMs: clp.srcStartMs, srcEndMs: clp.srcEndMs, volume: clp.volume))
                }
            }
            customChords = manifest.customChords.map {
                CustomChord(id: $0.id, name: $0.name, frets: $0.frets, baseFret: $0.baseFret, createdAt: $0.createdAt)
            }
            customTunings = manifest.customTunings
        }
    }

    /// Everything there is, in the form of the library file and the backups.
    public func manifest(now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)) -> LibraryManifest {
        makeManifest()(now)
    }

    private func makeManifest() -> (Int64) -> LibraryManifest {
        lock.lock()
        defer { lock.unlock() }
        let (ideas, takes, markers, tags) = (self.ideas, self.takes, self.markers, self.tags)
        let (chords, tunings, tracks, clips) = (customChords, customTunings, songTracks, songClips)
        return { now in
            ManifestCodec.build(
                ideas: ideas, takes: takes, markers: markers, tags: tags, now: now,
                customChords: chords, songTracks: tracks, songClips: clips, customTunings: tunings
            )
        }
    }

    public func save() {
        let make = makeManifest()
        file.save { Data(try ManifestCodec.encode(make(Int64(Date().timeIntervalSince1970 * 1000))).utf8) }
    }

    /// Adds what is in `manifest` and not here yet. It changes and removes nothing.
    @discardableResult
    public func merge(_ manifest: LibraryManifest) -> (ideas: Int, takes: Int) {
        let rows = Rows(manifest)
        lock.lock()
        let haveIdeas = Set(ideas.map(\.id))
        let newIdeas = rows.ideas.filter { !haveIdeas.contains($0.id) }
        ideas += newIdeas
        for idea in newIdeas { tags[idea.id] = rows.tags[idea.id] }

        let haveTakes = Set(takes.map(\.id))
        let newTakes = rows.takes.filter { !haveTakes.contains($0.id) }
        let newTakeIds = Set(newTakes.map(\.id))
        takes += newTakes
        markers += rows.markers.filter { newTakeIds.contains($0.takeId) }

        let haveTracks = Set(songTracks.map(\.id))
        songTracks += rows.songTracks.filter { !haveTracks.contains($0.id) }
        let haveClips = Set(songClips.map(\.id))
        // A clip is of no use without its take and its track.
        let trackIds = Set(songTracks.map(\.id)), takeIds = Set(takes.map(\.id))
        songClips += rows.songClips.filter {
            !haveClips.contains($0.id) && trackIds.contains($0.trackId) && takeIds.contains($0.takeId)
        }

        let haveChords = Set(customChords.map(\.id))
        customChords += rows.customChords.filter { !haveChords.contains($0.id) }
        let haveTunings = Set(customTunings.map(\.id))
        customTunings += rows.customTunings.filter { !haveTunings.contains($0.id) }
        lock.unlock()
        save()
        return (newIdeas.count, newTakes.count)
    }

    // MARK: - Recordings that no idea knows

    /// Recordings that were still running when the app was closed, or that a damaged library doesn't know any more.
    /// It reads the files, so not on the main thread.
    public func findLostRecordings() -> [Take] {
        if file.isBlocked { return [] }
        lock.lock()
        let known = Set(takes.map(\.fileName))
        lock.unlock()
        var wasDamaged = false
        if case .damaged = file.problem { wasDamaged = true }
        return audioFiles().compactMap { url in
            let name = url.lastPathComponent
            if name.hasSuffix(".part") {
                try? FileManager.default.removeItem(at: url)
                return nil
            }
            guard !known.contains(name), name.hasSuffix(".wav"),
                  wasDamaged || name.hasPrefix("take_") || name.hasPrefix("import_") else { return nil }
            Wav.repair(url: url)
            guard let info = Wav.info(url: url), info.durationMs >= 300 else { return nil }
            let facts = try? FileManager.default.attributesOfItem(atPath: url.path)
            let made = (facts?[.creationDate] as? Date) ?? Date()
            return Take(
                ideaId: "",
                fileName: name,
                label: "Recovered \(made.formatted(date: .abbreviated, time: .shortened))",
                durationMs: info.durationMs,
                sizeBytes: (facts?[.size] as? NSNumber)?.int64Value ?? 0,
                sampleRate: info.sampleRate,
                channels: info.channels,
                peaks: Self.encodePeaks(Wav.peaks(url: url, buckets: 128)),
                createdAt: Int64(made.timeIntervalSince1970 * 1000)
            )
        }
        .sorted { $0.createdAt < $1.createdAt }
    }

    /// Puts what `findLostRecordings` found into an idea of its own.
    public func keepLostRecordings(_ found: [Take]) {
        let known = Set(takes.map(\.fileName))
        let lost = found.filter { !known.contains($0.fileName) }
        guard !lost.isEmpty else { return }
        let idea = Idea(title: "Recovered recordings", notes: "Pocket Studio was closed before these were saved.")
        upsertIdea(idea)
        for take in lost {
            var take = take
            take.ideaId = idea.id
            upsertTake(take)
        }
    }

    public func upsertIdea(_ idea: Idea) {
        lock.lock()
        var copy = idea
        copy.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        if let idx = ideas.firstIndex(where: { $0.id == copy.id }) {
            ideas[idx] = copy
        } else {
            ideas.append(copy)
        }
        let parsedTags = copy.tagsCsv
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        self.tags[copy.id] = parsedTags
        lock.unlock()
        save()
    }

    /// The idea as it is now, so that a change doesn't bring back what an older copy says about the rest.
    public func idea(id: String) -> Idea? { ideas.first { $0.id == id } }
    public func take(id: String) -> Take? { takes.first { $0.id == id } }

    public func updateIdea(id: String, _ change: (inout Idea) -> Void) {
        guard var idea = idea(id: id) else { return }
        let before = idea
        change(&idea)
        if idea != before { upsertIdea(idea) }
    }

    public func updateTake(id: String, _ change: (inout Take) -> Void) {
        guard var take = take(id: id) else { return }
        let before = take
        change(&take)
        if take != before { upsertTake(take) }
    }

    /// Takes the recordings off the phone that no take uses any more, once the library doesn't list them.
    private func removeUnusedAudio(_ names: [String]) {
        flush()
        if file.isBlocked { return }
        let used = Set(takes.map(\.fileName))
        for name in names where !name.isEmpty && !used.contains(name) {
            try? FileManager.default.removeItem(at: audioFileURL(fileName: name))
        }
    }

    public func deleteIdea(id: String, permanently: Bool = false) {
        lock.lock()
        var files: [String] = []
        if permanently {
            files = takes.filter { $0.ideaId == id }.map(\.fileName)
            let takeIds = Set(takes.filter { $0.ideaId == id }.map { $0.id })
            self.ideas.removeAll(where: { $0.id == id })
            self.takes.removeAll(where: { $0.ideaId == id })
            self.markers.removeAll(where: { takeIds.contains($0.takeId) })
            self.songTracks.removeAll(where: { $0.ideaId == id })
            self.songClips.removeAll(where: { $0.ideaId == id })
            self.tags.removeValue(forKey: id)
        } else {
            if let idx = ideas.firstIndex(where: { $0.id == id }) {
                var idea = ideas[idx]
                idea.deletedAt = Int64(Date().timeIntervalSince1970 * 1000)
                self.ideas[idx] = idea
            }
        }
        lock.unlock()
        save()
        if permanently { removeUnusedAudio(files) }
    }

    public func restoreIdea(id: String) {
        lock.lock()
        if let idx = ideas.firstIndex(where: { $0.id == id }) {
            var idea = ideas[idx]
            idea.deletedAt = nil
            self.ideas[idx] = idea
        }
        lock.unlock()
        save()
    }

    public func addTake(_ take: Take) {
        upsertTake(take)
    }

    public func upsertTake(_ take: Take) {
        lock.lock()
        var replaced: String?
        if let idx = takes.firstIndex(where: { $0.id == take.id }) {
            if takes[idx].fileName != take.fileName { replaced = takes[idx].fileName }
            self.takes[idx] = take
        } else {
            self.takes.append(take)
        }
        if let ideaIdx = ideas.firstIndex(where: { $0.id == take.ideaId }) {
            var idea = ideas[ideaIdx]
            idea.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
            self.ideas[ideaIdx] = idea
        }
        lock.unlock()
        save()
        if let replaced { removeUnusedAudio([replaced]) }
    }

    public func deleteTake(id: String) {
        lock.lock()
        let files = takes.filter { $0.id == id }.map(\.fileName)
        self.takes.removeAll(where: { $0.id == id })
        self.markers.removeAll(where: { $0.takeId == id })
        self.songClips.removeAll(where: { $0.takeId == id })
        lock.unlock()
        save()
        removeUnusedAudio(files)
    }

    public func addMarker(_ marker: Marker) {
        lock.lock()
        self.markers.append(marker)
        lock.unlock()
        save()
    }

    public func deleteMarker(id: String) {
        lock.lock()
        self.markers.removeAll(where: { $0.id == id })
        lock.unlock()
        save()
    }

    public func upsertTrack(_ track: SongTrack) {
        lock.lock()
        if let idx = songTracks.firstIndex(where: { $0.id == track.id }) {
            self.songTracks[idx] = track
        } else {
            self.songTracks.append(track)
        }
        lock.unlock()
        save()
    }

    public func deleteTrack(id: String) {
        lock.lock()
        self.songTracks.removeAll(where: { $0.id == id })
        self.songClips.removeAll(where: { $0.trackId == id })
        lock.unlock()
        save()
    }

    public func upsertClip(_ clip: SongClip) {
        lock.lock()
        if let idx = songClips.firstIndex(where: { $0.id == clip.id }) {
            self.songClips[idx] = clip
        } else {
            self.songClips.append(clip)
        }
        lock.unlock()
        save()
    }

    public func upsertClips(_ clipsToSave: [SongClip]) {
        guard !clipsToSave.isEmpty else { return }
        lock.lock()
        for clip in clipsToSave {
            if let idx = songClips.firstIndex(where: { $0.id == clip.id }) {
                self.songClips[idx] = clip
            } else {
                self.songClips.append(clip)
            }
        }
        lock.unlock()
        save()
    }

    public func deleteClip(id: String) {
        lock.lock()
        self.songClips.removeAll(where: { $0.id == id })
        lock.unlock()
        save()
    }

    public func replaceClips(for ideaId: String, with newClips: [SongClip]) {
        lock.lock()
        self.songClips.removeAll(where: { $0.ideaId == ideaId })
        self.songClips.append(contentsOf: newClips)
        lock.unlock()
        save()
    }

    public func upsertCustomChord(_ chord: CustomChord) {
        lock.lock()
        if let idx = customChords.firstIndex(where: { $0.id == chord.id }) {
            customChords[idx] = chord
        } else {
            customChords.append(chord)
        }
        lock.unlock()
        save()
    }

    public func deleteCustomChord(id: String) {
        lock.lock()
        customChords.removeAll(where: { $0.id == id })
        lock.unlock()
        save()
    }

    public func upsertCustomTuning(_ tuning: CustomTuning) {
        lock.lock()
        if let idx = customTunings.firstIndex(where: { $0.id == tuning.id }) {
            customTunings[idx] = tuning
        } else {
            customTunings.append(tuning)
        }
        lock.unlock()
        save()
    }

    public func deleteCustomTuning(id: String) {
        lock.lock()
        customTunings.removeAll(where: { $0.id == id })
        lock.unlock()
        save()
    }

    public func audioFileURL(fileName: String) -> URL {
        // Names also come from backups. They must not lead out of the folder, or to the folder itself.
        let name = (fileName as NSString).lastPathComponent
        let isUsable = !name.isEmpty && name != "." && name != ".." && name != "/"
        return audioDirectory.appendingPathComponent(isUsable ? name : "no-file")
    }

    public func updateTrack(id: String, _ change: (inout SongTrack) -> Void) {
        guard var track = songTracks.first(where: { $0.id == id }) else { return }
        change(&track)
        upsertTrack(track)
    }

    public func updateClip(id: String, _ change: (inout SongClip) -> Void) {
        guard var clip = songClips.first(where: { $0.id == id }) else { return }
        change(&clip)
        upsertClip(clip)
    }

    /// Encodes normalized peaks (0..255) as base64 string matching Android's `Peaks` format.
    public static func encodePeaks(_ peaks: [UInt8]) -> String {
        return Data(peaks).base64EncodedString()
    }

    public static func decodePeaks(_ encoded: String) -> [Float] {
        guard !encoded.isEmpty, let data = Data(base64Encoded: encoded) else { return [] }
        return data.map { Float($0) / 255.0 }
    }
}
