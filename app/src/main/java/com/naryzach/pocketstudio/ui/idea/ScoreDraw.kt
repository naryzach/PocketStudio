package com.naryzach.pocketstudio.ui.idea

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import com.naryzach.pocketstudio.music.Score
import com.naryzach.pocketstudio.music.ScoreEvent
import com.naryzach.pocketstudio.music.ScoreLayout
import com.naryzach.pocketstudio.music.ScoreNote
import com.naryzach.pocketstudio.music.Staff
import com.naryzach.pocketstudio.music.SystemLayout
import kotlin.math.abs

/*
 * Drawing of a grand staff. Everything is made of lines, ovals and curves (no music font), so it looks the same on every phone and
 * can be drawn into a bitmap or a PDF page with the same code.
 */

/** Draws one line of music: [sys] says where everything goes, [score] what is in the bars. [mark] highlights a slot (the last tap). */
fun DrawScope.drawSystem(score: Score, sys: SystemLayout, ink: Color, paper: Color, mark: Pair<Int, Int>? = null, markColor: Color = Color.Transparent) {
    val g = sys.g
    val thin = maxOf(1f, g * 0.085f)
    val staffs = Staff.entries

    // the staff lines
    for (staff in staffs) for (i in 0..4) {
        val y = sys.staffBottom(staff) - i * g
        drawLine(ink, Offset(sys.lineX, y), Offset(sys.endX, y), thin)
    }
    // the line down the left edge and the brace joining the two staves
    drawLine(ink, Offset(sys.lineX, sys.trebleTop), Offset(sys.lineX, sys.bassBottom), thin * 1.6f)
    drawBrace(sys.braceX + 0.9f * g, sys.trebleTop, sys.bassBottom, g, ink)

    // clefs, key signature, time signature
    drawTrebleClef(sys.clefX + 1.0f * g, sys.yOf(Staff.TREBLE, 32), g, ink)
    drawBassClef(sys.clefX + 0.2f * g, sys.yOf(Staff.BASS, 24), g, ink)
    val keySteps = Score.keySignatureSteps(score.fifths)
    keySteps.forEachIndexed { i, step ->
        val x = sys.keyX + i * sys.keyStep + 0.4f * g
        drawAccidental(if (score.fifths > 0) 1 else -1, x, sys.yOf(Staff.TREBLE, step), g, ink)
        drawAccidental(if (score.fifths > 0) 1 else -1, x, sys.yOf(Staff.BASS, step - 14), g, ink)
    }
    if (sys.showTime) {
        for (staff in staffs) drawTimeSignature(score.num, score.den, sys.timeX + 1.0f * g, sys.staffBottom(staff), g, ink)
    }

    // bar lines (joined across both staves), and a heavier double bar at the very end
    for (local in 1..sys.barCount) {
        val x = sys.barLeft(local)
        val last = local == sys.barCount && sys.firstBar + sys.barCount >= score.bars.size
        if (last) {
            drawLine(ink, Offset(x - 0.35f * g, sys.trebleTop), Offset(x - 0.35f * g, sys.bassBottom), thin)
            drawLine(ink, Offset(x - 0.05f * g, sys.trebleTop), Offset(x - 0.05f * g, sys.bassBottom), g * 0.3f)
        } else drawLine(ink, Offset(x, sys.trebleTop), Offset(x, sys.bassBottom), thin)
    }

    // what was last tapped
    if (mark != null && mark.first in sys.firstBar until sys.firstBar + sys.barCount) {
        val local = mark.first - sys.firstBar
        val x = sys.xOf(local, mark.second)
        drawRoundRect(markColor, Offset(x - 0.9f * g, sys.trebleTop - 0.5f * g), Size(1.8f * g, sys.bassBottom - sys.trebleTop + g), CornerRadius(0.4f * g))
    }

    // the music
    for (local in 0 until sys.barCount) {
        val bar = score.bars.getOrNull(sys.firstBar + local) ?: continue
        for (staff in staffs) drawStaffBar(score, sys, local, staff, bar.of(staff), ink, paper)
    }
}

