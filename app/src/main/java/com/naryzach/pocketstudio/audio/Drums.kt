package com.naryzach.pocketstudio.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/** The drums of the kit, and which key (General MIDI numbering) plays which. */
object DrumKit {
    enum class Kind { KICK, SNARE, CLOSED_HAT, OPEN_HAT, TOM, CRASH, RIDE, CLAP, RIM, COWBELL, TAMBOURINE, SHAKER, CONGA }

    /** One pad on the screen: the key it sends, its name, and its drum. */
    class Pad(val midi: Int, val label: String, val kind: Kind)

    /** The two rows of pads: cymbals and hats above, toms, snare and kick below. */
    val TOP = listOf(Pad(49, "Crash", Kind.CRASH), Pad(51, "Ride", Kind.RIDE), Pad(46, "Open hat", Kind.OPEN_HAT), Pad(42, "Closed hat", Kind.CLOSED_HAT), Pad(39, "Clap", Kind.CLAP))
    val BOTTOM = listOf(Pad(50, "Tom 1", Kind.TOM), Pad(47, "Tom 2", Kind.TOM), Pad(43, "Floor tom", Kind.TOM), Pad(38, "Snare", Kind.SNARE), Pad(36, "Kick", Kind.KICK))
    val PADS = TOP + BOTTOM

    /** The percussion that is not part of the kit on the piano screen but is on the pad grid. */
    val EXTRA = listOf(
        Pad(37, "Rim", Kind.RIM), Pad(56, "Cowbell", Kind.COWBELL), Pad(54, "Tambourine", Kind.TAMBOURINE),
        Pad(70, "Shaker", Kind.SHAKER), Pad(63, "Conga high", Kind.CONGA), Pad(64, "Conga low", Kind.CONGA),
    )

    /** Every drum there is a sound for. */
    val ALL = PADS + EXTRA

    fun padFor(midi: Int): Pad? = ALL.firstOrNull { it.midi == midi }

    /** Any General MIDI drum number is some drum, so notes from other places still sound like something. */
    fun kindOf(midi: Int): Kind = when (midi) {
        35, 36 -> Kind.KICK
        38, 40 -> Kind.SNARE
        37 -> Kind.RIM
        39 -> Kind.CLAP
        42, 44 -> Kind.CLOSED_HAT
        46 -> Kind.OPEN_HAT
        49, 52, 55, 57 -> Kind.CRASH
        51, 53, 59 -> Kind.RIDE
        54 -> Kind.TAMBOURINE
        56 -> Kind.COWBELL
        69, 70, 82 -> Kind.SHAKER
        62, 63, 64 -> Kind.CONGA
        41, 43, 45, 47, 48, 50 -> Kind.TOM
        else -> if (midi < 36) Kind.KICK else Kind.TOM
    }

    /** The pitch a tom rings at, by key. */
    fun tomHz(midi: Int): Double = when (midi) { 41 -> 82.0; 43 -> 100.0; 45 -> 120.0; 47 -> 145.0; 48 -> 165.0; 50 -> 190.0; else -> 130.0 }

    /** The pitch a conga rings at: the high one is a fourth or so above the low one. */
    fun congaHz(midi: Int): Double = if (midi == 64) 215.0 else 320.0
}

/**
 * One drum hit, made of sines that fall in pitch and filtered noise (nothing is sampled), and it plays to its end whatever the key does:
 * letting go of a pad does not stop a cymbal.
 */
class DrumVoice(midi: Int, velocity: Float, private val rate: Int) : Voice() {
    private val kind = DrumKit.kindOf(midi)
    private val tom = DrumKit.tomHz(midi)
    private val conga = DrumKit.congaHz(midi)
    private var phase2 = 0.0
    private val level = 0.35f + 0.65f * velocity.coerceIn(0.05f, 1f)
    private var seed = 0x9E3779B9.toInt() xor (midi * 7919)
    private var age = 0
    private var phase = 0.0
    private var lowNoise = 0f
    private var lastNoise = 0f
    private var band1 = 0f
    private var band2 = 0f
    private val seconds = when (kind) {
        DrumKit.Kind.KICK -> 0.6; DrumKit.Kind.SNARE -> 0.45; DrumKit.Kind.CLOSED_HAT -> 0.16; DrumKit.Kind.OPEN_HAT -> 0.8
        DrumKit.Kind.TOM -> 0.75; DrumKit.Kind.CRASH -> 1.9; DrumKit.Kind.RIDE -> 1.5; DrumKit.Kind.CLAP -> 0.5
        DrumKit.Kind.RIM -> 0.14; DrumKit.Kind.COWBELL -> 0.5; DrumKit.Kind.TAMBOURINE -> 0.5; DrumKit.Kind.SHAKER -> 0.22; DrumKit.Kind.CONGA -> 0.5
    }
    private val frames = (seconds * rate).toInt()

    private fun noise(): Float {
        seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
        return (seed and 0xFFFF) / 32768f - 1f
    }

    /** Noise with the low end taken out. */
    private fun bright(n: Float): Float { lowNoise += 0.35f * (n - lowNoise); return n - lowNoise }

