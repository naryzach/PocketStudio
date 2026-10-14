package com.naryzach.pocketstudio.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlayerState(
    val takeId: String? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** 0.5..1.5; the pitch stays put, only the tempo changes: for learning a part slowly. */
    val speed: Float = 1f,
    val loopStartMs: Long? = null,
    val loopEndMs: Long? = null,
    val loopOn: Boolean = false,
    val error: String? = null,
)

/** Plays one take at a time, with slow-down and an A-B loop. Main-thread only. */
class TakePlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var player: MediaPlayer? = null
    private var ticker: Job? = null

    /** Starts [takeId] from the top, or toggles pause when it is already the loaded take. */
    fun toggle(takeId: String, file: File, durationHintMs: Long) {
        val current = _state.value
        if (current.takeId == takeId && player != null) {
            if (current.playing) pause() else resume()
            return
        }
        load(takeId, file, durationHintMs)
        resume()
    }

    private fun load(takeId: String, file: File, durationHintMs: Long) {
        release()
        val speed = _state.value.speed
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            mp.setDataSource(file.absolutePath)
            mp.prepare()
        } catch (e: Exception) {
            runCatching { mp.release() }
            _state.value = PlayerState(speed = speed, error = "Couldn't play that file: ${e.message ?: e.javaClass.simpleName}")
            return
        }
        mp.setOnCompletionListener {
            _state.value = _state.value.copy(playing = false, positionMs = 0)
            ticker?.cancel()
            runCatching { it.seekTo(0) }
        }
        mp.setOnErrorListener { _, _, _ ->
            _state.value = _state.value.copy(playing = false, error = "Playback stopped unexpectedly.")
            true
        }
        player = mp
        _state.value = PlayerState(takeId = takeId, durationMs = mp.duration.toLong().takeIf { it > 0 } ?: durationHintMs, speed = speed)
    }

    private fun resume() {
        val mp = player ?: return
        val s = _state.value
        runCatching {
            if (Build.VERSION.SDK_INT >= 23) mp.playbackParams = mp.playbackParams.setSpeed(s.speed).setPitch(1f)
            mp.start()
        }.onFailure { _state.value = s.copy(error = "Couldn't start playback.") ; return }
        _state.value = s.copy(playing = true, error = null)
        startTicker()
    }

    fun pause() {
        val mp = player ?: return
        runCatching { if (mp.isPlaying) mp.pause() }
        ticker?.cancel()
        _state.value = _state.value.copy(playing = false, positionMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.positionMs))
    }

    fun seekTo(ms: Long) {
        val mp = player ?: return
        val clamped = ms.coerceIn(0, _state.value.durationMs)
        runCatching { mp.seekTo(clamped, MediaPlayer.SEEK_CLOSEST) }
        _state.value = _state.value.copy(positionMs = clamped)
    }

    fun setSpeed(speed: Float) {
        val s = speed.coerceIn(0.25f, 2f)
        _state.value = _state.value.copy(speed = s)
        val mp = player ?: return
        if (_state.value.playing && Build.VERSION.SDK_INT >= 23) runCatching { mp.playbackParams = mp.playbackParams.setSpeed(s).setPitch(1f) }
    }

    /** Marks the loop start at the current position, then the end on the second call; a third call clears it. */
    fun markLoopPoint() {
        val s = _state.value
        val pos = s.positionMs
        _state.value = when {
            s.loopStartMs == null || s.loopEndMs != null -> s.copy(loopStartMs = pos, loopEndMs = null, loopOn = false)
            pos > s.loopStartMs + 300 -> s.copy(loopEndMs = pos, loopOn = true)
            else -> s.copy(loopStartMs = pos)
        }
    }

    fun setLoop(startMs: Long?, endMs: Long?) {
        _state.value = _state.value.copy(loopStartMs = startMs, loopEndMs = endMs, loopOn = startMs != null && endMs != null)
    }

    fun clearLoop() { _state.value = _state.value.copy(loopStartMs = null, loopEndMs = null, loopOn = false) }

    fun toggleLoop() {
        val s = _state.value
        if (s.loopStartMs != null && s.loopEndMs != null) _state.value = s.copy(loopOn = !s.loopOn)
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val mp = player ?: break
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                val s = _state.value
                if (s.loopOn && s.loopStartMs != null && s.loopEndMs != null && pos >= s.loopEndMs) {
                    runCatching { mp.seekTo(s.loopStartMs, MediaPlayer.SEEK_CLOSEST) }
                    _state.value = s.copy(positionMs = s.loopStartMs)
                } else {
                    _state.value = s.copy(positionMs = pos)
                }
                delay(33)
            }
        }
    }

    /** Stops and unloads whatever is playing. */
    fun release() {
        ticker?.cancel()
        player?.let { runCatching { it.stop() }; runCatching { it.release() } }
        player = null
        _state.value = PlayerState(speed = _state.value.speed)
    }

    /** If [takeId] is the loaded take (it is about to be deleted or replaced), let go of it. */
    fun releaseIf(takeId: String) {
        if (_state.value.takeId == takeId) release()
    }
}
