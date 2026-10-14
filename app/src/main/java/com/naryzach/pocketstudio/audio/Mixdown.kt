package com.naryzach.pocketstudio.audio

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tanh

/** One layer of a mix: a 16-bit PCM WAV with its own loudness, stereo position, timing nudge, bass and treble (dB) and reverb (0..100). */
class MixSource(
    val file: File, val volume: Float = 1f, val pan: Float = 0f, val offsetMs: Int = 0,
    val bassDb: Int = 0, val trebleDb: Int = 0, val reverbPercent: Int = 0,
    /** Plays only [srcStartMs] to [srcEndMs] of the file (an end of 0 means the whole rest of it), with [edgeFadeMs] fades at both cut ends. */
    val srcStartMs: Long = 0, val srcEndMs: Long = 0, val edgeFadeMs: Int = 0,
)

/** Reads a PCM WAV frame by frame without loading it, so a long recording costs a few kilobytes of memory. */
internal class PcmReader(file: File) : Closeable {
    val info: WavInfo = Wav.info(file) ?: throw IllegalArgumentException("${file.name} is not a 16-bit WAV file")
    private val raf = RandomAccessFile(file, "r")
    private val frameBytes = info.channels * 2
    private val blockFrames = 8192
    private val buffer = ByteArray(blockFrames * frameBytes)
    private var blockStart = -1L
    private var blockCount = 0

    val channels get() = info.channels

    /** Sample [channel] of [frame] as -1..1; silence outside the file. */
    fun sample(frame: Long, channel: Int): Float {
        if (frame < 0 || frame >= info.frameCount) return 0f
        if (blockStart < 0 || frame < blockStart || frame >= blockStart + blockCount) load(frame)
        val i = ((frame - blockStart) * frameBytes + minOf(channel, info.channels - 1) * 2).toInt()
        val v = (buffer[i].toInt() and 0xFF) or (buffer[i + 1].toInt() shl 8)
        return v.toShort() / 32768f
    }

    private fun load(frame: Long) {
        blockStart = (frame / blockFrames) * blockFrames
        val want = minOf(blockFrames.toLong(), info.frameCount - blockStart).toInt()
        raf.seek(info.dataOffset + blockStart * frameBytes)
        raf.readFully(buffer, 0, want * frameBytes)
        blockCount = want
    }

    override fun close() = raf.close()
}

/** What is done to the finished mix: how loud it is, and a bass and treble control. */
data class MixTone(val masterPercent: Int = 100, val bassDb: Int = 0, val trebleDb: Int = 0) {
    val isNeutral get() = masterPercent == 100 && bassDb == 0 && trebleDb == 0
}

/** One second-order filter section (transposed direct form II). */
internal class Biquad(b0: Double, b1: Double, b2: Double, a1: Double, a2: Double) {
    private val b0f = b0.toFloat()
    private val b1f = b1.toFloat()
    private val b2f = b2.toFloat()
    private val a1f = a1.toFloat()
    private val a2f = a2.toFloat()
    private var z1 = 0f
    private var z2 = 0f

    fun process(x: Float): Float {
        val y = b0f * x + z1
        z1 = b1f * x - a1f * y + z2
        z2 = b2f * x - a2f * y
        return y
    }

    companion object {
        /** A shelf that lifts or cuts everything below [freq] by [gainDb] (RBJ audio-EQ cookbook). */
        fun lowShelf(rate: Int, freq: Double, gainDb: Double): Biquad {
            val a = Math.pow(10.0, gainDb / 40.0)
            val w0 = 2 * Math.PI * freq / rate
            val cos = Math.cos(w0)
            val alpha = Math.sin(w0) / 2 * Math.sqrt(2.0)
            val sq = 2 * Math.sqrt(a) * alpha
            val a0 = (a + 1) + (a - 1) * cos + sq
            return Biquad(
                a * ((a + 1) - (a - 1) * cos + sq) / a0, 2 * a * ((a - 1) - (a + 1) * cos) / a0, a * ((a + 1) - (a - 1) * cos - sq) / a0,
                -2 * ((a - 1) + (a + 1) * cos) / a0, ((a + 1) + (a - 1) * cos - sq) / a0,
            )
        }

        /** A shelf that lifts or cuts everything above [freq] by [gainDb]. */
        fun highShelf(rate: Int, freq: Double, gainDb: Double): Biquad {
            val a = Math.pow(10.0, gainDb / 40.0)
            val w0 = 2 * Math.PI * freq / rate
            val cos = Math.cos(w0)
            val alpha = Math.sin(w0) / 2 * Math.sqrt(2.0)
            val sq = 2 * Math.sqrt(a) * alpha
            val a0 = (a + 1) - (a - 1) * cos + sq
            return Biquad(
                a * ((a + 1) + (a - 1) * cos + sq) / a0, -2 * a * ((a - 1) + (a + 1) * cos) / a0, a * ((a + 1) + (a - 1) * cos - sq) / a0,
                2 * ((a - 1) - (a + 1) * cos) / a0, ((a + 1) - (a - 1) * cos - sq) / a0,
            )
        }
    }
}

