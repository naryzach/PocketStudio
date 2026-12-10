package com.naryzach.pocketstudio.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The metronome in the Studio tab, for practicing without recording. It has its own click so it never touches a recording's. */
class PracticeClick {
    private val metronome = Metronome()
    private val _beat = MutableStateFlow(-1)
    private val _running = MutableStateFlow(false)

    /** The beat being played, counted from 0 (0 is the accented first beat of the bar), or -1 when stopped. */
    val beat: StateFlow<Int> = _beat.asStateFlow()
    val running: StateFlow<Boolean> = _running.asStateFlow()

    fun start(bpm: Int, beatsPerBar: Int, lightDelayMs: Int = 0) {
        val perBar = beatsPerBar.coerceIn(1, 12)
        _running.value = true
        metronome.start(bpm, 0, keepClicking = true, beatsPerBar = perBar, onBeat = { n, _ -> _beat.value = n % perBar }, lightDelayMs = lightDelayMs) { }
    }

    fun stop() {
        metronome.stop()
        _running.value = false
        _beat.value = -1
    }
}
