package com.naryzach.pocketstudio.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process

/** True when sound is going to headphones (wired, Bluetooth or USB), so a click won't leak into the microphone. */
object Headphones {
    fun connected(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            when (it.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY,
                AudioDeviceInfo.TYPE_HEARING_AID -> true
                else -> false
            }
        }
    }
}

/**
 * A click track. Plays [countInBeats] beats, calls [onCountInDone] the moment the last one has actually been heard,
 * then either carries on clicking (so you can play to it) or stops.
 */
class Metronome {
    @Volatile private var running = false
    private var thread: Thread? = null

    val isRunning get() = running

    /**
     * @param onBeat called once per beat as it is queued: (beat number from 0, true while still counting in).
     * @param keepClicking keep the click going after the count-in, until [stop].
     */
    fun start(
        bpm: Int,
        countInBeats: Int,
        keepClicking: Boolean,
        beatsPerBar: Int = 4,
        onBeat: (Int, Boolean) -> Unit = { _, _ -> },
        onCountInDone: () -> Unit,
    ) {
        stop()
        running = true
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            run(bpm.coerceIn(30, 300), countInBeats, keepClicking, beatsPerBar, onBeat, onCountInDone)
        }, "pocketstudio-metronome").also { it.start() }
    }

    fun stop() {
        running = false
        runCatching { thread?.join(1500) }
        thread = null
    }

    private fun run(bpm: Int, countIn: Int, keep: Boolean, beatsPerBar: Int, onBeat: (Int, Boolean) -> Unit, done: () -> Unit) {
        if (countIn <= 0) {
            done()
            if (!keep) { running = false; return }
        }
        val rate = 44100
        val beatFrames = (rate * 60.0 / bpm).toInt()
        val accent = beat(rate, beatFrames, 1760.0)
        val normal = beat(rate, beatFrames, 1175.0)
        val minBuffer = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(minBuffer, beatFrames * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            // no speaker access: carry on without a click rather than blocking the recording
            if (countIn > 0) done()
            running = false
            return
        }
        try {
            track.play()
            var beat = 0
            var written = 0L
            var doneFired = countIn <= 0
            while (running) {
                val inCountIn = beat < countIn
                onBeat(beat, inCountIn)
                val data = if (beat % beatsPerBar == 0) accent else normal
                var off = 0
                while (off < data.size && running) {
                    val n = track.write(data, off, data.size - off)
                    if (n <= 0) break
                    off += n
                }
                written += data.size
                beat++
                if (!doneFired && beat >= countIn) {
                    // wait until the last count-in beat has actually left the speaker, then start recording
                    while (running && track.playbackHeadPosition < written - beatFrames / 8) Thread.sleep(4)
                    doneFired = true
                    if (running) done()
                    if (!keep) break
                }
            }
        } finally {
            running = false
            runCatching { track.pause(); track.flush() }
            runCatching { track.release() }
        }
    }

    /** One beat: a short decaying sine "tick" followed by silence, [frames] long in total. */
    private fun beat(rate: Int, frames: Int, hz: Double): ShortArray {
        val out = ShortArray(frames)
        val tick = minOf(frames, rate / 25) // 40 ms
        for (i in 0 until tick) {
            val env = Math.exp(-i / (rate * 0.008))
            out[i] = (Math.sin(2 * Math.PI * hz * i / rate) * env * 0.8 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