    private fun partials(t: Double, hz: DoubleArray, decay: Double): Double {
        var s = 0.0
        for ((i, f) in hz.withIndex()) s += sin(2 * PI * f * t + i * 1.3) * (1.0 / (1 + i * 0.4))
        return s * exp(-t / decay) * 0.12
    }

    override fun next(): Float {
        if (age >= frames) return 0f
        val t = age.toDouble() / rate
        age++
        val n = noise()
        val out: Double = when (kind) {
            DrumKit.Kind.KICK -> {
                phase += 2 * PI * (46.0 + 125.0 * exp(-t / 0.035)) / rate
                sin(phase) * exp(-t / 0.2) * 0.85 + n * exp(-t / 0.002) * 0.22
            }
            DrumKit.Kind.SNARE -> {
                val tone = sin(2 * PI * 185 * t) * exp(-t / 0.07) * 0.38 + sin(2 * PI * 330 * t) * exp(-t / 0.05) * 0.16
                tone + bright(n) * exp(-t / 0.1) * 0.55
            }
            DrumKit.Kind.CLOSED_HAT -> { val h = (n - lastNoise) * 0.5f; lastNoise = n; h * exp(-t / 0.03) * 0.9 + partials(t, METAL, 0.03) }
            DrumKit.Kind.OPEN_HAT -> { val h = (n - lastNoise) * 0.5f; lastNoise = n; h * exp(-t / 0.2) * 0.8 + partials(t, METAL, 0.2) }
            DrumKit.Kind.TOM -> {
                phase += 2 * PI * tom * (1 + 0.55 * exp(-t / 0.03)) / rate
                sin(phase) * exp(-t / 0.28) * 0.8 + bright(n) * exp(-t / 0.01) * 0.15
            }
            DrumKit.Kind.CRASH -> { val h = (n - lastNoise) * 0.5f; lastNoise = n; h * exp(-t / 0.55) * 0.75 + partials(t, CYMBAL, 0.6) }
            DrumKit.Kind.RIDE -> { val h = (n - lastNoise) * 0.5f; lastNoise = n; h * exp(-t / 0.12) * 0.25 + partials(t, RIDE, 0.7) * 2.2 }
            DrumKit.Kind.CLAP -> {
                // band-limited noise in three quick bursts and a tail
                band1 += 0.25f * (n - band1); band2 += 0.12f * (band1 - band2)
                val bp = (band1 - band2).toDouble()
                val burst = (0..2).sumOf { k -> if (t >= k * 0.011) exp(-(t - k * 0.011) / 0.006) else 0.0 }
                bp * (burst * 1.2 + exp(-t / 0.1) * 0.7)
            }
            DrumKit.Kind.RIM -> {
                // a stick laid across the head and struck on the rim: a short woody knock and a click
                sin(2 * PI * 455 * t) * exp(-t / 0.012) * 0.5 + sin(2 * PI * 1810 * t) * exp(-t / 0.005) * 0.3 + bright(n) * exp(-t / 0.006) * 0.45
            }
            DrumKit.Kind.COWBELL -> {
                // two notes a fifth-ish apart, squared off a little, with a tick at the start
                phase += 2 * PI * 587 / rate
                phase2 += 2 * PI * 845 / rate
                val bell = tanh(2.2 * (sin(phase) + sin(phase2)) * 0.5)
                bell * (exp(-t / 0.075) * 0.55 + exp(-t / 0.4) * 0.12) + bright(n) * exp(-t / 0.002) * 0.15
            }
            DrumKit.Kind.TAMBOURINE -> {
                val h = (n - lastNoise) * 0.5f; lastNoise = n
                h * exp(-t / 0.075) * 0.5 + partials(t, JINGLE, 0.13) * 1.0 + sin(2 * PI * 310 * t) * exp(-t / 0.01) * 0.08
            }
            DrumKit.Kind.SHAKER -> {
                // seeds rushing from one end of the shell to the other: noise that swells and falls
                val h = (n - lastNoise) * 0.5f; lastNoise = n
                h * (1.0 - exp(-t / 0.014)) * exp(-t / 0.055) * 1.5
            }
            DrumKit.Kind.CONGA -> {
                phase += 2 * PI * conga * (1 + 0.22 * exp(-t / 0.018)) / rate
                sin(phase) * exp(-t / 0.13) * 0.75 + sin(phase * 2.3) * exp(-t / 0.03) * 0.12 + bright(n) * exp(-t / 0.004) * 0.22
            }
        }
        return (out * level).toFloat()
    }

    /** A drum rings out; letting go of the pad does nothing. */
    override fun release() {}

    override val done get() = age >= frames

    private companion object {
        val METAL = doubleArrayOf(3180.0, 4560.0, 5890.0, 7320.0)
        val CYMBAL = doubleArrayOf(2870.0, 3980.0, 5260.0, 6670.0, 8140.0)
        val RIDE = doubleArrayOf(2480.0, 3510.0, 4730.0, 6240.0)
        val JINGLE = doubleArrayOf(5830.0, 7240.0, 8650.0, 9710.0)
    }
}
