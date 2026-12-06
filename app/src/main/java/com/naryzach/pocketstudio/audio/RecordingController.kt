package com.naryzach.pocketstudio.audio

import android.content.Context
import com.naryzach.pocketstudio.data.MixManager
import com.naryzach.pocketstudio.data.SavedRecording
import com.naryzach.pocketstudio.data.StudioRepository
import com.naryzach.pocketstudio.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class RecPhase { IDLE, PREPARING, COUNT_IN, RECORDING, SAVING }

data class RecSession(
    val phase: RecPhase = RecPhase.IDLE,
    /** The idea the take is going into; null means "make a new idea when it's saved". */
    val ideaId: String? = null,
    val countInBeat: Int = 0,
    val countInTotal: Int = 0,
    val markCount: Int = 0,
    /** A click is playing under the recording (headphones in). */
    val clickOn: Boolean = false,
    /** How many layers are playing as a backing while this one is recorded. */
    val backingCount: Int = 0,
    val error: String? = null,
    /** The recording is paused: the clock stands still and nothing is kept until it is resumed. */
    val paused: Boolean = false,
    /** Set when a recording was just saved; the screen shows it, then calls [RecordingController.consumeSaved]. */
    val saved: SavedRecording? = null,
) {
    /**
     * A plain recording can be paused. One made over layers or a click cannot: those keep playing, so pausing only the microphone
     * would put the new take out of time with them.
     */
    val canPause get() = phase == RecPhase.RECORDING && backingCount == 0 && !clickOn
}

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
    private val mix: MixManager,
    private val backing: BackingPlayer,
) {
    private val _session = MutableStateFlow(RecSession())
    val session: StateFlow<RecSession> = _session.asStateFlow()

    private var takeId = ""
    private val markersMs = ArrayList<Long>()
    private var backingFile: File? = null
    private var pendingOffsetMs = 0
    @Volatile private var token = 0

    /** Optional hook to release any other microphone listener ([Tuner], [ChordEar]) before recording starts. */
    var onBeforeStart: (() -> Unit)? = null

    val isBusy get() = _session.value.phase != RecPhase.IDLE

    /**
     * @param backingTakeIds layers of [ideaId] to play while recording, so the new take is a layer over them. Empty records on its own.
     */
    fun start(ideaId: String?, backingTakeIds: List<String> = emptyList()) {
        if (isBusy) return
        onBeforeStart?.invoke()
        if (!capture.hasPermission()) {
            _session.value = RecSession(error = "Microphone permission is needed to record.")
            return
        }
        takeId = UUID.randomUUID().toString()
        markersMs.clear()
        backingFile = null
        pendingOffsetMs = 0
        val myToken = ++token
        RecordingService.start(context)
        if (ideaId != null && backingTakeIds.isNotEmpty()) {
            _session.value = RecSession(phase = RecPhase.PREPARING, ideaId = ideaId, backingCount = backingTakeIds.size)
            scope.launch {
                val rendered = mix.render(ideaId, backingTakeIds, withSettings = false, name = "backing")
                if (myToken != token) return@launch // cancelled while preparing
                if (rendered == null) {
                    RecordingService.stop(context)
                    _session.value = RecSession(error = "Couldn't prepare the backing track. Is one of those takes missing from the phone?")
                    return@launch
                }
                backingFile = rendered.file
                begin(ideaId, myToken, backingTakeIds.size)
            }
        } else {
            begin(ideaId, myToken, 0)
        }
    }

    private fun begin(ideaId: String?, myToken: Int, backingCount: Int) {
        val s = settings.current
        val countIn = if (s.metronome) s.countInBeats else 0
        val click = s.metronome && s.clickWhileRecording && Headphones.connected(context)
        if (countIn > 0 || click) {
            _session.value = RecSession(
                phase = if (countIn > 0) RecPhase.COUNT_IN else RecPhase.RECORDING,
                ideaId = ideaId, countInTotal = countIn, clickOn = click, backingCount = backingCount,
            )
            metronome.start(
                bpm = s.bpm, countInBeats = countIn, keepClicking = click, lightDelayMs = s.clickSyncMs,
                onBeat = { beat, inCountIn -> if (inCountIn && myToken == token) _session.update { it.copy(countInBeat = beat + 1) } },
                onCountInDone = { if (myToken == token) beginCapture(ideaId, click, backingCount) },
            )
        } else {
            beginCapture(ideaId, click, backingCount)
        }
    }

    private fun beginCapture(ideaId: String?, click: Boolean, backingCount: Int) {
        val error = capture.start(files.file("$takeId.wav"), settings.current.sampleRate)
        if (error != null) {
            metronome.stop()
            backing.stop()
            RecordingService.stop(context)
            _session.value = RecSession(error = error)
            return
        }
        var notice: String? = null
        backingFile?.let { file ->
            val startedAt = backing.start(file)
            if (startedAt > 0) {
                // the backing starts a few ms after the microphone, and the sound takes the measured round trip to get back in:
                // shifting the new layer earlier by both makes it line up with what the player heard
                val delayMs = ((startedAt - capture.startedAtNanos) / 1_000_000).toInt().coerceIn(0, 500)
                pendingOffsetMs = -(settings.current.latencyMs + delayMs)
            } else {
                backingFile = null
                notice = "The backing track couldn't play, so this is a plain take."
            }
        }
        _session.value = RecSession(phase = RecPhase.RECORDING, ideaId = ideaId, clickOn = click, backingCount = if (backingFile != null) backingCount else 0, error = notice)
    }

    /** Holds a plain recording (see [RecSession.canPause]) until [resume]. Safe to call from the notification's button. */
    fun pause() {
        val s = _session.value
        if (!s.canPause || s.paused) return
        capture.pause()
        _session.update { it.copy(paused = true) }
    }

    fun resume() {
        if (!_session.value.paused) return
        capture.resume()
        _session.update { it.copy(paused = false) }
    }

    /** Drops a marker at the current moment of the recording. */
    fun mark() {
        if (_session.value.phase != RecPhase.RECORDING || _session.value.paused) return
        markersMs.add(capture.elapsedMs.value)
        _session.update { it.copy(markCount = markersMs.size) }
    }

    /** Finishes the recording and saves it. Safe to call from anywhere (the screen, or the notification's Stop button). */
    fun stopAndSave() {
        val current = _session.value
        if (current.phase == RecPhase.IDLE || current.phase == RecPhase.SAVING) return
        if (current.phase == RecPhase.COUNT_IN || current.phase == RecPhase.PREPARING) { discard(); return }
        _session.update { it.copy(phase = RecPhase.SAVING) }
        token++
        scope.launch {
            metronome.stop()
            backing.stop()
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
            val asLayer = backingFile != null
            val saved = repo.saveRecording(current.ideaId, takeId, audio, markersMs.toList(), inMix = asLayer, offsetMs = if (asLayer) pendingOffsetMs else 0)
            _session.value = RecSession(saved = saved)
        }
    }

    /** Throws the recording away. */
    fun discard() {
        if (_session.value.phase == RecPhase.IDLE) return
        token++
        scope.launch {
            metronome.stop()
            backing.stop()
            capture.cancel()
            RecordingService.stop(context)
            files.file("$takeId.wav").delete()
            capture.resetReadout()
            _session.value = RecSession()
        }
    }

    fun consumeSaved() { capture.resetReadout(); _session.update { it.copy(saved = null) } }
    fun consumeError() { capture.resetReadout(); _session.update { it.copy(error = null) } }
}