/** The mix's bass (below 200 Hz) and treble (above 4 kHz) knobs, on both channels. A knob at zero costs nothing. */
class ToneControl(rate: Int, bassDb: Int, trebleDb: Int) {
    private val lowL = if (bassDb != 0) Biquad.lowShelf(rate, 200.0, bassDb.toDouble()) else null
    private val lowR = if (bassDb != 0) Biquad.lowShelf(rate, 200.0, bassDb.toDouble()) else null
    private val highL = if (trebleDb != 0) Biquad.highShelf(rate, 4000.0, trebleDb.toDouble()) else null
    private val highR = if (trebleDb != 0) Biquad.highShelf(rate, 4000.0, trebleDb.toDouble()) else null
    val isActive get() = lowL != null || highL != null

    fun process(left: FloatArray, right: FloatArray, count: Int) {
        for (i in 0 until count) {
            var l = left[i]
            var r = right[i]
            if (lowL != null) { l = lowL.process(l); r = lowR!!.process(r) }
            if (highL != null) { l = highL.process(l); r = highR!!.process(r) }
            left[i] = l
            right[i] = r
        }
    }
}

object Mixdown {
    /** Mixes are rendered at one fixed rate, whatever the layers were recorded at. */
    const val RATE = 48000
    private const val BLOCK = 4096

    /** How long a reverb is allowed to ring on after the last layer ends. */
    private const val TAIL_SECONDS = 2

    /**
     * Sums [sources] into a stereo WAV at [out]. Positive offsets start a layer later and negative ones cut off its beginning, so
     * time zero is always the start of the file. Returns false when there was nothing to mix.
     *
     * @param reverbPercent 0 (dry) .. 100
     * @param tone loudness, bass and treble of the finished mix
     */
    fun render(sources: List<MixSource>, out: File, reverbPercent: Int = 0, tone: MixTone = MixTone(), onProgress: (Float) -> Unit = {}): Boolean {
        val tracks = ArrayList<Track>()
        try {
            for (s in sources) {
                val reader = runCatching { PcmReader(s.file) }.getOrNull() ?: continue
                if (reader.info.frameCount == 0L) { reader.close(); continue }
                val fileRate = reader.info.sampleRate
                val from = (s.srcStartMs.coerceAtLeast(0) * fileRate / 1000).coerceAtMost(reader.info.frameCount)
                val to = if (s.srcEndMs > 0) (s.srcEndMs * fileRate / 1000).coerceIn(from, reader.info.frameCount) else reader.info.frameCount
                if (to <= from) { reader.close(); continue }
                val start = s.offsetMs.toLong() * RATE / 1000
                val length = (to - from) * RATE / fileRate
                val cut = from > 0 || to < reader.info.frameCount
                val fade = if (cut || s.edgeFadeMs > 0) s.edgeFadeMs * RATE / 1000 else 0
                tracks.add(Track(reader, s.volume, s.pan, start, start + length, s.bassDb, s.trebleDb, s.reverbPercent, from, fade))
            }
            if (tracks.isEmpty()) return false

            val reverb = if (reverbPercent > 0) Reverb(RATE, reverbPercent / 100f) else null
            val toneControl = ToneControl(RATE, tone.bassDb, tone.trebleDb).takeIf { it.isActive }
            val master = tone.masterPercent.coerceIn(0, 150) / 100f
            val total = tracks.maxOf { it.finish }.coerceAtLeast(1L) + if (reverb != null) RATE.toLong() * TAIL_SECONDS else 0L

            val left = FloatArray(BLOCK)
            val right = FloatArray(BLOCK)
            val pcm = ShortArray(BLOCK * 2)
            WavWriter(out, RATE, 2).use { writer ->
                var block = 0L
                while (block < total) {
                    val n = minOf(BLOCK.toLong(), total - block).toInt()
                    left.fill(0f, 0, n); right.fill(0f, 0, n)
                    for (t in tracks) t.addTo(block, n, left, right)
                    reverb?.process(left, right, n)
                    toneControl?.process(left, right, n)
                    for (i in 0 until n) {
                        pcm[2 * i] = toPcm(left[i] * master)
                        pcm[2 * i + 1] = toPcm(right[i] * master)
                    }
                    writer.write(pcm, n * 2)
                    block += n
                    onProgress(block.toFloat() / total)
                }
            }
            return true
        } finally {
            tracks.forEach { runCatching { it.reader.close() } }
        }
    }

    /** Leaves normal levels alone and eases anything above 0.8 towards full scale, so several loud layers never hard-clip. */
    internal fun softLimit(x: Float): Float {
        val a = abs(x)
        return if (a <= 0.8f) x else Math.signum(x) * (0.8f + 0.2f * tanh((a - 0.8f) / 0.2f))
    }

    private fun toPcm(x: Float): Short = (softLimit(x) * 32767f).toInt().coerceIn(-32768, 32767).toShort()

