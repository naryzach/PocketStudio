package com.naryzach.pocketstudio.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import androidx.core.content.ContextCompat
import com.naryzach.pocketstudio.music.ChordMatcher
import com.naryzach.pocketstudio.music.ChromaAnalyzer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the ear hears: the chord it thinks it is, how sure it is (0..1), and the strength of each of the twelve notes (C first). */
class HeardChord(val name: String, val root: Int, val symbol: String, val confidence: Float, val chroma: DoubleArray)

/**
 * Listens to the microphone and names the chord being played. A short stretch of sound is turned into the strength of each of the twelve
 * notes, those are smoothed over a moment so a strum settles, and the chord kind that fits best wins; the name only changes once a new
 * chord has won twice running.
 */
class ChordEar(private val context: Context) {
    private val _heard = MutableStateFlow<HeardChord?>(null)
    val heard: StateFlow<HeardChord?> = _heard.asStateFlow()

    /** The strength of each note while something is sounding, even before a chord is settled on; all zero in silence. */
    private val _notes = MutableStateFlow(DoubleArray(12))
    val notes: StateFlow<DoubleArray> = _notes.asStateFlow()

    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    /** Optional hook to release any other microphone listener (such as [Tuner]) before opening [AudioRecord]. */
    var onBeforeStart: (() -> Unit)? = null

    @Volatile private var running = false
    private var thread: Thread? = null
    private var currentOwner: Any? = null

    fun hasPermission() = ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Returns an error message, or null once listening. */
    @SuppressLint("MissingPermission")
    @Synchronized
    fun start(owner: Any? = null): String? {
        onBeforeStart?.invoke()
        if (running && thread?.isAlive == true) {
            currentOwner = owner
            _listening.value = true
            return null
        }
        running = false
        runCatching { thread?.join(500) }
        thread = null
        if (!hasPermission()) return "Microphone permission is needed to listen."
        val rate = 44100
        val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) return "This device can't listen at 44.1 kHz."
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, HOP * 4))
        } catch (e: Exception) {
            return "Couldn't open the microphone: ${e.message ?: e.javaClass.simpleName}"
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return "Couldn't open the microphone. Is another app using it?" }
        currentOwner = owner
        running = true
        _listening.value = true
        rec.startRecording()
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val analyzer = ChromaAnalyzer(rate, WINDOW)
            val ring = FloatArray(WINDOW)
            val shorts = ShortArray(HOP)
            val smooth = DoubleArray(12)
            var shown: String? = null
            var challenger: String? = null
            var challengerWins = 0
            var quiet = 0
            while (running) {
                var got = 0
                while (got < HOP && running) {
                    val n = rec.read(shorts, got, HOP - got)
                    if (n <= 0) { running = false; break }
                    got += n
                }
                if (got < HOP) break
                // slide the newest sound onto the end of the window
                System.arraycopy(ring, HOP, ring, 0, WINDOW - HOP)
                for (i in 0 until HOP) ring[WINDOW - HOP + i] = shorts[i] / 32768f
                val chroma = analyzer.analyze(ring)
                if (chroma.all { it == 0.0 }) {
                    // silence: let the last chord stay up for a moment (strings ring out), then clear
                    if (++quiet > 6) { for (i in 0 until 12) smooth[i] = 0.0; shown = null; challenger = null; _heard.value = null; _notes.value = DoubleArray(12) }
                    continue
                }
                quiet = 0
                for (i in 0 until 12) smooth[i] = 0.55 * smooth[i] + 0.45 * chroma[i]
                _notes.value = smooth.copyOf()
                val best = ChordMatcher.rank(smooth, analyzer.bass, 1).firstOrNull() ?: continue
                if (best.score < MIN_SCORE) { continue }
                if (best.name == shown) { challenger = null; challengerWins = 0 }
                else {
                    if (best.name == challenger) challengerWins++ else { challenger = best.name; challengerWins = 1 }
                    if (shown == null || challengerWins >= 2) { shown = best.name; challenger = null; challengerWins = 0 }
                }
                if (shown == best.name) {
                    _heard.value = HeardChord(best.name, best.root, best.symbol, ((best.score - MIN_SCORE) / (1 - MIN_SCORE)).toFloat().coerceIn(0f, 1f), smooth.copyOf())
                }
            }
            running = false
            _listening.value = false
            runCatching { rec.stop() }
            rec.release()
        }, "pocketstudio-chord-ear").also { it.start() }
        return null
    }

    @Synchronized
    fun stop(owner: Any? = null) {
        if (owner != null && owner !== currentOwner) return
        currentOwner = null
        running = false
        _listening.value = false
        runCatching { thread?.join(1500) }
        thread = null
        _heard.value = null
        _notes.value = DoubleArray(12)
    }

    private companion object {
        const val WINDOW = 16384
        const val HOP = 4096
        const val MIN_SCORE = 0.72
    }
}
