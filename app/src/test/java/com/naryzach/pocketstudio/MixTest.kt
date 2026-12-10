package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.Latency
import com.naryzach.pocketstudio.audio.Mixdown
import com.naryzach.pocketstudio.audio.MixSource
import com.naryzach.pocketstudio.audio.Reverb
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.audio.WavEdit
import com.naryzach.pocketstudio.audio.WavWriter
import com.naryzach.pocketstudio.ui.components.formatDuration
import com.naryzach.pocketstudio.ui.components.formatPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class MixTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A WAV where [f] gives the sample (-1..1) for (frame, channel). */
    private fun wav(name: String, frames: Int, rate: Int = 48000, channels: Int = 1, f: (Int, Int) -> Float): File {
        val file = File(tmp.root, name)
        WavWriter(file, rate, channels).use { w ->
            val pcm = ShortArray(frames * channels) { (f(it / channels, it % channels) * 32767f).toInt().toShort() }
            w.write(pcm, pcm.size)
        }
        return file
    }

    private fun sine(hz: Double, amp: Float, rate: Int = 48000) = { i: Int, _: Int -> (amp * sin(2 * PI * hz * i / rate)).toFloat() }

    /** All samples of a 16-bit WAV as an interleaved array. */
    private fun read(file: File): ShortArray {
        val info = Wav.info(file)!!
        val bytes = ByteArray(info.dataBytes.toInt())
        RandomAccessFile(file, "r").use { it.seek(info.dataOffset); it.readFully(bytes) }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return ShortArray(bytes.size / 2) { bb.short }
    }

    private fun peak(samples: ShortArray, channel: Int, channels: Int = 2): Float =
        samples.filterIndexed { i, _ -> i % channels == channel }.maxOf { abs(it.toInt()) } / 32767f

    private fun out() = File(tmp.root, "mix.wav")

    @Test
    fun layersAreSummedIntoOneStereoFile() {
        val a = wav("a.wav", 48000, f = sine(220.0, 0.2f))
        val b = wav("b.wav", 48000, f = sine(220.0, 0.2f))
        assertTrue(Mixdown.render(listOf(MixSource(a), MixSource(b)), out()))
        val info = Wav.info(out())!!
        assertEquals(48000, info.sampleRate)
        assertEquals(2, info.channels)
        assertEquals(1000L, info.durationMs)
        // each mono layer is 0.707 per side at center; two in phase add up to about 0.283
        val s = read(out())
        assertEquals(0.283f, peak(s, 0), 0.01f)
        assertEquals(peak(s, 0), peak(s, 1), 0.001f)
    }

    @Test
    fun panPlacesALayerBetweenTheSpeakers() {
        val a = wav("a.wav", 4800, f = sine(300.0, 0.5f))
        render(MixSource(a, pan = -1f)).let { assertEquals(0.5f, peak(it, 0), 0.01f); assertEquals(0f, peak(it, 1), 0.01f) }
        render(MixSource(a, pan = 1f)).let { assertEquals(0f, peak(it, 0), 0.01f); assertEquals(0.5f, peak(it, 1), 0.01f) }
        render(MixSource(a, pan = 0f)).let { assertEquals(peak(it, 0), peak(it, 1), 0.001f) }
    }

    @Test
    fun volumeScalesALayer() {
        val a = wav("a.wav", 4800, f = sine(300.0, 0.4f))
        val full = peak(render(MixSource(a, volume = 1f, pan = -1f)), 0)
        val half = peak(render(MixSource(a, volume = 0.5f, pan = -1f)), 0)
        assertEquals(full / 2, half, 0.01f)
        assertEquals(0f, peak(render(MixSource(a, volume = 0f)), 0), 0.001f)
    }

    @Test
    fun aPositiveOffsetStartsALayerLaterAndANegativeOneCutsItsStart() {
        val one = wav("one.wav", 48000, f = sine(440.0, 0.3f))
        // the second layer starts half a second in, so the mix runs 1.5 s
        assertTrue(Mixdown.render(listOf(MixSource(one), MixSource(one, offsetMs = 500)), out()))
        assertEquals(1500L, Wav.info(out())!!.durationMs)
        val s = read(out())
        // before 500 ms only the first layer is playing: 0.3 * 0.707 = 0.21; with both, it can reach about 0.42
        val early = s.take(2 * 20000).map { abs(it.toInt()) }.max() / 32767f
        val late = s.drop(2 * 26000).take(2 * 20000).map { abs(it.toInt()) }.max() / 32767f
        assertTrue("early $early", early < 0.25f)
        assertTrue("late $late", late > 0.3f)

        // shifted earlier by half a second: the first half second is gone
        assertTrue(Mixdown.render(listOf(MixSource(one, offsetMs = -500)), out()))
        assertEquals(500L, Wav.info(out())!!.durationMs)
    }

    @Test
    fun aLayerRecordedAtAnotherSampleRateKeepsItsPitch() {
        val src = wav("cd.wav", 44100, rate = 44100, f = sine(440.0, 0.5f, rate = 44100))
        assertTrue(Mixdown.render(listOf(MixSource(src, pan = -1f)), out()))
        val info = Wav.info(out())!!
        assertEquals(48000, info.sampleRate)
        assertEquals(1000L, info.durationMs)
        // 440 Hz for one second has 440 rising zero crossings, whatever the rate
        val left = read(out()).filterIndexed { i, _ -> i % 2 == 0 }
        var crossings = 0
        for (i in 1 until left.size) if (left[i - 1] < 0 && left[i] >= 0) crossings++
        assertEquals(440.0, crossings.toDouble(), 3.0)
    }

    @Test
    fun aStereoLayerKeepsItsWidth() {
        val st = wav("st.wav", 4800, channels = 2) { i, c -> if (c == 0) 0.5f * sin(2 * PI * 300 * i / 48000).toFloat() else 0f }
        val s = render(MixSource(st))
        assertEquals(0.5f, peak(s, 0), 0.01f)
        assertEquals(0f, peak(s, 1), 0.01f)
    }

    @Test
    fun missingOrBrokenFilesAreSkippedAndAnEmptyMixIsRefused() {
        val good = wav("good.wav", 4800, f = sine(300.0, 0.3f))
        val notAudio = File(tmp.root, "x.wav").apply { writeText("this is not a wave file at all, sorry about that") }
        assertFalse(Mixdown.render(emptyList(), out()))
        assertFalse(Mixdown.render(listOf(MixSource(File(tmp.root, "nope.wav")), MixSource(notAudio)), out()))
        assertTrue(Mixdown.render(listOf(MixSource(notAudio), MixSource(good)), out()))
        assertEquals(100L, Wav.info(out())!!.durationMs)
    }

    @Test
    fun manyLoudLayersAreEasedInsteadOfClipped() {
        val loud = wav("loud.wav", 4800, f = sine(300.0, 0.9f))
        val layers = List(5) { MixSource(loud, pan = -1f) }
        assertTrue(Mixdown.render(layers, out()))
        val s = read(out())
        val maxLeft = peak(s, 0)
        assertTrue("never above full scale", maxLeft <= 1f)
        assertTrue("but still loud", maxLeft > 0.95f)
        // the limiter leaves quiet material alone and is monotonic
        assertEquals(0.5f, Mixdown.softLimit(0.5f), 0.0001f)
        assertTrue(Mixdown.softLimit(0.9f) < Mixdown.softLimit(1.2f))
        assertTrue(Mixdown.softLimit(2f) <= 1f)
    }

    @Test
    fun theReverbLeavesTheSoundAloneAtZeroAndRingsOnAtFull() {
        val dryIn = FloatArray(4800) { if (it == 0) 1f else 0f }
        val zero = Reverb(48000, 0f)
        val l0 = dryIn.copyOf(); val r0 = dryIn.copyOf()
        zero.process(l0, r0, 4800)
        assertEquals(1f, l0[0], 0.0001f)
        assertTrue("silent after the click", (1 until 4800).all { abs(l0[it]) < 0.0001f })

        // an impulse through a full reverb leaves a tail long after the click itself
        val full = Reverb(48000, 1f)
        val l = FloatArray(96000); val r = FloatArray(96000)
        l[0] = 1f; r[0] = 1f
        full.process(l, r, 96000)
        val tail = (4800 until 48000).sumOf { abs(l[it].toDouble()) }
        assertTrue("tail energy $tail", tail > 0.5)
        assertTrue("it decays", (90000 until 96000).sumOf { abs(l[it].toDouble()) } < tail / 20)
    }

    @Test
    fun theReverbStaysStableOnLongLoudSound() {
        val reverb = Reverb(48000, 1f)
        val l = FloatArray(48000 * 5) { 0.5f * sin(2 * PI * 200 * it / 48000).toFloat() }
        val r = l.copyOf()
        reverb.process(l, r, l.size)
        assertTrue("finite", l.all { it.isFinite() })
        assertTrue("bounded", l.maxOf { abs(it) } < 4f)
        // a full reverb must not make the sound much louder or quieter than it was: dry RMS of this tone is 0.354
        val lastSecond = l.takeLast(48000)
        val rms = Math.sqrt(lastSecond.sumOf { (it * it).toDouble() } / lastSecond.size)
        assertTrue("level after reverb: $rms", rms in 0.25..0.9)
    }

    @Test
    fun aMixWithReverbRingsOutBeyondTheLastLayer() {
        val a = wav("a.wav", 48000, f = sine(300.0, 0.3f))
        assertTrue(Mixdown.render(listOf(MixSource(a)), out(), reverbPercent = 50))
        assertEquals(3000L, Wav.info(out())!!.durationMs)
        assertTrue(Mixdown.render(listOf(MixSource(a)), out(), reverbPercent = 0))
        assertEquals(1000L, Wav.info(out())!!.durationMs)
    }

    private fun render(vararg sources: MixSource): ShortArray {
        assertTrue(Mixdown.render(sources.toList(), out()))
        return read(out())
    }

    // ---- trimming

    @Test
    fun trimmingKeepsTheChosenPartAndLeavesTheOriginalAlone() {
        val src = wav("src.wav", 48000) { i, _ -> i / 48000f * 0.5f } // a ramp: the value says where you are
        val before = src.readBytes().contentHashCode()
        val dst = File(tmp.root, "cut.wav")
        val ms = WavEdit.trim(src, dst, 250, 750)
        assertEquals(500L, ms)
        assertEquals(500L, Wav.info(dst)!!.durationMs)
        val s = read(dst)
        assertEquals(24000, s.size)
        assertEquals(0.125f, s[0] / 32767f, 0.002f)   // 250 ms into the ramp
        assertEquals(0.375f, s.last() / 32767f, 0.003f) // 750 ms
        assertEquals(before, src.readBytes().contentHashCode())
    }

    @Test
    fun fadesRampTheEdgesWithoutTouchingTheMiddle() {
        val src = wav("flat.wav", 48000) { _, _ -> 0.5f }
        val dst = File(tmp.root, "fade.wav")
        WavEdit.trim(src, dst, 0, 1000, fadeInMs = 100, fadeOutMs = 200)
        val s = read(dst)
        assertEquals(0f, s[0] / 32767f, 0.001f)
        assertEquals(0.25f, s[2400] / 32767f, 0.01f)    // halfway through the 100 ms fade-in
        assertEquals(0.5f, s[24000] / 32767f, 0.001f)   // the middle is untouched
        assertTrue(abs(s.last() / 32767f) < 0.001f)
        assertEquals(0.25f, s[s.size - 1 - 4800] / 32767f, 0.01f) // halfway through the 200 ms fade-out
    }

    @Test
    fun trimmingWorksOnStereoAndRefusesEmptyRanges() {
        val st = wav("st.wav", 48000, channels = 2) { _, c -> if (c == 0) 0.4f else -0.4f }
        val dst = File(tmp.root, "st-cut.wav")
        assertEquals(100L, WavEdit.trim(st, dst, 0, 100))
        val s = read(dst)
        assertEquals(2, Wav.info(dst)!!.channels)
        assertEquals(0.4f, s[0] / 32767f, 0.001f)
        assertEquals(-0.4f, s[1] / 32767f, 0.001f)
        assertNull(WavEdit.trim(st, dst, 500, 500))
        assertNull(WavEdit.trim(st, dst, 900, 100))
        assertNull(WavEdit.trim(File(tmp.root, "missing.wav"), dst, 0, 100))
        assertNotNull(WavEdit.trim(st, dst, 0, 5000)) // an end past the file just means "to the end"
        assertEquals(1000L, Wav.info(dst)!!.durationMs)
    }

    // ---- latency measurement

    @Test
    fun theClickIsFoundAboveTheBackgroundNoise() {
        val random = java.util.Random(3)
        val samples = ShortArray(24000) { (random.nextInt(201) - 100).toShort() } // quiet room noise
        for (i in 0 until 400) samples[9000 + i] = (sin(2 * PI * 2000 * i / 48000) * 30000).toInt().toShort()
        // playing started at frame 4000; the click shows up 5000 frames later
        // (a sine starts at zero, so the first clearly loud sample is a moment after the click begins)
        val found = Latency.onset(samples, 4000)
        assertTrue("onset $found", found in 9000..9010)
    }

    @Test
    fun noiseAloneOrSilenceIsNotMistakenForTheClick() {
        val random = java.util.Random(5)
        assertEquals(-1, Latency.onset(ShortArray(24000) { (random.nextInt(401) - 200).toShort() }, 4000))
        assertEquals(-1, Latency.onset(ShortArray(24000), 4000))
        assertEquals(-1, Latency.onset(ShortArray(100), 0))
        assertEquals(-1, Latency.onset(ShortArray(100), 500))
    }

    @Test
    fun aLoudRoomRaisesTheBarForTheClick() {
        // background at about 5000: a click of 9000 is not "4x louder", so it is not accepted
        val samples = ShortArray(24000) { if (it % 2 == 0) 5000 else -5000 }
        for (i in 9000 until 9100) samples[i] = 9000
        assertEquals(-1, Latency.onset(samples, 4000))
    }

    @Test
    fun theMiddleResultIgnoresAStrayOne() {
        assertEquals(42, Latency.median(listOf(40, 42, 300)))
        assertEquals(42, Latency.median(listOf(300, 42, 40)))
        assertEquals(41, Latency.median(listOf(40, 41)))
    }

    @Test
    fun shortClipsShowTenthsAndLongOnesDoNot() {
        assertEquals("0:00.5", formatDuration(593))
        assertEquals("0:01.0", formatDuration(1000))
        assertEquals("0:09.9", formatDuration(9990))
        assertEquals("0:10", formatDuration(10_000))
        assertEquals("1:05", formatDuration(65_000))
        assertEquals("0:00.0", formatDuration(0))
        // the playhead is written like the length it is measured against
        assertEquals("0:03.2", formatPosition(3200, 9000))
        assertEquals("0:03", formatPosition(3200, 23_000))
    }

    @Test
    fun fadeGainShapes() {
        assertEquals(0f, WavEdit.fadeGain(0, 1000, 100, 100), 0.0001f)
        assertEquals(0.5f, WavEdit.fadeGain(50, 1000, 100, 100), 0.0001f)
        assertEquals(1f, WavEdit.fadeGain(500, 1000, 100, 100), 0.0001f)
        assertEquals(0f, WavEdit.fadeGain(999, 1000, 100, 100), 0.0001f)
        assertEquals(1f, WavEdit.fadeGain(0, 1000, 0, 0), 0.0001f)
    }
}
