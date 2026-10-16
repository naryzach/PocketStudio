package com.naryzach.pocketstudio.music

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A plain radix-2 FFT, in place. [re] and [im] must be a power of two long. */
object Fft {
    fun transform(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        require(n and (n - 1) == 0) { "length must be a power of two" }
        // reorder by reversed bits
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val tr = re[i]; re[i] = re[j]; re[j] = tr; val ti = im[i]; im[i] = im[j]; im[j] = ti }
        }
        var len = 2
        while (len <= n) {
            val angle = -2 * PI / len
            val wr = cos(angle)
            val wi = sin(angle)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = a + len / 2
                    val xr = re[b] * cr - im[b] * ci
                    val xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr; im[b] = im[a] - xi
                    re[a] += xr; im[a] += xi
                    val nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }
}

/**
 * How strongly each of the twelve notes (C = 0 ... B = 11, whatever the octave) is sounding in a stretch of audio. Peaks in the spectrum are
 * found, placed on the nearest note, and added up; a peak that falls between two notes is ignored as noise.
 */
class ChromaAnalyzer(private val rate: Int, private val size: Int = 16384) {
    private val window = DoubleArray(size) { 0.5 - 0.5 * cos(2 * PI * it / (size - 1)) }
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)

    /** The note of the lowest strong peak below about 330 Hz after the last [analyze], or -1. It tells a chord's root from its other notes. */
    var bass = -1
        private set

    /** How loud the sound was (RMS of the analysed samples). */
    var level = 0f
        private set

    /** The pitch-class strengths for the last [size] samples of [samples] (padded with silence when shorter), scaled so the strongest is 1; all zero when too quiet. */
    fun analyze(samples: FloatArray, minLevel: Float = 0.005f): DoubleArray {
        val take = minOf(size, samples.size)
        val from = samples.size - take
        var sum = 0.0
        for (i in 0 until size) {
            val v = if (i < take) samples[from + i].toDouble() else 0.0
            re[i] = v * window[i]
            im[i] = 0.0
            sum += v * v
        }
        level = sqrt(sum / take.coerceAtLeast(1)).toFloat()
        bass = -1
        val out = DoubleArray(12)
        if (level < minLevel) return out
        Fft.transform(re, im)

        val half = size / 2
        val mag = DoubleArray(half + 1) { sqrt(re[it] * re[it] + im[it] * im[it]) }
        val kMin = (LOW_HZ * size / rate).toInt().coerceAtLeast(2)
        val kMax = (HIGH_HZ * size / rate).toInt().coerceAtMost(half - 2)
        var top = 0.0
        for (k in kMin..kMax) top = max(top, mag[k])
        if (top <= 0.0) return out
        val threshold = top * PEAK_FLOOR

        // 1. every clear peak in the spectrum: where it is (found between bins) and how strong
        class Peak(val freq: Double, val strength: Double, val midi: Double)
        val peaks = ArrayList<Peak>()
        for (k in kMin..kMax) {
            val m = mag[k]
            if (m < threshold || m < mag[k - 1] || m < mag[k + 1] || (m == mag[k - 1])) continue
            // place the peak between bins by following the curve through it
            val a = ln(mag[k - 1] + EPS); val b = ln(m + EPS); val c = ln(mag[k + 1] + EPS)
            val denominator = a - 2 * b + c
            val delta = if (denominator == 0.0) 0.0 else (0.5 * (a - c) / denominator).coerceIn(-0.5, 0.5)
            val freq = (k + delta) * rate / size
            peaks.add(Peak(freq, m / top, 69 + 12 * ln(freq / 440.0) / LN2))
        }

        // 2. a peak that sits where a whole-number multiple of a clearly sounding lower peak would be is mostly that note's overtone,
        //    not a note of its own: it counts for much less (this is what keeps the 9th of a G string from making a G chord a Gmaj9)
        var bassFreq = Double.MAX_VALUE
        var bassPc = -1
        for (peak in peaks) {
            val nearest = peak.midi.roundToInt()
            val off = abs(peak.midi - nearest)
            if (off > 0.4) continue
            var weight = 1.0
            for (k in 2..HARMONICS) {
                val fundamental = peak.freq / k
                if (fundamental < LOW_HZ) break
                val under = peaks.any { q -> q.freq < peak.freq && abs(12 * ln(q.freq / fundamental) / LN2) < 0.35 && q.strength >= peak.strength * UNDERTONE_RATIO }
                if (under) { weight = OVERTONE_WEIGHT; break }
            }
            val pc = Math.floorMod(nearest, 12)
            // peaks in tune count fully; the weight fades towards the edge of the note; higher peaks count a little less
            val closeness = 1.0 - (off / 0.5).pow(2)
            out[pc] += peak.strength.pow(WEIGHT_POWER) * closeness * weight / (1.0 + (peak.freq / 1500.0).pow(2))
            if (peak.freq < BASS_HZ && peak.strength >= BASS_FLOOR && weight == 1.0 && peak.freq < bassFreq) { bassFreq = peak.freq; bassPc = pc }
        }
        bass = bassPc
        val strongest = out.max()
        if (strongest > 0) for (i in 0 until 12) out[i] /= strongest
        return out
    }

    private companion object {
        const val LOW_HZ = 65.0
        const val HIGH_HZ = 3000.0
        const val PEAK_FLOOR = 0.05
        const val BASS_HZ = 330.0
        const val BASS_FLOOR = 0.3
        const val HARMONICS = 12
        const val UNDERTONE_RATIO = 0.35
        const val OVERTONE_WEIGHT = 0.2
        const val WEIGHT_POWER = 0.7
        const val EPS = 1e-12
        val LN2 = ln(2.0)
    }
}

