package com.naryzach.pocketstudio.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One song idea: everything about it lives together (takes, lyrics, notes, tab). */
@Entity(tableName = "ideas", indices = [Index("updatedAt"), Index("deletedAt")])
data class IdeaEntity(
    @PrimaryKey val id: String,
    val title: String,
    val lyrics: String,
    val notes: String,
    /** 0 = not set. */
    val bpm: Int,
    /** "Am", "F#", ... empty when not set. */
    val musicalKey: String,
    val favorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    /** Set while the idea is in the trash (epoch millis). */
    val deletedAt: Long?,
    /** Capo fret (0 = none). The chord view shows the shapes to play with the capo on. */
    @ColumnInfo(defaultValue = "0") val capo: Int = 0,
    /** The guitar tab as JSON (see [com.naryzach.pocketstudio.music.TabCodec]); empty when there is none. */
    @ColumnInfo(defaultValue = "''") val tabJson: String = "",
    /** One-knob reverb on the mix, 0..100. */
    @ColumnInfo(defaultValue = "0") val reverb: Int = 0,
    /** Chords picked for this session, space separated ("Am G C F"). Empty means "show the main chords for the key". */
    @ColumnInfo(defaultValue = "''") val chordSet: String = "",
    /** The piano score as JSON (see [com.naryzach.pocketstudio.music.ScoreCodec]); empty when there is none. */
    @ColumnInfo(defaultValue = "''") val scoreJson: String = "",
    /** Mix: master level in percent (100 = as mixed). */
    @ColumnInfo(defaultValue = "100") val mixMaster: Int = 100,
    /** Mix: bass and treble in dB, -12..12 (0 = flat). */
    @ColumnInfo(defaultValue = "0") val mixBass: Int = 0,
    @ColumnInfo(defaultValue = "0") val mixTreble: Int = 0,
)

/** A chord diagram the person made or changed. Several can share a name; they are offered before the built-in fingerings. */
@Entity(tableName = "custom_chords", indices = [Index("name")])
data class CustomChordEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** "-1,3,2,0,1,0": low E to high e, -1 muted, 0 open, otherwise the fret. */
    val frets: String,
    val baseFret: Int,
    val createdAt: Long,
)

@Entity(
    tableName = "takes",
    foreignKeys = [ForeignKey(IdeaEntity::class, parentColumns = ["id"], childColumns = ["ideaId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("ideaId")],
)
data class TakeEntity(
    @PrimaryKey val id: String,
    val ideaId: String,
    /** File name inside the app's audio folder (also the name used on the backup destination). */
    val fileName: String,
    val label: String,
    val note: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val sampleRate: Int,
    val channels: Int,
    /** Waveform: one byte per bucket (0..255), base64. See [com.naryzach.pocketstudio.audio.Peaks]. */
    val peaks: String,
    /** True when the input hit full scale at some point. */
    val clipped: Boolean,
    val createdAt: Long,
    /** Mixer: how loud this take is in the idea's mix (1.0 = as recorded). */
    @ColumnInfo(defaultValue = "1.0") val volume: Float = 1f,
    /** Mixer: -1 hard left .. 1 hard right. */
    @ColumnInfo(defaultValue = "0.0") val pan: Float = 0f,
    /** Whether this take is one of the layers that make up the mix. */
    @ColumnInfo(defaultValue = "0") val inMix: Boolean = false,
    /** Mixer: shifts the take against the others. Negative = earlier. Fixes the delay between hearing a backing and recording over it. */
    @ColumnInfo(defaultValue = "0") val offsetMs: Int = 0,
    /** Mixer: this take's own bass and treble in dB (-12..12), and its own reverb (0..100). */
    @ColumnInfo(defaultValue = "0") val bass: Int = 0,
    @ColumnInfo(defaultValue = "0") val treble: Int = 0,
    @ColumnInfo(defaultValue = "0") val reverb: Int = 0,
    /** The notes played on the piano or drum kit to make this take (see [com.naryzach.pocketstudio.music.MidiCodec]); empty for a take from the microphone. */
    @ColumnInfo(defaultValue = "''") val notesJson: String = "",
    /** The sound those notes were played in: the name of a [com.naryzach.pocketstudio.audio.KeySound]. */
    @ColumnInfo(defaultValue = "''") val noteSound: String = "",
)

/** A named point in a take ("verse starts", "fix this bit"). */
@Entity(
    tableName = "markers",
    foreignKeys = [ForeignKey(TakeEntity::class, parentColumns = ["id"], childColumns = ["takeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("takeId")],
)
data class MarkerEntity(
    @PrimaryKey val id: String,
    val takeId: String,
    val positionMs: Long,
    val label: String,
)

@Entity(
    tableName = "idea_tags",
    primaryKeys = ["ideaId", "tag"],
    foreignKeys = [ForeignKey(IdeaEntity::class, parentColumns = ["id"], childColumns = ["ideaId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tag")],
)
data class IdeaTagEntity(val ideaId: String, val tag: String)

// ---- query result shapes (not tables) ----------------------------------------------------------------------

/** One row of the library list: what the card shows, without loading whole lyrics. */
data class IdeaRow(
    val id: String,
    val title: String,
    val lyricsPreview: String,
    val favorite: Boolean,
    val bpm: Int,
    val musicalKey: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val takeCount: Int,
    val totalMs: Long,
    val tagsCsv: String?,
    val latestPeaks: String?,
)

data class TagCount(val tag: String, val count: Int)

data class StorageTotals(val count: Int, val bytes: Long)

/** One layer of a song arrangement (Vocals, Guitar, ...): clips of the session's takes are placed along its timeline. */
@Entity(
    tableName = "song_tracks",
    foreignKeys = [ForeignKey(IdeaEntity::class, parentColumns = ["id"], childColumns = ["ideaId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("ideaId")],
)
data class SongTrackEntity(
    @PrimaryKey val id: String,
    val ideaId: String,
    val name: String,
    /** Which of the app's layer colors to draw it in. */
    @ColumnInfo(defaultValue = "0") val colorIndex: Int = 0,
    /** How loud the whole layer is in the song (1.0 = as recorded). */
    @ColumnInfo(defaultValue = "1.0") val volume: Float = 1f,
    @ColumnInfo(defaultValue = "0") val muted: Boolean = false,
    /** Top to bottom. */
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
)

/** A take (or a part of one) placed on a layer of the song, starting [startMs] into the song. */
@Entity(
    tableName = "song_clips",
    foreignKeys = [
        ForeignKey(SongTrackEntity::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TakeEntity::class, parentColumns = ["id"], childColumns = ["takeId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("ideaId"), Index("trackId"), Index("takeId")],
)
data class SongClipEntity(
    @PrimaryKey val id: String,
    val ideaId: String,
    val trackId: String,
    val takeId: String,
    /** Where on the song's timeline the clip starts. */
    val startMs: Long,
    /** The part of the take that plays: from [srcStartMs] to [srcEndMs] (0 = to the end of the take). */
    @ColumnInfo(defaultValue = "0") val srcStartMs: Long = 0,
    @ColumnInfo(defaultValue = "0") val srcEndMs: Long = 0,
    @ColumnInfo(defaultValue = "1.0") val volume: Float = 1f,
)
