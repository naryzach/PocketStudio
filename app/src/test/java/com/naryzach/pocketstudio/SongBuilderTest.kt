package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.MixSource
import com.naryzach.pocketstudio.audio.Mixdown
import com.naryzach.pocketstudio.audio.PcmReader
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.audio.WavWriter
import com.naryzach.pocketstudio.data.Snap
import com.naryzach.pocketstudio.data.SongLogic
import com.naryzach.pocketstudio.data.backup.ManifestCodec
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.SongClipEntity
import com.naryzach.pocketstudio.data.db.SongTrackEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SongBuilderTest {
    private val rate = 48000
    private fun clip(start: Long = 0, from: Long = 0, to: Long = 0, id: String = "c") = SongClipEntity(id, "i", "t", "take", start, from, to)

    @Test
    fun theGridFollowsTheTempo() {
        // 120 a minute: a beat is half a second, a bar two
        assertEquals(500.0, SongLogic.beatMs(120), 1e-9)
        assertEquals(2000.0, SongLogic.barMs(120), 1e-9)
        assertEquals(2000L, SongLogic.snap(1800, 120, Snap.BAR))
        assertEquals(0L, SongLogic.snap(900, 120, Snap.BAR))
        assertEquals(1500L, SongLogic.snap(1620, 120, Snap.BEAT))
        assertEquals(1620L, SongLogic.snap(1623, 120, Snap.FREE))
        assertEquals(0L, SongLogic.snap(-500, 120, Snap.BEAT)) // never before the start
        // no tempo set: the app's usual 100
        assertEquals(600.0, SongLogic.beatMs(0), 1e-9)
    }

    @Test
    fun aClipPlaysTheWholeTakeOrThePartChosen() {
        assertEquals(10_000L, SongLogic.playedMs(clip(), 10_000))
        assertEquals(6_000L, SongLogic.playedMs(clip(from = 1_000, to = 7_000), 10_000))
        assertEquals(9_000L, SongLogic.playedMs(clip(from = 1_000), 10_000))
        assertEquals(10_000L, SongLogic.endMs(clip(start = 0), 10_000))
        assertEquals(15_000L, SongLogic.endMs(clip(start = 10_000, to = 5_000), 10_000))
    }

    @Test
    fun theSongIsAsLongAsItsLastClip() {
        val clips = listOf(clip(0, id = "a").copy(takeId = "x"), clip(4_000, id = "b").copy(takeId = "y"))
        assertEquals(11_000L, SongLogic.lengthMs(clips, mapOf("x" to 5_000L, "y" to 7_000L)))
        assertEquals(0L, SongLogic.lengthMs(emptyList(), emptyMap()))
    }

    @Test
    fun cuttingAClipMakesTwoThatPlayTheSameSound() {
        val c = clip(start = 4_000, from = 1_000, to = 9_000)
        val (a, b) = SongLogic.split(c, atMs = 7_000, takeDurationMs = 10_000, newId = "n")!!
        assertEquals(4_000L, a.startMs); assertEquals(1_000L, a.srcStartMs); assertEquals(4_000L, a.srcEndMs)
        assertEquals(7_000L, b.startMs); assertEquals(4_000L, b.srcStartMs); assertEquals(9_000L, b.srcEndMs)
        assertEquals("n", b.id)
        // together they are as long as the original and meet exactly
        assertEquals(SongLogic.playedMs(c, 10_000), SongLogic.playedMs(a, 10_000) + SongLogic.playedMs(b, 10_000))
        assertEquals(SongLogic.endMs(a, 10_000), b.startMs)
        // cutting at the very start or end of a clip is refused
        assertNull(SongLogic.split(c, 4_010, 10_000, "n"))
        assertNull(SongLogic.split(c, 12_000, 10_000, "n"))
        assertNull(SongLogic.split(c, 2_000, 10_000, "n"))
        // a clip that plays to the end of its take keeps doing so in its second half
        val whole = SongLogic.split(clip(start = 0), 3_000, 10_000, "n")!!
        assertEquals(0L, whole.second.srcEndMs); assertEquals(3_000L, whole.first.srcEndMs)
    }

    @Test
    fun trimmingTheStartKeepsTheRestWhereItWas() {
        val c = clip(start = 2_000)
        val t = SongLogic.trimStart(c, 1_500, 10_000)
        assertEquals(1_500L, t.srcStartMs)
        assertEquals(3_500L, t.startMs) // what plays now starts 1.5 s later in the song, exactly where it did before
        // and never past the end
        assertTrue(SongLogic.trimStart(c, 20_000, 10_000).srcStartMs <= 10_000 - SongLogic.MIN_CLIP_MS)
        // trimming the end back to the take's end means "to the end"
        assertEquals(0L, SongLogic.trimEnd(clip(to = 6_000), 10_000, 10_000).srcEndMs)
        assertEquals(6_000L, SongLogic.trimEnd(clip(), 6_000, 10_000).srcEndMs)
        assertTrue(SongLogic.trimEnd(clip(from = 2_000), 100, 10_000).srcEndMs >= 2_000 + SongLogic.MIN_CLIP_MS)
    }

    @Test
    fun insertingSilenceShiftsClipsAndSplitsSpanningClips() {
        val c1 = clip(start = 0, from = 0, to = 4_000, id = "c1")
        val c2 = clip(start = 6_000, from = 0, to = 5_000, id = "c2")
        val durations = mapOf("take" to 10_000L)

        // Insert 2_000 ms of silence at 2_000 ms
        val changed = SongLogic.insertSilence(listOf(c1, c2), atMs = 2_000, durationMs = 2_000, durations = durations) { "split2" }

        // c1 spanned 2_000 ms: first piece stays at 0..2_000, second piece is shifted from 2_000 to 4_000
        val p1 = changed.firstOrNull { it.id == "c1" }
        assertNotNull(p1)
        assertEquals(0L, p1!!.startMs)
        assertEquals(2_000L, p1.srcEndMs)

        val p2 = changed.firstOrNull { it.id == "split2" }
        assertNotNull(p2)
        assertEquals(4_000L, p2!!.startMs)
        assertEquals(2_000L, p2.srcStartMs)
        assertEquals(4_000L, p2.srcEndMs)

        // c2 was at 6_000 ms (after 2_000 ms), so it shifted by +2_000 to 8_000 ms
        val p3 = changed.firstOrNull { it.id == "c2" }
        assertNotNull(p3)
        assertEquals(8_000L, p3!!.startMs)
    }

    @Test
    fun barAndBeatFormattingMatchesMusicalTime() {
        // 120 bpm: 2000 ms per bar, 500 ms per beat
        assertEquals("1.1", SongLogic.formatBarBeat(0L, 120))
        assertEquals("1.1", SongLogic.formatBarBeat(499L, 120))
        assertEquals("1.2", SongLogic.formatBarBeat(500L, 120))
        assertEquals("1.4", SongLogic.formatBarBeat(1500L, 120))
        assertEquals("2.1", SongLogic.formatBarBeat(2000L, 120))
        assertEquals("4.3", SongLogic.formatBarBeat(7000L, 120))
        assertEquals("1.1", SongLogic.formatBarBeat(-100L, 120))

        assertEquals("0 bars", SongLogic.formatTotalBars(0L, 120))
        assertEquals("1 bar", SongLogic.formatTotalBars(1000L, 120))
        assertEquals("1 bar", SongLogic.formatTotalBars(2000L, 120))
        assertEquals("2 bars", SongLogic.formatTotalBars(2001L, 120))
        assertEquals("32 bars", SongLogic.formatTotalBars(64000L, 120))
    }

    @Test
    fun insertingSilenceWorksWithMissingOrZeroTakeDuration() {
        // clip plays to end of take (srcEndMs = 0), and duration not known in map
        val c = clip(start = 0, from = 0, to = 0, id = "c_unbounded")
        val changed = SongLogic.insertSilence(listOf(c), atMs = 3_000, durationMs = 5_000, durations = emptyMap()) { "p2" }

        val p1 = changed.firstOrNull { it.id == "c_unbounded" }
        assertNotNull(p1)
        assertEquals(0L, p1!!.startMs)
        assertEquals(3_000L, p1.srcEndMs)

        val p2 = changed.firstOrNull { it.id == "p2" }
        assertNotNull(p2)
        assertEquals(8_000L, p2!!.startMs)
        assertEquals(3_000L, p2.srcStartMs)
        assertEquals(0L, p2.srcEndMs)
    }

    @Test
    fun segmentSnappingSnapsToNearbySegmentEnds() {
        val c1 = clip(start = 0, from = 0, to = 4_000, id = "c1")
        val c2 = clip(start = 10_000, from = 0, to = 6_000, id = "c2")
        val durations = mapOf("take" to 10_000L)
        val ends = SongLogic.segmentEndPoints(listOf(c1, c2), durations)

        // c1 ends at 4_000, c2 ends at 16_000; ends also includes 0L
        assertEquals(listOf(0L, 4_000L, 16_000L), ends)

        // Near 4_000 within threshold (e.g. 4_200) -> snaps to 4_000
        assertEquals(4_000L, SongLogic.snap(4_200L, 120, Snap.SEGMENT, ends, thresholdMs = 1_000L))
        assertEquals(4_000L, SongLogic.snap(3_800L, 120, Snap.SEGMENT, ends, thresholdMs = 1_000L))

        // Outside threshold (e.g. 7_100 ms) -> falls back to beat snap (7_000 at 120 bpm, 500ms beat)
        assertEquals(7_000L, SongLogic.snap(7_100L, 120, Snap.SEGMENT, ends, thresholdMs = 1_000L))

        // Snap to target segment end directly (e.g. for button in clip panel)
        val c3 = clip(start = 8_000, id = "c3")
        val target = SongLogic.findTargetSegmentEnd(c3, listOf(c1, c2, c3), durations)
        assertEquals(4_000L, target)
    }

    // ---- the mixer plays only the part of a file a clip asks for -----------------------------------------------

    private fun twoToneFile(dir: File): File {
        // the first second is 440 Hz, the second second is 880 Hz
        val f = File(dir, "two.wav")
        WavWriter(f, rate, 1).use { w ->
            val pcm = ShortArray(rate * 2) { (0.5 * 32767 * sin(2 * PI * (if (it < rate) 440.0 else 880.0) * it / rate)).toInt().toShort() }
            w.write(pcm, pcm.size)
        }
        return f
    }

    private fun zeroCrossingsPerSecond(file: File, fromSec: Double, toSec: Double): Double = PcmReader(file).use { r ->
        var crossings = 0
        var prev = r.sample((fromSec * rate).toLong(), 0)
        for (i in (fromSec * rate).toLong() + 1 until (toSec * rate).toLong()) {
            val v = r.sample(i, 0)
            if ((prev < 0 && v >= 0) || (prev >= 0 && v < 0)) crossings++
            prev = v
        }
        crossings / 2.0 / (toSec - fromSec)
    }

    @Test
    fun aClipPlaysOnlyItsPartAtItsPlaceInTheSong() {
        val dir = createTempDir("song")
        try {
            val src = twoToneFile(dir)
            val out = File(dir, "out.wav")
            // the 880 Hz second, placed 2 s into the song
            assertTrue(Mixdown.render(listOf(MixSource(src, offsetMs = 2000, srcStartMs = 1000, srcEndMs = 2000, edgeFadeMs = 8)), out))
            val info = Wav.info(out)!!
            assertEquals(3000.0, info.durationMs.toDouble(), 5.0)
            // silent before it starts
            PcmReader(out).use { r -> for (i in 0 until (1.9 * rate).toLong()) assertEquals(0f, r.sample(i, 0), 1e-6f) }
            // and then it is the higher note
            assertEquals(880.0, zeroCrossingsPerSecond(out, 2.1, 2.9), 25.0)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun aCutClipHasShortFadesSoItNeverClicks() {
        val dir = createTempDir("song")
        try {
            val src = twoToneFile(dir)
            val out = File(dir, "out.wav")
            Mixdown.render(listOf(MixSource(src, srcStartMs = 250, srcEndMs = 1250, edgeFadeMs = 8)), out)
            PcmReader(out).use { r ->
                assertTrue("starts from silence", abs(r.sample(0, 0)) < 0.01f)
                val last = r.info.frameCount - 1
                assertTrue("ends in silence", abs(r.sample(last, 0)) < 0.02f)
                var peakMiddle = 0f
                for (i in rate / 4 until rate * 3 / 4) peakMiddle = maxOf(peakMiddle, abs(r.sample(i.toLong(), 0)))
                assertTrue("the middle is at full strength", peakMiddle > 0.3f)
            }
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun aSourceWithNoRangeIsPlayedWholeAsBefore() {
        val dir = createTempDir("song")
        try {
            val src = twoToneFile(dir)
            val a = File(dir, "a.wav"); val b = File(dir, "b.wav")
            Mixdown.render(listOf(MixSource(src)), a)
            Mixdown.render(listOf(MixSource(src, srcStartMs = 0, srcEndMs = 0, edgeFadeMs = 0)), b)
            assertEquals(Wav.info(a)!!.durationMs, Wav.info(b)!!.durationMs)
            assertEquals(2000.0, Wav.info(a)!!.durationMs.toDouble(), 5.0)
        } finally { dir.deleteRecursively() }
    }

    // ---- backup --------------------------------------------------------------------------------------------

    @Test
    fun theSongIsBackedUpAndOldBackupsStillOpen() {
        val idea = IdeaEntity("i", "Song", "", "", 0, "", false, 1, 2, null)
        val take = TakeEntity("take", "i", "a.wav", "Take 1", "", 5000, 100, 48000, 1, "", false, 5)
        val track = SongTrackEntity("t", "i", "Vocals", colorIndex = 2, volume = 0.8f, muted = true, sortOrder = 1)
        val c = SongClipEntity("c", "i", "t", "take", startMs = 4000, srcStartMs = 500, srcEndMs = 3000, volume = 1.2f)
        val back = ManifestCodec.decode(
            ManifestCodec.encode(ManifestCodec.build(listOf(idea), listOf(take), emptyList(), emptyMap(), now = 1, songTracks = listOf(track), songClips = listOf(c))),
        )
        val i = back.ideas.single()
        assertEquals("Vocals", i.songTracks.single().name); assertEquals(2, i.songTracks.single().colorIndex); assertTrue(i.songTracks.single().muted)
        assertEquals(0.8f, i.songTracks.single().volume, 1e-6f)
        val sc = i.songClips.single()
        assertEquals("take", sc.takeId); assertEquals(4000L, sc.startMs); assertEquals(500L, sc.srcStartMs); assertEquals(3000L, sc.srcEndMs); assertEquals(1.2f, sc.volume, 1e-6f)
        val old = ManifestCodec.decode("""{"format":3,"exportedAt":1,"ideas":[{"id":"x","title":"T","createdAt":1,"updatedAt":2}]}""")
        assertTrue(old.ideas.single().songTracks.isEmpty())
        assertTrue(old.ideas.single().songClips.isEmpty())
        assertNotNull(old)
    }
}
