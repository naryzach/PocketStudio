package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.ui.idea.SpeedDial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedDialTest {
    @Test
    fun theSliderRunsFromHalfToDoubleWithNormalSpeedInTheMiddle() {
        assertEquals(0f, SpeedDial.toPosition(0.5f), 1e-6f)
        assertEquals(0.5f, SpeedDial.toPosition(1f), 1e-6f)
        assertEquals(1f, SpeedDial.toPosition(2f), 1e-6f)
        assertEquals(1f, SpeedDial.fromPosition(0.5f), 1e-6f)   // the middle of the slider is normal speed
    }

    @Test
    fun itClingsToTheUsualSpeedsWhenNearThem() {
        assertEquals(1f, SpeedDial.fromPosition(0.5f), 0f)
        assertEquals(1f, SpeedDial.fromPosition(0.52f), 0f)
        assertEquals(1f, SpeedDial.fromPosition(0.47f), 0f)
        assertEquals(0.5f, SpeedDial.fromPosition(0.02f), 0f)
        assertEquals(2f, SpeedDial.fromPosition(0.98f), 0f)
        assertEquals(0.75f, SpeedDial.fromPosition(SpeedDial.toPosition(0.75f) + 0.02f), 0f)
        assertEquals(1.5f, SpeedDial.fromPosition(SpeedDial.toPosition(1.5f) - 0.03f), 0f)
    }

    @Test
    fun betweenTheUsualSpeedsAnyValueIsAllowed() {
        val between = SpeedDial.fromPosition((SpeedDial.toPosition(0.75f) + SpeedDial.toPosition(1f)) / 2)
        assertTrue(between > 0.8f && between < 0.95f)
        assertTrue(between != 0.75f && between != 1f)
        // and every position gives a speed in range
        for (i in 0..100) assertTrue(SpeedDial.fromPosition(i / 100f) in 0.5f..2f)
    }

    @Test
    fun theSpeedsAreWrittenTheWayPeopleSayThem() {
        assertEquals("½×", SpeedDial.label(0.5f))
        assertEquals("¾×", SpeedDial.label(0.75f))
        assertEquals("1×", SpeedDial.label(1f))
        assertEquals("1¼×", SpeedDial.label(1.25f))
        assertEquals("1½×", SpeedDial.label(1.5f))
        assertEquals("2×", SpeedDial.label(2f))
        assertEquals("0.87×", SpeedDial.label(0.87f))
        assertEquals("1.3×", SpeedDial.label(1.3f))
    }
}
