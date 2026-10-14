package com.naryzach.pocketstudio.audio

import android.content.Context
import com.naryzach.pocketstudio.data.SavedRecording
import com.naryzach.pocketstudio.data.StudioRepository
import com.naryzach.pocketstudio.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

enum class RecPhase { IDLE, COUNT_IN, RECORDING, SAVING }

data class RecSession(
    val phase: RecPhase = RecPhase.IDLE,
    /** The idea the take is going into; null means "make a new idea when it's saved". */
    val ideaId: String? = null,
    val countInBeat: Int = 0,
    val countInTotal: Int = 0,
    val markCount: Int = 0,
    /** A click is playing under the recording (headphones in). */
    val clickOn: Boolean = false,
    val error: String? = null,
    /** Set when a recording was just saved; the screen shows it, then calls [RecordingController.consumeSaved]. */
    val saved: SavedRecording? = null,
)

/**
 * Owns a recording from the tap on Record to the saved take. It lives for the whole life of the app (not the screen), so a
 * recording carries on if the screen turns off, and the notification's Stop button can finish it with no screen at all.
 */
class RecordingController(
    private val context: Context,
    val capture: AudioCapture,
    private val metronome: Metronome,
    private val repo: StudioRepository,
    private val settings: SettingsRepository,
    private val files: AudioFiles,
    private val scope: CoroutineScope,
) {
    private val _session = MutableStateFlow(RecSession())
    val session: StateFlow<RecSession> = _session.asStateFlow()

    private var takeId = ""
    private val markersMs = ArrayList<Long>()
    @Volatile private var token = 0

    val isBusy get() = _session.value.phase != RecPhase.IDLE

    fun start(ideaId: String?) {
        if (isBusy) return
        if (!capture.hasPermission()) {
            _session.value = RecSession(error = "Microphone permission is needed to record.")
            return
        }
        val s = settings.current
        takeId = UUID.randomUUID().toString()
        markersMs.clear()
        val myToken = ++token
        val countIn = if (s.metronome) s.countInBeats else 0
        val click = s.metronome && s.clickWhileRecording && Headphones.connected(context)
        RecordingService.start(context)
        if (countIn > 0 || click) {
            _session.value = RecSession(
                phase = if (countIn > 0) RecPhase.COUNT_IN else RecPhase.RECORDING,
                ideaId = ideaId, countInTotal = countIn, clickOn = click,
            )
            metronome.start(
                bpm = s.bpm, countInBeats = countIn, keepClicking = click,
                onBeat = { beat, inCountIn -> if (inCountIn && myToken == token) _session.update { it.copy(countInBeat = beat + 1) } },
                onCountInDone = { if (myToken == token) beginCapture(ideaId, click) },
            )
        } else {
            beginCapture(ideaId, click)
        }
    }

    private fun beginCapture(ideaId: String?, click: Boolean) {
        val error = capture.start(files.file("$takeId.wav"), settings.current.sampleRate)
        if (error != null) {
            metronome.stop()
            RecordingService.stop(context)
            _session.value = RecSession(error = error)
            return
        }
        _session.value = RecSession(phase = RecPhase.RECORDING, ideaId = ideaId, clickOn = click)
    }

    /** Drops a marker at the current moment of the recording. */
    fun mark() {
        if (_session.value.phase != RecPhase.RECORDING) return
        markersMs.add(capture.elapsedMs.value)
        _session.update { it.copy(markCount = markersMs.size) }
    }

    /** Finishes the recording and saves it. Safe to call from anywhere (the screen, or the notification's Stop button). */
    fun stopAndSave() {
        val current = _session.value
        if (current.phase == RecPhase.IDLE || current.phase == RecPhase.SAVING) return
        if (current.phase == RecPhase.COUNT_IN) { discard(); return }
        _session.update { it.copy(phase = RecPhase.SAVING) }
        token++
        scope.launch {
            metronome.stop()
            val result = capture.stop()
            RecordingService.stop(context)
            val audio = result.getOrNull()
            if (audio == null) {
                _session.value = RecSession(error = result.exceptionOrNull()?.message ?: "Nothing was recorded.")
                return@launch
            }
            if (audio.durationMs < 400) {
                audio.file.delete()
                _session.value = RecSession(error = "That was too short to keep.")
                return@launch
            }
            val saved = repo.saveRecording(current.ideaId, takeId, audio, markersMs.toList())
            _session.value = RecSession(saved = saved)
        }
    }

    /** Throws the recording away. */
    fun discard() {
        if (_session.value.phase == RecPhase.IDLE) return
        token++
        scope.launch {
            metronome.stop()
            capture.cancel()
            RecordingService.stop(context)
            files.file("$takeId.wav").delete()
            _session.value = RecSession()
        }
    }

    fun consumeSaved() { _session.update { it.copy(saved = null) } }
    fun consumeError() { _session.update { it.copy(error = null) } }
}
