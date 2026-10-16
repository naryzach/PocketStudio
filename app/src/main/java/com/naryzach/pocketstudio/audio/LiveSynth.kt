package com.naryzach.pocketstudio.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import com.naryzach.pocketstudio.music.KeyMark
import com.naryzach.pocketstudio.music.MidiNote
import com.naryzach.pocketstudio.music.MidiTools
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.tanh

/**
 * The instrument behind the on-screen piano. A thread keeps feeding a low-latency audio track; keys start and stop voices, a rendered mix can
 * play along underneath, and what is played can be recorded exactly (the notes themselves, not the microphone), starting on the same
 * sample as the backing so the two always line up.
 */
class LiveSynth {
    private class KeyEvent(val on: Boolean, val midi: Int, val velocity: Float)

    private val queue = ConcurrentLinkedQueue<KeyEvent>()
    private var ticks = 0
    private val lock = Any()

    @Volatile private var running = false

    /** What the next key pressed sounds like; keys already down keep their sound. */
    @Volatile var sound: KeySound = KeySound.GRAND
    private var thread: Thread? = null

    // backing: a stereo mix at the same rate, read frame by frame (touched under [lock] only)
    private var backing: PcmReader? = null
    private var backingFrame = 0L
    private var backingActive = false

    // recording of what is played (under [lock])
    private var writer: WavWriter? = null
    private var recordFile: File? = null

    // the notes played while recording, stamped with how far into the recording they were (under [lock])
    private val marks = ArrayList<KeyMark>()
    private var framesRecorded = 0L

    /** The notes of the recording that was last ended: the piano's own record of what was played, which can be edited and played again. */
    @Volatile var lastNotes: List<MidiNote> = emptyList()
        private set

    private val _recording = MutableStateFlow(false)
    private val _backingPlaying = MutableStateFlow(false)
    private val _backingMs = MutableStateFlow(0L)
    private val _recordedMs = MutableStateFlow(0L)
    private val _hasBacking = MutableStateFlow(false)
    private val _failed = MutableStateFlow<String?>(null)

    val recording: StateFlow<Boolean> = _recording.asStateFlow()
    val backingPlaying: StateFlow<Boolean> = _backingPlaying.asStateFlow()
    val backingMs: StateFlow<Long> = _backingMs.asStateFlow()
    val recordedMs: StateFlow<Long> = _recordedMs.asStateFlow()
    val hasBacking: StateFlow<Boolean> = _hasBacking.asStateFlow()
    val failed: StateFlow<String?> = _failed.asStateFlow()

    val backingDurationMs: Long get() = synchronized(lock) { backing?.info?.durationMs ?: 0L }

    fun start() {
        if (running) return
        running = true
        _failed.value = null
        thread = Thread({ loop() }, "pocketstudio-keys").also { it.start() }
    }

    /** Stops the sound and the thread. A recording in progress is finished and kept as a file (see [stopRecording]) before this. */
    fun stop() {
        running = false
        runCatching { thread?.join(1500) }
        thread = null
        queue.clear()
        synchronized(lock) {
            backingActive = false
            backing?.let { runCatching { it.close() } }
            backing = null
            backingFrame = 0
        }
        _backingPlaying.value = false
        _hasBacking.value = false
        _backingMs.value = 0
    }

    fun noteOn(midi: Int, velocity: Float = 0.8f) { queue.add(KeyEvent(true, midi, velocity)) }
    fun noteOff(midi: Int) { queue.add(KeyEvent(false, midi, 0f)) }

    /** Sets the backing mix to play along with (a stereo WAV at 48 kHz). Null clears it. */
    fun loadBacking(file: File?) {
        synchronized(lock) {
            backingActive = false
            backing?.let { runCatching { it.close() } }
            val reader = file?.let { runCatching { PcmReader(it) }.getOrNull() }
            backing = if (reader != null && reader.info.sampleRate == RATE) reader else { reader?.close(); null }
            backingFrame = 0
            _hasBacking.value = backing != null
            _backingPlaying.value = false
            _backingMs.value = 0
        }
    }

    fun playBacking(fromStart: Boolean = false) {
        synchronized(lock) {
            val b = backing ?: return
            if (fromStart || backingFrame >= b.info.frameCount) backingFrame = 0
            backingActive = true
            _backingPlaying.value = true
        }
    }

    fun pauseBacking() {
        synchronized(lock) { backingActive = false }
        _backingPlaying.value = false
    }