private fun DrawScope.drawStaffBar(score: Score, sys: SystemLayout, local: Int, staff: Staff, events: List<ScoreEvent>, ink: Color, paper: Color) {
    val g = sys.g
    val groups = beamGroups(events, score.beamSpan)
    val grouped = groups.flatten().toSet()
    // stem direction and tip for each beamed group, decided together so the stems share one beam
    val beamUp = HashMap<ScoreEvent, Boolean>()
    val beamTip = HashMap<ScoreEvent, Float>()
    for (group in groups) {
        val all = group.flatMap { it.notes }
        val up = ScoreLayout.stemUp(staff, all)
        val tip = if (up) group.minOf { sys.yOf(staff, it.notes.maxOf { n -> n.step }) } - 3.4f * g
        else group.maxOf { sys.yOf(staff, it.notes.minOf { n -> n.step }) } + 3.4f * g
        val limited = if (up) minOf(tip, sys.yOf(staff, staff.middleStep)) else maxOf(tip, sys.yOf(staff, staff.middleStep))
        group.forEach { beamUp[it] = up; beamTip[it] = limited }
        drawBeams(group, sys, local, staff, up, limited, ink)
    }
    for (e in events) {
        if (e.isRest) drawRest(e, sys, local, staff, score.barLen, ink)
        else drawChord(e, sys, local, staff, score.fifths, ink, paper, beamUp[e], beamTip[e], flagged = e !in grouped)
    }
}

/** Runs of two or more eighth or sixteenth notes in a row inside one beat share a beam. */
private fun beamGroups(events: List<ScoreEvent>, span: Int): List<List<ScoreEvent>> {
    val out = ArrayList<List<ScoreEvent>>()
    var run = ArrayList<ScoreEvent>()
    fun flush() { if (run.size >= 2) out.add(run); run = ArrayList() }
    for (e in events) {
        val beamable = !e.isRest && e.len <= 3
        if (!beamable) { flush(); continue }
        if (run.isNotEmpty() && run.last().at / span != e.at / span) flush()
        run.add(e)
    }
    flush()
    return out
}

private fun DrawScope.drawChord(e: ScoreEvent, sys: SystemLayout, local: Int, staff: Staff, fifths: Int, ink: Color, paper: Color, groupUp: Boolean?, groupTip: Float?, flagged: Boolean) {
    val g = sys.g
    val x = sys.xOf(local, e.at)
    val notes = e.notes.sortedBy { it.step }
    val up = groupUp ?: ScoreLayout.stemUp(staff, notes)
    val headW = 1.3f * g
    val stemW = maxOf(1f, g * 0.1f)
    val open = e.len >= 8
    val whole = e.len >= 16
    val order = if (up) notes else notes.asReversed()

    // heads: a second apart goes on the other side of the stem
    var prev: Int? = null
    var prevShifted = false
    var accidentalColumn = 0
    var prevAccidentalStep: Int? = null
    val headX = HashMap<ScoreNote, Float>()
    for (n in order) {
        val adjacent = prev != null && abs(n.step - prev) == 1
        val shifted = adjacent && !prevShifted
        val hx = x + (if (shifted) (if (up) headW * 0.92f else -headW * 0.92f) else 0f)
        headX[n] = hx
        val y = sys.yOf(staff, n.step)
        drawLedgerLines(sys, staff, n.step, hx, headW, ink)
        drawNoteHead(hx, y, g, ink, paper, open, whole)
        if (e.len == 3 || e.len == 6 || e.len == 12 || e.len == 24) {
            val onLine = (n.step - staff.bottomStep) % 2 == 0
            drawCircle(ink, 0.17f * g, Offset(hx + headW * 0.5f + 0.55f * g, if (onLine) y - 0.5f * g else y))
        }
        prev = n.step; prevShifted = shifted
    }
    // accidentals, top to bottom, staggered to the left when notes of a chord are close together
    for (n in notes.asReversed()) {
        val alter = n.alter ?: continue
        if (alter == Score.keyAlter(n.letter, fifths)) continue
        if (prevAccidentalStep != null && abs(prevAccidentalStep - n.step) < 6) accidentalColumn++ else accidentalColumn = 0
        prevAccidentalStep = n.step
        val hx = headX[n] ?: x
        drawAccidental(alter, hx - headW * 0.5f - 0.9f * g - accidentalColumn * 1.05f * g, sys.yOf(staff, n.step), g, ink)
    }

    if (whole) return
    // stem
    val lowY = sys.yOf(staff, notes.first().step)
    val highY = sys.yOf(staff, notes.last().step)
    val stemX = if (up) x + headW * 0.5f - stemW / 2 else x - headW * 0.5f + stemW / 2
    val tip = groupTip ?: if (up) minOf(highY - 3.4f * g, sys.yOf(staff, staff.middleStep)) else maxOf(lowY + 3.4f * g, sys.yOf(staff, staff.middleStep))
    drawLine(ink, Offset(stemX, if (up) lowY else highY), Offset(stemX, tip), stemW)
    if (flagged && e.len <= 3) drawFlags(stemX, tip, up, if (e.len == 1) 2 else 1, g, ink)
}

