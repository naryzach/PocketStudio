package com.naryzach.pocketstudio.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.naryzach.pocketstudio.music.NoteEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Plays a few seconds of a [KeySound], so one can be picked in Settings by ear. Only one preview sounds at a time. */
object SoundPreview {
    private var current: AudioTrack? = null

    /** A short run up the C chord, then the chord held. */
    fun phrase(): List<NoteEvent> = listOf(
        NoteEvent(0.0, 0.3, 60, 0.75f), NoteEvent(0.16, 0.3, 64, 0.75f), NoteEvent(0.32, 0.3, 67, 0.75f),
        NoteEvent(0.6, 1.1, 48, 0.8f), NoteEvent(0.6, 1.1, 64, 0.8f), NoteEvent(0.6, 1.1, 67, 0.8f), NoteEvent(0.6, 1.1, 72, 0.8f),
    )

    suspend fun play(sound: KeySound) = withContext(Dispatchers.Default) {
        val pcm = Synth.render(phrase(), Synth.RATE, tailSec = 0.7, liftTo = 0.5f, sound = sound)
        synchronized(this@SoundPreview) {
            stopLocked()
            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(Synth.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            }.getOrNull() ?: return@synchronized
            track.write(pcm, 0, pcm.size)
            current = track
            track.play()
        }
    }

    fun stop() = synchronized(this) { stopLocked() }

    private fun stopLocked() {
        current?.let { runCatching { it.stop() }; runCatching { it.release() } }
        current = null
    }
}
