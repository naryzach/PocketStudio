package com.naryzach.pocketstudio.ui.midi

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.audio.DrumKit
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.MidiRender
import com.naryzach.pocketstudio.audio.SoundPreview
import com.naryzach.pocketstudio.data.SongLogic
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.music.MidiCodec
import com.naryzach.pocketstudio.music.MidiNote
import com.naryzach.pocketstudio.music.MidiTools
import com.naryzach.pocketstudio.music.NoteEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

/** One note being edited. */
data class EditNote(val id: Int, val start: Int, val dur: Int, val midi: Int, val vel: Int) {
    fun toNote() = MidiNote(start, dur, midi, vel)
}

/** The notes of a piano or drum take, to change and play again: move them, lengthen them, add and remove them, speed them up, move them in pitch, change the sound. */
class MidiEditorViewModel(private val c: AppContainer, val takeId: String) : ViewModel() {
    val take = MutableStateFlow<TakeEntity?>(null)
    val notes = MutableStateFlow<List<EditNote>>(emptyList())
    val selected = MutableStateFlow<Int?>(null)
    val sound = MutableStateFlow(KeySound.GRAND)

    /** Applied to the notes when they are played or kept: how fast (percent) and how many semitones up or down. */
    val speed = MutableStateFlow(100)
    val transpose = MutableStateFlow(0)

    /** 0 = a quarter note, 1 = an eighth, 2 = a sixteenth, 3 = free. */
    val grid = MutableStateFlow(2)
    val bpm = MutableStateFlow(100)
    val dirty = MutableStateFlow(false)
    val busy = MutableStateFlow(false)
    val playing = MutableStateFlow(false)
    val canUndo = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    private val history = ArrayList<List<EditNote>>()
    private var nextId = 1

    init {
        viewModelScope.launch {
            val t = c.repo.takeNow(takeId) ?: return@launch
            take.value = t
            sound.value = KeySound.byName(t.noteSound)
            notes.value = MidiCodec.decode(t.notesJson).map { EditNote(nextId++, it.start, it.dur, it.midi, it.vel) }
            bpm.value = c.repo.ideaNow(t.ideaId)?.bpm?.takeIf { it > 0 } ?: c.settings.current.bpm
        }
    }

    fun consumeMessage() { message.value = null }

    /** How many milliseconds a step of the grid is (0 when free). */
    fun gridMs(): Int {
        val beat = SongLogic.beatMs(bpm.value)
        return when (grid.value) { 0 -> beat.toInt(); 1 -> (beat / 2).toInt(); 2 -> (beat / 4).toInt(); else -> 0 }
    }

    /** The keys that get a row, top to bottom: the pads for a drum kit, otherwise every note from a little above to a little below what was played. */
    fun rows(): List<Int> {
        if (sound.value == KeySound.DRUMS) {
            // the pads of the kit, and the other percussion only when the take has some
            val played = notes.value.map { it.midi }.toSet()
            return DrumKit.PADS.map { it.midi } + DrumKit.EXTRA.map { it.midi }.filter { it in played }
        }
        val used = notes.value.map { it.midi }.ifEmpty { listOf(60) }
        var hi = (used.max() + 3).coerceAtMost(108)
        var lo = (used.min() - 3).coerceAtLeast(21)
        while (hi - lo < 24) { if (hi < 108) hi++; if (hi - lo < 24 && lo > 21) lo-- }
        return (hi downTo lo).toList()
    }

    // ---- editing ---------------------------------------------------------------------------------------------

    private fun change(edit: (List<EditNote>) -> List<EditNote>) {
        history.add(notes.value)
        if (history.size > 60) history.removeAt(0)
        notes.value = edit(notes.value)
        canUndo.value = true
        dirty.value = true
        stop()
    }

    fun undo() {
        val before = history.removeLastOrNull() ?: return
        notes.value = before
        canUndo.value = history.isNotEmpty()
        dirty.value = true
        if (selected.value !in before.map { it.id }) selected.value = null
        stop()
    }

    fun select(id: Int?) { selected.value = id }

    fun add(start: Int, midi: Int) {
        val g = gridMs().takeIf { it > 0 } ?: 250
        val note = EditNote(nextId++, start.coerceAtLeast(0), g, midi, 100)
        change { it + note }
        selected.value = note.id
    }

    private fun update(id: Int, f: (EditNote) -> EditNote) = change { list -> list.map { if (it.id == id) f(it) else it } }

    fun move(id: Int, start: Int, midi: Int) = update(id) { it.copy(start = start.coerceAtLeast(0), midi = midi) }
    fun setLength(id: Int, dur: Int) = update(id) { it.copy(dur = dur.coerceAtLeast(MidiTools.MIN_DUR_MS)) }
    fun setVelocity(id: Int, vel: Int) = update(id) { it.copy(vel = vel.coerceIn(1, 127)) }

    /** Earlier (negative) or later (positive) by [steps] of the grid. */
    fun nudge(id: Int, steps: Int) {
        val g = gridMs().takeIf { it > 0 } ?: 20
        update(id) { it.copy(start = (it.start + steps * g).coerceAtLeast(0)) }
    }

