package com.naryzach.pocketstudio.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** What a finished recording looks like. */
class CapturedAudio(
    val file: File,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val peaks: ByteArray,
    val clipped: Boolean,
)

/**
 * Records the microphone (or a USB audio interface) to a 16-bit PCM WAV file. Lossless on purpose: ideas can always be
 * squeezed to M4A later, but a compressed recording can never be restored. Mono at 48 kHz is about 5.5 MB a minute.
 */
class AudioCapture(private val context: Context) {
    private val _level = MutableStateFlow(0f)
    private val _elapsedMs = MutableStateFlow(0L)
    private val _clipped = MutableStateFlow(false)
    private val _recent = MutableStateFlow(FloatArray(0))

    /** Loudness of the latest slice of sound, 0..1. */
    val level: StateFlow<Float> = _level.asStateFlow()
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    /** Sticky: true once the input has hit full scale during this recording. */
    val clipped: StateFlow<Boolean> = _clipped.asStateFlow()

    /** The last couple of seconds of slice peaks (0..1), for the live waveform. */
    val recent: StateFlow<FloatArray> = _recent.asStateFlow()

    @Volatile private var running = false
    private var thread: Thread? = null
    private var record: AudioRecord? = null
    private var writer: WavWriter? = null
    private var target: File? = null
    private var sampleRate = 48000

    /** One loudness value per 50 ms of the current recording; shrunk to the stored waveform when it stops. */
    private var sliceStore = IntList(4096)
    @Volatile private var clippedFlag = false

    /** While paused the microphone is still read (so nothing piles up) but nothing is kept, and the clock stands still. */
    @Volatile private var paused = false
    @Volatile private var failure: String? = null

    val isRecording get() = running

    /** [System.nanoTime] just after the microphone was started: what a backing track's start is measured against. */
    @Volatile var startedAtNanos = 0L
        private set

    fun hasPermission() = ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Starts recording into [file]. Returns an error message, or null when recording began. */
    @SuppressLint("MissingPermission")
    fun start(file: File, requestedSampleRate: Int): String? {
        if (running) return "Already recording."
        if (!hasPermission()) return "Microphone permission is needed to record."
        val rate = requestedSampleRate
        val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) return "This device can't record at ${rate / 1000.0} kHz."
        val bufferBytes = maxOf(minBuffer * 4, rate / 5 * 2)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // UNPROCESSED skips noise suppression and automatic gain, which mangle singing and instruments, when the phone offers it.
        val unprocessed = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val source = if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.MIC
        val rec = try {
            AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferBytes)
        } catch (e: Exception) {
            return "Couldn't open the microphone: ${e.message ?: e.javaClass.simpleName}"
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return "Couldn't open the microphone. Is another app using it?"
        }
        val wav = try {
            WavWriter(file, rate, 1)
        } catch (e: Exception) {
            rec.release()
            return "Couldn't create the recording file: ${e.message ?: e.javaClass.simpleName}"
        }

        record = rec; writer = wav; target = file; sampleRate = rate
        paused = false
        sliceStore = IntList(4096)
        resetState()
        running = true
        rec.startRecording()
        startedAtNanos = System.nanoTime()
        thread = Thread({ pump(rec, wav, rate) }, "pocketstudio-capture").also { it.start() }
        return null
    }

    private fun resetState() {
        clippedFlag = false
        failure = null
        _level.value = 0f
        _elapsedMs.value = 0L
        _clipped.value = false
        _recent.value = FloatArray(0)
    }

    private fun pump(rec: AudioRecord, wav: WavWriter, rate: Int) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val buffer = ShortArray(rate / 20) // 50 ms
        val recentWindow = FloatArray(80) // 4 s of 50 ms slices
        var recentCount = 0
        var frames = 0L
        var sinceFlush = 0L
        var sliceMax = 0
        var sliceFill = 0
        while (running) {
            val n = rec.read(buffer, 0, buffer.size)
            if (n < 0) { failure = "The microphone stopped delivering sound (error $n)."; break }
            if (n == 0) continue
            if (paused) { _level.value = 0f; continue }
            var chunkMax = 0
            var hot = 0
            for (i in 0 until n) {
                val a = Math.abs(buffer[i].toInt())
                if (a > chunkMax) chunkMax = a
                if (a >= CLIP_LEVEL) hot++
            }
            if (hot >= 3 && !clippedFlag) { clippedFlag = true; _clipped.value = true }
            try {
                wav.write(buffer, n)
            } catch (e: Exception) {
                failure = "Couldn't write the recording: ${e.message ?: e.javaClass.simpleName}. Is the phone out of space?"
                break
            }
            frames += n
            sinceFlush += n
            if (sinceFlush >= rate * 5L) { runCatching { wav.flushHeader() }; sinceFlush = 0 }

            sliceMax = maxOf(sliceMax, chunkMax)
            sliceFill += n
            // one waveform value per 50 ms of sound (a read is normally exactly one slice)
            while (sliceFill >= rate / 20) {
                sliceStore.add(sliceMax)
                if (recentCount < recentWindow.size) recentWindow[recentCount++] = sliceMax / 32768f
                else { System.arraycopy(recentWindow, 1, recentWindow, 0, recentWindow.size - 1); recentWindow[recentWindow.size - 1] = sliceMax / 32768f }
                sliceFill -= rate / 20
                sliceMax = 0
            }
            _level.value = chunkMax / 32768f
            _elapsedMs.value = frames * 1000L / rate
            _recent.value = recentWindow.copyOf(recentCount)
        }
        running = false
    }

    val isPaused get() = paused

    /** Stops keeping the sound until [resume]; what comes after joins on straight after what came before. */
    fun pause() { if (running) paused = true }

    fun resume() { paused = false }

    /** Stops recording and returns the file, or an error message when something went wrong along the way. */
    fun stop(): Result<CapturedAudio> {
        val rec = record
        val wav = writer
        val file = target
        if (rec == null || wav == null || file == null) return Result.failure(IllegalStateException("Not recording."))
        running = false
        paused = false
        runCatching { thread?.join(3000) }
        thread = null
        runCatching { rec.stop() }
        rec.release()
        record = null; writer = null; target = null
        val bytes = wav.bytesWritten
        runCatching { wav.close() }
        _level.value = 0f
        val frames = bytes / 2
        val duration = frames * 1000L / sampleRate
        val peaks = Peaks.fromAmplitudes(Peaks.downsample(sliceStore.raw(), sliceStore.size))
        val problem = failure
        return if (bytes == 0L) {
            file.delete()
            Result.failure(IllegalStateException(problem ?: "Nothing was recorded."))
        } else {
            // a mid-recording failure still leaves everything captured so far: keep it
            Result.success(CapturedAudio(file, duration, sampleRate, 1, peaks, clippedFlag))
        }
    }

    /** Clears the clock, level and waveform once a session is over, so the next idea starts from zero instead of the last take's length. */
    fun resetReadout() {
        if (running) return
        resetState()
    }

    /** Stops and throws the recording away. */
    fun cancel() {
        val file = target
        if (record == null) return
        stop()
        file?.delete()
    }

    companion object {
        private const val CLIP_LEVEL = 32600
    }
}
