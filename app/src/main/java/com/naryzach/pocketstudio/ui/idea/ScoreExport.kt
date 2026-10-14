package com.naryzach.pocketstudio.ui.idea

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.naryzach.pocketstudio.music.Score
import com.naryzach.pocketstudio.music.ScoreLayout
import java.io.OutputStream
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

/** The sheet music as a picture or a PDF, drawn by the same code that draws it on screen. */
object ScoreExport {
    private fun gapFor(width: Float, barsPerLine: Int) = width / (barsPerLine * 24f + 14f)

    private fun titlePaint(size: Float) = Paint().apply {
        isAntiAlias = true; color = android.graphics.Color.BLACK; textSize = size; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

    /** A PNG, [widthPx] wide on a white page. */
    fun png(score: Score, title: String, barsPerLine: Int, out: OutputStream, widthPx: Int = 1600) {
        val width = widthPx.toFloat()
        val g = gapFor(width, barsPerLine)
        val margin = 2.5f * g
        val systems = ScoreLayout.systems(score, barsPerLine, width - 2 * margin, g)
        val titleH = 4f * g
        val height = (titleH + systems.sumOf { it.height.toDouble() } + 2 * margin).toInt()
        val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.drawText(title, margin, margin + 1.6f * g, titlePaint(2.1f * g))
        val scope = CanvasDrawScope()
        var y = margin + titleH
        for (sys in systems) {
            scope.draw(Density(1f), LayoutDirection.Ltr, ComposeCanvas(canvas), Size(width, height.toFloat())) {
                translate(margin, y) { drawSystem(score, sys, Color.Black, Color.White) }
            }
            y += sys.height
        }
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
    }

    /** An A4 PDF, as many pages as it takes. */
    fun pdf(score: Score, title: String, barsPerLine: Int, out: OutputStream) {
        val pageW = 595
        val pageH = 842
        val g = gapFor(pageW.toFloat(), barsPerLine)
        val margin = 2.5f * g
        val systems = ScoreLayout.systems(score, barsPerLine, pageW - 2 * margin, g)
        val doc = PdfDocument()
        val scope = CanvasDrawScope()
        var page: PdfDocument.Page? = null
        var y = 0f
        var number = 0
        fun newPage(first: Boolean) {
            page?.let(doc::finishPage)
            number++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, number).create())
            page = p
            y = margin
            if (first) {
                p.canvas.drawText(title, margin, margin + 1.6f * g, titlePaint(2.1f * g))
                y += 4f * g
            }
        }
        newPage(true)
        for (sys in systems) {
            if (y + sys.height > pageH - margin) newPage(false)
            val canvas = page!!.canvas
            val top = y
            scope.draw(Density(1f), LayoutDirection.Ltr, ComposeCanvas(canvas), Size(pageW.toFloat(), pageH.toFloat())) {
                translate(margin, top) { drawSystem(score, sys, Color.Black, Color.White) }
            }
            y += sys.height
        }
        page?.let(doc::finishPage)
        doc.writeTo(out)
        doc.close()
    }
}
