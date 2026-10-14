package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.Peaks
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.audio.WavWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class WavTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun sine(frames: Int, amplitude: Int, rate: Int = 48000) =
        ShortArray(frames) { (sin(2 * PI * 440 * it / rate) * amplitude).toInt().toShort() }

    @Test
    fun aRecordingReadsBackWithTheRightFormatAndLength() {
        val f = tmp.newFile("a.wav")
        WavWriter(f, 48000, 1).use { w -> val s = sine(48000, 10000); w.write(s, s.size) }
        val info = Wav.info(f)!!
        assertEquals(48000, info.sampleRate)
        assertEquals(1, info.channels)
        assertEquals(16, info.bitsPerSample)
        assertEquals(48000L, info.frameCount)
        assertEquals(1000L, info.durationMs)
        assertEquals(44L + 96000L, f.length())
    }

    @Test
    fun aFileWhoseHeaderWasNeverFinishedIsStillRecoverable() {
        // the app was killed mid-recording: header says 0 bytes of data but the samples are there
        val f = tmp.newFile("crashed.wav")
        f.writeBytes(Wav.header(44100, 1, 0) + ByteArray(88200))
        val info = Wav.info(f)!!
        assertEquals(88200L, info.dataBytes)
        assertEquals(1000L, info.durationMs)
    }

    @Test
    fun flushingTheHeaderMakesAFileReadableBeforeItIsClosed() {
        val f = tmp.newFile("live.wav")
        val w = WavWriter(f, 48000, 1)
        val s = sine(24000, 8000)
        w.write(s, s.size)
        w.flushHeader()
        // reading while the writer is still open, as after a crash
        assertEquals(500L, Wav.info(f)!!.durationMs)
        w.close()
    }

    @Test
    fun theWaveformFollowsHowLoudEachPartIs() {
        val f = tmp.newFile("shape.wav")
        WavWriter(f, 48000, 1).use { w ->
            val quiet = ShortArray(48000)
            w.write(quiet, quiet.size)
            val loud = sine(48000, 30000)
            w.write(loud, loud.size)
        }
        val peaks = Wav.peaks(f, buckets = 10)
        assertEquals(10, peaks.size)
        assertTrue("first half silent", (0 until 5).all { (peaks[it].toInt() and 0xFF) == 0 })
        assertTrue("second half loud", (5 until 10).all { (peaks[it].toInt() and 0xFF) > 200 })
    }

    @Test
    fun somethingThatIsNotAWavIsRejected() {
        val f = tmp.newFile("notes.txt")
        f.writeText("these are not the samples you are looking for, not even close to a RIFF header at all")
        assertNull(Wav.info(f))
        assertNull(Wav.info(File(tmp.root, "missing.wav")))
    }

    @Test
    fun peaksRoundTripThroughTheDatabaseText() {
        val original = byteArrayOf(0, 1, 50, 127, -128, -1)
        val text = Peaks.encode(original)
        assertArrayEquals(original, Peaks.decode(text))
        assertEquals(0, Peaks.decode("").size)
        assertEquals(0, Peaks.decode("***not base64***").size)
        assertEquals(1f, Peaks.heights(Peaks.encode(byteArrayOf(-1)))[0], 0.0001f)
    }

    @Test
    fun quietSoundStillShowsUpOnTheWaveform() {
        val b = Peaks.fromAmplitudes(intArrayOf(0, 328, 32768, 99999))
        assertEquals(0, b[0].toInt() and 0xFF)
        // 1% of full scale is drawn at 10% height, not 1%
        assertEquals(25, b[1].toInt() and 0xFF)
        assertEquals(255, b[2].toInt() and 0xFF)
        assertEquals("out-of-range values are clamped", 255, b[3].toInt() and 0xFF)
    }

    @Test
    fun downsamplingKeepsTheLoudestMomentOfEachSlice() {
        val series = intArrayOf(1, 9, 2, 3, 4, 8, 5, 6)
        val out = Peaks.downsample(series, series.size, buckets = 4)
        assertArrayEquals(intArrayOf(9, 3, 8, 6), out)
        assertEquals(4, Peaks.downsample(IntArray(0), 0, 4).size)
        assertNotNull(Peaks.downsample(intArrayOf(5), 1, 4))
    }
}