internal fun DrawScope.drawNoteHead(x: Float, y: Float, g: Float, ink: Color, paper: Color, open: Boolean, whole: Boolean) {
    val w = if (whole) 1.55f * g else 1.3f * g
    val h = 0.98f * g
    if (whole) {
        // a ring with an upright oval hole, as a whole note is drawn
        drawOval(ink, Offset(x - w / 2, y - h / 2), Size(w, h))
        rotate(-55f, Offset(x, y)) { drawOval(paper, Offset(x - 0.34f * g, y - 0.2f * g), Size(0.68f * g, 0.4f * g)) }
        return
    }
    rotate(-22f, Offset(x, y)) {
        if (open) {
            drawOval(ink, Offset(x - w / 2, y - h / 2), Size(w, h), style = Stroke(g * 0.26f))
        } else {
            drawOval(ink, Offset(x - w / 2, y - h / 2), Size(w, h))
        }
    }
}

private fun DrawScope.drawLedgerLines(sys: SystemLayout, staff: Staff, step: Int, x: Float, headW: Float, ink: Color) {
    val g = sys.g
    val top = staff.bottomStep + 8
    val lines = ArrayList<Int>()
    var s = staff.bottomStep - 2
    while (s >= step) { lines.add(s); s -= 2 }
    s = top + 2
    while (s <= step) { lines.add(s); s += 2 }
    for (l in lines) drawLine(ink, Offset(x - headW * 0.95f, sys.yOf(staff, l)), Offset(x + headW * 0.95f, sys.yOf(staff, l)), maxOf(1f, g * 0.085f))
}

internal fun DrawScope.drawFlags(stemX: Float, tip: Float, up: Boolean, count: Int, g: Float, ink: Color) {
    for (i in 0 until count) {
        val start = if (up) tip + i * 0.95f * g else tip - i * 0.95f * g
        val dir = if (up) 1f else -1f
        val p = Path().apply {
            moveTo(stemX, start)
            cubicTo(stemX + 0.1f * g, start + dir * 0.8f * g, stemX + 1.3f * g, start + dir * 1.0f * g, stemX + 0.95f * g, start + dir * 2.3f * g)
            cubicTo(stemX + 1.35f * g, start + dir * 1.2f * g, stemX + 0.3f * g, start + dir * 1.1f * g, stemX, start + dir * 1.35f * g)
            close()
        }
        drawPath(p, ink)
    }
}

private fun DrawScope.drawBeams(group: List<ScoreEvent>, sys: SystemLayout, local: Int, staff: Staff, up: Boolean, tip: Float, ink: Color) {
    val g = sys.g
    val headW = 1.3f * g
    val thick = 0.5f * g
    fun stemX(e: ScoreEvent) = sys.xOf(local, e.at) + (if (up) headW * 0.5f else -headW * 0.5f)
    val first = stemX(group.first())
    val last = stemX(group.last())
    val top = if (up) tip else tip - thick
    drawRect(ink, Offset(first - 0.05f * g, top), Size(last - first + 0.1f * g, thick))
    // a second beam for sixteenths: across two in a row, or a short stub on one that stands alone
    group.forEachIndexed { i, e ->
        if (e.len != 1) return@forEachIndexed
        val next = group.getOrNull(i + 1)
        val before = group.getOrNull(i - 1)
        val y2 = if (up) top + 0.8f * g else top - 0.8f * g
        when {
            next != null && next.len == 1 -> drawRect(ink, Offset(stemX(e), y2), Size(stemX(next) - stemX(e), thick * 0.9f))
            before != null && before.len == 1 -> Unit // joined to it already
            next != null -> drawRect(ink, Offset(stemX(e), y2), Size(g * 0.9f, thick * 0.9f))
            else -> drawRect(ink, Offset(stemX(e) - g * 0.9f, y2), Size(g * 0.9f, thick * 0.9f))
        }
    }
}

