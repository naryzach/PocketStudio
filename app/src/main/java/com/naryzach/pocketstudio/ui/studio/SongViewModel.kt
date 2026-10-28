package com.naryzach.pocketstudio.ui.studio

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.data.Exported
import com.naryzach.pocketstudio.data.Snap
import com.naryzach.pocketstudio.data.SongLogic
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.SongClipEntity
import com.naryzach.pocketstudio.data.db.SongTrackEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.ui.components.formatClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/** The song builder for one session: layers, the clips on them, the line that playback starts from, and playing the whole arrangement. */
class SongViewModel(private val c: AppContainer, val ideaId: String) : ViewModel() {
    val idea: StateFlow<IdeaEntity?> = c.repo.idea(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val takes: StateFlow<List<TakeEntity>> = c.repo.takesOf(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tracks: StateFlow<List<SongTrackEntity>> = c.repo.songTracks(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val clips: StateFlow<List<SongClipEntity>> = c.repo.songClips(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val player get() = c.player.state

    val songId = "song:$ideaId"
    val rendering = MutableStateFlow(false)
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val undoAction = MutableStateFlow<(suspend () -> Unit)?>(null)

    /** Where playback starts from, and where "split" cuts. Moved by tapping the ruler or an empty spot on a layer. */
    val cursorMs = MutableStateFlow(0L)
    val selectedClip = MutableStateFlow<String?>(null)
    val selectedTrack = MutableStateFlow<String?>(null)
    val snap = MutableStateFlow(Snap.BEAT)

    /** How wide a second is on screen. */
    val dpPerSec = MutableStateFlow(28f)

    /** Extra manual length added to the timeline beyond existing clips. */
    val extraLengthMs = MutableStateFlow(0L)

    fun bpm(): Int = idea.value?.bpm?.takeIf { it > 0 } ?: c.settings.current.bpm

    fun consumeMessage() {
        message.value = null
        undoAction.value = null
    }

    fun runUndo(action: suspend () -> Unit) {
        viewModelScope.launch { action() }
    }

    fun shareIntent(exported: Exported): Intent = c.exporter.shareIntent(exported)

    // ---- playing ---------------------------------------------------------------------------------------------

    /** Renders the arrangement (instant when nothing changed since last time) and plays it from the line, or pauses it. */
    fun play() {
        viewModelScope.launch {
            if (c.player.state.value.takeId == songId) {
                if (c.player.state.value.playing) {
                    cursorMs.value = c.player.state.value.positionMs
                }
                c.player.toggle(songId, java.io.File(""), 0)
                return@launch
            }
            rendering.value = true
            val rendered = c.mix.renderSong(ideaId, inUse = c.player.fileOf(songId))
            rendering.value = false
            if (rendered == null) { message.value = "Put a clip on a layer first."; return@launch }
            c.player.toggle(songId, rendered.file, rendered.durationMs, title = "${idea.value?.title ?: "Idea"} (song)")
            if (cursorMs.value > 0) c.player.seekTo(cursorMs.value)
        }
    }

    private var refreshJob: Job? = null

    /** The arrangement changed while the song is loaded in the player: remake it in the background and swap it in without stopping. */
    private fun refreshLoaded() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(250)
            if (c.player.state.value.takeId != songId) return@launch
            val rendered = c.mix.renderSong(ideaId, inUse = c.player.fileOf(songId))
            if (!isActive) return@launch
            if (rendered == null) { c.player.releaseIf(songId); return@launch } // nothing is left on the timeline
            if (c.player.state.value.takeId == songId && c.player.fileOf(songId)?.absolutePath != rendered.file.absolutePath) {
                c.player.swapSource(songId, rendered.file, rendered.durationMs)
            }
        }
    }

    /** Puts the line at [ms]: playback (or the next play) goes on from there. */
    fun seek(ms: Long) {
        val to = ms.coerceAtLeast(0)
        cursorMs.value = to
        if (c.player.state.value.takeId == songId) c.player.seekTo(to)
    }

    fun stopPlayback() = c.player.releaseIf(songId)

    fun setZoom(dp: Float) { dpPerSec.value = dp.coerceIn(1.5f, 180f) }

    fun extendTimeline(ms: Long) {
        extraLengthMs.value = (extraLengthMs.value + ms).coerceAtLeast(0L)
    }

    // ---- layers ------------------------------------------------------------------------------------------------

    fun addTrack(name: String) { viewModelScope.launch { selectedTrack.value = c.repo.addSongTrack(ideaId, name) } }
    fun renameTrack(track: SongTrackEntity, name: String) { viewModelScope.launch { c.repo.renameSongTrack(ideaId, track.id, name) } }
    fun setTrackMix(track: SongTrackEntity, volume: Float, muted: Boolean) { viewModelScope.launch { c.repo.setSongTrackMix(ideaId, track.id, volume, muted) } }
    fun deleteTrack(track: SongTrackEntity) {
        viewModelScope.launch {
            if (selectedTrack.value == track.id) selectedTrack.value = null
            clips.value.firstOrNull { it.id == selectedClip.value && it.trackId == track.id }?.let { selectedClip.value = null }
            c.repo.deleteSongTrack(ideaId, track.id)
        }
    }

    fun startFromTakes() { viewModelScope.launch { c.repo.startSongFromTakes(ideaId) } }

    // ---- clips -------------------------------------------------------------------------------------------------

    /** Puts [take] on [track] at the line (snapped). */
    fun addClip(track: SongTrackEntity, take: TakeEntity, atMs: Long? = null) {
        viewModelScope.launch {
            val target = atMs ?: cursorMs.value
            val at = SongLogic.snap(target, bpm(), snap.value)
            selectedClip.value = c.repo.addSongClip(ideaId, track.id, take.id, at)
            selectedTrack.value = track.id
        }
    }

    private fun clipOf(id: String) = clips.value.firstOrNull { it.id == id }
    private fun durationOf(clip: SongClipEntity): Long {
        val d = takes.value.firstOrNull { it.id == clip.takeId }?.durationMs ?: 0L
        if (d > 0) return d
        if (clip.srcEndMs > 0) return clip.srcEndMs
        return 0L
    }

    fun moveClip(id: String, startMs: Long, trackId: String) {
        val clip = clipOf(id) ?: return
        viewModelScope.launch { c.repo.saveSongClips(ideaId, listOf(clip.copy(startMs = startMs, trackId = trackId))) }
    }

    fun setClip(clip: SongClipEntity) { viewModelScope.launch { c.repo.saveSongClips(ideaId, listOf(clip)) } }

    fun deleteClip(id: String) {
        val original = clipOf(id)
        viewModelScope.launch {
            if (selectedClip.value == id) selectedClip.value = null
            c.repo.deleteSongClip(ideaId, id)
            if (original != null) {
                undoAction.value = {
                    c.repo.saveSongClips(ideaId, listOf(original))
                    selectedClip.value = original.id
                }
                message.value = "Clip removed."
            }
        }
    }

    fun duplicateClip(id: String) {
        val clip = clipOf(id) ?: return
        viewModelScope.launch {
            // the copy goes right after the original on the same layer, so it plays straight on
            val copy = clip.copy(id = UUID.randomUUID().toString(), startMs = SongLogic.endMs(clip, durationOf(clip)))
            c.repo.saveSongClips(ideaId, listOf(copy))
            selectedClip.value = copy.id
        }
    }

    /** Cuts the selected clip in two at the line or specified position. */
    fun splitAtCursor(id: String, atMs: Long? = null) {
        val clip = clipOf(id) ?: return
        val targetMs = atMs ?: (if (c.player.state.value.takeId == songId && (c.player.state.value.playing || c.player.state.value.positionMs > 0)) c.player.state.value.positionMs else cursorMs.value)
        val dur = durationOf(clip)
        val effectiveDur = if (dur > 0) dur else maxOf(targetMs - clip.startMs + 5000L, 10000L)
        val parts = SongLogic.split(clip, targetMs, effectiveDur, UUID.randomUUID().toString())
        if (parts == null) {
            undoAction.value = null
            message.value = "Put the line inside the clip to cut it there."
            return
        }
        viewModelScope.launch {
            c.repo.saveSongClips(ideaId, listOf(parts.first, parts.second))
            selectedClip.value = parts.second.id
            undoAction.value = {
                c.repo.deleteSongClip(ideaId, parts.second.id)
                c.repo.saveSongClips(ideaId, listOf(clip))
                selectedClip.value = clip.id
            }
            message.value = "Clip cut at ${formatClock(targetMs)}."
        }
    }

    /** Fuses two split segments of the same take on the same layer back into one segment. */
    fun fuseClips(clipId: String, partnerId: String) {
        val clip = clipOf(clipId) ?: return
        val partner = clipOf(partnerId) ?: return
        val dur = durationOf(clip)
        val (merged, toDeleteId) = SongLogic.fuse(clip, partner, dur)
        viewModelScope.launch {
            c.repo.deleteSongClip(ideaId, toDeleteId)
            c.repo.saveSongClips(ideaId, listOf(merged))
            selectedClip.value = merged.id
            undoAction.value = {
                c.repo.saveSongClips(ideaId, listOf(clip, partner))
                selectedClip.value = clip.id
            }
            message.value = "Segments fused."
        }
    }

    /** Inserts [durationMs] of silence at [atMs], shifting subsequent clips and splitting clips that cross [atMs]. */
    fun insertSilence(atMs: Long, durationMs: Long) {
        if (durationMs <= 0 || atMs < 0) return
        viewModelScope.launch {
            val currentClips = if (clips.value.isNotEmpty()) clips.value else c.repo.songClipsNow(ideaId)
            val currentTakes = if (takes.value.isNotEmpty()) takes.value else c.repo.takesNow(ideaId)
            val durations = currentTakes.associate { it.id to it.durationMs }
            val modified = SongLogic.insertSilence(currentClips, atMs, durationMs, durations) { UUID.randomUUID().toString() }
            val before = currentClips.associateBy { it.id }
            if (modified.isNotEmpty()) {
                c.repo.saveSongClips(ideaId, modified)
            }
            extendTimeline(durationMs)
            val durText = when {
                durationMs >= 60_000L && durationMs % 60_000L == 0L -> "${durationMs / 60_000L}m"
                durationMs >= 60_000L -> "${durationMs / 60_000L}m ${(durationMs % 60_000L) / 1000L}s"
                durationMs % 1000L == 0L -> "${durationMs / 1000L}s"
                else -> "%.1fs".format(Locale.US, durationMs / 1000.0)
            }
            val atText = formatClock(atMs)
            val barText = SongLogic.formatBarBeat(atMs, bpm())
            // undo: the pieces the break made are removed, the clips it moved or shortened go back as they were, and the timeline is as long as before
            undoAction.value = {
                modified.filter { it.id !in before }.forEach { c.repo.deleteSongClip(ideaId, it.id) }
                val restored = modified.mapNotNull { before[it.id] }
                if (restored.isNotEmpty()) c.repo.saveSongClips(ideaId, restored)
                extendTimeline(-durationMs)
            }
            message.value = "Inserted $durText silent break at $atText (Bar $barText)."
        }
    }

    // ---- keeping and sharing the result ---------------------------------------------------------------------

    fun saveAsTake() {
        viewModelScope.launch {
            busy.value = "Mixing the song..."
            val rendered = c.mix.renderSong(ideaId, inUse = c.player.fileOf(songId))
            busy.value = null
            if (rendered == null) { message.value = "Put a clip on a layer first."; return@launch }
            val saved = c.repo.addDerivedTake(ideaId, rendered.file, "Song", "Arranged in the song builder")
            message.value = if (saved != null) "Saved the song as a new take." else "Couldn't save the song."
        }
    }

    fun export(asM4a: Boolean, done: (Exported) -> Unit) {
        viewModelScope.launch {
            busy.value = if (asM4a) "Converting the song to M4A..." else "Mixing the song..."
            val rendered = c.mix.renderSong(ideaId, inUse = c.player.fileOf(songId))
            if (rendered == null) message.value = "Put a clip on a layer first."
            else c.exporter.exportAudio(rendered.file, "${idea.value?.title ?: "Idea"} - Song", asM4a).onSuccess(done).onFailure { message.value = it.message ?: "Couldn't export that." }
            busy.value = null
        }
    }

    init {
        // sync cursor with player position when stopped or paused
        viewModelScope.launch {
            c.player.state.collect { p ->
                if (p.takeId == songId && !p.playing && p.positionMs > 0) {
                    cursorMs.value = p.positionMs
                }
            }
        }
        // what is playing was made from the arrangement as it was: when anything that goes into it changes, remake it and swap it in
        viewModelScope.launch {
            val ideaPart = idea.map { i -> i?.let { "${it.reverb},${it.mixMaster},${it.mixBass},${it.mixTreble}" } }
            combine(tracks, clips, takes, ideaPart) { t, cl, tk, extra ->
                t.joinToString("|") { "${it.id}:${it.volume}:${it.muted}" } + "#" +
                    cl.joinToString("|") { "${it.id}:${it.trackId}:${it.startMs}:${it.srcStartMs}:${it.srcEndMs}:${it.volume}" } + "#" +
                    tk.joinToString("|") { "${it.id}:${it.volume}:${it.pan}:${it.offsetMs}:${it.bass},${it.treble},${it.reverb}:${it.durationMs}:${it.sizeBytes}" } + "#$extra"
            }.distinctUntilChanged().drop(1).collect { if (c.player.state.value.takeId == songId) refreshLoaded() }
        }
    }
}
