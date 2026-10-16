package com.naryzach.pocketstudio.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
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
    /** What is playing, in words, for the notification: a take's name, "My idea (mix)". */
    val title: String = "",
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
    private companion object { const val SWAP_LEAD_MS = 35L }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var player: MediaPlayer? = null
    private var ticker: Job? = null
    private var loadedFile: File? = null

    /** How much faster than the take the loaded file already runs (notes played again at a speed): the player only supplies the rest. */
    private var baked = 1f

    fun bakedSpeed(takeId: String): Float = if (_state.value.takeId == takeId && player != null) baked else 1f

    /** The file [takeId] is playing from, or null when something else (or nothing) is loaded. A render must not overwrite it. */
    fun fileOf(takeId: String): File? = if (_state.value.takeId == takeId && player != null) loadedFile else null

    /** Starts [takeId] from the top, or toggles pause when it is already the loaded take. */
    fun toggle(takeId: String, file: File, durationHintMs: Long, bakedSpeed: Float = 1f, title: String? = null) {
        val current = _state.value
        if (current.takeId == takeId && player != null) {
            if (current.playing) pause() else resume()
            return
        }
        load(takeId, file, durationHintMs)
        baked = bakedSpeed
        if (title != null) _state.value = _state.value.copy(title = title)
        resume()
    }

    /** Pauses what is playing, or plays what is paused: the notification's button. Does nothing when nothing is loaded. */
    fun playPause() {
        if (player == null) return
        if (_state.value.playing) pause() else resume()
    }

    private fun load(takeId: String, file: File, durationHintMs: Long) {
        release()
        baked = 1f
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
        attach(mp)
        player = mp
        loadedFile = file
        _state.value = PlayerState(takeId = takeId, durationMs = mp.duration.toLong().takeIf { it > 0 } ?: durationHintMs, speed = speed)
    }

    private fun attach(mp: MediaPlayer) {
        mp.setOnCompletionListener {
            _state.value = _state.value.copy(playing = false, positionMs = 0)
            ticker?.cancel()
            runCatching { it.seekTo(0) }
        }
        mp.setOnErrorListener { _, _, _ ->
            _state.value = _state.value.copy(playing = false, error = "Playback stopped unexpectedly.")
            true
        }
    }

    /**
     * Replaces what [takeId] plays from with [file] (a fresh render of the same thing) without stopping: the new file starts at the
     * moment the old one has reached, at the same speed and loop, and the old one is let go once the new one is sounding. If the new
     * file can't be opened the old one carries on untouched.
     */
    fun swapSource(takeId: String, file: File, durationHintMs: Long, bakedSpeed: Float = baked) {
        val old = player ?: return
        val s = _state.value
        if (s.takeId != takeId) return
        // a file made at another speed runs through the music at another rate: the place in it, and any loop, move with it
        val ratio = baked / bakedSpeed
        val position = (runCatching { old.currentPosition.toLong() }.getOrDefault(s.positionMs) * ratio).toLong()
        val fresh = MediaPlayer()
        try {
            fresh.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            fresh.setDataSource(file.absolutePath)
            fresh.prepare()
        } catch (e: Exception) {
            runCatching { fresh.release() }
            return
        }
        val duration = fresh.duration.toLong().takeIf { it > 0 } ?: durationHintMs
        // the seek takes a few tens of milliseconds, during which the old file moves on: start a touch later to land in the same place
        val target = (position + if (s.playing) SWAP_LEAD_MS else 0).coerceIn(0, (duration - 1).coerceAtLeast(0))
        attach(fresh)
        player = fresh
        loadedFile = file
        baked = bakedSpeed
        _state.value = s.copy(
            durationMs = duration, positionMs = target,
            loopStartMs = s.loopStartMs?.let { (it * ratio).toLong() }, loopEndMs = s.loopEndMs?.let { (it * ratio).toLong() },
        )
        fresh.setOnSeekCompleteListener { mp ->
            mp.setOnSeekCompleteListener(null)
            if (player !== mp) return@setOnSeekCompleteListener // something else was loaded meanwhile
            if (s.playing) {
                runCatching { mp.playbackParams = mp.playbackParams.setSpeed(_state.value.speed / baked).setPitch(1f) }
                runCatching { mp.start() }
            }
            runCatching { old.stop() }
            runCatching { old.release() }
        }
        runCatching { fresh.seekTo(target, MediaPlayer.SEEK_CLOSEST) }.onFailure {
            // no seek possible: start from the top rather than leave two players running
            runCatching { old.stop() }
            runCatching { old.release() }
            if (s.playing) runCatching { fresh.start() }
        }
    }

    private fun resume() {
        val mp = player ?: return
        val s = _state.value
        runCatching {
            mp.playbackParams = mp.playbackParams.setSpeed(s.speed / baked).setPitch(1f)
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
        if (_state.value.playing) runCatching { mp.playbackParams = mp.playbackParams.setSpeed(s / baked).setPitch(1f) }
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
        loadedFile = null
        _state.value = PlayerState(speed = _state.value.speed)
    }

    /** If [takeId] is the loaded take (it is about to be deleted or replaced), let go of it. */
    fun releaseIf(takeId: String) {
        if (_state.value.takeId == takeId) release()
    }
}