private fun DrawScope.drawRest(e: ScoreEvent, sys: SystemLayout, local: Int, staff: Staff, barLen: Int, ink: Color) {
    val g = sys.g
    val whole = e.len >= 16
    val x = if (e.len == barLen) (sys.barLeft(local) + sys.barLeft(local + 1)) / 2 else sys.xOf(local, e.at)
    val mid = sys.yOf(staff, staff.middleStep)
    val w = maxOf(1f, g * 0.1f)
    val dotted = e.len == 3 || e.len == 6 || e.len == 12 || e.len == 24
    var dotX = x + 1.0f * g
    when {
        whole -> {
            val line = sys.yOf(staff, staff.bottomStep + 6)
            drawRect(ink, Offset(x - 0.8f * g, line), Size(1.6f * g, 0.5f * g))
            dotX = x + 1.2f * g
        }
        e.len >= 8 -> {
            drawRect(ink, Offset(x - 0.8f * g, mid - 0.5f * g), Size(1.6f * g, 0.5f * g))
            dotX = x + 1.2f * g
        }
        e.len >= 4 -> {
            val p = Path().apply {
                moveTo(x - 0.25f * g, mid - 1.5f * g)
                lineTo(x + 0.45f * g, mid - 0.55f * g)
                lineTo(x - 0.25f * g, mid + 0.25f * g)
                lineTo(x + 0.4f * g, mid + 1.0f * g)
                cubicTo(x - 0.5f * g, mid + 0.8f * g, x - 0.6f * g, mid + 1.8f * g, x + 0.05f * g, mid + 1.7f * g)
            }
            drawPath(p, ink, style = Stroke(g * 0.34f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        else -> {
            val flags = if (e.len == 1) 2 else 1
            for (i in 0 until flags) {
                val cy = mid - 0.6f * g + i * 1.0f * g
                drawCircle(ink, 0.32f * g, Offset(x - 0.35f * g, cy))
                drawLine(ink, Offset(x - 0.25f * g, cy + 0.2f * g), Offset(x + 0.2f * g, cy), w * 1.6f, StrokeCap.Round)
            }
            drawLine(ink, Offset(x + 0.2f * g, mid - 0.6f * g), Offset(x - 0.3f * g + (flags - 1) * 0.0f, mid + 0.4f * g + (flags - 1) * 1.0f * g), w * 1.6f, StrokeCap.Round)
        }
    }
    if (dotted) drawCircle(ink, 0.17f * g, Offset(dotX, mid - 0.5f * g))
}

/** A sharp (1), flat (-1) or natural (0) sign centered on ([x], [y]). */
fun DrawScope.drawAccidental(alter: Int, x: Float, y: Float, g: Float, ink: Color) {
    val w = maxOf(1f, g * 0.1f)
    when (alter) {
        1 -> {
            drawLine(ink, Offset(x - 0.22f * g, y - 1.15f * g), Offset(x - 0.22f * g, y + 1.25f * g), w)
            drawLine(ink, Offset(x + 0.22f * g, y - 1.25f * g), Offset(x + 0.22f * g, y + 1.15f * g), w)
            drawLine(ink, Offset(x - 0.5f * g, y - 0.15f * g), Offset(x + 0.5f * g, y - 0.55f * g), g * 0.3f)
            drawLine(ink, Offset(x - 0.5f * g, y + 0.6f * g), Offset(x + 0.5f * g, y + 0.2f * g), g * 0.3f)
        }
        -1 -> {
            drawLine(ink, Offset(x - 0.2f * g, y - 1.9f * g), Offset(x - 0.2f * g, y + 0.5f * g), w * 1.1f)
            val bowl = Path().apply {
                moveTo(x - 0.2f * g, y + 0.5f * g)
                cubicTo(x + 0.9f * g, y + 0.0f * g, x + 0.9f * g, y - 1.0f * g, x - 0.2f * g, y - 0.5f * g)
            }
            drawPath(bowl, ink, style = Stroke(g * 0.22f, cap = StrokeCap.Round))
        }
        else -> {
            drawLine(ink, Offset(x - 0.22f * g, y - 1.3f * g), Offset(x - 0.22f * g, y + 0.6f * g), w)
            drawLine(ink, Offset(x + 0.22f * g, y - 0.6f * g), Offset(x + 0.22f * g, y + 1.3f * g), w)
            drawLine(ink, Offset(x - 0.22f * g, y - 0.35f * g), Offset(x + 0.22f * g, y - 0.55f * g), g * 0.28f)
            drawLine(ink, Offset(x - 0.22f * g, y + 0.5f * g), Offset(x + 0.22f * g, y + 0.3f * g), g * 0.28f)
        }
    }
}

/** The treble (G) clef: a tall spiral that winds round the second line. [x] is the middle of the stem, [yG] the G line. */
private fun DrawScope.drawTrebleClef(x: Float, yG: Float, g: Float, ink: Color) {
    val p = Path().apply {
        // from the foot, up the stem, round the top and back down through the staff into the lower curl
        moveTo(x - 0.65f * g, yG + 2.35f * g)
        cubicTo(x - 0.55f * g, yG + 3.2f * g, x + 0.75f * g, yG + 3.3f * g, x + 0.7f * g, yG + 2.2f * g)
        cubicTo(x + 0.65f * g, yG + 1.2f * g, x + 0.1f * g, yG - 0.3f * g, x + 0.05f * g, yG - 2.0f * g)
        cubicTo(x + 0.0f * g, yG - 3.4f * g, x + 0.55f * g, yG - 4.8f * g, x + 0.75f * g, yG - 4.5f * g)
        cubicTo(x + 1.0f * g, yG - 4.0f * g, x + 0.3f * g, yG - 2.6f * g, x - 0.4f * g, yG - 1.7f * g)
        cubicTo(x - 1.5f * g, yG - 0.4f * g, x - 1.3f * g, yG + 0.9f * g, x - 0.1f * g, yG + 1.1f * g)
        cubicTo(x + 1.2f * g, yG + 1.2f * g, x + 1.5f * g, yG - 0.2f * g, x + 0.9f * g, yG - 0.8f * g)
        cubicTo(x + 0.4f * g, yG - 1.3f * g, x - 0.5f * g, yG - 0.8f * g, x - 0.35f * g, yG - 0.1f * g)
        cubicTo(x - 0.25f * g, yG + 0.3f * g, x + 0.3f * g, yG + 0.3f * g, x + 0.45f * g, yG - 0.1f * g)
    }
    drawPath(p, ink, style = Stroke(g * 0.26f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(ink, 0.3f * g, Offset(x - 0.65f * g, yG + 2.35f * g))
}

/** The bass (F) clef: a dot on the F line with a curve sweeping over and down, and two dots beside it. */
private fun DrawScope.drawBassClef(x: Float, yF: Float, g: Float, ink: Color) {
    drawCircle(ink, 0.5f * g, Offset(x + 0.3f * g, yF))
    val p = Path().apply {
        moveTo(x + 0.3f * g, yF - 0.45f * g)
        cubicTo(x + 1.5f * g, yF - 0.9f * g, x + 2.3f * g, yF - 0.1f * g, x + 2.0f * g, yF + 1.0f * g)
        cubicTo(x + 1.7f * g, yF + 2.0f * g, x + 0.9f * g, yF + 2.6f * g, x + 0.0f * g, yF + 3.0f * g)
    }
    drawPath(p, ink, style = Stroke(g * 0.34f, cap = StrokeCap.Round))
    drawCircle(ink, 0.2f * g, Offset(x + 2.9f * g, yF - 0.5f * g))
    drawCircle(ink, 0.2f * g, Offset(x + 2.9f * g, yF + 0.5f * g))
}

private fun DrawScope.drawBrace(x: Float, top: Float, bottom: Float, g: Float, ink: Color) {
    val mid = (top + bottom) / 2
    val half = (bottom - top) / 2
    val w = 0.9f * g
    val p = Path().apply {
        moveTo(x, top)
        cubicTo(x - w * 1.4f, top + half * 0.15f, x - w * 0.2f, top + half * 0.7f, x - w * 1.2f, mid)
        cubicTo(x - w * 0.2f, bottom - half * 0.7f, x - w * 1.4f, bottom - half * 0.15f, x, bottom)
        cubicTo(x - w * 0.7f, bottom - half * 0.2f, x - w * 0.6f, mid + half * 0.5f, x - w * 1.9f, mid)
        cubicTo(x - w * 0.6f, mid - half * 0.5f, x - w * 0.7f, top + half * 0.2f, x, top)
        close()
    }
    drawPath(p, ink)
}

private fun DrawScope.drawTimeSignature(num: Int, den: Int, x: Float, staffBottom: Float, g: Float, ink: Color) {
    val paint = Paint().apply {
        isAntiAlias = true
        color = android.graphics.Color.argb((ink.alpha * 255).toInt(), (ink.red * 255).toInt(), (ink.green * 255).toInt(), (ink.blue * 255).toInt())
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textSize = g * 2.7f
    }
    drawIntoCanvas { c ->
        c.nativeCanvas.drawText(num.toString(), x, staffBottom - 2f * g - 0.25f * g, paint)
        c.nativeCanvas.drawText(den.toString(), x, staffBottom - 0.0f * g - 0.25f * g, paint)
    }
}
