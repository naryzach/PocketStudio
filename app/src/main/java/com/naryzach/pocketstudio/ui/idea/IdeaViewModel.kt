package com.naryzach.pocketstudio.ui.idea

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.audio.AudioFiles
import com.naryzach.pocketstudio.audio.Peaks
import com.naryzach.pocketstudio.audio.PlayerState
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.data.Exported
import com.naryzach.pocketstudio.data.NotationKind
import com.naryzach.pocketstudio.data.NotationRequest
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.music.Score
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
    private var pendingScore: String? = null
    private var scoreJob: Job? = null

    fun onTab(json: String) {
        pendingTab = json
        tabJob?.cancel()
        tabJob = viewModelScope.launch { delay(400); flushTab() }
    }

    fun onScore(json: String) {
        pendingScore = json
        scoreJob?.cancel()
        scoreJob = viewModelScope.launch { delay(400); flushScore() }
    }

    private suspend fun flushScore() { pendingScore?.let { pendingScore = null; c.repo.setScore(ideaId, it) } }

    private suspend fun flushTab() { pendingTab?.let { pendingTab = null; c.repo.setTab(ideaId, it) } }

    fun setChordSet(chords: List<String>) { viewModelScope.launch { c.repo.setChordSet(ideaId, chords) } }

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
        val score = pendingScore
        c.scope.launch {
            lyrics?.let { c.repo.setLyrics(ideaId, it) }
            notes?.let { c.repo.setNotes(ideaId, it) }
            tab?.let { c.repo.setTab(ideaId, it) }
            score?.let { c.repo.setScore(ideaId, it) }
        }
    }

    // ---- the idea ----------------------------------------------------------------------------------------------

    fun setTitle(title: String) { viewModelScope.launch { c.repo.setTitle(ideaId, title) } }
    fun setMeta(bpm: Int, key: String) { viewModelScope.launch { c.repo.setMeta(ideaId, bpm, key) } }
    fun toggleFavorite() { viewModelScope.launch { idea.value?.let { c.repo.setFavorite(ideaId, !it.favorite) } } }
    fun addTag(tag: String) { viewModelScope.launch { c.repo.addTag(ideaId, tag) } }
    fun removeTag(tag: String) { viewModelScope.launch { c.repo.removeTag(ideaId, tag) } }
    fun trash(done: () -> Unit) { viewModelScope.launch { c.player.release(); flushLyrics(); flushNotes(); flushTab(); flushScore(); c.repo.trash(ideaId); done() } }

    // ---- playback ----------------------------------------------------------------------------------------------

    /** What to play for [take]: the file as recorded, or a copy with its own bass, treble and reverb when it has any. */
    private suspend fun playable(take: TakeEntity): Pair<java.io.File, Long> {
        val fx = c.mix.renderTakeFx(take)
        return if (fx != null) fx.file to fx.durationMs else c.repo.audioFile(take) to take.durationMs
    }

    /** Loads [take] unless it already is, then runs [then]. */
    private fun withLoaded(take: TakeEntity, then: () -> Unit) {
        if (player.value.takeId == take.id) { then(); return }
        viewModelScope.launch {
            val (file, duration) = playable(take)
            c.player.toggle(take.id, file, duration)
            then()
        }
    }

    fun togglePlay(take: TakeEntity) {
        if (player.value.takeId == take.id) c.player.toggle(take.id, c.repo.audioFile(take), take.durationMs) // already loaded: just pause or resume
        else viewModelScope.launch { val (file, duration) = playable(take); c.player.toggle(take.id, file, duration) }
    }

    /** Seeks within [take], starting it first when something else (or nothing) is loaded. */
    fun seekFraction(take: TakeEntity, fraction: Float) {
        withLoaded(take) { c.player.seekTo((fraction * player.value.durationMs.coerceAtLeast(take.durationMs)).toLong()) }
    }

    fun seekTo(take: TakeEntity, ms: Long) {
        withLoaded(take) { c.player.seekTo(ms) }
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

    // ---- layers: the mix, trimming ------------------------------------------------------------------------------

    /** What the Mix card needs to draw: the rendered waveform and whether a render is running. */
    data class MixUi(val peaks: FloatArray = FloatArray(0), val durationMs: Long = 0, val rendering: Boolean = false)

    val mixUi = MutableStateFlow(MixUi())
    val mixPlayerId get() = "mix:$ideaId"

    /** Whether the sheet music or tab plays along with the layers in the mix, and how loud. Not kept: it is a way of listening. */
    val notationChoice = MutableStateFlow(NotationKind.OFF)
    val notationVolume = MutableStateFlow(0.7f)

    fun setNotation(kind: NotationKind) { notationChoice.value = kind }
    fun setNotationVolume(v: Float) { notationVolume.value = v.coerceIn(0f, 1.5f) }

    /** The tempo the written music is played at: the session's, or the one the click uses when none is set. */
    fun tempo(): Int = idea.value?.bpm?.takeIf { it > 0 } ?: c.settings.current.bpm

    fun setMixTone(master: Int, bass: Int, treble: Int) { viewModelScope.launch { c.repo.setMixTone(ideaId, master, bass, treble) } }

    fun setTakeMix(take: TakeEntity, volume: Float, pan: Float, inMix: Boolean, offsetMs: Int) {
        viewModelScope.launch { c.repo.setTakeMix(take.id, volume, pan, inMix, offsetMs) }
    }

    /** This take's own bass, treble and reverb. What is loaded for it is let go, so the next play uses the new sound. */
    fun setTakeFx(take: TakeEntity, bass: Int, treble: Int, reverb: Int) {
        viewModelScope.launch { c.player.releaseIf(take.id); c.repo.setTakeFx(take.id, bass, treble, reverb) }
    }

    fun setReverb(percent: Int) { viewModelScope.launch { c.repo.setReverb(ideaId, percent) } }

    /** Renders the mix (instant when nothing changed since last time) and plays or pauses it. */
    fun playMix() {
        viewModelScope.launch {
            val rendered = renderMix() ?: return@launch
            c.player.toggle(mixPlayerId, rendered.file, rendered.durationMs)
        }
    }

    fun seekMix(fraction: Float) {
        viewModelScope.launch {
            val rendered = renderMix() ?: return@launch
            if (player.value.takeId != mixPlayerId) c.player.toggle(mixPlayerId, rendered.file, rendered.durationMs)
            c.player.seekTo((fraction * rendered.durationMs).toLong())
        }
    }

    private suspend fun renderMix(): com.naryzach.pocketstudio.data.RenderedMix? {
        mixUi.value = mixUi.value.copy(rendering = true)
        val kind = notationChoice.value
        val request = if (kind == NotationKind.OFF) null else NotationRequest(kind, notationVolume.value, tempo())
        val rendered = c.mix.render(ideaId, null, withSettings = true, name = "mix", withNotation = request)
        if (rendered == null) {
            mixUi.value = mixUi.value.copy(rendering = false)
            message.value = "Switch \"In mix\" on for the takes that should play together."
            return null
        }
        if (rendered.changed) c.player.releaseIf(mixPlayerId) // the player still holds the old render
        val peaks = if (rendered.changed || mixUi.value.peaks.isEmpty()) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Peaks.heights(Wav.peaks(rendered.file)) }
        } else mixUi.value.peaks
        mixUi.value = MixUi(peaks, rendered.durationMs, rendering = false)
        return rendered
    }

    fun notationPlayerId(kind: NotationKind) = "notation:$ideaId:${kind.name}"
    private var lastNotationFile: String? = null

    /** Plays (or pauses) the sheet music or the tab on its own, so you can hear what is written. */
    fun playNotation(kind: NotationKind) {
        viewModelScope.launch {
            val current = idea.value ?: return@launch
            val file = c.notation.render(current, kind, tempo())
            if (file == null) { message.value = "There is nothing written down to play yet."; return@launch }
            val id = notationPlayerId(kind)
            if (lastNotationFile != file.name) { c.player.releaseIf(id); lastNotationFile = file.name } // the music changed since it was last loaded
            c.player.toggle(id, file, Wav.info(file)?.durationMs ?: 0L)
        }
    }

    /** Keeps the rendered mix as a take of its own, so it can be shared, backed up, or layered over again. */
    fun saveMixAsTake() {
        viewModelScope.launch {
            val rendered = renderMix() ?: return@launch
            val layers = takes.value.count { it.inMix }
            val saved = c.repo.addDerivedTake(ideaId, rendered.file, "Mix", "Rendered from $layers layer${if (layers == 1) "" else "s"}")
            message.value = if (saved != null) "Saved the mix as a new take." else "Couldn't save the mix."
        }
    }

    fun exportMix(asM4a: Boolean, done: (Exported) -> Unit) {
        viewModelScope.launch {
            busy.value = if (asM4a) "Converting the mix to M4A..." else "Preparing the mix..."
            val rendered = renderMix()
            if (rendered != null) {
                c.exporter.exportAudio(rendered.file, "${idea.value?.title ?: "Idea"} - Mix", asM4a)
                    .onSuccess(done).onFailure { message.value = it.message ?: "Couldn't export that." }
            }
            busy.value = null
        }
    }

    /** Saves [startMs]..[endMs] of [take] as a new take, with fades. The original is kept. */
    fun trimTake(take: TakeEntity, startMs: Long, endMs: Long, fadeInMs: Int, fadeOutMs: Int) {
        viewModelScope.launch {
            busy.value = "Trimming..."
            val file = c.mix.trimmedCopy(take, startMs, endMs, fadeInMs, fadeOutMs)
            val saved = file?.let { c.repo.addDerivedTake(ideaId, it, "${take.label} (trimmed)", "Cut from ${take.label}") }
            busy.value = null
            message.value = if (saved != null) "Saved the trimmed copy as a new take." else "Couldn't trim that take."
        }
    }

    fun tell(text: String) { message.value = text }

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
            flushLyrics(); flushNotes(); flushTab(); flushScore()
            val result = c.exporter.exportIdea(c.repo.ideaNow(ideaId) ?: current, takes.value)
            busy.value = null
            result.onSuccess(done).onFailure { message.value = it.message ?: "Couldn't export that." }
        }
    }

    /** The sheet music as a PNG or a PDF, ready to share. */
    fun exportScore(score: Score, barsPerLine: Int, pdf: Boolean, done: (Exported) -> Unit) {
        viewModelScope.launch {
            busy.value = "Preparing the sheet music..."
            val title = idea.value?.title ?: "Idea"
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching {
                    val out = c.files.newExportFile(AudioFiles.safeName("$title - sheet music") + if (pdf) ".pdf" else ".png")
                    out.outputStream().buffered().use { sink ->
                        if (pdf) ScoreExport.pdf(score, title, barsPerLine, sink) else ScoreExport.png(score, title, barsPerLine, sink)
                    }
                    Exported(out, if (pdf) "application/pdf" else "image/png", out.name)
                }
            }
            busy.value = null
            result.onSuccess(done).onFailure { message.value = "Couldn't make the sheet music file: ${it.message ?: it.javaClass.simpleName}" }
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

    init {
        // whenever what goes into the mix changes (a layer, its level, its timing, the reverb), the picture of the old render is wrong.
        // This sits last so every property it touches has been set up by the time it starts.
        viewModelScope.launch {
            val ideaPart = idea.map { i -> i?.let { "${it.reverb},${it.mixMaster},${it.mixBass},${it.mixTreble},${it.bpm},${it.scoreJson.hashCode()},${it.tabJson.hashCode()}" } }
            val settings = combine(ideaPart, c.settings.state.map { it.keySound }) { a, sound -> "$a,$sound" }.distinctUntilChanged()
            combine(takes, settings, notationChoice, notationVolume) { list, extra, kind, volume ->
                list.filter { it.inMix }.joinToString("|") { "${it.id}:${it.volume}:${it.pan}:${it.offsetMs}:${it.bass},${it.treble},${it.reverb}" } + "|$extra|$kind|$volume"
            }.distinctUntilChanged().drop(1).collect {
                mixUi.value = MixUi()
                c.player.releaseIf(mixPlayerId)
            }
        }
    }
}
