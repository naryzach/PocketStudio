package com.naryzach.pocketstudio.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A note heard by the tuner: how far from the nearest note it is, in cents (a hundredth of a semitone). */
data class NoteReading(val frequency: Float, val name: String, val octave: Int, val cents: Float) {
    val label get() = "$name$octave"
    val inTune get() = abs(cents) <= 5f
}

/** One of the open strings of a guitar. */
data class GuitarString(val name: String, val frequency: Float)

object Notes {
    private val NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Standard tuning, low to high. */
    val STANDARD = listOf(
        GuitarString("E", 82.41f), GuitarString("A", 110.00f), GuitarString("D", 146.83f),
        GuitarString("G", 196.00f), GuitarString("B", 246.94f), GuitarString("e", 329.63f),
    )

    fun fromFrequency(hz: Float): NoteReading {
        val midi = 69.0 + 12.0 * ln(hz / 440.0) / ln(2.0)
        val nearest = midi.roundToInt()
        return NoteReading(hz, NAMES[Math.floorMod(nearest, 12)], nearest / 12 - 1, ((midi - nearest) * 100).toFloat())
    }

    /** The open string closest in pitch to [hz]. */
    fun nearestString(hz: Float): GuitarString = STANDARD.minBy { abs(ln(hz / it.frequency)) }
}

/**
 * Pitch detection with the YIN algorithm: compares the sound with a copy of itself shifted by every candidate period, and the first
 * shift that matches almost perfectly is the pitch. Steadier on a plucked string than counting zero crossings.
 */
object Yin {
    /** @return the pitch in Hz, or null when there is no clear, steady note. */
    fun detect(samples: FloatArray, sampleRate: Int, minHz: Float = 60f, maxHz: Float = 1100f, threshold: Float = 0.15f): Float? {
        val half = samples.size / 2
        val tauMin = (sampleRate / maxHz).toInt().coerceAtLeast(2)
        val tauMax = (sampleRate / minHz).toInt().coerceAtMost(half - 1)
        if (tauMax <= tauMin) return null

        val diff = FloatArray(tauMax + 1)
        for (tau in 1..tauMax) {
            var sum = 0f
            for (i in 0 until half) { val d = samples[i] - samples[i + tau]; sum += d * d }
            diff[tau] = sum
        }
        val cmnd = FloatArray(tauMax + 1)
        cmnd[0] = 1f
        var running = 0f
        for (tau in 1..tauMax) {
            running += diff[tau]
            cmnd[tau] = if (running == 0f) 1f else diff[tau] * tau / running
        }

        var tau = tauMin
        while (tau <= tauMax) {
            if (cmnd[tau] < threshold) {
                while (tau + 1 <= tauMax && cmnd[tau + 1] < cmnd[tau]) tau++
                return sampleRate / refine(cmnd, tau)
            }
            tau++
        }
        return null
    }

    /** Parabolic interpolation around the best shift, for a period finer than one sample. */
    private fun refine(cmnd: FloatArray, tau: Int): Float {
        if (tau < 1 || tau + 1 >= cmnd.size) return tau.toFloat()
        val s0 = cmnd[tau - 1]; val s1 = cmnd[tau]; val s2 = cmnd[tau + 1]
        val denominator = 2 * (s0 - 2 * s1 + s2)
        return if (denominator == 0f) tau.toFloat() else tau + (s0 - s2) / denominator
    }

    fun rms(samples: FloatArray): Float {
        var sum = 0f
        for (s in samples) sum += s * s
        return sqrt(sum / samples.size)
    }
}

/** Listens to the microphone and publishes the note being played. */
class Tuner(private val context: Context) {
    private val _reading = MutableStateFlow<NoteReading?>(null)
    val reading: StateFlow<NoteReading?> = _reading.asStateFlow()

    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    /** Optional hook to release any other microphone listener (such as [ChordEar]) before opening [AudioRecord]. */
    var onBeforeStart: (() -> Unit)? = null

    @Volatile private var running = false
    private var thread: Thread? = null
    private var currentOwner: Any? = null

    fun hasPermission() = ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun isOwnedBy(owner: Any): Boolean = running && currentOwner === owner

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
        if (!hasPermission()) return "Microphone permission is needed to tune."
        val rate = 44100
        val frame = 4096
        val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) return "This device can't listen at 44.1 kHz."
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, frame * 4))
        } catch (e: Exception) {
            return "Couldn't open the microphone: ${e.message ?: e.javaClass.simpleName}"
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return "Couldn't open the microphone. Is another app using it?" }
        currentOwner = owner
        running = true
        _listening.value = true
        rec.startRecording()
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val shorts = ShortArray(frame)
            val floats = FloatArray(frame)
            val recent = ArrayDeque<Float>()
            var misses = 0
            while (running) {
                var got = 0
                while (got < frame && running) {
                    val n = rec.read(shorts, got, frame - got)
                    if (n <= 0) { running = false; break }
                    got += n
                }
                if (got < frame) break
                for (i in 0 until frame) floats[i] = shorts[i] / 32768f
                val hz = if (Yin.rms(floats) < 0.01f) null else Yin.detect(floats, rate)
                if (hz == null) {
                    // keep the last reading on screen for a moment: a string rings out, and gaps in between are normal
                    if (++misses > 4) { recent.clear(); _reading.value = null }
                } else {
                    misses = 0
                    recent.addLast(hz)
                    if (recent.size > 3) recent.removeFirst()
                    // the median of the last three readings ignores a stray octave jump
                    _reading.value = Notes.fromFrequency(recent.sorted()[recent.size / 2])
                }
            }
            running = false
            _listening.value = false
            runCatching { rec.stop() }
            rec.release()
        }, "pocketstudio-tuner").also { it.start() }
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
        _reading.value = null
    }
}
