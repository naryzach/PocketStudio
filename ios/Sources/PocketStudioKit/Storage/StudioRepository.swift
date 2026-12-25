import Foundation
import Combine

public final class StudioRepository: ObservableObject, @unchecked Sendable {
    public let baseDirectory: URL
    public let audioDirectory: URL
    private let dbFile: URL
    private let lock = NSLock()

    @Published public private(set) var ideas: [Idea] = []
    @Published public private(set) var takes: [Take] = []
    @Published public private(set) var markers: [Marker] = []
    @Published public private(set) var songTracks: [SongTrack] = []
    @Published public private(set) var songClips: [SongClip] = []
    @Published public private(set) var customChords: [CustomChord] = []
    @Published public private(set) var customTunings: [CustomTuning] = []
    @Published public private(set) var tags: [String: [String]] = [:]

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
                mixTreble: idto.mixTreble,
                tagsCsv: idto.tags.joined(separator: ", ")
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
        let snapshotIdeas = ideas
        let snapshotTakes = takes
        let snapshotMarkers = markers
        let snapshotTags = tags
        let snapshotChords = customChords
        let snapshotTracks = songTracks
        let snapshotClips = songClips
        lock.unlock()

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let manifest = ManifestCodec.build(
            ideas: snapshotIdeas,
            takes: snapshotTakes,
            markers: snapshotMarkers,
            tags: snapshotTags,
            now: now,
            customChords: snapshotChords,
            songTracks: snapshotTracks,
            songClips: snapshotClips
        )

        if let json = try? ManifestCodec.encode(manifest),
           let data = json.data(using: .utf8) {
            try? data.write(to: dbFile, options: .atomic)
        }
    }

    public func upsertIdea(_ idea: Idea) {
        lock.lock()
        var copy = idea
        copy.updatedAt = Int64(Date().timeIntervalSince1970 * 1000)
        var updated = ideas.filter { $0.id != copy.id }
        updated.append(copy)
        self.ideas = updated
        let parsedTags = copy.tagsCsv
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        self.tags[copy.id] = parsedTags
        lock.unlock()
        save()
    }

    public func deleteIdea(id: String, permanently: Bool = false) {
        lock.lock()
        if permanently {
            let takeFiles = takes.filter { $0.ideaId == id }.map { audioDirectory.appendingPathComponent($0.fileName) }
            for f in takeFiles { try? FileManager.default.removeItem(at: f) }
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
        if let idx = takes.firstIndex(where: { $0.id == take.id }) {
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
        return audioDirectory.appendingPathComponent(fileName)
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
