package com.naryzach.pocketstudio.ui.piano

import com.naryzach.pocketstudio.audio.DrumKit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where each drum sits in the picture of the kit, and which drum a touch lands on.
 *
 * The kit is seen from above, with the drummer at the bottom: cymbals and toms are circles, and the kick drum, lying on its side with its
 * pedal toward the drummer, is a rectangle. The drums are big, close together and not in neat rows, with the cymbals hanging over the drums
 * below them, as on a real kit. The picture is drawn in its own units (the kit is [WIDTH] wide and [HEIGHT] tall, the height being one unit)
 * and scaled to fit the screen, so it keeps its shape on any display.
 *
 * [pieces] runs from the back to the front, which is the order they are drawn in; where two overlap, a touch goes to the one in front.
 */
object KitLayout {
    const val WIDTH = 2.6f
    const val HEIGHT = 1f

    /** What a piece looks like, so the drawing knows how to paint it. */
    enum class Look { CRASH, RIDE, HAT_CLOSED, HAT_OPEN, TOM, FLOOR_TOM, SNARE, KICK, PAD }

    /**
     * One drum or cymbal, centered on [x], [y]. A circle has the radius [rx]; the kick drum and the clap pad are rectangles [rx] and [ry]
     * from the middle to the sides. [angle] (degrees, clockwise) turns a rectangle, and moves the lugs and the strainer round a drum, so
     * that no two look quite the same.
     */
    class Piece(val pad: DrumKit.Pad, val look: Look, val x: Float, val y: Float, val rx: Float, val ry: Float = rx, val angle: Float = 0f) {
        val rectangular = look == Look.KICK || look == Look.PAD
        private val turn = Math.toRadians(if (rectangular) angle.toDouble() else 0.0)
        private val cosA = cos(turn).toFloat()
        private val sinA = sin(turn).toFloat()

        /** How far the piece reaches to each side of its middle, whatever way it is turned. */
        val halfWidth get() = if (rectangular) rx * abs(cosA) + ry * abs(sinA) else rx
        val halfHeight get() = if (rectangular) rx * abs(sinA) + ry * abs(cosA) else ry

        /** 0 in the middle of the piece, 1 at its edge, more beyond it. */
        fun distance(px: Float, py: Float): Float {
            if (!rectangular) {
                val dx = (px - x) / rx
                val dy = (py - y) / ry
                return sqrt(dx * dx + dy * dy)
            }
            // into the piece's own frame, where it is not turned
            val ox = px - x
            val oy = py - y
            val lx = ox * cosA + oy * sinA
            val ly = -ox * sinA + oy * cosA
            return max(abs(lx) / rx, abs(ly) / ry)
        }
    }

    val pieces: List<Piece> = listOf(
        Piece(DrumKit.BOTTOM[4], Look.KICK, 1.42f, 0.72f, 0.34f, 0.22f),
        Piece(DrumKit.BOTTOM[2], Look.FLOOR_TOM, 2.02f, 0.70f, 0.26f, angle = 25f),
        Piece(DrumKit.BOTTOM[3], Look.SNARE, 0.84f, 0.68f, 0.23f, angle = -35f),
        Piece(DrumKit.TOP[3], Look.HAT_CLOSED, 0.40f, 0.72f, 0.22f),
        Piece(DrumKit.BOTTOM[0], Look.TOM, 1.20f, 0.34f, 0.22f, angle = 10f),
        Piece(DrumKit.BOTTOM[1], Look.TOM, 1.66f, 0.38f, 0.24f, angle = -8f),
        Piece(DrumKit.TOP[2], Look.HAT_OPEN, 0.30f, 0.32f, 0.21f),
        Piece(DrumKit.TOP[0], Look.CRASH, 0.82f, 0.25f, 0.23f),
        Piece(DrumKit.TOP[1], Look.RIDE, 2.22f, 0.28f, 0.27f),
        Piece(DrumKit.TOP[4], Look.PAD, 2.45f, 0.85f, 0.12f, angle = 8f),
    )

    class Hit(val piece: Piece, val distance: Float)

    /** A touch this far outside a piece (as a share of its size) still counts as hitting it, so near misses between drums are not lost. */
    private const val SLOP = 1.25f

    /** The piece a touch at [x], [y] (in kit units) lands on: the one in front where several are under it, or null on the floor between them. */
    fun pick(x: Float, y: Float): Hit? {
        pieces.asReversed().firstOrNull { it.distance(x, y) <= 1f }?.let { return Hit(it, it.distance(x, y)) }
        val near = pieces.minByOrNull { it.distance(x, y) } ?: return null
        return if (near.distance(x, y) <= SLOP) Hit(near, 1f) else null
    }
}
