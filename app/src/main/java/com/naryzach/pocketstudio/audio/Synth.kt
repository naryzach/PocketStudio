package com.naryzach.pocketstudio.audio

import com.naryzach.pocketstudio.music.NoteEvent
import com.naryzach.pocketstudio.music.Timbre
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/*
 * A small software instrument: a piano made of decaying partials and a plucked string (Karplus-Strong). Voices are produced one sample at
 * a time so the same code plays live from the on-screen keys and renders written music to a file.
 */

fun midiFrequency(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

abstract class Voice {
    /** The next sample, about -1..1. Zero once the voice is [done]. */
    abstract fun next(): Float

    /** The key is let go (or the string damped): fade out quickly. */
    abstract fun release()
    abstract val done: Boolean
}

/** What makes one kind of piano differ from another: how long it rings, how fast its upper partials fade (the rolloff), how many it has, and how soft the touch is. */
class PianoStyle(val ring: Double, val rolloff: Double, val partials: Int, val attackSec: Float, val gain: Float = 1f)

/** A piano note: a handful of partials, each decaying on its own, higher ones faster, with a hint of the stretched tuning real strings have. */
class PianoVoice(midi: Int, velocity: Float, rate: Int, style: PianoStyle = GRAND) : Voice() {
    private val count: Int
    private val c = FloatArray(MAX_PARTIALS)   // 2 * r * cos(w)
    private val r2 = FloatArray(MAX_PARTIALS)  // r * r
    private val y1 = FloatArray(MAX_PARTIALS)
    private val y2 = FloatArray(MAX_PARTIALS)
    private val amp = FloatArray(MAX_PARTIALS)
    private val attack = (rate * style.attackSec).toInt().coerceAtLeast(1)
    private val releaseStep = exp(-1.0 / (rate * 0.09)).toFloat()
    private val fundamentalDecay: Float
    private var level = 1f
    private var age = 0
    private var releasing = false
    private var fade = 1f

    init {
        val f = midiFrequency(midi)
        val tau0 = (4.2 - 0.045 * (midi - 36)).coerceIn(0.6, 4.5) * style.ring // low notes ring longer than high ones
        val vel = velocity.coerceIn(0.05f, 1f)
        var n = 0
        var total = 0f
        for (k in 1..style.partials.coerceAtMost(MAX_PARTIALS)) {
            val fk = k * f * sqrt(1.0 + 0.00035 * k * k)
            if (fk > 0.45 * rate) break
            val w = 2 * PI * fk / rate
            val tau = tau0 / (1 + 0.9 * (k - 1))
            val r = exp(-1.0 / (tau * rate))
            c[n] = (2 * r * cos(w)).toFloat()
            r2[n] = (r * r).toFloat()
            // start the decaying sine at exactly zero: y[n] = r^n sin(w n), so the two values before it are these
            y1[n] = (sin(-w) / r).toFloat()
            y2[n] = (sin(-2 * w) / (r * r)).toFloat()
            // louder notes are brighter; some partials are thinned the way a hammer striking a seventh along the string does
            val a = (1.0 / k.toDouble().pow(style.rolloff - 0.5 * vel)) * (0.6 + 0.4 * abs(sin(PI * k * 0.14)))
            amp[n] = a.toFloat()
            total += a.toFloat()
            n++
        }
        count = n
        val scale = 0.42f * vel * style.gain / total
        for (i in 0 until count) amp[i] *= scale
        fundamentalDecay = exp(-1.0 / (tau0 * rate)).toFloat()
    }

    override fun next(): Float {
        if (done) return 0f
        var sum = 0f
        for (i in 0 until count) {
            val y = c[i] * y1[i] - r2[i] * y2[i]
            y2[i] = y1[i]
            y1[i] = y
            sum += y * amp[i]
        }
        if (age < attack) sum *= age.toFloat() / attack
        age++
        level *= fundamentalDecay
        if (releasing) fade *= releaseStep
        return sum * fade
    }

    override fun release() { releasing = true }

    override val done get() = fade < 0.001f || (level < 0.0005f && age > attack)

    companion object {
        private const val MAX_PARTIALS = 14

        /** The concert grand: warm, long ringing. */
        val GRAND = PianoStyle(ring = 1.0, rolloff = 1.3, partials = 10, attackSec = 0.004f)

        /** Bright: more upper partials that last, a little shorter ring, like a close-miked pop piano. */
        val BRIGHT = PianoStyle(ring = 0.85, rolloff = 0.85, partials = 14, attackSec = 0.003f, gain = 1.9f)

        /** Soft: a felt, muffled piano, few partials and a gentle touch. */
        val SOFT = PianoStyle(ring = 0.7, rolloff = 2.1, partials = 6, attackSec = 0.009f, gain = 0.8f)
    }
}

/** A plucked string: noise circulating in a loop that loses a little each time round, which leaves the pitch of the loop length. */
class PluckVoice(midi: Int, velocity: Float, private val rate: Int, muted: Boolean = false) : Voice() {
    private val loop: Double
    private val buffer: FloatArray
    private var write = 0
    private val gain: Float
    private val releaseStep = exp(-1.0 / (rate * 0.06)).toFloat()
    private var releasing = false
    private var fade = 1f
    private var energy = 1f
    private val energyStep: Float

    init {
        val f = midiFrequency(midi)
        loop = (rate / f - 0.5).coerceAtLeast(2.0)
        buffer = FloatArray(ceil(loop).toInt() + 3)
        val tau = if (muted) 0.03 else 2.4
        gain = exp(-1.0 / (tau * f)).toFloat().coerceAtMost(0.9995f)
        energyStep = exp(-1.0 / (tau * rate * 1.6)).toFloat()
        val rnd = Random(midi * 7919L + (velocity * 1000).toInt())
        val vel = velocity.coerceIn(0.05f, 1f)
        // the pluck: noise, softened a little so it isn't a hiss, and centered so it has no thump
        var prev = 0f
        var mean = 0f
        for (i in buffer.indices) {
            val raw = (rnd.nextFloat() * 2f - 1f)
            val soft = prev * (0.55f - 0.3f * vel) + raw * (0.45f + 0.3f * vel)
            buffer[i] = soft
            prev = soft
            mean += soft
        }
        mean /= buffer.size
        for (i in buffer.indices) buffer[i] = (buffer[i] - mean) * 0.55f * vel
    }

    private fun read(distance: Double): Float {
        val i = floor(distance).toInt()
        val frac = (distance - i).toFloat()
        val a = buffer[Math.floorMod(write - i, buffer.size)]
        val b = buffer[Math.floorMod(write - i - 1, buffer.size)]
        return a + (b - a) * frac
    }

    override fun next(): Float {
        if (done) return 0f
        val out = 0.5f * (read(loop) + read(loop + 1))
        buffer[write] = out * gain
        write = (write + 1) % buffer.size
        energy *= energyStep
        if (releasing) fade *= releaseStep
        return out * fade
    }

    override fun release() { releasing = true }

    override val done get() = fade < 0.001f || energy < 0.0004f
}

/** An electric piano: two sine waves, one bending the pitch of the other, with the bend fading faster than the note (the tine "bark" then a mellow ring). */
class ElectricPianoVoice(midi: Int, velocity: Float, private val rate: Int) : Voice() {
    private val w = 2 * PI * midiFrequency(midi) / rate
    private val vel = velocity.coerceIn(0.05f, 1f)
    private val bendStep = exp(-1.0 / (0.45 * rate))
    private val ampStep = exp(-1.0 / ((3.2 - 0.03 * (midi - 36)).coerceIn(0.7, 3.4) * rate))
    private val tineStep = exp(-1.0 / (0.07 * rate))
    private val tineW = w * 7.0
    private val releaseStep = exp(-1.0 / (rate * 0.12)).toFloat()
    private val attack = (rate * 0.003f).toInt().coerceAtLeast(1)
    private var bend = 0.5 + 2.4 * vel
    private var amp = 0.28 * vel.toDouble()
    private var tine = 0.6
    private var phase = 0.0
    private var age = 0
    private var fade = 1f
    private var releasing = false

    override fun next(): Float {
        if (done) return 0f
        val carrier = sin(phase + bend * sin(phase))
        var out = carrier * amp
        if (tineW < PI * 0.9) out += 0.06 * vel * tine * sin(phase * 7.0) // a bell-like click that dies in a few hundredths of a second
        phase += w
        if (phase > 2 * PI * 64) phase -= 2 * PI * 64
        bend = 0.18 + (bend - 0.18) * bendStep
        amp *= ampStep
        tine *= tineStep
        if (releasing) fade *= releaseStep
        var s = out.toFloat()
        if (age < attack) s *= age.toFloat() / attack
        age++
        return s * fade
    }

    override fun release() { releasing = true }

    override val done get() = fade < 0.001f || amp < 0.0004
}

/** A warm or bright synthesizer: a few slightly detuned saw waves through a low-pass filter, which is what gives the thick, moving sound. */
class SynthVoice(midi: Int, velocity: Float, private val rate: Int, private val pad: Boolean) : Voice() {
    private val f = midiFrequency(midi)
    private val vel = velocity.coerceIn(0.05f, 1f)
    private val cents = if (pad) doubleArrayOf(-9.0, 0.0, 9.0) else doubleArrayOf(-6.0, 0.0, 6.0)
    private val dt = DoubleArray(cents.size) { f * 2.0.pow(cents[it] / 1200.0) / rate }
    private val phase = DoubleArray(cents.size) { it.toDouble() / cents.size }
    private var lp1 = 0f
    private var lp2 = 0f
    private var coef = 0f
    private val attackSamples = (rate * (if (pad) 0.16 else 0.006)).toInt().coerceAtLeast(1)
    private val releaseStep = exp(-1.0 / (rate * (if (pad) 0.25 else 0.14))).toFloat()
    private val gain = (if (pad) 0.16f else 0.18f) * vel / (cents.size * 0.5f + 1f)
    private var age = 0
    private var fade = 1f
    private var releasing = false

    init { setCutoff(0) }

    private fun setCutoff(age: Int) {
        val t = age.toDouble() / rate
        // the pad opens a little as the note is held; the lead starts bright and settles, so each note has a "pluck" on the front
        val hz = if (pad) f * 3.0 + 500.0 + 700.0 * vel * (1 - exp(-t / 0.6)) else f * 3.0 + 900.0 + (3200.0 * vel) * exp(-t / 0.22)
        coef = (1.0 - exp(-2 * PI * hz.coerceAtMost(0.4 * rate) / rate)).toFloat()
    }

    private fun blep(t: Double, d: Double): Double = when {
        t < d -> { val x = t / d; x + x - x * x - 1.0 }
        t > 1 - d -> { val x = (t - 1) / d; x * x + x + x + 1.0 }
        else -> 0.0
    }

    override fun next(): Float {
        if (done) return 0f
        if (age % 32 == 0) setCutoff(age)
        var sum = 0.0
        for (i in phase.indices) {
            sum += 2 * phase[i] - 1 - blep(phase[i], dt[i])
            phase[i] += dt[i]
            if (phase[i] >= 1.0) phase[i] -= 1.0
        }
        val x = sum.toFloat()
        lp1 += coef * (x - lp1)
        lp2 += coef * (lp1 - lp2)
        var out = lp2 * gain * 2.2f
        if (age < attackSamples) out *= age.toFloat() / attackSamples
        age++
        if (releasing) fade *= releaseStep
        return out * fade
    }

    override fun release() { releasing = true }

    override val done get() = fade < 0.001f
}

/** An organ: pipes at whole-number multiples of the note, all at once, steady for as long as the key is down. */
class OrganVoice(midi: Int, velocity: Float, private val rate: Int) : Voice() {
    private val w = 2 * PI * midiFrequency(midi) / rate
    private val harmonics = intArrayOf(1, 2, 3, 4, 6, 8).filter { w * it < PI * 0.9 }
    private val level = harmonics.map { DRAWBARS[intArrayOf(1, 2, 3, 4, 6, 8).indexOf(it)] }
    private val gain = 0.32f * velocity.coerceIn(0.05f, 1f).let { 0.5f + 0.5f * it } / level.sum().toFloat()
    private val attack = (rate * 0.008f).toInt().coerceAtLeast(1)
    private val releaseStep = exp(-1.0 / (rate * 0.07)).toFloat()
    private var phase = 0.0
    private var age = 0
    private var fade = 1f
    private var releasing = false

    override fun next(): Float {
        if (done) return 0f
        var sum = 0.0
        for (i in harmonics.indices) sum += level[i] * sin(phase * harmonics[i])
        phase += w
        if (phase > 2 * PI * 64) phase -= 2 * PI * 64
        var out = (sum * gain).toFloat()
        if (age < attack) out *= age.toFloat() / attack
        age++
        if (releasing) fade *= releaseStep
        return out * fade
    }

    override fun release() { releasing = true }

    override val done get() = fade < 0.001f

    private companion object { val DRAWBARS = doubleArrayOf(1.0, 0.75, 0.5, 0.4, 0.22, 0.14) }
}

/**
 * A synthesizer bass: a round low tone with a second and third partial so it still speaks on a phone's small speaker, and a short bright
 * "pluck" on the front of every note so the beat is felt. It holds (almost steady) for as long as the key is down.
 */
class BassVoice(midi: Int, velocity: Float, private val rate: Int) : Voice() {
    private val w = 2 * PI * midiFrequency(midi) / rate
    private val vel = velocity.coerceIn(0.05f, 1f)
    private val gain = 0.2f * (0.55f + 0.45f * vel)
    private val upper = w * 3 < PI * 0.9
    private val bright = w * 6 < PI * 0.9
    private val attack = (rate * 0.004f).toInt().coerceAtLeast(1)
    private val bodyStep = exp(-1.0 / (rate * 3.0))
    private val pluckStep = exp(-1.0 / (rate * 0.05))
    private val releaseStep = exp(-1.0 / (rate * 0.07)).toFloat()
    private var phase = 0.0
    private var body = 1.0
    private var pluck = 1.0
    private var age = 0
    private var fade = 1f
    private var releasing = false

    override fun next(): Float {
        if (done) return 0f
        var s = sin(phase)
        if (w * 2 < PI * 0.9) s += 0.55 * sin(2 * phase)
        if (upper) s += 0.3 * sin(3 * phase)
        if (bright) s += pluck * (0.35 * sin(4 * phase) + 0.25 * sin(6 * phase))
        phase += w
        if (phase > 2 * PI * 64) phase -= 2 * PI * 64
        body *= bodyStep
        pluck *= pluckStep
        var out = (s * body * gain).toFloat()
        if (age < attack) out *= age.toFloat() / attack
        age++
        if (releasing) fade *= releaseStep
        return out * fade
    }

    override fun release() { releasing = true }

    override val done get() = fade < 0.001f || body < 0.0005
}

/** The sounds the keys (and written sheet music) can be played with: a few pianos, then synthesizers. */
enum class KeySound(val label: String, val group: String) {
    GRAND("Grand piano", "Piano"),
    BRIGHT("Bright piano", "Piano"),
    SOFT("Soft piano", "Piano"),
    ELECTRIC("Electric piano", "Piano"),
    PAD("Warm pad", "Synth"),
    LEAD("Lead", "Synth"),
    ORGAN("Organ", "Synth"),
    BASS("Synth bass", "Synth"),
    DRUMS("Drum kit", "Drums");

    fun voice(midi: Int, velocity: Float, rate: Int): Voice = when (this) {
        GRAND -> PianoVoice(midi, velocity, rate, PianoVoice.GRAND)
        BRIGHT -> PianoVoice(midi, velocity, rate, PianoVoice.BRIGHT)
        SOFT -> PianoVoice(midi, velocity, rate, PianoVoice.SOFT)
        ELECTRIC -> ElectricPianoVoice(midi, velocity, rate)
        PAD -> SynthVoice(midi, velocity, rate, pad = true)
        LEAD -> SynthVoice(midi, velocity, rate, pad = false)
        ORGAN -> OrganVoice(midi, velocity, rate)
        BASS -> BassVoice(midi, velocity, rate)
        DRUMS -> DrumVoice(midi, velocity, rate)
    }

    companion object {
        fun byName(name: String?): KeySound = entries.firstOrNull { it.name == name } ?: GRAND
    }
}

object Synth {
    const val RATE = 48000

    fun voiceFor(e: NoteEvent, rate: Int = RATE, sound: KeySound = KeySound.GRAND): Voice = when (e.timbre) {
        Timbre.PIANO -> sound.voice(e.midi, e.velocity, rate)
        Timbre.PLUCK -> PluckVoice(e.midi, e.velocity, rate, e.muted)
    }

    /**
     * Plays [events] into mono 16-bit sound. The loudest moment is kept just below full scale, whatever the number of notes, and the sound
     * is given [tailSec] after the last note to ring out in. Piano notes are played in [sound]. With [liftTo] set, a quiet result is brought up so its loudest moment reaches that level.
     */
    fun render(events: List<NoteEvent>, rate: Int = RATE, tailSec: Double = 1.5, liftTo: Float? = null, sound: KeySound = KeySound.GRAND, lengthSec: Double? = null, liveGain: Float? = null): ShortArray {
        if (events.isEmpty()) return ShortArray(0)
        val end = events.maxOf { it.startSec + it.durSec }
        // [lengthSec] fixes the length exactly (a loop must be a whole number of bars, whatever the notes do at the end)
        val total = if (lengthSec != null) ceil(lengthSec * rate).toInt() else ceil((end + tailSec) * rate).toInt()
        val mix = FloatArray(total)
        for (e in events) {
            val start = (e.startSec * rate).roundToInt().coerceAtLeast(0)
            if (start >= total) continue
            val voice = voiceFor(e, rate, sound)
            val releaseAt = start + (e.durSec * rate).roundToInt()
            var i = start
            while (i < total && !voice.done) {
                if (i == releaseAt) voice.release()
                mix[i] += voice.next()
                i++
            }
        }
        var peak = 0f
        for (v in mix) peak = maxOf(peak, abs(v))
        // [liveGain] is how the on-screen keys are mixed as they are played (no evening out of the level), so notes played again match the original
        val gain = when {
            liveGain != null -> liveGain
            peak > 0.9f -> 0.9f / peak
            liftTo != null && peak > 0.001f && peak < liftTo -> liftTo / peak
            else -> 1f
        }
        return ShortArray(total) { (tanh(mix[it] * gain) * 32767f).toInt().coerceIn(-32768, 32767).toShort() }
    }
}
