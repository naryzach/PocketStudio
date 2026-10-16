package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.audio.DrumKit
import com.naryzach.pocketstudio.ui.piano.KitLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min

class KitLayoutTest {
    private val pieces = KitLayout.pieces

    /** The share of [p]'s area that is inside [inside] (all of them together), found by sampling. */
    private fun shareCoveredBy(p: KitLayout.Piece, inside: List<KitLayout.Piece>): Float {
        var total = 0
        var covered = 0
        val steps = 60
        for (i in 0 until steps) for (j in 0 until steps) {
            val x = p.x - p.halfWidth + (i + 0.5f) / steps * 2f * p.halfWidth
            val y = p.y - p.halfHeight + (j + 0.5f) / steps * 2f * p.halfHeight
            if (p.distance(x, y) > 1f) continue
            total++
            if (inside.any { it.distance(x, y) <= 1f }) covered++
        }
        return covered.toFloat() / total
    }

    @Test
    fun everyPadOfTheKitIsInThePicture_onceEach() {
        assertEquals(DrumKit.PADS.map { it.midi }.sorted(), pieces.map { it.pad.midi }.sorted())
    }

    @Test
    fun touchingTheMiddleOfAPieceHitsThatPiece() {
        // also where something is drawn over its edge: the middle, where the name is written, is never covered
        for (p in pieces) {
            val picked = KitLayout.pick(p.x, p.y)
            assertNotNull(p.pad.label, picked)
            assertEquals("${p.pad.label} -> ${picked!!.piece.pad.label}", p.pad.midi, picked.piece.pad.midi)
            assertEquals(0f, picked.distance, 0.001f)
        }
    }

    @Test
    fun everyPieceIsInsideThePicture() {
        for (p in pieces) {
            assertTrue("${p.pad.label} left", p.x - p.halfWidth >= 0f)
            assertTrue("${p.pad.label} right", p.x + p.halfWidth <= KitLayout.WIDTH)
            assertTrue("${p.pad.label} top", p.y - p.halfHeight >= 0f)
            assertTrue("${p.pad.label} bottom", p.y + p.halfHeight <= KitLayout.HEIGHT)
        }
    }

    @Test
    fun theDrumsAreCloseAndMayOverlapButEachStaysMostlyInView() {
        for ((i, p) in pieces.withIndex()) {
            // the ones drawn after it are in front of it
            val share = shareCoveredBy(p, pieces.drop(i + 1))
            assertTrue("${p.pad.label} is ${(share * 100).toInt()}% covered", share <= 0.25f)
        }
        // and they really are close: some overlap, so it reads as one kit
        assertTrue(pieces.indices.any { i -> shareCoveredBy(pieces[i], pieces.drop(i + 1)) > 0.02f })
    }

    @Test
    fun everyDrumIsALargeTarget() {
        // on a phone one kit unit is about 360 dp tall: nothing is under about 100 dp across, and the round ones are bigger
        for (p in pieces) assertTrue(p.pad.label, min(p.rx, p.ry) * 2f >= 0.24f)
        for (p in pieces.filter { !it.rectangular }) assertTrue(p.pad.label, p.rx >= 0.2f)
        val kick = pieces.first { it.look == KitLayout.Look.KICK }
        assertTrue("the kick is a rectangle", kick.rx > kick.ry * 1.2f)
    }

    @Test
    fun theKitFillsThePictureAndIsNotLinedUp() {
        // the drums are not all in a row: the middles differ in height by a good deal
        val ys = pieces.filter { !it.rectangular }.map { it.y }
        assertTrue(ys.max() - ys.min() > 0.3f)
        // and not all on a grid either: no two circles have the same middle height unless they are meant to be a pair
        val distinct = ys.map { (it * 100).toInt() }.toSet().size
        assertTrue(distinct >= ys.size - 1)
        // the picture is used: from near the left edge to near the right, and from the top to the bottom
        assertTrue(pieces.minOf { it.x - it.halfWidth } < 0.15f)
        assertTrue(pieces.maxOf { it.x + it.halfWidth } > 2.5f)
        assertTrue(pieces.minOf { it.y - it.halfHeight } < 0.06f)
        assertTrue(pieces.maxOf { it.y + it.halfHeight } > 0.92f)
    }

    @Test
    fun theFloorOutsideTheKitHitsNothing() {
        assertNull(KitLayout.pick(-0.2f, 0.5f))
        assertNull(KitLayout.pick(KitLayout.WIDTH + 0.3f, 0.5f))
        assertNull(KitLayout.pick(1.42f, -0.3f))
    }

    @Test
    fun whereTwoOverlapTheOneInFrontTakesTheTouch() {
        // the crash hangs over the first tom: a touch in the overlap is the crash, and the rest of the tom is still the tom
        val crash = pieces.first { it.pad.midi == 49 }
        val tom = pieces.first { it.pad.midi == 50 }
        val overlap = (0 until 400).map { it / 400f }.flatMap { a -> (0 until 400).map { b -> (crash.x + (a - 0.5f) * 1.2f) to (crash.y + (b / 400f - 0.5f) * 1.2f) } }
            .firstOrNull { (x, y) -> crash.distance(x, y) < 0.95f && tom.distance(x, y) < 0.95f }
        assertNotNull("the crash and the first tom should overlap a little", overlap)
        assertEquals(49, KitLayout.pick(overlap!!.first, overlap.second)?.piece?.pad?.midi)
        assertEquals(50, KitLayout.pick(tom.x + tom.rx * 0.6f, tom.y + tom.ry * 0.6f)?.piece?.pad?.midi)
    }

    @Test
    fun aNearMissBetweenTwoDrumsStillHitsOne() {
        val snare = pieces.first { it.pad.midi == 38 }
        // just outside the snare's edge, away from its neighbors
        val picked = KitLayout.pick(snare.x, snare.y + snare.ry * 1.1f)
        assertEquals(38, picked?.piece?.pad?.midi)
        assertEquals(1f, picked!!.distance, 0.001f)
    }

    @Test
    fun theTurnedPadIsHitWhereItIs() {
        val pad = pieces.first { it.pad.midi == 39 }
        assertTrue("the clap pad is turned a little", pad.angle != 0f)
        // its four corners, turned with it, are on it; the corners of the unturned square are not all
        val a = Math.toRadians(pad.angle.toDouble())
        for ((sx, sy) in listOf(1f to 1f, 1f to -1f, -1f to 1f, -1f to -1f)) {
            val lx = sx * pad.rx * 0.95f
            val ly = sy * pad.ry * 0.95f
            val x = pad.x + (lx * Math.cos(a) - ly * Math.sin(a)).toFloat()
            val y = pad.y + (lx * Math.sin(a) + ly * Math.cos(a)).toFloat()
            assertEquals("corner $sx,$sy", 39, KitLayout.pick(x, y)?.piece?.pad?.midi)
        }
    }
}
