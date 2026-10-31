package com.naryzach.pocketstudio.ui.loops

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.audio.Loops
import com.naryzach.pocketstudio.audio.SoundPreview
import com.naryzach.pocketstudio.audio.Synth
import com.naryzach.pocketstudio.audio.WavWriter
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.music.ChordVoicing
import com.naryzach.pocketstudio.music.Chords
import com.naryzach.pocketstudio.music.MidiCodec
import com.naryzach.pocketstudio.music.MusicKey
import com.naryzach.pocketstudio.music.Theory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A set of chords the loops can follow, with where it came from ("From the lyrics", "Pop in C"). */
class ChordOption(val label: String, val chords: List<String>)

/** The loops screen of one session: the tempo, length and chords the loops are made for, hearing one, and adding one to the mix. */
class LoopsViewModel(private val c: AppContainer, val ideaId: String) : ViewModel() {
    val idea: StateFlow<IdeaEntity?> = c.repo.idea(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** How long the longest layer in the mix is, so a loop can be offered that runs as long as the whole mix. */
    val longestMs: StateFlow<Long> = c.repo.takesOf(ideaId)
        .map { list -> list.filter { it.inMix }.maxOfOrNull { it.durationMs } ?: 0L }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val kind = MutableStateFlow(Loops.Kind.PAD)
    val bpm = MutableStateFlow(100)
    val bars = MutableStateFlow(4)
    val chords = MutableStateFlow<List<String>>(emptyList())
    val chordSource = MutableStateFlow("")
    val options = MutableStateFlow<List<ChordOption>>(emptyList())

    /** The loop being heard, by style id. */
    val previewing = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)

    private var previewJob: Job? = null

    init {
        viewModelScope.launch {
            val i = idea.filterNotNull().first()
            bpm.value = (i.bpm.takeIf { it > 0 } ?: c.settings.current.bpm).coerceIn(Loops.MIN_BPM, Loops.MAX_BPM)
            val key = MusicKey.parse(i.musicalKey) ?: MusicKey.parse(c.settings.current.theoryKey) ?: MusicKey(0, false)
            options.value = chordOptions(i, key)
            options.value.firstOrNull()?.let { choose(it) }
        }
    }

    private fun chordOptions(i: IdeaEntity, key: MusicKey): List<ChordOption> = buildList {
        val fromLyrics = Chords.chordsIn(i.lyrics).filter { ChordVoicing.parts(it) != null }.take(8)
        if (fromLyrics.isNotEmpty()) add(ChordOption("From the lyrics", fromLyrics))
        val chosen = i.chordSet.split(' ').filter { it.isNotBlank() && ChordVoicing.parts(it) != null }
        if (chosen.isNotEmpty() && chosen != fromLyrics) add(ChordOption("Chosen for this session", chosen))
        Theory.PROGRESSIONS.filter { it.minor == key.minor }.forEach { p -> add(ChordOption("${p.name} in ${key.name}", Theory.resolveAll(key, p.steps))) }
    }

    fun choose(option: ChordOption) = setChords(option.chords, option.label)

    /** Chords typed in: split on spaces, commas and bars; anything that is not a chord is left out. */
    fun chooseTyped(text: String) {
        val tokens = text.split(Regex("[\\s,|]+")).filter { it.isNotBlank() && ChordVoicing.parts(it) != null }
        if (tokens.isNotEmpty()) setChords(tokens, "Your chords")
    }

    private fun setChords(list: List<String>, source: String) {
        chords.value = list
        chordSource.value = source
        bars.value = Loops.defaultBars(list.size)
        restartPreview()
    }

    fun selectKind(k: Loops.Kind) { kind.value = k }

    fun setBpm(v: Int) { bpm.value = v.coerceIn(Loops.MIN_BPM, Loops.MAX_BPM); restartPreview() }
    fun setBars(v: Int) { bars.value = v.coerceIn(1, Loops.MAX_BARS); restartPreview() }

    // ---- hearing a loop ---------------------------------------------------------------------------------------

    fun togglePreview(style: Loops.Style) { if (previewing.value == style.id) stopPreview() else startPreview(style) }

    private fun startPreview(style: Loops.Style) {
        previewJob?.cancel()
        previewing.value = style.id
        previewJob = viewModelScope.launch {
            val pcm = withContext(Dispatchers.Default) {
                val raw = Loops.render(Loops.make(style, chords.value, bpm.value, bars.value))
                Loops.scaled(raw, Loops.mixVolume(raw, style.kind)) // heard at the level it will have in the mix
            }
            SoundPreview.playPcm(pcm, loop = true)
        }
    }

    /** The tempo, length or chords changed under a loop being heard: hear it again as it will be made now. */
    private fun restartPreview() { previewing.value?.let { id -> Loops.style(id)?.let(::startPreview) } }

    fun stopPreview() {
        previewJob?.cancel()
        previewing.value = null
        SoundPreview.stop()
    }

    // ---- adding a loop ----------------------------------------------------------------------------------------

    /** Makes the loop and puts it in the session as a layer that is in the mix, with its notes kept so it can be edited like a piano take. */
    fun add(style: Loops.Style) {
        if (busy.value != null) return
        viewModelScope.launch {
            busy.value = "Making ${Loops.takeName(style).lowercase()}..."
            val file = File(c.files.mixDir, "loop-new-$ideaId.wav")
            try {
                val made = Loops.make(style, chords.value, bpm.value, bars.value)
                val pcm = withContext(Dispatchers.Default) { Loops.render(made) }
                val volume = Loops.mixVolume(pcm, style.kind)
                withContext(Dispatchers.IO) { WavWriter(file, Synth.RATE, 1).use { it.write(pcm, pcm.size) } }
                val name = Loops.takeName(style)
                val same = c.repo.takesNow(ideaId).count { it.label == name || it.label.startsWith("$name ") }
                val label = if (same == 0) name else "$name ${same + 1}"
                val chordText = if (style.kind == Loops.Kind.DRUMS) "" else " over ${chords.value.joinToString(" ")}"
                val saved = c.repo.addDerivedTake(ideaId, file, label, "Loop: ${made.bars} bars at ${made.bpm} BPM$chordText")
                if (saved == null) { message.value = "Couldn't add the loop."; return@launch }
                c.repo.setTakeMix(saved.takeId, volume, 0f, true, 0)
                c.repo.setTakeNotes(saved.takeId, MidiCodec.encode(made.notes), made.sound.name)
                // a session with no tempo yet takes the loop's, so its bars line up with the song builder's
                idea.value?.let { if (it.bpm == 0) c.repo.setMeta(ideaId, made.bpm, it.musicalKey) }
                message.value = "Added \"$label\" to the mix."
            } catch (e: Exception) {
                message.value = "Couldn't make the loop: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                file.delete()
                busy.value = null
            }
        }
    }

    fun consumeMessage() { message.value = null }

    override fun onCleared() { SoundPreview.stop() }
}
