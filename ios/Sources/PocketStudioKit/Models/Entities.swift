import Foundation

public struct Idea: Codable, Identifiable, Equatable, Hashable, Sendable {
    public var id: String
    public var title: String
    public var lyrics: String
    public var notes: String
    public var bpm: Int
    public var musicalKey: String
    public var favorite: BooleanLiteralType
    public var createdAt: Int64
    public var updatedAt: Int64
    public var deletedAt: Int64?
    public var capo: Int
    public var tabJson: String
    public var reverb: Int
    public var chordSet: String
    public var scoreJson: String
    public var mixMaster: Int
    public var mixBass: Int
    public var mixTreble: Int
    public var tagsCsv: String

    public init(
        id: String = UUID().uuidString,
        title: String = "Untitled",
        lyrics: String = "",
        notes: String = "",
        bpm: Int = 0,
        musicalKey: String = "",
        favorite: Bool = false,
        createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        updatedAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        deletedAt: Int64? = nil,
        capo: Int = 0,
        tabJson: String = "",
        reverb: Int = 0,
        chordSet: String = "",
        scoreJson: String = "",
        mixMaster: Int = 100,
        mixBass: Int = 0,
        mixTreble: Int = 0,
        tagsCsv: String = ""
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
        self.capo = capo
        self.tabJson = tabJson
        self.reverb = reverb
        self.chordSet = chordSet
        self.scoreJson = scoreJson
        self.mixMaster = mixMaster
        self.mixBass = mixBass
        self.mixTreble = mixTreble
        self.tagsCsv = tagsCsv
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        title = try container.decodeIfPresent(String.self, forKey: .title) ?? "Untitled"
        lyrics = try container.decodeIfPresent(String.self, forKey: .lyrics) ?? ""
        notes = try container.decodeIfPresent(String.self, forKey: .notes) ?? ""
        bpm = try container.decodeIfPresent(Int.self, forKey: .bpm) ?? 0
        musicalKey = try container.decodeIfPresent(String.self, forKey: .musicalKey) ?? ""
        favorite = try container.decodeIfPresent(Bool.self, forKey: .favorite) ?? false
        createdAt = try container.decodeIfPresent(Int64.self, forKey: .createdAt) ?? 0
        updatedAt = try container.decodeIfPresent(Int64.self, forKey: .updatedAt) ?? 0
        deletedAt = try container.decodeIfPresent(Int64.self, forKey: .deletedAt)
        capo = try container.decodeIfPresent(Int.self, forKey: .capo) ?? 0
        tabJson = try container.decodeIfPresent(String.self, forKey: .tabJson) ?? ""
        reverb = try container.decodeIfPresent(Int.self, forKey: .reverb) ?? 0
        chordSet = try container.decodeIfPresent(String.self, forKey: .chordSet) ?? ""
        scoreJson = try container.decodeIfPresent(String.self, forKey: .scoreJson) ?? ""
        mixMaster = try container.decodeIfPresent(Int.self, forKey: .mixMaster) ?? 100
        mixBass = try container.decodeIfPresent(Int.self, forKey: .mixBass) ?? 0
        mixTreble = try container.decodeIfPresent(Int.self, forKey: .mixTreble) ?? 0
        tagsCsv = try container.decodeIfPresent(String.self, forKey: .tagsCsv) ?? ""
    }
}

public struct CustomChord: Codable, Identifiable, Equatable, Sendable {
    public var id: String
    public var name: String
    public var frets: String
    public var baseFret: Int
    public var createdAt: Int64

    public init(
        id: String = UUID().uuidString,
        name: String,
        frets: String,
        baseFret: Int = 1,
        createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.id = id
        self.name = name
        self.frets = frets
        self.baseFret = baseFret
        self.createdAt = createdAt
    }
}

public struct Take: Codable, Identifiable, Equatable, Sendable {
    public var id: String
    public var ideaId: String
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
    public var volume: Float
    public var pan: Float
    public var inMix: Bool
    public var offsetMs: Int
    public var bass: Int
    public var treble: Int
    public var reverb: Int
    public var notesJson: String
    public var noteSound: String

    public init(
        id: String = UUID().uuidString,
        ideaId: String,
        fileName: String,
        label: String = "Take",
        note: String = "",
        durationMs: Int64 = 0,
        sizeBytes: Int64 = 0,
        sampleRate: Int = 48000,
        channels: Int = 1,
        peaks: String = "",
        clipped: Bool = false,
        createdAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        volume: Float = 1.0,
        pan: Float = 0.0,
        inMix: Bool = false,
        offsetMs: Int = 0,
        bass: Int = 0,
        treble: Int = 0,
        reverb: Int = 0,
        notesJson: String = "",
        noteSound: String = ""
    ) {
        self.id = id
        self.ideaId = ideaId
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
        self.volume = volume
        self.pan = pan
        self.inMix = inMix
        self.offsetMs = offsetMs
        self.bass = bass
        self.treble = treble
        self.reverb = reverb
        self.notesJson = notesJson
        self.noteSound = noteSound
    }
}

public struct Marker: Codable, Identifiable, Equatable, Sendable {
    public var id: String
    public var takeId: String
    public var positionMs: Int64
    public var label: String

    public init(id: String = UUID().uuidString, takeId: String, positionMs: Int64, label: String) {
        self.id = id
        self.takeId = takeId
        self.positionMs = positionMs
        self.label = label
    }
}

public struct SongTrack: Codable, Identifiable, Equatable, Sendable {
    public var id: String
    public var ideaId: String
    public var name: String
    public var colorIndex: Int
    public var volume: Float
    public var muted: Bool
    public var sortOrder: Int

    public init(
        id: String = UUID().uuidString,
        ideaId: String,
        name: String,
        colorIndex: Int = 0,
        volume: Float = 1.0,
        muted: Bool = false,
        sortOrder: Int = 0
    ) {
        self.id = id
        self.ideaId = ideaId
        self.name = name
        self.colorIndex = colorIndex
        self.volume = volume
        self.muted = muted
        self.sortOrder = sortOrder
    }
}

public struct SongClip: Codable, Identifiable, Equatable, Sendable {
    public var id: String
    public var ideaId: String
    public var trackId: String
    public var takeId: String
    public var startMs: Int64
    public var srcStartMs: Int64
    public var srcEndMs: Int64
    public var volume: Float

    public init(
        id: String = UUID().uuidString,
        ideaId: String = "",
        trackId: String = "",
        takeId: String,
        startMs: Int64 = 0,
        srcStartMs: Int64 = 0,
        srcEndMs: Int64 = 0,
        volume: Float = 1.0
    ) {
        self.id = id
        self.ideaId = ideaId
        self.trackId = trackId
        self.takeId = takeId
        self.startMs = startMs
        self.srcStartMs = srcStartMs
        self.srcEndMs = srcEndMs
        self.volume = volume
    }
}
