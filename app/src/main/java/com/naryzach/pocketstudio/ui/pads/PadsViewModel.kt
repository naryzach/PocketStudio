package com.naryzach.pocketstudio.ui.pads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.Loops
import com.naryzach.pocketstudio.audio.MidiRender
import com.naryzach.pocketstudio.audio.Pads
import com.naryzach.pocketstudio.audio.Synth
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.audio.WavWriter
import com.naryzach.pocketstudio.data.ChordOption
import com.naryzach.pocketstudio.data.ChordSources
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.settings.PadSettings
import com.naryzach.pocketstudio.music.MidiCodec
import com.naryzach.pocketstudio.music.MidiNote
import com.naryzach.pocketstudio.music.MidiTools
import com.naryzach.pocketstudio.music.MusicKey
import com.naryzach.pocketstudio.music.Scales
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** What the pads are right now: which bank, and for the chords and the notes what they are made from. */
data class PadSetup(
    val bank: Pads.Bank = Pads.Bank.DRUMS,
    /** The chords on the chord pads; none means the chords of the key. */
    val chords: ChordOption = PadsViewModel.KEY_CHORDS,
    val key: MusicKey = MusicKey(0, false),
    /** The scale of the notes pads: its first note (0..11), its id, and the octave that note is in. */
    val tonic: Int = 0,
    val scaleId: String = "majpent",
    val octave: Int = 3,
    val chordSound: KeySound = KeySound.PAD,
    val noteSound: KeySound = KeySound.LEAD,
) {
    /** What the pads sound like: the kit on the drum pads, otherwise the instrument picked for that bank. */
    val sound: KeySound get() = when (bank) { Pads.Bank.DRUMS -> KeySound.DRUMS; Pads.Bank.CHORDS -> chordSound; Pads.Bank.NOTES -> noteSound }

    val scale get() = Scales.find(scaleId)

    fun pads(): List<Pads.Pad?> = when (bank) {
        Pads.Bank.DRUMS -> Pads.drums()
        Pads.Bank.CHORDS -> if (chords.chords.isEmpty()) Pads.keyChords(key) else Pads.listChords(chords.chords, key)
        Pads.Bank.NOTES -> Pads.notePads(tonic, scale, octave, flats = MusicKey(tonic, scale.intervals.getOrNull(2) == 3).flats)
    }
}

/**
 * Which keys are being held down by pads. Two chord pads can share a note, and the note keeps ringing until the last pad holding it lets go;
 * pressing a note that is already ringing strikes it again.
 */
class PadPlayer(private val on: (midi: Int, velocity: Float, repeatMs: Int) -> Unit, private val off: (Int) -> Unit) {
    private val held = HashMap<Int, Int>()

    fun down(pad: Pads.Pad, velocity: Float, repeatMs: Int) {
        for (m in pad.midis) {
            val n = held[m] ?: 0
            if (n > 0) off(m)
            held[m] = n + 1
            on(m, velocity, repeatMs)
        }
    }

    fun up(pad: Pads.Pad) {
        for (m in pad.midis) {
            val n = held[m] ?: continue
            if (n > 1) held[m] = n - 1 else { held.remove(m); off(m) }
        }
    }

    fun releaseAll() {
        val keys = held.keys.toList()
        held.clear()
        keys.forEach(off)
    }
}

