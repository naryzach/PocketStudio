package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.BeatClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetronomeTest {
    private val ms = 1_000_000L

    @Test fun `a beat lasts as long as the tempo says`() {
        assertEquals(500 * ms, BeatClock(120).beatNs)
        assertEquals(600 * ms, BeatClock(100).beatNs)
        assertEquals(2000 * ms, BeatClock(30).beatNs)
        assertEquals(200 * ms, BeatClock(300).beatNs)
        assertEquals(200 * ms, BeatClock(999).beatNs) // kept to a sane range
    }

    @Test fun `the first beat is shown when it is heard and not before`() {
        val clock = BeatClock(120)
        val start = 10_000 * ms
        assertTrue(clock.due(start - 1, start).isEmpty())
        assertEquals(listOf(0), clock.due(start, start))
        // the next one is not shown early just because it is already queued behind the first
        assertTrue(clock.due(start + 499 * ms, start).isEmpty())
        assertEquals(listOf(1), clock.due(start + 500 * ms, start))
    }

    @Test fun `the accented first beat of the bar is announced as beat zero, not the second`() {
        val clock = BeatClock(100)
        val start = 5_000 * ms
        val shown = ArrayList<Int>()
        var now = start - 50 * ms
        while (now <= start + 8 * clock.beatNs + 10 * ms) { shown.addAll(clock.due(now, start)); now += 7 * ms }
        assertEquals((0..8).toList(), shown)
        // at the moment the accent is heard (beat 0 of the bar) exactly one beat has been shown, and it is the first
        val atAccent = BeatClock(100).due(start, start)
        assertEquals(listOf(0), atAccent)
    }

    @Test fun `each beat is handed out once and a stall releases several in order`() {
        val clock = BeatClock(120)
        assertEquals(listOf(0, 1, 2), clock.due(2 * clock.beatNs, 0))
        assertTrue(clock.due(2 * clock.beatNs, 0).isEmpty())
        assertEquals(listOf(3, 4), clock.due(4 * clock.beatNs, 0))
    }

    @Test fun `the lights can be nudged later for wireless headphones`() {
        val late = BeatClock(120, delayNs = 200 * ms)
        assertTrue(late.due(199 * ms, 0).isEmpty())
        assertEquals(listOf(0), late.due(200 * ms, 0))
        val early = BeatClock(120, delayNs = -100 * ms)
        assertEquals(listOf(0), early.due(0, 0))
    }
}
