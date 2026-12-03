package com.naryzach.pocketstudio.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.naryzach.pocketstudio.music.NoteEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Plays a few notes in a [KeySound], to pick a sound in Settings by ear or to hear a chord, a progression or a scale. One sound at a time. */
object SoundPreview {
    private var current: AudioTrack? = null
    private var frames = 0
    private var looping = false

    /** A short run up the C chord, then the chord held. */
    fun phrase(): List<NoteEvent> = listOf(
        NoteEvent(0.0, 0.3, 60, 0.75f), NoteEvent(0.16, 0.3, 64, 0.75f), NoteEvent(0.32, 0.3, 67, 0.75f),
        NoteEvent(0.6, 1.1, 48, 0.8f), NoteEvent(0.6, 1.1, 64, 0.8f), NoteEvent(0.6, 1.1, 67, 0.8f), NoteEvent(0.6, 1.1, 72, 0.8f),
    )

    suspend fun play(sound: KeySound) = playEvents(phrase(), sound, tailSec = 0.7)

    /** Renders [events] in [sound] and plays them; with [loop] they go round and round, exactly [loopSec] seconds long (no tail). */
    suspend fun playEvents(events: List<NoteEvent>, sound: KeySound, tailSec: Double = 0.8, loop: Boolean = false, loopSec: Double? = null, liveGain: Float? = null) = withContext(Dispatchers.Default) {
        val pcm = Synth.render(events, Synth.RATE, tailSec = if (loop) 0.0 else tailSec, liftTo = if (liveGain == null) 0.5f else null, sound = sound, lengthSec = if (loop) loopSec else null, liveGain = liveGain)
        start(pcm, loop)
    }

    /** Plays finished sound (mono, at the app's rate), going round and round when [loop]. */
    suspend fun playPcm(pcm: ShortArray, loop: Boolean = false) = withContext(Dispatchers.Default) { start(pcm, loop) }

    private fun start(pcm: ShortArray, loop: Boolean) = synchronized(this) {
        stopLocked()
        if (pcm.isEmpty()) return@synchronized
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(Synth.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return@synchronized
        track.write(pcm, 0, pcm.size)
        if (loop) track.setLoopPoints(0, pcm.size, -1)
        current = track
        frames = pcm.size
        looping = loop
        track.play()
    }

    /** Seconds into what is playing (starting again each time round when it loops), or null when nothing is playing. */
    fun positionSec(): Double? = synchronized(this) {
        val track = current ?: return null
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) return null
        val head = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        if (!looping && head >= frames) return null
        (if (looping) head % frames else head).toDouble() / Synth.RATE
    }

    fun stop() = synchronized(this) { stopLocked() }

    private fun stopLocked() {
        current?.let { runCatching { it.stop() }; runCatching { it.release() } }
        current = null
    }
}