    fun seekBacking(ms: Long) {
        synchronized(lock) {
            val b = backing ?: return
            backingFrame = (ms.coerceAtLeast(0) * RATE / 1000).coerceAtMost(b.info.frameCount)
            _backingMs.value = backingFrame * 1000 / RATE
        }
    }

    /**
     * Starts writing what is played to [file] (mono 16-bit), and the backing from its beginning if there is one, on the same sample.
     * Returns false when the file can't be written.
     */
    fun startRecording(file: File): Boolean = synchronized(lock) {
        val w = runCatching { WavWriter(file, RATE, 1) }.getOrNull() ?: return false
        writer = w
        recordFile = file
        marks.clear()
        framesRecorded = 0
        lastNotes = emptyList()
        _recordedMs.value = 0
        backing?.let { backingFrame = 0; backingActive = true; _backingPlaying.value = true }
        _recording.value = true
        true
    }

    /** Ends the recording (and the backing). The finished file, or null when nothing was being recorded. */
    fun stopRecording(): File? = synchronized(lock) {
        val w = writer ?: return null
        writer = null
        runCatching { w.close() }
        lastNotes = MidiTools.fromKeyMarks(marks, framesRecorded, RATE)
        marks.clear()
        backingActive = false
        _backingPlaying.value = false
        _recording.value = false
        val f = recordFile
        recordFile = null
        f
    }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val minBuffer = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(maxOf(minBuffer, CHUNK * 4 * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            _failed.value = "Couldn't open the speaker for the keys: ${e.message ?: e.javaClass.simpleName}"
            running = false
            return
        }
        val voices = ArrayList<Voice>()
        val byKey = HashMap<Int, Voice>()
        val pcm = ShortArray(CHUNK * 2)
        val mono = ShortArray(CHUNK)
        try {
            track.play()
            while (running) {
                // keys pressed and let go since the last chunk
                while (true) {
                    val e = queue.poll() ?: break
                    synchronized(lock) { if (writer != null) marks.add(KeyMark(e.on, e.midi, e.velocity, framesRecorded)) }
                    if (e.on) {
                        byKey.remove(e.midi)?.release()
                        if (voices.size >= MAX_VOICES) voices.removeAt(0).release()
                        val v = sound.voice(e.midi, e.velocity, RATE)
                        voices.add(v)
                        byKey[e.midi] = v
                    } else byKey.remove(e.midi)?.release()
                }
                synchronized(lock) {
                    val b = backing
                    for (i in 0 until CHUNK) {
                        var played = 0f
                        for (v in voices) played += v.next()
                        var bl = 0f
                        var br = 0f
                        if (backingActive && b != null) {
                            if (backingFrame < b.info.frameCount) {
                                bl = b.sample(backingFrame, 0)
                                br = b.sample(backingFrame, 1)
                                backingFrame++
                            } else {
                                backingActive = false
                                _backingPlaying.value = false
                            }
                        }
                        val centre = tanh(played * 1.6f)
                        pcm[2 * i] = toPcm(centre + bl)
                        pcm[2 * i + 1] = toPcm(centre + br)
                        mono[i] = toPcm(centre)
                    }
                    val report = ++ticks % REPORT_EVERY == 0
                    if (b != null && report) _backingMs.value = backingFrame * 1000 / RATE
                    writer?.let { w ->
                        w.write(mono, CHUNK)
                        framesRecorded += CHUNK
                        if (report) _recordedMs.value = w.bytesWritten / 2 * 1000 / RATE
                    }
                }
                voices.removeAll { it.done }
                var offset = 0
                while (offset < pcm.size && running) {
                    val n = track.write(pcm, offset, pcm.size - offset)
                    if (n <= 0) break
                    offset += n
                }
            }
        } catch (e: Exception) {
            _failed.value = "The keys stopped: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            runCatching { track.pause(); track.flush() }
            runCatching { track.release() }
        }
    }

    private fun toPcm(x: Float): Short = (Mixdown.softLimit(x) * 32767f).toInt().coerceIn(-32768, 32767).toShort()

    companion object {
        const val RATE = Mixdown.RATE
        private const val CHUNK = 192
        private const val MAX_VOICES = 24

        /** The clock the screen shows is refreshed every this many chunks (8 x 4 ms = about 32 ms). */
        private const val REPORT_EVERY = 8
    }
}
