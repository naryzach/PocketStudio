import Foundation

public struct LibraryManifest: Codable, Equatable, Sendable {
    public var format: Int
    public var exportedAt: Int64
    public var ideas: [IdeaDto]
    public var customChords: [CustomChordDto]

    public init(
        format: Int = 1,
        exportedAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        ideas: [IdeaDto] = [],
        customChords: [CustomChordDto] = []
    ) {
        self.format = format
        self.exportedAt = exportedAt
        self.ideas = ideas
        self.customChords = customChords
    }
}

public struct IdeaDto: Codable, Equatable, Sendable {
    public var id: String
    public var title: String
    public var lyrics: String
    public var notes: String
    public var bpm: Int
    public var musicalKey: String
    public var favorite: Bool
    public var createdAt: Int64
    public var updatedAt: Int64
    public var deletedAt: Int64?
    public var tags: [String]
    public var takes: [TakeDto]
    public var capo: Int
    public var tab: String
    public var reverb: Int
    public var chordSet: String
    public var score: String
    public var mixMaster: Int
    public var mixBass: Int
    public var mixTreble: Int
    public var songTracks: [SongTrackDto]
    public var songClips: [SongClipDto]

    public init(
        id: String,
        title: String,
        lyrics: String = "",
        notes: String = "",
        bpm: Int = 0,
        musicalKey: String = "",
        favorite: Bool = false,
        createdAt: Int64,
        updatedAt: Int64,
        deletedAt: Int64? = nil,
        tags: [String] = [],
        takes: [TakeDto] = [],
        capo: Int = 0,
        tab: String = "",
        reverb: Int = 0,
        chordSet: String = "",
        score: String = "",
        mixMaster: Int = 100,
        mixBass: Int = 0,
        mixTreble: Int = 0,
        songTracks: [SongTrackDto] = [],
        songClips: [SongClipDto] = []
    ) {
        self.id = id
        self.title = title
        self.lyrics = lyrics
        self.notes = notes
        self.bpm = bpm
        self.musicalKey = musicalKey
        self.favorite = favorite
        self.createdAt = createdAt
        self.updatedAt = updatedAt
        self.deletedAt = deletedAt
        self.tags = tags
        self.takes = takes
        self.capo = capo
        self.tab = tab
        self.reverb = reverb
        self.chordSet = chordSet
        self.score = score
        self.mixMaster = mixMaster
        self.mixBass = mixBass
        self.mixTreble = mixTreble
        self.songTracks = songTracks
        self.songClips = songClips
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.title = try c.decode(String.self, forKey: .title)
        self.lyrics = try c.decodeIfPresent(String.self, forKey: .lyrics) ?? ""
        self.notes = try c.decodeIfPresent(String.self, forKey: .notes) ?? ""
        self.bpm = try c.decodeIfPresent(Int.self, forKey: .bpm) ?? 0
        self.musicalKey = try c.decodeIfPresent(String.self, forKey: .musicalKey) ?? ""
        self.favorite = try c.decodeIfPresent(Bool.self, forKey: .favorite) ?? false
        self.createdAt = try c.decode(Int64.self, forKey: .createdAt)
        self.updatedAt = try c.decode(Int64.self, forKey: .updatedAt)
        self.deletedAt = try c.decodeIfPresent(Int64.self, forKey: .deletedAt)
        self.tags = try c.decodeIfPresent([String].self, forKey: .tags) ?? []
        self.takes = try c.decodeIfPresent([TakeDto].self, forKey: .takes) ?? []
        self.capo = try c.decodeIfPresent(Int.self, forKey: .capo) ?? 0
        self.tab = try c.decodeIfPresent(String.self, forKey: .tab) ?? ""
        self.reverb = try c.decodeIfPresent(Int.self, forKey: .reverb) ?? 0
        self.chordSet = try c.decodeIfPresent(String.self, forKey: .chordSet) ?? ""
        self.score = try c.decodeIfPresent(String.self, forKey: .score) ?? ""
        self.mixMaster = try c.decodeIfPresent(Int.self, forKey: .mixMaster) ?? 100
        self.mixBass = try c.decodeIfPresent(Int.self, forKey: .mixBass) ?? 0
        self.mixTreble = try c.decodeIfPresent(Int.self, forKey: .mixTreble) ?? 0
        self.songTracks = try c.decodeIfPresent([SongTrackDto].self, forKey: .songTracks) ?? []
        self.songClips = try c.decodeIfPresent([SongClipDto].self, forKey: .songClips) ?? []
    }
}

