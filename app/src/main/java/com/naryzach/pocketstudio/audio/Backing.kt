package com.naryzach.pocketstudio.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import androidx.core.content.ContextCompat
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Plays a rendered backing mix through the speaker or headphones while a new layer is recorded. Straight from the WAV to an AudioTrack
 * so the start is as quick and as predictable as the recorder's.
 */
class BackingPlayer {
    @Volatile private var running = false
    private var thread: Thread? = null
    private var track: AudioTrack? = null

    /** Starts [file] now. Returns [System.nanoTime] at the moment playback was started, or -1 when it couldn't play. */
    fun start(file: File): Long {
        stop()
        val info = Wav.info(file) ?: return -1
        val mask = if (info.channels >= 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val minBuffer = AudioTrack.getMinBufferSize(info.sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(info.sampleRate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(mask).build())
                .setBufferSizeInBytes(maxOf(minBuffer * 2, 16384))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            return -1
        }
        track = t
        running = true
        val frameBytes = info.channels * 2
        val bytes = ByteArray(2048 * frameBytes)
        val raf = RandomAccessFile(file, "r").apply { seek(info.dataOffset) }
        // the first block is in the buffer before play() so there is sound to start with
        var remaining = info.dataBytes
        fun fill(): Int {
            val n = minOf(bytes.size.toLong(), remaining).toInt()
            if (n <= 0) return 0
            raf.readFully(bytes, 0, n)
            remaining -= n
            return n
        }
        val first = fill()
        val startedAt = System.nanoTime()
        t.play()
        if (first > 0) writeAll(t, bytes, first)
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                while (running) {
                    val n = fill()
                    if (n <= 0) break
                    if (!writeAll(t, bytes, n)) break
                }
            } finally {
                runCatching { raf.close() }
            }
        }, "pocketstudio-backing").also { it.start() }
        return startedAt
    }

    private fun writeAll(t: AudioTrack, bytes: ByteArray, count: Int): Boolean {
        var off = 0
        while (off < count && running) {
            val n = t.write(bytes, off, count - off)
            if (n <= 0) return false
            off += n
        }
        return true
    }

    fun stop() {
        running = false
        runCatching { thread?.join(1500) }
        thread = null
        track?.let { runCatching { it.pause(); it.flush() }; runCatching { it.release() } }
        track = null
    }
}

object Latency {
    /**
     * The first sample at or after [from] that rises clearly above the background noise heard before it: where the click arrives.
     * Returns -1 when nothing stands out.
     */
    fun onset(samples: ShortArray, from: Int): Int {
        if (from <= 0 || from >= samples.size) return -1
        var noise = 0
        for (i in 0 until from) noise = max(noise, abs(samples[i].toInt()))
        val threshold = max(noise * 4, 1200)
        for (i in from until samples.size) if (abs(samples[i].toInt()) > threshold) return i
        return -1
    }

    fun median(values: List<Int>): Int = values.sorted()[values.size / 2]
}

/**
 * Measures how long sound takes to go out of the speaker and back in through the microphone. A recording made to a backing track lags
 * the backing by about this much, so the mix shifts it earlier by the same amount. Needs a quiet room and the volume turned up.
 */
class LatencyTest(private val context: Context) {
    private val rate = 48000

    fun hasPermission() = ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Blocks for a few seconds: call it off the main thread. Returns the milliseconds, or an explanation of what went wrong. */
    @SuppressLint("MissingPermission")
    fun measure(): Result<Int> {
        if (!hasPermission()) return Result.failure(IllegalStateException("Microphone permission is needed."))
        val results = ArrayList<Int>()
        repeat(3) {
            runOnce()?.let { ms -> results.add(ms) }
        }
        if (results.size < 2) return Result.failure(IllegalStateException("Couldn't hear the click. Turn the volume up, take off any headphones, and try again in a quiet room."))
        return Result.success(Latency.median(results))
    }

    @SuppressLint("MissingPermission")
    private fun runOnce(): Int? {
        val minRec = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(minRec * 2, rate / 2))
        } catch (e: Exception) { return null }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }

        val click = ShortArray(4800)
        for (i in 0 until 480) click[i] = (sin(2 * PI * 2000 * i / rate) * 0.95 * Short.MAX_VALUE).toInt().toShort()
        val bytes = ByteBuffer.allocate(click.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { b -> click.forEach { b.putShort(it) } }.array()
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), bytes.size))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()

        val recorded = ShortArray(rate * 2)
        val chunk = ShortArray(480)
        var frames = 0
        var playedAt = -1
        try {
            rec.startRecording()
            while (frames < rate * 3 / 2) {
                val n = rec.read(chunk, 0, minOf(chunk.size, recorded.size - frames))
                if (n <= 0) return null
                System.arraycopy(chunk, 0, recorded, frames, n)
                frames += n
                if (playedAt < 0 && frames >= rate * 2 / 5) {
                    playedAt = frames
                    track.play()
                    track.write(bytes, 0, bytes.size)
                }
            }
        } finally {
            runCatching { rec.stop() }; rec.release()
            runCatching { track.pause(); track.flush() }; runCatching { track.release() }
        }
        val onset = Latency.onset(recorded.copyOf(frames), playedAt)
        if (onset < 0) return null
        val ms = (onset - playedAt) * 1000 / rate
        return ms.takeIf { it in 0..1000 }
    }
}
