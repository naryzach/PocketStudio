package com.naryzach.pocketstudio.data.backup

import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Everything about the library except the audio itself, as plain JSON: readable by a person, and enough to rebuild the
 * library from a fresh install once the audio files are put back.
 */
@Serializable
data class LibraryManifest(
    val format: Int = 1,
    val exportedAt: Long,
    val ideas: List<IdeaDto>,
    /** The person's own chord diagrams (added in app version 0.3). */
    val customChords: List<CustomChordDto> = emptyList(),
)

@Serializable
data class IdeaDto(
    val id: String,
    val title: String,
    val lyrics: String = "",
    val notes: String = "",
    val bpm: Int = 0,
    val musicalKey: String = "",
    val favorite: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val tags: List<String> = emptyList(),
    val takes: List<TakeDto> = emptyList(),
    // added in app version 0.2: older backups simply lack them
    val capo: Int = 0,
    val tab: String = "",
    val reverb: Int = 0,
    // added in app version 0.3
    val chordSet: String = "",
    val score: String = "",
    // added in app version 0.4
    val mixMaster: Int = 100,
    val mixBass: Int = 0,
    val mixTreble: Int = 0,
    // added with database version 5: the song builder's layers and clips
    val songTracks: List<SongTrackDto> = emptyList(),
    val songClips: List<SongClipDto> = emptyList(),
)

@Serializable
data class SongTrackDto(
    val id: String, val name: String, val colorIndex: Int = 0, val volume: Float = 1f, val muted: Boolean = false, val sortOrder: Int = 0,
)

@Serializable
data class SongClipDto(
    val id: String, val trackId: String, val takeId: String, val startMs: Long,
    val srcStartMs: Long = 0, val srcEndMs: Long = 0, val volume: Float = 1f,
)

@Serializable
data class CustomChordDto(val id: String, val name: String, val frets: String, val baseFret: Int = 1, val createdAt: Long = 0)

@Serializable
data class TakeDto(
    val id: String,
    val fileName: String,
    val label: String = "",
    val note: String = "",
    val durationMs: Long,
    val sizeBytes: Long,
    val sampleRate: Int,
    val channels: Int,
    val peaks: String = "",
    val clipped: Boolean = false,
    val createdAt: Long,
    val markers: List<MarkerDto> = emptyList(),
    // mixer settings, added in app version 0.2
    val volume: Float = 1f,
    val pan: Float = 0f,
    val inMix: Boolean = false,
    val offsetMs: Int = 0,
    // each take's own tone and reverb, added with database version 5
    val bass: Int = 0,
    val treble: Int = 0,
    val reverb: Int = 0,
    // the notes a piano or drum take was played with, added with database version 6
    val notes: String = "",
    val noteSound: String = "",
)

@Serializable
data class MarkerDto(val id: String, val positionMs: Long, val label: String)

object ManifestCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encode(manifest: LibraryManifest): String = json.encodeToString(LibraryManifest.serializer(), manifest)
    fun decode(text: String): LibraryManifest = json.decodeFromString(LibraryManifest.serializer(), text)

    fun build(
        ideas: List<IdeaEntity>,
        takes: List<TakeEntity>,
        markers: List<MarkerEntity>,
        tags: Map<String, List<String>>,
        now: Long,
        customChords: List<com.naryzach.pocketstudio.data.db.CustomChordEntity> = emptyList(),
        songTracks: List<com.naryzach.pocketstudio.data.db.SongTrackEntity> = emptyList(),
        songClips: List<com.naryzach.pocketstudio.data.db.SongClipEntity> = emptyList(),
    ): LibraryManifest {
        val markersByTake = markers.groupBy { it.takeId }
        val tracksByIdea = songTracks.groupBy { it.ideaId }
        val clipsByIdea = songClips.groupBy { it.ideaId }
        val takesByIdea = takes.groupBy { it.ideaId }
        return LibraryManifest(
            exportedAt = now,
            customChords = customChords.sortedBy { it.createdAt }.map { CustomChordDto(it.id, it.name, it.frets, it.baseFret, it.createdAt) },
            ideas = ideas.sortedBy { it.createdAt }.map { i ->
                IdeaDto(
                    id = i.id, title = i.title, lyrics = i.lyrics, notes = i.notes, bpm = i.bpm, musicalKey = i.musicalKey,
                    favorite = i.favorite, createdAt = i.createdAt, updatedAt = i.updatedAt, deletedAt = i.deletedAt,
                    tags = tags[i.id].orEmpty().sorted(),
                    capo = i.capo, tab = i.tabJson, reverb = i.reverb, chordSet = i.chordSet, score = i.scoreJson,
                    mixMaster = i.mixMaster, mixBass = i.mixBass, mixTreble = i.mixTreble,
                    songTracks = tracksByIdea[i.id].orEmpty().sortedBy { it.sortOrder }.map { SongTrackDto(it.id, it.name, it.colorIndex, it.volume, it.muted, it.sortOrder) },
                    songClips = clipsByIdea[i.id].orEmpty().sortedBy { it.startMs }.map { SongClipDto(it.id, it.trackId, it.takeId, it.startMs, it.srcStartMs, it.srcEndMs, it.volume) },
                    takes = takesByIdea[i.id].orEmpty().sortedBy { it.createdAt }.map { t ->
                        TakeDto(
                            id = t.id, fileName = t.fileName, label = t.label, note = t.note, durationMs = t.durationMs,
                            sizeBytes = t.sizeBytes, sampleRate = t.sampleRate, channels = t.channels, peaks = t.peaks,
                            clipped = t.clipped, createdAt = t.createdAt,
                            volume = t.volume, pan = t.pan, inMix = t.inMix, offsetMs = t.offsetMs,
                            bass = t.bass, treble = t.treble, reverb = t.reverb, notes = t.notesJson, noteSound = t.noteSound,
                            markers = markersByTake[t.id].orEmpty().sortedBy { it.positionMs }.map { MarkerDto(it.id, it.positionMs, it.label) },
                        )
                    },
                )
            },
        )
    }
}
