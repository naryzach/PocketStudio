package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.MixSource
import com.naryzach.pocketstudio.audio.MixTone
import com.naryzach.pocketstudio.audio.Mixdown
import com.naryzach.pocketstudio.audio.PcmReader
import com.naryzach.pocketstudio.audio.ToneControl
import com.naryzach.pocketstudio.audio.WavWriter
import com.naryzach.pocketstudio.data.backup.ManifestCodec
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.music.ChordTheory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class MixOptionsTest {
    private val rate = 48000

    /** The gain in dB that the bass and treble knobs give a sine of [hz], measured in the steady state. */
    private fun gainDb(hz: Double, bass: Int, treble: Int): Double {
        val n = rate
        val left = FloatArray(n) { (0.2 * sin(2 * PI * hz * it / rate)).toFloat() }
        val right = left.copyOf()
        ToneControl(rate, bass, treble).process(left, right, n)
        fun rms(a: FloatArray) = sqrt((n / 2 until n).sumOf { (a[it] * a[it]).toDouble() } / (n / 2))
        return 20 * log10(rms(left) / (0.2 / sqrt(2.0)))
    }

    @Test
    fun bassBoostLiftsLowNotesAndLeavesTheMiddleAlone() {
        assertEquals(12.0, gainDb(60.0, bass = 12, treble = 0), 1.0)
        assertEquals(6.0, gainDb(100.0, bass = 6, treble = 0), 1.0)
        assertEquals(0.0, gainDb(1000.0, bass = 12, treble = 0), 1.0)
        assertEquals(0.0, gainDb(8000.0, bass = 12, treble = 0), 0.5)
    }

    @Test
    fun trebleBoostLiftsHighNotesAndLeavesTheMiddleAlone() {
        assertEquals(12.0, gainDb(10000.0, bass = 0, treble = 12), 1.0)
        assertEquals(0.0, gainDb(1000.0, bass = 0, treble = 12), 1.0)
        assertEquals(0.0, gainDb(100.0, bass = 0, treble = 12), 0.5)
    }

    @Test
    fun cuttingWorksToo() {
        assertEquals(-12.0, gainDb(60.0, bass = -12, treble = 0), 1.0)
        assertEquals(-9.0, gainDb(12000.0, bass = 0, treble = -9), 1.5)
    }

    @Test
    fun flatKnobsDoNothingAtAll() {
        assertTrue(!ToneControl(rate, 0, 0).isActive)
        assertEquals(0.0, gainDb(440.0, 0, 0), 1e-6)
    }

    private fun sineFile(dir: File, amplitude: Double): File {
        val f = File(dir, "sine.wav")
        WavWriter(f, rate, 1).use { w ->
            val pcm = ShortArray(rate) { (amplitude * 32767 * sin(2 * PI * 440 * it / rate)).toInt().toShort() }
            w.write(pcm, pcm.size)
        }
        return f
    }

    private fun peakOf(file: File): Float {
        PcmReader(file).use { r ->
            var peak = 0f
            for (i in 0 until r.info.frameCount) peak = maxOf(peak, kotlin.math.abs(r.sample(i, 0)))
            return peak
        }
    }

    @Test
    fun theMasterLevelScalesTheWholeMix() {
        val dir = createTempDir("mix")
        try {
            val src = MixSource(sineFile(dir, 0.4))
            val full = File(dir, "full.wav")
            val half = File(dir, "half.wav")
            val louder = File(dir, "loud.wav")
            assertTrue(Mixdown.render(listOf(src), full, 0, MixTone(100)))
            assertTrue(Mixdown.render(listOf(src), half, 0, MixTone(50)))
            assertTrue(Mixdown.render(listOf(src), louder, 0, MixTone(150)))
            // (a centered mono layer sits 3 dB down on each side, so compare with the 100% render rather than the source)
            val reference = peakOf(full)
            assertEquals(0.4f * 0.7071f, reference, 0.02f)
            assertEquals(0.5f, peakOf(half) / reference, 0.02f)
            assertEquals(1.5f, peakOf(louder) / reference, 0.03f)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun theBassKnobChangesWhatIsRendered() {
        val dir = createTempDir("mix")
        try {
            val low = File(dir, "low.wav")
            WavWriter(low, rate, 1).use { w ->
                val pcm = ShortArray(rate) { (0.2 * 32767 * sin(2 * PI * 80 * it / rate)).toInt().toShort() }
                w.write(pcm, pcm.size)
            }
            val flat = File(dir, "flat.wav")
            val boosted = File(dir, "boost.wav")
            Mixdown.render(listOf(MixSource(low)), flat, 0, MixTone())
            Mixdown.render(listOf(MixSource(low)), boosted, 0, MixTone(bassDb = 9))
            assertTrue(peakOf(boosted) > 2f * peakOf(flat))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun theMixSettingsAreBackedUpAndOldBackupsStillOpen() {
        val idea = IdeaEntity("i", "Song", "", "", 0, "", false, 1, 2, null).copy(mixMaster = 120, mixBass = 4, mixTreble = -3)
        val back = ManifestCodec.decode(ManifestCodec.encode(ManifestCodec.build(listOf(idea), emptyList(), emptyList(), emptyMap(), now = 1)))
        assertEquals(120, back.ideas.single().mixMaster)
        assertEquals(4, back.ideas.single().mixBass)
        assertEquals(-3, back.ideas.single().mixTreble)
        val old = ManifestCodec.decode("""{"format":3,"exportedAt":1,"ideas":[{"id":"x","title":"T","createdAt":1,"updatedAt":2}]}""")
        assertEquals(100, old.ideas.single().mixMaster)
        assertEquals(0, old.ideas.single().mixBass)
        assertEquals(0, old.ideas.single().mixTreble)
    }

    private fun sineOf(dir: File, name: String, hz: Double, amplitude: Double, seconds: Int = 1): File {
        val f = File(dir, name)
        WavWriter(f, rate, 1).use { w ->
            val pcm = ShortArray(rate * seconds) { (amplitude * 32767 * sin(2 * PI * hz * it / rate)).toInt().toShort() }
            w.write(pcm, pcm.size)
        }
        return f
    }

    @Test
    fun eachLayerCanHaveItsOwnBassWithoutChangingTheOthers() {
        val dir = createTempDir("mix")
        try {
            val low = sineOf(dir, "low.wav", 80.0, 0.2)
            val mid = sineOf(dir, "mid.wav", 1000.0, 0.2)
            val flat = File(dir, "flat.wav")
            val boosted = File(dir, "boost.wav")
            Mixdown.render(listOf(MixSource(low), MixSource(mid)), flat)
            Mixdown.render(listOf(MixSource(low, bassDb = 9), MixSource(mid)), boosted)
            // the peak is the two sines lined up at best; compare each layer on its own to see which one moved
            val onlyLowFlat = File(dir, "l0.wav"); val onlyLowBoost = File(dir, "l1.wav")
            Mixdown.render(listOf(MixSource(low)), onlyLowFlat)
            Mixdown.render(listOf(MixSource(low, bassDb = 9)), onlyLowBoost)
            assertTrue(peakOf(onlyLowBoost) > 2f * peakOf(onlyLowFlat))
            val onlyMidFlat = File(dir, "m0.wav"); val onlyMidBoost = File(dir, "m1.wav")
            Mixdown.render(listOf(MixSource(mid)), onlyMidFlat)
            Mixdown.render(listOf(MixSource(mid, bassDb = 9)), onlyMidBoost)
            assertEquals(1f, peakOf(onlyMidBoost) / peakOf(onlyMidFlat), 0.25f) // a mid note hardly feels the bass knob (a shelf has a gentle slope)
            assertTrue(peakOf(boosted) > peakOf(flat))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun aLayersOwnTrebleCutQuietensTheHighNotes() {
        val dir = createTempDir("mix")
        try {
            val high = sineOf(dir, "high.wav", 10000.0, 0.4)
            val a = File(dir, "a.wav"); val b = File(dir, "b.wav")
            Mixdown.render(listOf(MixSource(high)), a)
            Mixdown.render(listOf(MixSource(high, trebleDb = -12)), b)
            assertTrue(peakOf(b) < 0.4f * peakOf(a))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun aLayersOwnReverbRingsOnAfterItEndsAndLeavesOthersDry() {
        val dir = createTempDir("mix")
        try {
            val click = File(dir, "click.wav")
            WavWriter(click, rate, 1).use { w -> val pcm = ShortArray(rate / 2) { if (it < 200) 20000 else 0 }; w.write(pcm, pcm.size) }
            val dry = File(dir, "dry.wav"); val wet = File(dir, "wet.wav")
            Mixdown.render(listOf(MixSource(click)), dry)
            Mixdown.render(listOf(MixSource(click, reverbPercent = 60)), wet)
            val dryInfo = com.naryzach.pocketstudio.audio.Wav.info(dry)!!
            val wetInfo = com.naryzach.pocketstudio.audio.Wav.info(wet)!!
            assertTrue("the room's tail makes the file longer", wetInfo.durationMs > dryInfo.durationMs + 1500)
            // after the click has ended there is still sound in the wet render, and none in the dry one
            fun tailEnergy(f: File): Double = PcmReader(f).use { r ->
                var sum = 0.0
                for (i in (rate * 0.6).toLong() until minOf(r.info.frameCount, (rate * 1.5).toLong())) { val v = r.sample(i, 0); sum += v * v }
                sum
            }
            assertEquals(0.0, tailEnergy(dry), 1e-9)
            assertTrue(tailEnergy(wet) > 1e-4)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun aTakesOwnToneAndReverbAreBackedUpAndOldBackupsStillOpen() {
        val take = TakeEntity("t", "i", "t.wav", "Take 1", "", 1000, 100, 48000, 1, "", false, 5).copy(bass = 6, treble = -4, reverb = 35)
        val idea = IdeaEntity("i", "Song", "", "", 0, "", false, 1, 2, null)
        val back = ManifestCodec.decode(ManifestCodec.encode(ManifestCodec.build(listOf(idea), listOf(take), emptyList(), emptyMap(), now = 1)))
        val t = back.ideas.single().takes.single()
        assertEquals(6, t.bass); assertEquals(-4, t.treble); assertEquals(35, t.reverb)
        val old = ManifestCodec.decode("""{"format":3,"exportedAt":1,"ideas":[{"id":"x","title":"T","createdAt":1,"updatedAt":2,"takes":[{"id":"t","fileName":"a.wav","label":"A","note":"","durationMs":1,"sizeBytes":1,"sampleRate":48000,"channels":1,"createdAt":1}]}]}""")
        val ot = old.ideas.single().takes.single()
        assertEquals(0, ot.bass); assertEquals(0, ot.treble); assertEquals(0, ot.reverb)
    }

    @Test
    fun chordsAreNamedFromTheKeysHeld() {
        assertEquals("C", ChordTheory.identifyMidi(listOf(60, 64, 67)))
        assertEquals("Am7", ChordTheory.identifyMidi(listOf(57, 60, 64, 67)))
        assertEquals("C/E", ChordTheory.identifyMidi(listOf(64, 67, 72)))
        assertEquals("G", ChordTheory.identifyMidi(listOf(67, 71, 74, 79)))
        assertEquals("Dm", ChordTheory.identifyMidi(listOf(62, 65, 69)))
        assertEquals("C5", ChordTheory.identifyMidi(listOf(48, 55, 60)))
        assertEquals("Bb", ChordTheory.identifyMidi(listOf(58, 62, 65)))
        // the order they are given in doesn't matter, only the pitches
        assertEquals("C", ChordTheory.identifyMidi(listOf(67, 60, 64)))
        assertNull(ChordTheory.identifyMidi(listOf(60)))
        assertNull(ChordTheory.identifyMidi(emptyList()))
    }
}