public struct SongTrackDto: Codable, Equatable, Sendable {
    public var id: String
    public var name: String
    public var colorIndex: Int
    public var volume: Float
    public var muted: Bool
    public var sortOrder: Int

    public init(id: String, name: String, colorIndex: Int = 0, volume: Float = 1.0, muted: Bool = false, sortOrder: Int = 0) {
        self.id = id
        self.name = name
        self.colorIndex = colorIndex
        self.volume = volume
        self.muted = muted
        self.sortOrder = sortOrder
    }
}

public struct SongClipDto: Codable, Equatable, Sendable {
    public var id: String
    public var trackId: String
    public var takeId: String
    public var startMs: Int64
    public var srcStartMs: Int64
    public var srcEndMs: Int64
    public var volume: Float

    public init(id: String, trackId: String, takeId: String, startMs: Int64, srcStartMs: Int64 = 0, srcEndMs: Int64 = 0, volume: Float = 1.0) {
        self.id = id
        self.trackId = trackId
        self.takeId = takeId
        self.startMs = startMs
        self.srcStartMs = srcStartMs
        self.srcEndMs = srcEndMs
        self.volume = volume
    }
}

public struct CustomChordDto: Codable, Equatable, Sendable {
    public var id: String
    public var name: String
    public var frets: String
    public var baseFret: Int
    public var createdAt: Int64

    public init(id: String, name: String, frets: String, baseFret: Int = 1, createdAt: Int64 = 0) {
        self.id = id
        self.name = name
        self.frets = frets
        self.baseFret = baseFret
        self.createdAt = createdAt
    }
}

public struct TakeDto: Codable, Equatable, Sendable {
    public var id: String
    public var fileName: String
    public var label: String
    public var note: String
    public var durationMs: Int64
    public var sizeBytes: Int64
    public var sampleRate: Int
    public var channels: Int
    public var peaks: String
    public var clipped: Bool
    public var createdAt: Int64
    public var markers: [MarkerDto]
    public var volume: Float
    public var pan: Float
    public var inMix: Bool
    public var offsetMs: Int
    public var bass: Int
    public var treble: Int
    public var reverb: Int
    public var notes: String
    public var noteSound: String

    public init(
        id: String,
        fileName: String,
        label: String = "",
        note: String = "",
        durationMs: Int64,
        sizeBytes: Int64,
        sampleRate: Int,
        channels: Int,
        peaks: String = "",
        clipped: Bool = false,
        createdAt: Int64,
        markers: [MarkerDto] = [],
        volume: Float = 1.0,
        pan: Float = 0.0,
        inMix: Bool = false,
        offsetMs: Int = 0,
        bass: Int = 0,
        treble: Int = 0,
        reverb: Int = 0,
        notes: String = "",
        noteSound: String = ""
    ) {
        self.id = id
        self.fileName = fileName
        self.label = label
        self.note = note
        self.durationMs = durationMs
        self.sizeBytes = sizeBytes
        self.sampleRate = sampleRate
        self.channels = channels
        self.peaks = peaks
        self.clipped = clipped
        self.createdAt = createdAt
        self.markers = markers
        self.volume = volume
        self.pan = pan
        self.inMix = inMix
        self.offsetMs = offsetMs
        self.bass = bass
        self.treble = treble
        self.reverb = reverb
        self.notes = notes
        self.noteSound = noteSound
    }
}

public struct MarkerDto: Codable, Equatable, Sendable {
    public var id: String
    public var positionMs: Int64
    public var label: String

    public init(id: String, positionMs: Int64, label: String) {
        self.id = id
        self.positionMs = positionMs
        self.label = label
    }
}

