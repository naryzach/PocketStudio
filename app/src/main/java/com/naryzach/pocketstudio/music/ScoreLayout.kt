package com.naryzach.pocketstudio.music

import kotlin.math.roundToInt

/** Where a tap on the page lands: which bar, which hand, how far into the bar (on the grid) and which line or space. */
data class ScoreHit(val bar: Int, val staff: Staff, val at: Int, val step: Int)

/**
 * The geometry of one line of music (a "system": a treble staff over a bass staff, [barCount] bars wide), in pixels. [g] is the gap between
 * two staff lines; everything else is a multiple of it. Kept free of any drawing code so that where things go, and what a tap means, can be tested.
 */
class SystemLayout(
    val firstBar: Int,
    val barCount: Int,
    val width: Float,
    val g: Float,
    val fifths: Int,
    val showTime: Boolean,
    val barLen: Int,
) {
    val trebleTop = 3.5f * g
    val trebleBottom = trebleTop + 4 * g
    val bassTop = trebleBottom + 5.5f * g
    val bassBottom = bassTop + 4 * g
    val height = bassBottom + 3.5f * g

    // across the left side: brace, clef, key signature, time signature
    val braceX = 0.4f * g
    val lineX = 1.7f * g
    val clefX = 2.0f * g
    val keyX = clefX + 3.6f * g
    val keyStep = 1.15f * g
    val timeX = keyX + Math.abs(fifths) * keyStep + (if (fifths != 0) 0.5f * g else 0f)
    val barsLeft = timeX + (if (showTime) 2.8f * g else 0.4f * g)
    private val rightMargin = 0.6f * g
    val barWidth = (width - barsLeft - rightMargin) / barCount
    val barPadLeft = 1.3f * g
    val barPadRight = 1.0f * g
    private val usable get() = barWidth - barPadLeft - barPadRight

    fun barLeft(local: Int) = barsLeft + local * barWidth
    val endX get() = barLeft(barCount)

    /** The x of the note head for something starting [at] sixteenths into local bar [local]. */
    fun xOf(local: Int, at: Int): Float = barLeft(local) + barPadLeft + at.toFloat() / barLen * usable

    fun staffBottom(staff: Staff) = if (staff == Staff.TREBLE) trebleBottom else bassBottom
    fun staffTop(staff: Staff) = staffBottom(staff) - 4 * g

    /** The y of a line or space: the bottom line of the staff is its bottom step, and each step up is half a gap. */
    fun yOf(staff: Staff, step: Int): Float = staffBottom(staff) - (step - staff.bottomStep) * g / 2

    /**
     * What a tap at ([x], [y]) means, snapping the time to a multiple of [grid] sixteenths. Null in the clef area at the left,
     * where there is nothing to put a note on.
     */
    fun hit(x: Float, y: Float, grid: Int): ScoreHit? {
        if (x < barsLeft - 0.2f * g || x > endX + 0.5f * g) return null
        val local = ((x - barsLeft) / barWidth).toInt().coerceIn(0, barCount - 1)
        val rel = (x - barLeft(local) - barPadLeft) / usable * barLen
        val g2 = grid.coerceAtLeast(1)
        val at = ((rel / g2).roundToInt() * g2).coerceIn(0, (barLen - 1) / g2 * g2)
        val staff = if (y < (trebleBottom + bassTop) / 2) Staff.TREBLE else Staff.BASS
        val step = staff.bottomStep + ((staffBottom(staff) - y) / (g / 2)).roundToInt()
        return ScoreHit(firstBar + local, staff, at, step.coerceIn(staff.bottomStep - 12, staff.bottomStep + 20))
    }
}

object ScoreLayout {
    /** The systems needed to show [score] [barsPerLine] bars to a line, [width] pixels wide with staff gap [g]. */
    fun systems(score: Score, barsPerLine: Int, width: Float, g: Float): List<SystemLayout> {
        val per = barsPerLine.coerceAtLeast(1)
        return (0 until (score.bars.size + per - 1) / per).map { i ->
            val first = i * per
            SystemLayout(first, minOf(per, score.bars.size - first), width, g, score.fifths, showTime = i == 0, barLen = score.barLen)
        }
    }

    /** Stem up for notes below the middle line, down from it, judged by the note farthest from the middle in a chord. */
    fun stemUp(staff: Staff, notes: List<ScoreNote>): Boolean {
        val far = notes.maxByOrNull { Math.abs(it.step - staff.middleStep) } ?: return true
        return far.step < staff.middleStep
    }
}