/** The pad grid of one session: what the pads are, playing them over the mix, and keeping what is played as a new layer. */
class PadsViewModel(private val c: AppContainer, val ideaId: String) : ViewModel() {
    val idea: StateFlow<IdeaEntity?> = c.repo.idea(ideaId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val synth get() = c.keys

    private val saved = c.settings.current.pads

    val setup = MutableStateFlow(
        PadSetup(
            bank = runCatching { Pads.Bank.valueOf(saved.bank) }.getOrDefault(Pads.Bank.DRUMS),
            chordSound = saved.chordSound.takeIf { it != KeySound.DRUMS } ?: KeySound.PAD,
            noteSound = saved.noteSound.takeIf { it != KeySound.DRUMS } ?: KeySound.LEAD,
        ),
    )
    val pads: StateFlow<List<Pads.Pad?>> = setup.map { it.pads() }.stateIn(viewModelScope, SharingStarted.Eagerly, setup.value.pads())

    /** The chord sets to pick from: the key's own chords first, then the song's, then the progressions of the key. */
    val chordOptions = MutableStateFlow<List<ChordOption>>(listOf(KEY_CHORDS))

    val click = MutableStateFlow(saved.click)
    val snap = MutableStateFlow(saved.snap)
    val repeat = MutableStateFlow(saved.repeat)
    val dynamics = MutableStateFlow(saved.dynamics)
    val bpm = MutableStateFlow(c.settings.current.bpm.coerceIn(Loops.MIN_BPM, Loops.MAX_BPM))

    /** The tempo the session has, to tell when the click isn't it. */
    val sessionBpm = MutableStateFlow(0)

    val preparing = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    /** The pads under a finger now (by place in the grid), and the last one struck. */
    val down = MutableStateFlow<Set<Int>>(emptySet())
    val lastPad = MutableStateFlow<Pads.Pad?>(null)

    private val player = PadPlayer({ m, v, r -> c.keys.noteOn(m, v, r) }, { c.keys.noteOff(it) })
    private val struck = HashMap<Int, Pads.Pad>()

    /** What a recording in progress was started with, so that changing a setting meanwhile doesn't change how it is kept. */
    private class Take(val sound: KeySound, val bank: Pads.Bank, val bpm: Int, val snap: Int)
    private var running: Take? = null

    init {
        viewModelScope.launch {
            val i = idea.filterNotNull().first()
            sessionBpm.value = i.bpm
            bpm.value = (i.bpm.takeIf { it > 0 } ?: c.settings.current.bpm).coerceIn(Loops.MIN_BPM, Loops.MAX_BPM)
            val key = MusicKey.parse(i.musicalKey) ?: MusicKey.parse(c.settings.current.theoryKey) ?: MusicKey(0, false)
            val options = ChordSources.options(i, key, most = Pads.COUNT)
            chordOptions.value = listOf(KEY_CHORDS) + options
            setup.update {
                it.copy(
                    key = key, tonic = key.tonic, scaleId = if (key.minor) "minpent" else "majpent",
                    chords = options.firstOrNull { o -> o.fromSong } ?: KEY_CHORDS,
                    octave = Pads.highestOctave(key.tonic, Scales.find(if (key.minor) "minpent" else "majpent")).coerceAtMost(startOctave(it.noteSound)),
                )
            }
        }
    }

    // ---- what the pads are ---------------------------------------------------------------------------------

    fun setBank(bank: Pads.Bank) { releaseAll(); setup.update { it.copy(bank = bank) }; persist() }

    fun chooseChords(option: ChordOption) { releaseAll(); setup.update { it.copy(chords = option) } }

    /** Chords typed in; what isn't a chord is left out. */
    fun typeChords(text: String) {
        val tokens = ChordSources.parseTyped(text)
        if (tokens.isNotEmpty()) chooseChords(ChordOption("Your chords", tokens))
    }

    fun setSound(sound: KeySound) {
        if (sound == KeySound.DRUMS) return
        releaseAll()
        setup.update {
            if (it.bank != Pads.Bank.NOTES) it.copy(chordSound = sound)
            // a bass plays low, and back from the bass goes back to the middle; between the others the octave is left as it was
            else it.copy(noteSound = sound, octave = if (sound == KeySound.BASS) minOf(it.octave, 2) else if (it.noteSound == KeySound.BASS) fit(it.tonic, it.scale, 3) else it.octave)
        }
        persist()
    }

    /** A bass starts low, anything else around the middle of the piano. */
    private fun startOctave(sound: KeySound) = if (sound == KeySound.BASS) 2 else 3

    fun setTonic(pc: Int) { releaseAll(); setup.update { it.copy(tonic = pc, octave = fit(pc, it.scale, it.octave)) } }

    fun setScale(id: String) { releaseAll(); setup.update { val s = Scales.find(id); it.copy(scaleId = s.id, octave = fit(it.tonic, s, it.octave)) } }

    fun shiftOctave(by: Int) { releaseAll(); setup.update { it.copy(octave = fit(it.tonic, it.scale, it.octave + by)) } }

    private fun fit(tonic: Int, scale: com.naryzach.pocketstudio.music.ScaleDef, octave: Int) = octave.coerceIn(0, Pads.highestOctave(tonic, scale))

    fun setClick(on: Boolean) { click.value = on; persist() }
    fun setSnap(perBeat: Int) { snap.value = perBeat; persist() }
    fun setRepeat(perBeat: Int) { repeat.value = perBeat; persist() }
    fun setDynamics(on: Boolean) { dynamics.value = on; persist() }
    fun setBpm(v: Int) { bpm.value = v.coerceIn(Loops.MIN_BPM, Loops.MAX_BPM) }

    private fun persist() {
        val s = setup.value
        c.settings.update {
            it.copy(pads = PadSettings(s.bank.name, s.chordSound, s.noteSound, click.value, snap.value, repeat.value, dynamics.value))
        }
    }

    // ---- playing --------------------------------------------------------------------------------------------

    /** A finger lands on the pad at [index] (its place in the grid, from the top left). */
    fun padDown(index: Int, velocity: Float) {
        val pad = pads.value.getOrNull(index) ?: return
        if (struck.containsKey(index)) return
        struck[index] = pad
        player.down(pad, velocity, Pads.periodMs(bpm.value, repeat.value))
        lastPad.value = pad
        down.value = struck.keys.toSet()
    }

    fun padUp(index: Int) {
        val pad = struck.remove(index) ?: return
        player.up(pad)
        down.value = struck.keys.toSet()
    }

    fun releaseAll() {
        struck.clear()
        player.releaseAll()
        down.value = emptySet()
    }

    // ---- the mix to play along with ----------------------------------------------------------------------

    /** Renders the layers into one backing and hands it to the instrument, so the pads can be played over the session. */
    fun prepareBacking() {
        viewModelScope.launch {
            preparing.value = true
            val rendered = c.mix.render(ideaId, null, withSettings = true, name = "keys", withNotation = null)
            c.keys.loadBacking(rendered?.file)
            preparing.value = false
        }
    }

    fun togglePlay() {
        if (c.keys.backingPlaying.value) c.keys.pauseBacking() else c.keys.playBacking()
    }

    // ---- recording -------------------------------------------------------------------------------------------

    fun startRecording() {
        val s = setup.value
        val file = File(c.files.mixDir, "pads-rec-$ideaId.wav")
        val clicking = click.value
        val countIn = c.settings.current.countInBeats.coerceIn(0, 8)
        if (!c.keys.startRecording(file, if (clicking) bpm.value else 0, if (clicking) countIn else 0)) { message.value = "Couldn't start recording."; return }
        running = Take(s.sound, s.bank, bpm.value, snap.value)
    }

    fun stopRecording() { viewModelScope.launch { val file = c.keys.stopRecording(); keep(file, c.keys.lastNotes) } }

    /** Leaving the screen: whatever was being recorded is kept, and the instrument is shut down. */
    fun leave() {
        releaseAll()
        c.scope.launch {
            val file = c.keys.stopRecording()
            val notes = c.keys.lastNotes
            c.keys.stop()
            keep(file, notes)
        }
    }

    /**
     * Keeps a recording as a layer in the mix. With snapping on, the notes are put on the beat and the sound is made again from them, rounded up to
     * whole bars so it repeats cleanly; without, the recording is kept as it was played. Either way the notes go with it, so it can be edited.
     */
    private suspend fun keep(file: File?, notes: List<MidiNote>) {
        val take = running
        running = null
        if (file == null) return
        var again: File? = null
        try {
            if (take == null) return
            val playedMs = Wav.info(file)?.durationMs ?: 0L
            if (playedMs < 400) return // a stray tap on the button, or stopped during the count-in
            val settled = Pads.settle(notes, take.bpm, take.snap)
            if (settled.isEmpty()) { message.value = "Nothing was played, so nothing was kept."; return }
            var source = file
            if (take.snap > 0) {
                val out = File(c.files.mixDir, "pads-snapped-$ideaId.wav")
                again = out
                val fitted = withContext(Dispatchers.Default) {
                    val pcm = MidiRender.pcm(settled, take.sound)
                    val frames = (Pads.wholeBarsMs(max(playedMs, MidiTools.lengthMs(settled).toLong()), take.bpm) * Synth.RATE / 1000).toInt()
                    val fitted = pcm.copyOf(frames)
                    // cut short in the middle of a sound: let it die away rather than stop dead
                    val fade = minOf(frames, Synth.RATE / 80)
                    if (pcm.size > frames) for (i in 0 until fade) fitted[frames - 1 - i] = (fitted[frames - 1 - i] * (i.toFloat() / fade)).toInt().toShort()
                    fitted
                }
                withContext(Dispatchers.IO) { WavWriter(out, Synth.RATE, 1).use { it.write(fitted, fitted.size) } }
                source = out
            }
            val kind = take.bank.label
            val n = c.repo.takesNow(ideaId).count { it.label.startsWith(kind) } + 1
            val how = if (take.snap > 0) ", on the beat (${stepName(take.snap)})" else ""
            val made = c.repo.addDerivedTake(ideaId, source, "$kind $n", "Played on the pads: $kind at ${take.bpm} BPM$how") ?: return
            c.repo.setTakeMix(made.takeId, 1f, 0f, true, 0) // joins the mix like any layer recorded over the others
            c.repo.setTakeNotes(made.takeId, MidiCodec.encode(settled), take.sound.name)
            // a session with no tempo yet takes the one the pads were played at
            idea.value?.let { if (it.bpm == 0) c.repo.setMeta(ideaId, take.bpm, it.musicalKey) }
            message.value = "Saved as $kind $n, in the mix."
        } finally {
            file.delete()
            again?.delete()
        }
    }

    fun consumeMessage() { message.value = null }

    override fun onCleared() { releaseAll() }

    companion object {
        /** The chords of the key, as an option: it has no chords of its own, they come from the key. */
        val KEY_CHORDS = ChordOption("", emptyList())

        fun stepName(perBeat: Int) = when (perBeat) { 2 -> "1/8"; 4 -> "1/16"; 8 -> "1/32"; else -> "Off" }
    }
}
