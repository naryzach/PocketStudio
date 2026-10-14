package com.naryzach.pocketstudio.data.db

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
