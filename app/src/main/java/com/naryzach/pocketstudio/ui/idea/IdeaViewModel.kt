package com.naryzach.pocketstudio.ui.idea

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.audio.PlayerState
import com.naryzach.pocketstudio.data.Exported
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class IdeaViewModel(private val c: AppContainer, val ideaId: String) : ViewModel() {
    val idea: StateFlow<IdeaEntity?> = c.repo.idea(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val takes: StateFlow<List<TakeEntity>> = c.repo.takesOf(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val markers: StateFlow<List<MarkerEntity>> = c.repo.markersOf(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tags: StateFlow<List<String>> = c.repo.tagsOf(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val player: StateFlow<PlayerState> = c.player.state

    /** Something slow (squeezing to M4A, zipping) is happening: the text to show, or null. */
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)

    // ---- text that autosaves ---------------------------------------------------------------------------------

    private var pendingLyrics: String? = null
    private var pendingNotes: String? = null
    private var pendingTab: String? = null
    private var lyricsJob: Job? = null
    private var notesJob: Job? = null
    private var tabJob: Job? = null

    fun onTab(json: String) {
        pendingTab = json
        tabJob?.cancel()
        tabJob = viewModelScope.launch { delay(400); flushTab() }
    }

    private suspend fun flushTab() { pendingTab?.let { pendingTab = null; c.repo.setTab(ideaId, it) } }

    fun setCapo(capo: Int) { viewModelScope.launch { c.repo.setCapo(ideaId, capo.coerceIn(0, 11)) } }

    fun onLyrics(text: String) {
        pendingLyrics = text
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch { delay(600); flushLyrics() }
    }

    fun onNotes(text: String) {
        pendingNotes = text
        notesJob?.cancel()
        notesJob = viewModelScope.launch { delay(600); flushNotes() }
    }

    private suspend fun flushLyrics() { pendingLyrics?.let { pendingLyrics = null; c.repo.setLyrics(ideaId, it) } }
    private suspend fun flushNotes() { pendingNotes?.let { pendingNotes = null; c.repo.setNotes(ideaId, it) } }

    override fun onCleared() {
        // leaving the screen with an edit still waiting: save it on the app's own scope, which outlives this ViewModel
        val lyrics = pendingLyrics
        val notes = pendingNotes
        val tab = pendingTab
        c.scope.launch {
            lyrics?.let { c.repo.setLyrics(ideaId, it) }
            notes?.let { c.repo.setNotes(ideaId, it) }
            tab?.let { c.repo.setTab(ideaId, it) }
        }
    }

    // ---- the idea ----------------------------------------------------------------------------------------------

    fun setTitle(title: String) { viewModelScope.launch { c.repo.setTitle(ideaId, title) } }
    fun setMeta(bpm: Int, key: String) { viewModelScope.launch { c.repo.setMeta(ideaId, bpm, key) } }
    fun toggleFavorite() { viewModelScope.launch { idea.value?.let { c.repo.setFavorite(ideaId, !it.favorite) } } }
    fun addTag(tag: String) { viewModelScope.launch { c.repo.addTag(ideaId, tag) } }
    fun removeTag(tag: String) { viewModelScope.launch { c.repo.removeTag(ideaId, tag) } }
    fun trash(done: () -> Unit) { viewModelScope.launch { c.player.release(); flushLyrics(); flushNotes(); flushTab(); c.repo.trash(ideaId); done() } }

    // ---- playback ----------------------------------------------------------------------------------------------

    fun togglePlay(take: TakeEntity) { c.player.toggle(take.id, c.repo.audioFile(take), take.durationMs) }

    /** Seeks within [take], starting it first when something else (or nothing) is loaded. */
    fun seekFraction(take: TakeEntity, fraction: Float) {
        if (player.value.takeId != take.id) c.player.toggle(take.id, c.repo.audioFile(take), take.durationMs)
        c.player.seekTo((fraction * player.value.durationMs.coerceAtLeast(take.durationMs)).toLong())
    }

    fun seekTo(take: TakeEntity, ms: Long) {
        if (player.value.takeId != take.id) c.player.toggle(take.id, c.repo.audioFile(take), take.durationMs)
        c.player.seekTo(ms)
    }

    fun setSpeed(speed: Float) = c.player.setSpeed(speed)
    fun markLoopPoint() = c.player.markLoopPoint()
    fun toggleLoop() = c.player.toggleLoop()
    fun clearLoop() = c.player.clearLoop()
    fun stopPlayback() = c.player.release()

    // ---- takes and markers -------------------------------------------------------------------------------------

    fun renameTake(take: TakeEntity, label: String) { viewModelScope.launch { c.repo.renameTake(take.id, label) } }
    fun setTakeNote(take: TakeEntity, note: String) { viewModelScope.launch { c.repo.setTakeNote(take.id, note) } }

    fun deleteTake(take: TakeEntity) {
        viewModelScope.launch {
            c.player.releaseIf(take.id)
            c.repo.deleteTake(take.id)
        }
    }

    fun addMarker(take: TakeEntity, label: String) {
        val position = if (player.value.takeId == take.id) player.value.positionMs else 0L
        viewModelScope.launch { c.repo.addMarker(take.id, position, label) }
    }

    /** Imports audio files as extra takes of this idea. */
    fun importAudio(uris: List<Uri>) {
        viewModelScope.launch {
            busy.value = "Importing..."
            var failed = 0
            for (u in uris) c.repo.importAudio(ideaId, u).onFailure { failed++ }
            busy.value = null
            if (failed > 0) message.value = "$failed file${if (failed == 1) "" else "s"} couldn't be read as audio."
        }
    }

    fun deleteMarker(marker: MarkerEntity) { viewModelScope.launch { c.repo.deleteMarker(marker.id) } }
    fun renameMarker(marker: MarkerEntity, label: String) { viewModelScope.launch { c.repo.renameMarker(marker.id, label) } }

    // ---- exporting ---------------------------------------------------------------------------------------------

    fun exportTake(take: TakeEntity, asM4a: Boolean, done: (Exported) -> Unit) {
        viewModelScope.launch {
            busy.value = if (asM4a) "Converting to M4A..." else "Preparing the file..."
            val title = idea.value?.title ?: "Idea"
            val result = c.exporter.exportTake(take, title, asM4a)
            busy.value = null
            result.onSuccess(done).onFailure { message.value = it.message ?: "Couldn't export that." }
        }
    }

    fun exportIdea(done: (Exported) -> Unit) {
        val current = idea.value ?: return
        viewModelScope.launch {
            busy.value = "Zipping the idea..."
            flushLyrics(); flushNotes(); flushTab()
            val result = c.exporter.exportIdea(c.repo.ideaNow(ideaId) ?: current, takes.value)
            busy.value = null
            result.onSuccess(done).onFailure { message.value = it.message ?: "Couldn't export that." }
        }
    }

    fun shareIntent(exported: Exported): Intent = c.exporter.shareIntent(exported)

    fun saveCopy(exported: Exported, destination: Uri) {
        viewModelScope.launch {
            busy.value = "Saving..."
            val result = c.exporter.saveTo(exported, destination)
            busy.value = null
            message.value = if (result.isSuccess) "Saved." else (result.exceptionOrNull()?.message ?: "Couldn't save there.")
        }
    }

    fun consumeMessage() { message.value = null }
}