/** Names the chord that best fits twelve pitch-class strengths. */
object ChordMatcher {
    class Candidate(val name: String, val root: Int, val symbol: String, val score: Double)

    private class Template(val root: Int, val symbol: String, val vector: DoubleArray, val notes: Int, val rank: Int)

    private val templates: List<Template> by lazy {
        val list = ArrayList<Template>()
        for (root in 0 until 12) for ((rank, q) in ChordTheory.QUALITIES.withIndex()) {
            val v = DoubleArray(12)
            for (interval in q.intervals) {
                val weight = when (interval % 12) {
                    0 -> 1.0
                    3, 4, 5, 2 -> if (q.intervals.size <= 3 || interval % 12 != 2) 0.85 else 0.5
                    6, 7, 8 -> 0.8
                    9, 10, 11 -> 0.7
                    else -> 0.6
                }
                val pc = Math.floorMod(root + interval, 12)
                v[pc] = max(v[pc], weight)
            }
            list.add(Template(root, q.symbol, v, q.intervals.size, rank))
        }
        list
    }

    /** The best few chords for [chroma], best first. [bass] (a pitch class, or -1) tips a close call towards the chord whose root is the lowest note. */
    fun rank(chroma: DoubleArray, bass: Int = -1, limit: Int = 3): List<Candidate> {
        val norm = sqrt(chroma.sumOf { it * it })
        if (norm == 0.0) return emptyList()
        val scored = templates.map { t ->
            var dot = 0.0
            var tn = 0.0
            for (i in 0 until 12) { dot += chroma[i] * t.vector[i]; tn += t.vector[i] * t.vector[i] }
            var score = dot / (norm * sqrt(tn))
            // the simpler chord wins a tie: each note past three, and each step down the list of kinds, costs a little
            score -= (if (t.symbol in EXTENDED) 0.06 else 0.02 * (t.notes - 3).coerceAtLeast(0)) + 0.002 * t.rank
            if (bass >= 0) score += if (t.root == bass) 0.04 else if (t.vector[bass] > 0) 0.0 else -0.03
            Candidate(Spelling.name(t.root, t.root in FLAT_ROOTS) + t.symbol, t.root, t.symbol, score)
        }
        return scored.sortedByDescending { it.score }.take(limit)
    }

    private val FLAT_ROOTS = setOf(3, 8, 10)

    /** Chords with a ninth: a nine is only worth naming when it clearly rings, since a plain chord's overtones can look like one. */
    private val EXTENDED = setOf("add9", "9", "m9", "maj9")
}

/** The notes of a chord, for showing under its name. */
object ChordNotes {
    fun of(name: String): List<String> = ChordTheory.notes(name)
}
