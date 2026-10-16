package com.naryzach.pocketstudio.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface IdeaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(idea: IdeaEntity)

    @Update
    suspend fun update(idea: IdeaEntity)

    @Query("SELECT * FROM ideas WHERE id = :id")
    suspend fun get(id: String): IdeaEntity?

    @Query("SELECT * FROM ideas WHERE id = :id")
    fun observe(id: String): Flow<IdeaEntity?>

    @Query("SELECT * FROM ideas")
    suspend fun all(): List<IdeaEntity>

    @Query("UPDATE ideas SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun setTitle(id: String, title: String, now: Long)

    @Query("UPDATE ideas SET lyrics = :lyrics, updatedAt = :now WHERE id = :id")
    suspend fun setLyrics(id: String, lyrics: String, now: Long)

    @Query("UPDATE ideas SET notes = :notes, updatedAt = :now WHERE id = :id")
    suspend fun setNotes(id: String, notes: String, now: Long)

    @Query("UPDATE ideas SET bpm = :bpm, musicalKey = :key, updatedAt = :now WHERE id = :id")
    suspend fun setMeta(id: String, bpm: Int, key: String, now: Long)

    @Query("UPDATE ideas SET capo = :capo, updatedAt = :now WHERE id = :id")
    suspend fun setCapo(id: String, capo: Int, now: Long)

    @Query("UPDATE ideas SET tabJson = :tabJson, updatedAt = :now WHERE id = :id")
    suspend fun setTab(id: String, tabJson: String, now: Long)

    @Query("UPDATE ideas SET reverb = :reverb, updatedAt = :now WHERE id = :id")
    suspend fun setReverb(id: String, reverb: Int, now: Long)

    @Query("UPDATE ideas SET mixMaster = :master, mixBass = :bass, mixTreble = :treble, updatedAt = :now WHERE id = :id")
    suspend fun setMixTone(id: String, master: Int, bass: Int, treble: Int, now: Long)

    @Query("UPDATE ideas SET chordSet = :chordSet, updatedAt = :now WHERE id = :id")
    suspend fun setChordSet(id: String, chordSet: String, now: Long)

    @Query("UPDATE ideas SET scoreJson = :scoreJson, updatedAt = :now WHERE id = :id")
    suspend fun setScore(id: String, scoreJson: String, now: Long)

    @Query("UPDATE ideas SET favorite = :favorite, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean, now: Long)

    @Query("UPDATE ideas SET deletedAt = :deletedAt, updatedAt = :now WHERE id = :id")
    suspend fun setDeleted(id: String, deletedAt: Long?, now: Long)

    @Query("UPDATE ideas SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("DELETE FROM ideas WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT id FROM ideas WHERE deletedAt IS NOT NULL AND deletedAt < :before")
    suspend fun idsDeletedBefore(before: Long): List<String>

    @Query("SELECT COUNT(*) FROM ideas")
    suspend fun count(): Int

    /**
     * The library list. [q] matches the title, lyrics, notes or a tag; an empty string matches everything.
     * [trash] = 1 lists the trash instead.
     */
    @Query(
        """
        SELECT i.id AS id, i.title AS title, substr(i.lyrics, 1, 200) AS lyricsPreview, i.favorite AS favorite,
               i.bpm AS bpm, i.musicalKey AS musicalKey, i.createdAt AS createdAt, i.updatedAt AS updatedAt, i.deletedAt AS deletedAt,
               (SELECT COUNT(*) FROM takes t WHERE t.ideaId = i.id) AS takeCount,
               (SELECT COALESCE(SUM(t.durationMs), 0) FROM takes t WHERE t.ideaId = i.id) AS totalMs,
               (SELECT GROUP_CONCAT(g.tag, ',') FROM idea_tags g WHERE g.ideaId = i.id) AS tagsCsv,
               (SELECT t.peaks FROM takes t WHERE t.ideaId = i.id ORDER BY t.createdAt DESC LIMIT 1) AS latestPeaks
        FROM ideas i
        WHERE ((:trash = 0 AND i.deletedAt IS NULL) OR (:trash = 1 AND i.deletedAt IS NOT NULL))
          AND (:q = '' OR i.title LIKE '%' || :q || '%' OR i.lyrics LIKE '%' || :q || '%' OR i.notes LIKE '%' || :q || '%'
               OR EXISTS (SELECT 1 FROM idea_tags g WHERE g.ideaId = i.id AND g.tag LIKE '%' || :q || '%'))
        ORDER BY i.updatedAt DESC
        """
    )
    fun rows(q: String, trash: Int): Flow<List<IdeaRow>>
}

@Dao
interface TakeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(take: TakeEntity)

    @Query("SELECT * FROM takes WHERE ideaId = :ideaId ORDER BY createdAt DESC")
    fun observeFor(ideaId: String): Flow<List<TakeEntity>>

    @Query("SELECT * FROM takes WHERE ideaId = :ideaId")
    suspend fun listFor(ideaId: String): List<TakeEntity>

    @Query("SELECT * FROM takes")
    suspend fun all(): List<TakeEntity>

    @Query("SELECT * FROM takes WHERE id = :id")
    suspend fun get(id: String): TakeEntity?

    @Query("UPDATE takes SET label = :label WHERE id = :id")
    suspend fun setLabel(id: String, label: String)

    @Query("UPDATE takes SET note = :note WHERE id = :id")
    suspend fun setNote(id: String, note: String)

    @Query("UPDATE takes SET volume = :volume, pan = :pan, inMix = :inMix, offsetMs = :offsetMs WHERE id = :id")
    suspend fun setMix(id: String, volume: Float, pan: Float, inMix: Boolean, offsetMs: Int)

    @Query("UPDATE takes SET notesJson = :json, noteSound = :sound WHERE id = :id")
    suspend fun setNotes(id: String, json: String, sound: String)

    @Query("UPDATE takes SET fileName = :fileName, durationMs = :durationMs, sizeBytes = :sizeBytes, peaks = :peaks, notesJson = :json, noteSound = :sound WHERE id = :id")
    suspend fun replaceAudio(id: String, fileName: String, durationMs: Long, sizeBytes: Long, peaks: String, json: String, sound: String)

    @Query("UPDATE takes SET bass = :bass, treble = :treble, reverb = :reverb WHERE id = :id")
    suspend fun setFx(id: String, bass: Int, treble: Int, reverb: Int)

    @Query("SELECT * FROM takes WHERE ideaId = :ideaId AND inMix = 1 ORDER BY createdAt")
    suspend fun mixOf(ideaId: String): List<TakeEntity>

    @Query("DELETE FROM takes WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) AS count, COALESCE(SUM(sizeBytes), 0) AS bytes FROM takes")
    fun totals(): Flow<StorageTotals>

    @Query("SELECT fileName FROM takes")
    suspend fun allFileNames(): List<String>
}

@Dao
interface MarkerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(marker: MarkerEntity)

    @Query("SELECT * FROM markers WHERE takeId IN (SELECT id FROM takes WHERE ideaId = :ideaId) ORDER BY positionMs")
    fun observeForIdea(ideaId: String): Flow<List<MarkerEntity>>

    @Query("SELECT * FROM markers")
    suspend fun all(): List<MarkerEntity>

    @Query("SELECT * FROM markers WHERE takeId = :takeId ORDER BY positionMs")
    suspend fun listFor(takeId: String): List<MarkerEntity>

    @Query("UPDATE markers SET label = :label WHERE id = :id")
    suspend fun setLabel(id: String, label: String)

    @Query("DELETE FROM markers WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TagDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: IdeaTagEntity)

    @Query("DELETE FROM idea_tags WHERE ideaId = :ideaId AND tag = :tag")
    suspend fun remove(ideaId: String, tag: String)

    @Query("SELECT tag FROM idea_tags WHERE ideaId = :ideaId ORDER BY tag")
    fun observeFor(ideaId: String): Flow<List<String>>

    @Query("SELECT tag FROM idea_tags WHERE ideaId = :ideaId ORDER BY tag")
    suspend fun listFor(ideaId: String): List<String>

    @Query("SELECT * FROM idea_tags")
    suspend fun all(): List<IdeaTagEntity>

    @Query(
        "SELECT g.tag AS tag, COUNT(*) AS count FROM idea_tags g JOIN ideas i ON i.id = g.ideaId " +
            "WHERE i.deletedAt IS NULL GROUP BY g.tag ORDER BY count DESC, g.tag"
    )
    fun counts(): Flow<List<TagCount>>
}

@Dao
interface ChordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(chord: CustomChordEntity)

    @Query("SELECT * FROM custom_chords ORDER BY name, createdAt")
    fun observeAll(): Flow<List<CustomChordEntity>>

    @Query("SELECT * FROM custom_chords")
    suspend fun all(): List<CustomChordEntity>

    @Query("DELETE FROM custom_chords WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface SongDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrack(track: SongTrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClip(clip: SongClipEntity)

    @Query("SELECT * FROM song_tracks WHERE ideaId = :ideaId ORDER BY sortOrder, rowid")
    fun tracks(ideaId: String): Flow<List<SongTrackEntity>>

    @Query("SELECT * FROM song_clips WHERE ideaId = :ideaId ORDER BY startMs, rowid")
    fun clips(ideaId: String): Flow<List<SongClipEntity>>

    @Query("SELECT * FROM song_tracks WHERE ideaId = :ideaId ORDER BY sortOrder, rowid")
    suspend fun tracksNow(ideaId: String): List<SongTrackEntity>

    @Query("SELECT * FROM song_clips WHERE ideaId = :ideaId ORDER BY startMs, rowid")
    suspend fun clipsNow(ideaId: String): List<SongClipEntity>

    @Query("SELECT * FROM song_tracks")
    suspend fun allTracks(): List<SongTrackEntity>

    @Query("SELECT * FROM song_clips")
    suspend fun allClips(): List<SongClipEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM song_tracks WHERE ideaId = :ideaId")
    suspend fun lastOrder(ideaId: String): Int

    @Query("UPDATE song_tracks SET name = :name WHERE id = :id")
    suspend fun renameTrack(id: String, name: String)

    @Query("UPDATE song_tracks SET volume = :volume, muted = :muted WHERE id = :id")
    suspend fun setTrackMix(id: String, volume: Float, muted: Boolean)

    @Query("DELETE FROM song_tracks WHERE id = :id")
    suspend fun deleteTrack(id: String)

    @Query("DELETE FROM song_clips WHERE id = :id")
    suspend fun deleteClip(id: String)
}