public enum ManifestCodec {
    private static var encoder: JSONEncoder {
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        return enc
    }

    private static var decoder: JSONDecoder {
        return JSONDecoder()
    }

    public static func encode(_ manifest: LibraryManifest) throws -> String {
        let data = try encoder.encode(manifest)
        return String(decoding: data, as: UTF8.self)
    }

    public static func decode(_ text: String) throws -> LibraryManifest {
        let data = Data(text.utf8)
        return try decoder.decode(LibraryManifest.self, from: data)
    }

    public static func build(
        ideas: [Idea],
        takes: [Take],
        markers: [Marker],
        tags: [String: [String]],
        now: Int64,
        customChords: [CustomChord] = [],
        songTracks: [SongTrack] = [],
        songClips: [SongClip] = []
    ) -> LibraryManifest {
        let markersByTake = Dictionary(grouping: markers, by: { $0.takeId })
        let tracksByIdea = Dictionary(grouping: songTracks, by: { $0.ideaId })
        let clipsByIdea = Dictionary(grouping: songClips, by: { $0.ideaId })
        let takesByIdea = Dictionary(grouping: takes, by: { $0.ideaId })

        let ideasDto: [IdeaDto] = ideas.sorted(by: { $0.createdAt < $1.createdAt }).map { idea in
            let ideaTakes = takesByIdea[idea.id] ?? []
            let takeDtos = ideaTakes.map { take in
                let takeMarkers = markersByTake[take.id] ?? []
                let markerDtos = takeMarkers.map { MarkerDto(id: $0.id, positionMs: $0.positionMs, label: $0.label) }
                return TakeDto(
                    id: take.id,
                    fileName: take.fileName,
                    label: take.label,
                    note: take.note,
                    durationMs: take.durationMs,
                    sizeBytes: take.sizeBytes,
                    sampleRate: take.sampleRate,
                    channels: take.channels,
                    peaks: take.peaks,
                    clipped: take.clipped,
                    createdAt: take.createdAt,
                    markers: markerDtos,
                    volume: take.volume,
                    pan: take.pan,
                    inMix: take.inMix,
                    offsetMs: take.offsetMs,
                    bass: take.bass,
                    treble: take.treble,
                    reverb: take.reverb,
                    notes: take.notesJson,
                    noteSound: take.noteSound
                )
            }
            let trackDtos = (tracksByIdea[idea.id] ?? []).map {
                SongTrackDto(id: $0.id, name: $0.name, colorIndex: $0.colorIndex, volume: $0.volume, muted: $0.muted, sortOrder: $0.sortOrder)
            }
            let clipDtos = (clipsByIdea[idea.id] ?? []).map {
                SongClipDto(id: $0.id, trackId: $0.trackId, takeId: $0.takeId, startMs: $0.startMs, srcStartMs: $0.srcStartMs, srcEndMs: $0.srcEndMs, volume: $0.volume)
            }
            return IdeaDto(
                id: idea.id,
                title: idea.title,
                lyrics: idea.lyrics,
                notes: idea.notes,
                bpm: idea.bpm,
                musicalKey: idea.musicalKey,
                favorite: idea.favorite,
                createdAt: idea.createdAt,
                updatedAt: idea.updatedAt,
                deletedAt: idea.deletedAt,
                tags: tags[idea.id] ?? [],
                takes: takeDtos,
                capo: idea.capo,
                tab: idea.tabJson,
                reverb: idea.reverb,
                chordSet: idea.chordSet,
                score: idea.scoreJson,
                mixMaster: idea.mixMaster,
                mixBass: idea.mixBass,
                mixTreble: idea.mixTreble,
                songTracks: trackDtos,
                songClips: clipDtos
            )
        }

        let chordDtos = customChords.sorted(by: { $0.createdAt < $1.createdAt }).map {
            CustomChordDto(id: $0.id, name: $0.name, frets: $0.frets, baseFret: $0.baseFret, createdAt: $0.createdAt)
        }

        return LibraryManifest(
            format: 1,
            exportedAt: now,
            ideas: ideasDto,
            customChords: chordDtos
        )
    }
}
