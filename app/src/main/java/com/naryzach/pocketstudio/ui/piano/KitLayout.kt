package com.naryzach.pocketstudio.ui.piano

import com.naryzach.pocketstudio.audio.DrumKit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Where each drum sits in the picture of the kit, and which drum a touch lands on.
 *
 * The kit is seen from above, with the drummer at the bottom: cymbals and toms are circles, and the kick drum, lying on its side with its
 * pedal toward the drummer, is a rectangle. The picture is drawn in its own units (the kit is [WIDTH] wide and [HEIGHT] tall, the height being
 * one unit) and scaled to fit the screen, so it keeps its shape on any display. Nothing overlaps, so every drum is a large target of its own.
 */
object KitLayout {
    const val WIDTH = 2.6f
    const val HEIGHT = 1f

    /** What a piece looks like, so the drawing knows how to paint it. */
    enum class Look { CRASH, RIDE, HAT_CLOSED, HAT_OPEN, TOM, FLOOR_TOM, SNARE, KICK, PAD }

    /**
     * One drum or cymbal, centered on [x], [y]. A circle has the radius [rx]; the kick drum and the clap pad are rectangles [rx] and [ry]
     * from the middle to the sides.
     */
    class Piece(val pad: DrumKit.Pad, val look: Look, val x: Float, val y: Float, val rx: Float, val ry: Float = rx) {
        val rectangular = look == Look.KICK || look == Look.PAD

        /** 0 in the middle of the piece, 1 at its edge, more beyond it. */
        fun distance(px: Float, py: Float): Float {
            val dx = abs(px - x) / rx
            val dy = abs(py - y) / ry
            return if (rectangular) max(dx, dy) else sqrt(dx * dx + dy * dy)
        }
    }

    val pieces: List<Piece> = listOf(
        Piece(DrumKit.TOP[2], Look.HAT_OPEN, 0.27f, 0.28f, 0.19f),
        Piece(DrumKit.TOP[3], Look.HAT_CLOSED, 0.27f, 0.74f, 0.19f),
        Piece(DrumKit.TOP[0], Look.CRASH, 0.76f, 0.21f, 0.20f),
        Piece(DrumKit.BOTTOM[3], Look.SNARE, 0.80f, 0.70f, 0.20f),
        Piece(DrumKit.BOTTOM[0], Look.TOM, 1.22f, 0.22f, 0.18f),
        Piece(DrumKit.BOTTOM[1], Look.TOM, 1.66f, 0.22f, 0.18f),
        Piece(DrumKit.BOTTOM[4], Look.KICK, 1.42f, 0.72f, 0.30f, 0.21f),
        Piece(DrumKit.BOTTOM[2], Look.FLOOR_TOM, 2.00f, 0.72f, 0.20f),
        Piece(DrumKit.TOP[1], Look.RIDE, 2.28f, 0.25f, 0.23f),
        Piece(DrumKit.TOP[4], Look.PAD, 2.47f, 0.88f, 0.11f),
    )

    class Hit(val piece: Piece, val distance: Float)

    /** A touch this far outside a piece (as a share of its size) still counts as hitting it, so near misses between drums are not lost. */
    private const val SLOP = 1.25f

    /** The piece a touch at [x], [y] (in kit units) lands on, or null when it is on the floor between them. */
    fun pick(x: Float, y: Float): Hit? {
        val near = pieces.minByOrNull { it.distance(x, y) } ?: return null
        val d = near.distance(x, y)
        return when {
            d <= 1f -> Hit(near, d)
            d <= SLOP -> Hit(near, 1f)
            else -> null
        }
    }
}