    private class Track(
        val reader: PcmReader, volume: Float, pan: Float, val start: Long, val end: Long,
        bassDb: Int = 0, trebleDb: Int = 0, reverbPercent: Int = 0,
        private val srcOffset: Long = 0, private val fadeFrames: Int = 0,
    ) {
        private val stereo = reader.channels >= 2
        private val rate = reader.info.sampleRate
        // this layer's own tone and reverb, applied to it alone before it joins the others
        private val tone = ToneControl(RATE, bassDb, trebleDb).takeIf { it.isActive }
        private val room = if (reverbPercent > 0) Reverb(RATE, reverbPercent.coerceIn(0, 100) / 100f) else null
        private val scratchL = if (tone != null || room != null) FloatArray(BLOCK) else null
        private val scratchR = if (tone != null || room != null) FloatArray(BLOCK) else null

        /** Where the layer's sound stops, a reverb's tail included. */
        val finish: Long = end + if (room != null) RATE.toLong() * TAIL_SECONDS else 0L
        // a mono layer is placed with a constant-power pan; a stereo one keeps its width and is balanced
        private val gainL: Float
        private val gainR: Float

        init {
            val p = pan.coerceIn(-1f, 1f)
            if (stereo) {
                gainL = volume * (if (p > 0) 1f - p else 1f)
                gainR = volume * (if (p < 0) 1f + p else 1f)
            } else {
                val angle = (p + 1f) * Math.PI.toFloat() / 4f
                gainL = volume * cos(angle)
                gainR = volume * sin(angle)
            }
        }

        fun addTo(blockStart: Long, count: Int, left: FloatArray, right: FloatArray) {
            if (scratchL == null || scratchR == null) { mixInto(blockStart, count, left, right); return }
            if (blockStart >= finish) return
            scratchL.fill(0f, 0, count); scratchR.fill(0f, 0, count)
            mixInto(blockStart, count, scratchL, scratchR)
            tone?.process(scratchL, scratchR, count)
            room?.process(scratchL, scratchR, count)
            for (i in 0 until count) { left[i] += scratchL[i]; right[i] += scratchR[i] }
        }

        private fun mixInto(blockStart: Long, count: Int, left: FloatArray, right: FloatArray) {
            val from = maxOf(blockStart, start)
            val to = minOf(blockStart + count, end)
            for (o in from until to) {
                val pos = (o - start).toDouble() * rate / RATE + srcOffset
                val i0 = floor(pos).toLong()
                val frac = (pos - i0).toFloat()
                val l0 = reader.sample(i0, 0)
                val l1 = reader.sample(i0 + 1, 0)
                val l = l0 + (l1 - l0) * frac
                val r = if (stereo) { val r0 = reader.sample(i0, 1); val r1 = reader.sample(i0 + 1, 1); r0 + (r1 - r0) * frac } else l
                val idx = (o - blockStart).toInt()
                // a short fade at each cut edge, so a clip never starts or stops with a click
                val edge = if (fadeFrames > 0) minOf(1f, minOf(o - start, end - 1 - o).toFloat() / fadeFrames) else 1f
                left[idx] += l * gainL * edge
                right[idx] += r * gainR * edge
            }
        }
    }
}

/**
 * A small plate-style reverb (eight comb filters and four all-pass filters per side, after the classic Freeverb layout). [amount] is the
 * single knob: 0 leaves the sound alone, 1 is a wash.
 */
class Reverb(sampleRate: Int, private val amount: Float) {
    private class Comb(val buffer: FloatArray) {
        var index = 0
        var store = 0f
        fun process(input: Float, feedback: Float, damp: Float): Float {
            val out = buffer[index]
            store = out * (1f - damp) + store * damp
            buffer[index] = input + store * feedback
            if (++index >= buffer.size) index = 0
            return out
        }
    }

    private class AllPass(val buffer: FloatArray) {
        var index = 0
        fun process(input: Float): Float {
            val held = buffer[index]
            val out = held - input
            buffer[index] = input + held * 0.5f
            if (++index >= buffer.size) index = 0
            return out
        }
    }

    private val scale = sampleRate / 44100f
    private fun size(n: Int, spread: Int) = ((n + spread) * scale).toInt()
    private val combsL = COMBS.map { Comb(FloatArray(size(it, 0))) }
    private val combsR = COMBS.map { Comb(FloatArray(size(it, SPREAD))) }
    private val allL = ALLPASS.map { AllPass(FloatArray(size(it, 0))) }
    private val allR = ALLPASS.map { AllPass(FloatArray(size(it, SPREAD))) }

    private val feedback = 0.80f + 0.06f * amount
    private val damp = 0.25f
    private val wet = amount * 2.5f
    private val dry = 1f - 0.25f * amount

    fun process(left: FloatArray, right: FloatArray, count: Int) {
        for (i in 0 until count) {
            val input = (left[i] + right[i]) * 0.015f
            var outL = 0f
            var outR = 0f
            for (c in combsL) outL += c.process(input, feedback, damp)
            for (c in combsR) outR += c.process(input, feedback, damp)
            for (a in allL) outL = a.process(outL)
            for (a in allR) outR = a.process(outR)
            left[i] = left[i] * dry + outL * wet
            right[i] = right[i] * dry + outR * wet
        }
    }

    private companion object {
        val COMBS = listOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val ALLPASS = listOf(556, 441, 341, 225)
        const val SPREAD = 23
    }
}
