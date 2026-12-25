import Foundation

public final class StudioRepository: @unchecked Sendable {
    public let baseDirectory: URL
    public let audioDirectory: URL
    private let dbFile: URL
    private let lock = NSLock()

    public private(set) var ideas: [Idea] = []
    public private(set) var takes: [Take] = []
    public private(set) var markers: [Marker] = []
    public private(set) var songTracks: [SongTrack] = []
    public private(set) var songClips: [SongClip] = []
    public private(set) var customChords: [CustomChord] = []
    public private(set) var customTunings: [CustomTuning] = []
    public private(set) var tags: [String: [String]] = [:]

    public init(baseDirectory: URL) {
        self.baseDirectory = baseDirectory
        self.audioDirectory = baseDirectory.appendingPathComponent("audio", isDirectory: true)
        self.dbFile = baseDirectory.appendingPathComponent("library.json")

        try? FileManager.default.createDirectory(at: audioDirectory, withIntermediateDirectories: true)
        load()
    }

    public static func defaultLocation() -> URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first!
        return docs.appendingPathComponent("PocketStudio", isDirectory: true)
    }

    public func load() {
        lock.lock()
        defer { lock.unlock() }

        guard let data = try? Data(contentsOf: dbFile),
              let manifest = try? ManifestCodec.decode(String(decoding: data, as: UTF8.self)) else {
            return
        }

        var loadedIdeas: [Idea] = []
        var loadedTakes: [Take] = []
        var loadedMarkers: [Marker] = []
        var loadedTracks: [SongTrack] = []
        var loadedClips: [SongClip] = []
        var loadedTags: [String: [String]] = [:]

        for idto in manifest.ideas {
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
                mixTreble: idto.mixTreble
            )
            loadedIdeas.append(idea)
            loadedTags[idto.id] = idto.tags

            for tdto in idto.takes {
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
                loadedTakes.append(take)

                for mdto in tdto.markers {
                    loadedMarkers.append(Marker(id: mdto.id, takeId: tdto.id, positionMs: mdto.positionMs, label: mdto.label))
                }
            }

            for trk in idto.songTracks {
                loadedTracks.append(SongTrack(id: trk.id, ideaId: idto.id, name: trk.name, colorIndex: trk.colorIndex, volume: trk.volume, muted: trk.muted, sortOrder: trk.sortOrder))
            }

            for clp in idto.songClips {
                loadedClips.append(SongClip(id: clp.id, ideaId: idto.id, trackId: clp.trackId, takeId: clp.takeId, startMs: clp.startMs, srcStartMs: clp.srcStartMs, srcEndMs: clp.srcEndMs, volume: clp.volume))
            }
        }

        self.ideas = loadedIdeas
        self.takes = loadedTakes
        self.markers = loadedMarkers
        self.songTracks = loadedTracks
        self.songClips = loadedClips
        self.tags = loadedTags
        self.customChords = manifest.customChords.map {
            CustomChord(id: $0.id, name: $0.name, frets: $0.frets, baseFret: $0.baseFret, createdAt: $0.createdAt)
        }
    }

    public func save() {
        lock.lock()
        defer { lock.unlock() }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let manifest = ManifestCodec.build(
            ideas: ideas,
            takes: takes,
            markers: markers,
            tags: tags,
            now: now,
            customChords: customChords,
            songTracks: songTracks,
            songClips: songClips
        )

        if let json = try? ManifestCodec.encode(manifest),
           let data = json.data(using: .utf8) {
            try? data.write(to: dbFile, options: .atomic)
        }
    }

    public func upsertIdea(_ idea: Idea) {
        lock.lock()
        var updated = ideas.filter { $0.id != idea.id }
        updated.append(idea)
        self.ideas = updated
        lock.unlock()
        save()
    }

    public func deleteIdea(id: String, permanently: Bool = false) {
        lock.lock()
        if permanently {
            self.ideas.removeAll(where: { $0.id == id })
            self.takes.removeAll(where: { $0.ideaId == id })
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
        lock.lock()
        self.takes.append(take)
        lock.unlock()
        save()
    }

    public func deleteTake(id: String) {
        lock.lock()
        if let take = takes.first(where: { $0.id == id }) {
            let file = audioDirectory.appendingPathComponent(take.fileName)
            try? FileManager.default.removeItem(at: file)
        }
        self.takes.removeAll(where: { $0.id == id })
        self.markers.removeAll(where: { $0.takeId == id })
        self.songClips.removeAll(where: { $0.takeId == id })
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
        return audioDirectory.appendingPathComponent(fileName)
    }
}