    /** Up or down by [steps] rows (a semitone, or the next drum). */
    fun shiftPitch(id: Int, steps: Int) {
        val rows = rows()
        update(id) { n ->
            val at = rows.indexOf(n.midi)
            if (at < 0) n.copy(midi = (n.midi - steps).coerceIn(0, 127))
            else n.copy(midi = rows[(at - steps).coerceIn(rows.indices)])
        }
    }

    fun lengthen(id: Int, steps: Int) {
        val g = gridMs().takeIf { it > 0 } ?: 20
        update(id) { it.copy(dur = (it.dur + steps * g).coerceAtLeast(maxOf(g, MidiTools.MIN_DUR_MS))) }
    }

    fun delete(id: Int) { change { list -> list.filterNot { it.id == id } }; selected.value = null }

    fun duplicate(id: Int) {
        val n = notes.value.firstOrNull { it.id == id } ?: return
        val copy = n.copy(id = nextId++, start = n.start + n.dur)
        change { it + copy }
        selected.value = copy.id
    }

    fun quantize() {
        val g = gridMs().takeIf { it > 0 } ?: (SongLogic.beatMs(bpm.value) / 4).toInt()
        change { list ->
            val q = MidiTools.quantized(list.map { it.toNote() }, g)
            list.mapIndexed { i, n -> n.copy(start = q[i].start, dur = q[i].dur) }
        }
    }

    fun setSound(s: KeySound) { sound.value = s; dirty.value = true; stop() }
    fun setSpeed(percent: Int) { speed.value = percent.coerceIn(25, 400); dirty.value = true; stop() }
    fun setTranspose(semitones: Int) { transpose.value = semitones.coerceIn(-24, 24); dirty.value = true; stop() }

    // ---- hearing it -----------------------------------------------------------------------------------------------

    /** The notes as they will sound: at the chosen speed and pitch, in the chosen sound. */
    private fun events(): List<NoteEvent> = MidiTools.toEvents(notes.value.map { it.toNote() }, speed.value / 100.0, if (sound.value == KeySound.DRUMS) 0 else transpose.value)

    fun play() {
        val list = events()
        if (list.isEmpty()) { message.value = "There are no notes to play."; return }
        playing.value = true
        viewModelScope.launch { SoundPreview.playEvents(list, sound.value, tailSec = 0.8, liveGain = MidiRender.LIVE_GAIN) }
    }

    fun stop() { SoundPreview.stop(); playing.value = false }

    fun audition(midi: Int) {
        viewModelScope.launch {
            SoundPreview.playEvents(listOf(NoteEvent(0.0, 0.4, midi + (if (sound.value == KeySound.DRUMS) 0 else transpose.value), 0.8f)), sound.value, tailSec = 0.5, liveGain = MidiRender.LIVE_GAIN)
        }
    }

    override fun onCleared() { SoundPreview.stop() }

    // ---- keeping it -------------------------------------------------------------------------------------------------

    /** The notes with the speed and pitch written into them. */
    private fun baked(): List<MidiNote> {
        var list = notes.value.map { it.toNote() }
        if (speed.value != 100) list = MidiTools.stretched(list, speed.value / 100.0)
        if (transpose.value != 0 && sound.value != KeySound.DRUMS) list = MidiTools.transposed(list, transpose.value)
        return list.sortedBy { it.start }
    }

    /** Plays the notes again into a new recording: in place of the take's audio, or as a take of its own. */
    fun save(asNew: Boolean) {
        val t = take.value ?: return
        val list = baked()
        if (list.isEmpty()) { message.value = "There are no notes to keep."; return }
        stop()
        viewModelScope.launch {
            busy.value = true
            val file = File(c.files.mixDir, "midi-$takeId.wav")
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { MidiRender.writeWav(list, sound.value, file) }
            if (!ok) { busy.value = false; message.value = "Couldn't make the sound."; return@launch }
            val json = MidiCodec.encode(list)
            if (asNew) {
                val saved = c.repo.addDerivedTake(t.ideaId, file, "${t.label} (edited)", "Notes edited from ${t.label}")
                if (saved != null) { c.repo.setTakeNotes(saved.takeId, json, sound.value.name); c.repo.setTakeMix(saved.takeId, 1f, 0f, true, 0) }
                message.value = if (saved != null) "Saved as a new take." else "Couldn't save that."
                if (saved != null) dirty.value = false // the copy keeps these changes
            } else {
                c.player.releaseIf(takeId) // what was loaded is the old sound
                val ok2 = c.repo.replaceTakeAudio(takeId, file, json, sound.value.name)
                message.value = if (ok2) "Saved." else "Couldn't save that."
                if (ok2) {
                    // the speed and pitch are in the notes now
                    notes.value = list.map { EditNote(nextId++, it.start, it.dur, it.midi, it.vel) }
                    speed.value = 100; transpose.value = 0; history.clear(); canUndo.value = false; dirty.value = false; selected.value = null
                    take.value = c.repo.takeNow(takeId)
                }
            }
            file.delete()
            busy.value = false
        }
    }
}
