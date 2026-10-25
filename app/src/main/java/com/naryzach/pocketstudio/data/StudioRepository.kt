package com.naryzach.pocketstudio.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.naryzach.pocketstudio.audio.AudioDecoder
import com.naryzach.pocketstudio.audio.AudioFiles
import com.naryzach.pocketstudio.audio.CapturedAudio
import com.naryzach.pocketstudio.audio.Peaks
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.data.db.AppDatabase
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.IdeaRow
import com.naryzach.pocketstudio.data.db.IdeaTagEntity
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.SongClipEntity
import com.naryzach.pocketstudio.data.db.SongTrackEntity
import com.naryzach.pocketstudio.data.db.StorageTotals
import com.naryzach.pocketstudio.data.db.TagCount
import com.naryzach.pocketstudio.data.db.TakeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

class SavedRecording(val ideaId: String, val takeId: String)

class StudioRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val files: AudioFiles,
) {
    /** Called after anything the backup should know about changed. */
    @Volatile var onChanged: () -> Unit = {}

    private val ideas get() = db.ideas()
    private val takes get() = db.takes()
    private val markers get() = db.markers()
    private val tags get() = db.tags()

    private fun now() = System.currentTimeMillis()
    private fun newId() = UUID.randomUUID().toString()

    // ---- reading -----------------------------------------------------------------------------------------------

    fun rows(query: String, trash: Boolean): Flow<List<IdeaRow>> = ideas.rows(query.trim(), if (trash) 1 else 0)
    fun idea(id: String): Flow<IdeaEntity?> = ideas.observe(id)
    fun takesOf(ideaId: String): Flow<List<TakeEntity>> = takes.observeFor(ideaId)
    fun markersOf(ideaId: String): Flow<List<MarkerEntity>> = markers.observeForIdea(ideaId)
    fun tagsOf(ideaId: String): Flow<List<String>> = tags.observeFor(ideaId)
    fun tagCounts(): Flow<List<TagCount>> = tags.counts()
    fun storage(): Flow<StorageTotals> = takes.totals()

    suspend fun ideaNow(id: String) = ideas.get(id)
    suspend fun takeNow(id: String) = takes.get(id)

    fun audioFile(take: TakeEntity): File = files.file(take.fileName)

    // ---- ideas -------------------------------------------------------------------------------------------------

    suspend fun newIdea(title: String = defaultTitle()): String {
        val id = newId()
        val t = now()
        ideas.insert(IdeaEntity(id, title, "", "", 0, "", false, t, t, null))
        onChanged()
        return id
    }

    suspend fun setTitle(id: String, title: String) { ideas.setTitle(id, title.trim().ifEmpty { "Untitled" }, now()); onChanged() }
    suspend fun setLyrics(id: String, lyrics: String) { ideas.setLyrics(id, lyrics, now()); onChanged() }
    suspend fun setNotes(id: String, notes: String) { ideas.setNotes(id, notes, now()); onChanged() }
    suspend fun setMeta(id: String, bpm: Int, key: String) { ideas.setMeta(id, bpm.coerceIn(0, 400), key.trim(), now()); onChanged() }
    suspend fun setFavorite(id: String, favorite: Boolean) { ideas.setFavorite(id, favorite, now()); onChanged() }
    suspend fun setCapo(id: String, capo: Int) { ideas.setCapo(id, capo, now()); onChanged() }
    suspend fun setTab(id: String, tabJson: String) { ideas.setTab(id, tabJson, now()); onChanged() }
    suspend fun setReverb(id: String, reverb: Int) { ideas.setReverb(id, reverb.coerceIn(0, 100), now()); onChanged() }
    suspend fun setMixTone(id: String, master: Int, bass: Int, treble: Int) {
        ideas.setMixTone(id, master.coerceIn(0, 150), bass.coerceIn(-12, 12), treble.coerceIn(-12, 12), now()); onChanged()
    }
    suspend fun setChordSet(id: String, chords: List<String>) { ideas.setChordSet(id, chords.joinToString(" "), now()); onChanged() }
    suspend fun setScore(id: String, scoreJson: String) { ideas.setScore(id, scoreJson, now()); onChanged() }
    // ---- song builder: layers and the clips on them ------------------------------------------------------------

    private val song get() = db.song()

    fun songTracks(ideaId: String) = song.tracks(ideaId)
    fun songClips(ideaId: String) = song.clips(ideaId)
    suspend fun songClipsNow(ideaId: String): List<SongClipEntity> = song.clipsNow(ideaId)
    suspend fun songTracksNow(ideaId: String): List<SongTrackEntity> = song.tracksNow(ideaId)

    private suspend fun songChanged(ideaId: String) { ideas.touch(ideaId, now()); onChanged() }

    suspend fun addSongTrack(ideaId: String, name: String, colorIndex: Int? = null): String {
        val id = newId()
        val order = song.lastOrder(ideaId) + 1
        song.insertTrack(SongTrackEntity(id, ideaId, name.trim().ifEmpty { "Layer ${order + 1}" }.take(24), colorIndex ?: order, sortOrder = order))
        songChanged(ideaId)
        return id
    }

    suspend fun renameSongTrack(ideaId: String, id: String, name: String) { song.renameTrack(id, name.trim().ifEmpty { "Layer" }.take(24)); songChanged(ideaId) }
    suspend fun setSongTrackMix(ideaId: String, id: String, volume: Float, muted: Boolean) { song.setTrackMix(id, volume.coerceIn(0f, 1.5f), muted); songChanged(ideaId) }
    suspend fun deleteSongTrack(ideaId: String, id: String) { song.deleteTrack(id); songChanged(ideaId) }

    suspend fun addSongClip(ideaId: String, trackId: String, takeId: String, startMs: Long): String {
        val id = newId()
        song.insertClip(SongClipEntity(id, ideaId, trackId, takeId, startMs.coerceAtLeast(0)))
        songChanged(ideaId)
        return id
    }

    suspend fun saveSongClips(ideaId: String, clips: List<SongClipEntity>) {
        clips.forEach { song.insertClip(it.copy(startMs = it.startMs.coerceAtLeast(0), srcStartMs = it.srcStartMs.coerceAtLeast(0), volume = it.volume.coerceIn(0f, 1.5f))) }
        songChanged(ideaId)
    }

    suspend fun deleteSongClip(ideaId: String, id: String) { song.deleteClip(id); songChanged(ideaId) }

    /** One layer for each take of the session, each with its take placed at the start (or where its timing nudge puts it): a starting point to arrange from. */
    suspend fun startSongFromTakes(ideaId: String) {
        val all = takes.listFor(ideaId).sortedBy { it.createdAt }
        // the layers that are in the mix first, since those are the ones that already go together
        val ordered = all.filter { it.inMix } + all.filter { !it.inMix }
        ordered.forEach { take ->
            val track = addSongTrack(ideaId, take.label)
            song.insertClip(SongClipEntity(newId(), ideaId, track, take.id, 0))
        }
        songChanged(ideaId)
    }

    suspend fun setTakeFx(takeId: String, bass: Int, treble: Int, reverb: Int) {
        takes.setFx(takeId, bass.coerceIn(-12, 12), treble.coerceIn(-12, 12), reverb.coerceIn(0, 100))
        onChanged()
    }

    suspend fun setTakeMix(takeId: String, volume: Float, pan: Float, inMix: Boolean, offsetMs: Int) {
        takes.setMix(takeId, volume.coerceIn(0f, 1.5f), pan.coerceIn(-1f, 1f), inMix, offsetMs.coerceIn(-2000, 2000))
        touchOwner(takeId)
    }
    suspend fun trash(id: String) { ideas.setDeleted(id, now(), now()); onChanged() }
    suspend fun restore(id: String) { ideas.setDeleted(id, null, now()); onChanged() }

    suspend fun deleteForever(id: String) = withContext(Dispatchers.IO) {
        takes.listFor(id).forEach { files.file(it.fileName).delete() }
        ideas.delete(id)
        onChanged()
    }

    /** Anything that has sat in the trash for [days] days goes for good. */
    suspend fun purgeTrash(days: Int = 30) {
        ideas.idsDeletedBefore(now() - days * 86_400_000L).forEach { deleteForever(it) }
    }

    suspend fun addTag(ideaId: String, tag: String) {
        val clean = tag.trim().trimStart('#').lowercase().take(30)
        if (clean.isEmpty()) return
        tags.insert(IdeaTagEntity(ideaId, clean))
        ideas.touch(ideaId, now())
        onChanged()
    }

    suspend fun removeTag(ideaId: String, tag: String) { tags.remove(ideaId, tag); ideas.touch(ideaId, now()); onChanged() }

    // ---- takes -------------------------------------------------------------------------------------------------

    /**
     * Stores a finished recording as a take of [ideaId], or of a brand new idea when that is null.
     * A layer recorded over a backing joins the mix, shifted by [offsetMs] to line up with it.
     */
    suspend fun saveRecording(
        ideaId: String?, takeId: String, audio: CapturedAudio, markersMs: List<Long>,
        inMix: Boolean = false, offsetMs: Int = 0,
    ): SavedRecording {
        val target = ideaId ?: newIdea()
        val number = takes.listFor(target).size + 1
        takes.insert(
            TakeEntity(
                id = takeId, ideaId = target, fileName = audio.file.name, label = if (inMix) "Layer $number" else "Take $number", note = "",
                durationMs = audio.durationMs, sizeBytes = audio.file.length(), sampleRate = audio.sampleRate, channels = audio.channels,
                peaks = Peaks.encode(audio.peaks), clipped = audio.clipped, createdAt = now(),
                inMix = inMix, offsetMs = offsetMs.coerceIn(-2000, 2000),
            )
        )
        markersMs.forEachIndexed { i, ms -> markers.insert(MarkerEntity(newId(), takeId, ms, "Mark ${i + 1}")) }
        ideas.touch(target, now())
        onChanged()
        return SavedRecording(target, takeId)
    }

    /** Copies an audio file the person picked into the library. Null when it isn't audio Android can read. */
    suspend fun importAudio(ideaId: String?, source: Uri): Result<SavedRecording> = withContext(Dispatchers.IO) {
        val displayName = displayName(source)
        val ext = displayName.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 } ?: "audio"
        val takeId = newId()
        val dest = files.file("$takeId.$ext")
        try {
            context.contentResolver.openInputStream(source)?.use { input -> dest.outputStream().use { input.copyTo(it) } }
                ?: return@withContext Result.failure(IllegalStateException("Couldn't open that file."))
            val overview = AudioDecoder.overview(dest)
            if (overview == null || overview.durationMs <= 0) {
                dest.delete()
                return@withContext Result.failure(IllegalStateException("That doesn't look like an audio file this phone can read."))
            }
            val target = ideaId ?: newIdea(displayName.substringBeforeLast('.').ifBlank { defaultTitle() })
            takes.insert(
                TakeEntity(
                    id = takeId, ideaId = target, fileName = dest.name,
                    label = displayName.substringBeforeLast('.').ifBlank { "Imported" }.take(60), note = "Imported",
                    durationMs = overview.durationMs, sizeBytes = dest.length(), sampleRate = overview.sampleRate, channels = overview.channels,
                    peaks = Peaks.encode(overview.peaks), clipped = overview.clipped, createdAt = now(),
                )
            )
            ideas.touch(target, now())
            onChanged()
            Result.success(SavedRecording(target, takeId))
        } catch (e: Exception) {
            dest.delete()
            Result.failure(e)
        }
    }

    /** Adds a finished 16-bit WAV (a trimmed copy, a saved mix) to [ideaId] as a take of its own. The file is copied into the library. */
    suspend fun addDerivedTake(ideaId: String, wav: File, label: String, note: String): SavedRecording? = withContext(Dispatchers.IO) {
        val info = Wav.info(wav) ?: return@withContext null
        val takeId = newId()
        val dest = files.file("$takeId.wav")
        wav.copyTo(dest, overwrite = true)
        takes.insert(
            TakeEntity(
                id = takeId, ideaId = ideaId, fileName = dest.name, label = label, note = note,
                durationMs = info.durationMs, sizeBytes = dest.length(), sampleRate = info.sampleRate, channels = info.channels,
                peaks = Peaks.encode(Wav.peaks(dest)), clipped = false, createdAt = now(),
            )
        )
        ideas.touch(ideaId, now())
        onChanged()
        SavedRecording(ideaId, takeId)
    }

    /** Keeps the notes that made a piano or drum take with it. */
    suspend fun setTakeNotes(takeId: String, notesJson: String, sound: String) { takes.setNotes(takeId, notesJson, sound); touchOwner(takeId) }

    /**
     * Puts a re-made recording in the place of a take's audio (the notes were edited, sped up or moved up in pitch and the piano played them
     * again): the take keeps its name, notes, place in the mix and markers, and gets the new sound, length and waveform.
     */
    suspend fun replaceTakeAudio(takeId: String, wav: File, notesJson: String, sound: String): Boolean = withContext(Dispatchers.IO) {
        val take = takes.get(takeId) ?: return@withContext false
        val info = Wav.info(wav) ?: return@withContext false
        val dest = files.file("$takeId.wav")
        wav.copyTo(dest, overwrite = true)
        if (take.fileName != dest.name) files.file(take.fileName).delete()
        takes.replaceAudio(takeId, dest.name, info.durationMs, dest.length(), Peaks.encode(Wav.peaks(dest)), notesJson, sound)
        ideas.touch(take.ideaId, now())
        onChanged()
        true
    }

    suspend fun takesNow(ideaId: String): List<TakeEntity> = takes.listFor(ideaId).sortedBy { it.createdAt }

    suspend fun renameTake(id: String, label: String) { takes.setLabel(id, label.trim().ifEmpty { "Take" }); touchOwner(id) }
    suspend fun setTakeNote(id: String, note: String) { takes.setNote(id, note); touchOwner(id) }

    suspend fun deleteTake(id: String) = withContext(Dispatchers.IO) {
        val take = takes.get(id) ?: return@withContext
        takes.delete(id)
        files.file(take.fileName).delete()
        ideas.touch(take.ideaId, now())
        onChanged()
    }

    private suspend fun touchOwner(takeId: String) {
        takes.get(takeId)?.let { ideas.touch(it.ideaId, now()) }
        onChanged()
    }

    // ---- markers -----------------------------------------------------------------------------------------------

    suspend fun addMarker(takeId: String, positionMs: Long, label: String) {
        markers.insert(MarkerEntity(newId(), takeId, positionMs, label.trim().ifEmpty { "Mark" }))
        touchOwner(takeId)
    }

    suspend fun renameMarker(id: String, label: String) { markers.setLabel(id, label.trim().ifEmpty { "Mark" }); onChanged() }
    suspend fun deleteMarker(id: String) { markers.delete(id); onChanged() }

    // ---- recovery ----------------------------------------------------------------------------------------------

    /**
     * Recordings whose app died before they were saved leave a WAV in the audio folder with no database row. Turn each back
     * into a take so a crash or a flat battery never costs an idea. Returns how many were recovered.
     */
    suspend fun recoverOrphans(): Int = withContext(Dispatchers.IO) {
        val known = takes.allFileNames().toSet()
        var recovered = 0
        files.dir.listFiles().orEmpty().filter { it.isFile && it.name !in known && it.extension.equals("wav", true) }.forEach { file ->
            val info = Wav.info(file)
            if (info == null || info.durationMs < 400) return@forEach
            val ideaId = newIdea("Recovered recording")
            val id = file.nameWithoutExtension.takeIf { runCatching { UUID.fromString(it) }.isSuccess } ?: newId()
            takes.insert(
                TakeEntity(
                    id = id, ideaId = ideaId, fileName = file.name, label = "Recovered take", note = "Saved after the app closed unexpectedly",
                    durationMs = info.durationMs, sizeBytes = file.length(), sampleRate = info.sampleRate, channels = info.channels,
                    peaks = Peaks.encode(Wav.peaks(file)), clipped = false, createdAt = file.lastModified().takeIf { it > 0 } ?: now(),
                )
            )
            recovered++
        }
        if (recovered > 0) onChanged()
        recovered
    }

    // ---- helpers -----------------------------------------------------------------------------------------------

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let { return it }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "audio"
    }

    companion object {
        fun defaultTitle(at: Long = System.currentTimeMillis()): String =
            "Idea · " + DateTimeFormatter.ofPattern("MMM d, h:mm a").format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
    }
}
