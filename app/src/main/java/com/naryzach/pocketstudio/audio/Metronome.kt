package com.naryzach.pocketstudio.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import kotlin.math.abs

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
 * When each beat is heard. The first beat is heard at [startNs] (a moment on the System.nanoTime clock, worked out by the click loop),
 * and after that the beats follow at the tempo, so a beat can never be announced a whole beat early or late the way following the
 * speaker's own position could when a device reports it badly. [delayNs] moves every light later (or earlier, if negative).
 */
internal class BeatClock(bpm: Int, private val delayNs: Long = 0) {
    val beatNs: Long = 60_000_000_000L / bpm.coerceIn(30, 300)
    private var next = 0

    /** The time the beat with this index is shown. */
    fun timeOf(index: Int, startNs: Long): Long = startNs + index * beatNs + delayNs

    /** The beats whose time has come at [nowNs], oldest first; each is handed out once. */
    fun due(nowNs: Long, startNs: Long): List<Int> {
        val out = ArrayList<Int>(2)
        while (timeOf(next, startNs) <= nowNs) out.add(next++)
        return out
    }
}

/**
 * A click track. Plays [countInBeats] beats, calls [onCountInDone] the moment the last one has actually been heard,
 * then either carries on clicking (so you can play to it) or stops.
 */
class Metronome {
    private companion object {
        /** A typical delay between a beat being handed to the speaker and it being heard. */
        const val DEFAULT_OUTPUT_DELAY_NS = 60_000_000L
        const val EARLY_REACH_NS = 250_000_000L
        const val LATER_REACH_NS = 60_000_000L
    }

    @Volatile private var running = false
    private var thread: Thread? = null

    val isRunning get() = running

    /**
     * @param onBeat called once per beat at the moment it is heard: (beat number from 0, true while still counting in).
     * @param keepClicking keep the click going after the count-in, until [stop].
     * @param lightDelayMs how much later than the sound the lights are shown (wireless headphones need a positive number).
     */
    fun start(
        bpm: Int,
        countInBeats: Int,
        keepClicking: Boolean,
        beatsPerBar: Int = 4,
        onBeat: (Int, Boolean) -> Unit = { _, _ -> },
        lightDelayMs: Int = 0,
        onCountInDone: () -> Unit,
    ) {
        stop()
        running = true
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            run(bpm.coerceIn(30, 300), countInBeats, keepClicking, beatsPerBar, onBeat, lightDelayMs, onCountInDone)
        }, "pocketstudio-metronome").also { it.start() }
    }

    fun stop() {
        running = false
        runCatching { thread?.join(1500) }
        thread = null
    }

    private fun run(bpm: Int, countIn: Int, keep: Boolean, beatsPerBar: Int, onBeat: (Int, Boolean) -> Unit, lightDelayMs: Int, done: () -> Unit) {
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
        val firstWritten = java.util.concurrent.atomic.AtomicLong(0)
        var announcer: Thread? = null
        try {
            track.play()
            announcer = Thread(
                { announce(track, rate, BeatClock(bpm, lightDelayMs * 1_000_000L), countIn, firstWritten, onBeat) }, "pocketstudio-metronome-ui",
            ).also { it.start() }
            var beat = 0
            var written = 0L
            var doneFired = countIn <= 0
            while (running) {
                val data = if (beat % beatsPerBar == 0) accent else normal
                var off = 0
                while (off < data.size && running) {
                    val n = track.write(data, off, data.size - off)
                    if (n <= 0) break
                    off += n
                }
                if (beat == 0) firstWritten.set(System.nanoTime()) // the first beat is now on its way to the speaker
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
            runCatching { announcer?.join(500) }
            runCatching { track.pause(); track.flush() }
            runCatching { track.release() }
        }
    }

    /**
     * Calls [onBeat] for each beat at the moment it is heard. When the first beat is heard is guessed from when it was handed to the
     * speaker plus a typical output delay, then pulled towards what the speaker's timestamp says, but only while that is believable:
     * a timestamp that disagrees with the guess by more than a fraction of a beat is ignored instead of being trusted.
     */
    private fun announce(
        track: AudioTrack, rate: Int, clock: BeatClock, countIn: Int, firstWritten: java.util.concurrent.atomic.AtomicLong,
        onBeat: (Int, Boolean) -> Unit,
    ) {
        val stamp = AudioTimestamp()
        var start = 0L
        var updates = 0
        while (running) {
            val written = firstWritten.get()
            if (written == 0L) { try { Thread.sleep(2) } catch (e: InterruptedException) { return }; continue }
            if (start == 0L) start = written + DEFAULT_OUTPUT_DELAY_NS
            if (track.getTimestamp(stamp) && stamp.framePosition > 0) {
                // when the very first frame was (or will be) heard, according to the speaker
                val heardAt = stamp.nanoTime - stamp.framePosition * 1_000_000_000L / rate
                val reach = if (updates < 4) EARLY_REACH_NS else LATER_REACH_NS
                if (abs(heardAt - start) <= reach) {
                    start += if (updates == 0) heardAt - start else (heardAt - start) / 12
                    updates++
                }
            }
            for (i in clock.due(System.nanoTime(), start)) onBeat(i, i < countIn)
            try { Thread.sleep(3) } catch (e: InterruptedException) { return }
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
