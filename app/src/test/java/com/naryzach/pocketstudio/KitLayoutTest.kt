package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.DrumKit
import com.naryzach.pocketstudio.ui.piano.KitLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class KitLayoutTest {
    @Test
    fun everyPadOfTheKitIsInThePicture_onceEach() {
        val midis = KitLayout.pieces.map { it.pad.midi }
        assertEquals(DrumKit.PADS.map { it.midi }.sorted(), midis.sorted())
    }

    @Test
    fun touchingTheMiddleOfAPieceHitsThatPiece() {
        for (p in KitLayout.pieces) {
            val picked = KitLayout.pick(p.x, p.y)
            assertNotNull(p.pad.label, picked)
            assertEquals("${p.pad.label} -> ${picked!!.piece.pad.label}", p.pad.midi, picked.piece.pad.midi)
            assertEquals(0f, picked.distance, 0.001f)
        }
    }

    @Test
    fun touchingNearTheEdgeOfAPieceStillHitsIt() {
        // a hair inside the edge, in the four directions
        for (p in KitLayout.pieces) {
            for ((dx, dy) in listOf(0.95f to 0f, -0.95f to 0f, 0f to 0.95f, 0f to -0.95f)) {
                val picked = KitLayout.pick(p.x + dx * p.rx, p.y + dy * p.ry)
                assertEquals("${p.pad.label} ($dx, $dy)", p.pad.midi, picked?.piece?.pad?.midi)
            }
        }
    }

    @Test
    fun everyPieceIsInsideThePicture() {
        for (p in KitLayout.pieces) {
            assertTrue("${p.pad.label} left", p.x - p.rx >= 0f)
            assertTrue("${p.pad.label} right", p.x + p.rx <= KitLayout.WIDTH)
            assertTrue("${p.pad.label} top", p.y - p.ry >= 0f)
            assertTrue("${p.pad.label} bottom", p.y + p.ry <= KitLayout.HEIGHT)
        }
    }

    @Test
    fun nothingOverlapsAndEveryDrumHasRoomAroundIt() {
        val all = KitLayout.pieces
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i]
            val b = all[j]
            assertFalse("${a.pad.label} and ${b.pad.label} touch", touching(a, b))
        }
    }

    @Test
    fun everyDrumIsALargeTarget() {
        // on a phone one kit unit is about 360 dp tall: nothing is under about 85 dp across
        for (p in KitLayout.pieces) assertTrue(p.pad.label, min(p.rx, p.ry) * 2f >= 0.22f)
        val kick = KitLayout.pieces.first { it.look == KitLayout.Look.KICK }
        assertTrue("the kick is a rectangle", kick.rx > kick.ry * 1.2f)
    }

    @Test
    fun theFloorBetweenThePiecesHitsNothing() {
        assertNull(KitLayout.pick(-0.2f, 0.5f))
        assertNull(KitLayout.pick(KitLayout.WIDTH + 0.3f, 0.5f))
        assertNull(KitLayout.pick(1.42f, -0.3f))
    }

    @Test
    fun aNearMissBetweenTwoDrumsStillHitsTheNearerOne() {
        // just outside the snare to its left: the snare, not the hi-hat further away
        val snare = KitLayout.pieces.first { it.pad.midi == 38 }
        assertEquals(38, KitLayout.pick(snare.x - snare.rx * 1.1f, snare.y)?.piece?.pad?.midi)
        // just below the kick, where the pedal is
        val kick = KitLayout.pieces.first { it.pad.midi == 36 }
        assertEquals(36, KitLayout.pick(kick.x, kick.y + kick.ry * 1.15f)?.piece?.pad?.midi)
    }

    @Test
    fun theCornersOfTheKickAreTheKickButTheCornersOfACircleAreNot() {
        val kick = KitLayout.pieces.first { it.pad.midi == 36 }
        // a rectangle is its corners too
        assertEquals(36, KitLayout.pick(kick.x + kick.rx * 0.95f, kick.y + kick.ry * 0.95f)?.piece?.pad?.midi)
        // a circle is not: the same corner of the square around the floor tom is the floor between the drums
        val tom = KitLayout.pieces.first { it.pad.midi == 43 }
        val corner = KitLayout.pick(tom.x + tom.rx * 0.95f, tom.y + tom.ry * 0.95f)
        assertTrue(corner == null || corner.piece.pad.midi != 43 || corner.distance >= 1f)
    }

    // whether two pieces overlap: circle against circle, circle against rectangle, rectangle against rectangle
    private fun touching(a: KitLayout.Piece, b: KitLayout.Piece): Boolean = when {
        !a.rectangular && !b.rectangular -> hypot(a.x - b.x, a.y - b.y) < a.rx + b.rx
        a.rectangular && b.rectangular -> abs(a.x - b.x) < a.rx + b.rx && abs(a.y - b.y) < a.ry + b.ry
        else -> {
            val (c, r) = if (a.rectangular) b to a else a to b
            val nx = c.x.coerceIn(r.x - r.rx, r.x + r.rx)
            val ny = c.y.coerceIn(r.y - r.ry, r.y + r.ry)
            hypot(c.x - nx, c.y - ny) < max(c.rx, 0f)
        }
    }
}
