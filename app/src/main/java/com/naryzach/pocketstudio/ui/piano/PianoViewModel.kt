package com.naryzach.pocketstudio.ui.piano

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.data.NotationKind
import com.naryzach.pocketstudio.data.NotationRequest
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.music.NoteEvent
import com.naryzach.pocketstudio.music.NotationPlayback
import com.naryzach.pocketstudio.music.ScoreCodec
import com.naryzach.pocketstudio.music.TabCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** The on-screen piano for one session: gets the layers ready to play along with, and keeps what is recorded as a new layer. */
class PianoViewModel(private val c: AppContainer, val ideaId: String) : ViewModel() {
    val idea: StateFlow<IdeaEntity?> = c.repo.idea(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val synth get() = c.keys

    /** Whether the sheet music or tab is mixed into the backing too. */
    val notation = MutableStateFlow(NotationKind.OFF)
    val preparing = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    /** The notes of the written music being played along, for lighting the keys; empty when none is. */
    private var litEvents: List<NoteEvent> = emptyList()

    /** The keys the written music is playing [ms] into the backing. */
    fun litNotes(ms: Long): Set<Int> = if (litEvents.isEmpty()) emptySet() else NotationPlayback.activeMidi(litEvents, ms / 1000.0)

    /** The written music this session has, which can be played along with. */
    fun availableNotation(i: IdeaEntity?): List<NotationKind> = buildList {
        if (i != null && ScoreCodec.decode(i.scoreJson)?.isEmpty == false) add(NotationKind.SCORE)
        if (i != null && TabCodec.decode(i.tabJson)?.isEmpty == false) add(NotationKind.TAB)
    }

    /** Renders the layers (and the written music, when chosen) into one backing and hands it to the instrument. */
    fun prepareBacking() {
        viewModelScope.launch {
            preparing.value = true
            val kind = notation.value
            val tempo = idea.value?.bpm?.takeIf { it > 0 } ?: c.settings.current.bpm
            val request = if (kind == NotationKind.OFF) null else NotationRequest(kind, 0.7f, tempo)
            litEvents = notationNotes(kind, tempo)
            val rendered = c.mix.render(ideaId, null, withSettings = true, name = "keys", withNotation = request)
            c.keys.loadBacking(rendered?.file)
            preparing.value = false
        }
    }

    private fun notationNotes(kind: NotationKind, tempo: Int): List<NoteEvent> {
        val i = idea.value ?: return emptyList()
        return when (kind) {
            NotationKind.OFF -> emptyList()
            NotationKind.SCORE -> ScoreCodec.decode(i.scoreJson)?.let { NotationPlayback.score(it, tempo) }.orEmpty()
            // a plucked string rings a long time; on the keys it is shown for about as long as it takes to notice it
            NotationKind.TAB -> TabCodec.decode(i.tabJson)?.let { NotationPlayback.tab(it, tempo) }.orEmpty().map { NoteEvent(it.startSec, minOf(it.durSec, 0.7), it.midi, it.velocity, it.timbre, it.muted) }
        }
    }

    /** The keys' sound changed: sheet music mixed into the backing was made with the old one. */
    fun soundChanged() {
        if (notation.value == NotationKind.SCORE) { c.keys.pauseBacking(); prepareBacking() }
    }

    fun chooseNotation(kind: NotationKind) {
        notation.value = if (notation.value == kind) NotationKind.OFF else kind
        c.keys.pauseBacking()
        prepareBacking()
    }

    fun togglePlay() {
        if (c.keys.backingPlaying.value) c.keys.pauseBacking() else c.keys.playBacking()
    }

    fun startRecording() {
        val file = File(c.files.mixDir, "keys-rec-$ideaId.wav")
        if (!c.keys.startRecording(file)) message.value = "Couldn't start recording."
    }

    fun stopRecording() { viewModelScope.launch { val file = c.keys.stopRecording(); save(file, c.keys.lastNotes, c.keys.sound) } }

    /** Leaving the screen: whatever was being recorded is kept, and the instrument is shut down. */
    fun leave() {
        c.scope.launch {
            val recorded = c.keys.stopRecording()
            val notes = c.keys.lastNotes
            val sound = c.keys.sound
            c.keys.stop()
            save(recorded, notes, sound)
        }
    }

    private suspend fun save(file: File?, notes: List<com.naryzach.pocketstudio.music.MidiNote>, sound: com.naryzach.pocketstudio.audio.KeySound) {
        if (file == null) return
        try {
            if ((Wav.info(file)?.durationMs ?: 0L) < 400) return // a stray tap on the record button isn't a take
            // named for what was played: Piano 1, Synth 1, Drums 1
            val kind = when (sound) {
                com.naryzach.pocketstudio.audio.KeySound.DRUMS -> "Drums"
                com.naryzach.pocketstudio.audio.KeySound.PAD, com.naryzach.pocketstudio.audio.KeySound.LEAD, com.naryzach.pocketstudio.audio.KeySound.ORGAN, com.naryzach.pocketstudio.audio.KeySound.BASS -> "Synth"
                else -> "Piano"
            }
            val n = c.repo.takesNow(ideaId).count { it.label.startsWith(kind) } + 1
            val saved = c.repo.addDerivedTake(ideaId, file, "$kind $n", "Played on the on-screen ${if (kind == "Drums") "drum kit" else "keys"}") ?: return
            c.repo.setTakeMix(saved.takeId, 1f, 0f, true, 0) // joins the mix like any layer recorded over the others
            // the notes themselves are kept too, so the take can be sped up, moved in pitch and edited without going through a microphone
            if (notes.isNotEmpty()) c.repo.setTakeNotes(saved.takeId, com.naryzach.pocketstudio.music.MidiCodec.encode(notes), sound.name)
            message.value = "Saved as $kind $n, in the mix."
        } finally {
            file.delete()
        }
    }

    fun consumeMessage() { message.value = null }
}
