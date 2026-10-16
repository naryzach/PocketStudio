package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.PlaybackNote
import com.naryzach.pocketstudio.audio.PlayerState
import com.naryzach.pocketstudio.audio.RecPhase
import com.naryzach.pocketstudio.audio.RecSession
import com.naryzach.pocketstudio.audio.RecordingNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaNotesTest {
    @Test
    fun aPlayingTakeSaysWhatAndHowFarAlong() {
        val t = PlaybackNote.of(PlayerState(takeId = "t", title = "Vocal idea", playing = true, positionMs = 42_000, durationMs = 130_000))
        assertEquals("Vocal idea", t.title)
        assertEquals("Playing  ·  0:42 / 2:10", t.line)
        assertTrue(t.playing)
        assertEquals(130_000, t.max)
        assertEquals(42_000, t.progress)
    }

    @Test
    fun aPausedTakeSaysSoAndIsNotPlaying() {
        val t = PlaybackNote.of(PlayerState(takeId = "t", title = "Mix", playing = false, positionMs = 5_000, durationMs = 20_000))
        assertEquals("Paused  ·  0:05 / 0:20", t.line)
        assertFalse(t.playing)
    }

    @Test
    fun aSlowedDownTakeSaysHowSlow() {
        assertEquals("Playing  ·  0:01 / 0:10  ·  0.75x", PlaybackNote.of(PlayerState(takeId = "t", playing = true, positionMs = 1_000, durationMs = 10_000, speed = 0.75f)).line)
        assertEquals("Playing  ·  0:01 / 0:10  ·  1.5x", PlaybackNote.of(PlayerState(takeId = "t", playing = true, positionMs = 1_000, durationMs = 10_000, speed = 1.5f)).line)
        // at normal speed it says nothing about speed
        assertEquals("Playing  ·  0:01 / 0:10", PlaybackNote.of(PlayerState(takeId = "t", playing = true, positionMs = 1_000, durationMs = 10_000, speed = 1.004f)).line)
    }

    @Test
    fun withNoNameOrLengthTheNoteStillReads() {
        val t = PlaybackNote.of(PlayerState(takeId = "t", playing = true))
        assertEquals("Pocket Studio", t.title)
        assertEquals("Playing", t.line)
        assertEquals(0, t.max)
    }

    @Test
    fun thePlaceIsNeverPastTheEnd() {
        val t = PlaybackNote.of(PlayerState(takeId = "t", playing = true, positionMs = 99_000, durationMs = 10_000))
        assertEquals(10_000, t.progress)
        assertEquals("Playing  ·  0:10 / 0:10", t.line)
    }

    @Test
    fun longTimesHaveHours() {
        assertEquals("1:02:09", PlaybackNote.clock(3_729_000))
        assertEquals("0:00", PlaybackNote.clock(-5))
    }

    @Test
    fun aPlainRecordingTicksAndCanBePaused() {
        val t = RecordingNote.of(RecSession(phase = RecPhase.RECORDING), 12_000)
        assertEquals("Recording", t.title)
        assertTrue(t.ticking)
        assertTrue(t.canPause)
        assertFalse(t.paused)
        assertEquals("Stop and save", t.stopLabel)
    }

    @Test
    fun aPausedRecordingStopsTheClockAndOffersResume() {
        val t = RecordingNote.of(RecSession(phase = RecPhase.RECORDING, paused = true), 12_400)
        assertEquals("Recording paused", t.title)
        assertEquals("Paused at 0:12", t.line)
        assertFalse(t.ticking)
        assertTrue(t.canPause)
        assertTrue(t.paused)
    }

    @Test
    fun aRecordingOverLayersOrAClickCannotBePaused() {
        // the layers (or the click) would carry on while the microphone waited, putting the new take out of time with them
        val over = RecSession(phase = RecPhase.RECORDING, backingCount = 2)
        assertFalse(over.canPause)
        assertFalse(RecordingNote.of(over, 3_000).canPause)
        assertEquals("Over 2 layers", RecordingNote.of(over, 3_000).line)
        assertEquals("Over 1 layer", RecordingNote.of(over.copy(backingCount = 1), 3_000).line)
        val click = RecSession(phase = RecPhase.RECORDING, clickOn = true)
        assertFalse(click.canPause)
        assertEquals("With the click", RecordingNote.of(click, 3_000).line)
    }

    @Test
    fun beforeTheRecordingStartsTheOnlyButtonCancels() {
        for (phase in listOf(RecPhase.IDLE, RecPhase.PREPARING, RecPhase.COUNT_IN)) {
            val t = RecordingNote.of(RecSession(phase = phase), 0)
            assertEquals("Cancel", t.stopLabel)
            assertFalse(t.canPause)
            assertFalse(t.ticking)
        }
        assertFalse(RecSession(phase = RecPhase.COUNT_IN).canPause)
        assertFalse(RecSession(phase = RecPhase.SAVING).canPause)
    }
}
