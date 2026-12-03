package com.naryzach.pocketstudio.ui.pads

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import com.naryzach.pocketstudio.audio.Pads
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val FLASH_MS = 280L

/** The colours of the pads. They are the same in the light and dark themes, like the ivory of the piano keys. */
internal fun toneColor(tone: Pads.Tone): Color = when (tone) {
    Pads.Tone.KICK -> Color(0xFFB4532A)
    Pads.Tone.SNARE -> Color(0xFF5B6B8C)
    Pads.Tone.HAT -> Color(0xFFB98A1F)
    Pads.Tone.TOM -> Color(0xFF2F7FA3)
    Pads.Tone.CYMBAL -> Color(0xFF9A7418)
    Pads.Tone.CLAP -> Color(0xFF7C5CE0)
    Pads.Tone.PERC -> Color(0xFF3E8E5A)
    Pads.Tone.HOME -> Color(0xFF1F8A70)
    Pads.Tone.AWAY -> Color(0xFF3F7CB8)
    Pads.Tone.TENSION -> Color(0xFFD0782A)
    Pads.Tone.CHORD -> Color(0xFF7C5CE0)
    Pads.Tone.ROOT -> Color(0xFF1F8A70)
    Pads.Tone.NOTE -> Color(0xFF4A5568)
}

/**
 * The pads: four rows of four, filling the space. Any number of fingers at once. A finger strikes the pad it lands on and keeps hold of that
 * one until it lifts (sliding on to another strikes nothing), and a harder hit is nearer the middle of a pad when [dynamics] is on. A pad lights
 * and squashes a little when struck, then settles; an empty pad is only an outline.
 */
@Composable
internal fun PadGrid(
    pads: List<Pads.Pad?>, down: Set<Int>, dynamics: Boolean, onDown: (Int, Float) -> Unit, onUp: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val strike by rememberUpdatedState(onDown)
    val lift by rememberUpdatedState(onUp)
    val dynamic by rememberUpdatedState(dynamics)

    // an inward swipe from the screen edge is the Back gesture: leave the pads alone while they are played
    val view = LocalView.current
    var bounds by remember { mutableStateOf<Rect?>(null) }
    DisposableEffect(bounds) {
        bounds?.let { b -> ViewCompat.setSystemGestureExclusionRects(view, listOf(android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))) }
        onDispose { ViewCompat.setSystemGestureExclusionRects(view, emptyList()) }
    }

    // when each pad was last struck, and a clock that only runs while something is still fading
    val hitAt = remember { mutableStateMapOf<Int, Long>() }
    var clock by remember { mutableLongStateOf(0L) }
    var hits by remember { mutableIntStateOf(0) }
    LaunchedEffect(hits) {
        while (true) {
            val now = withFrameMillis { it }
            clock = now
            if (hitAt.values.all { now - it > FLASH_MS }) break
        }
    }
    fun glowOf(index: Int): Float {
        if (index in down) return 1f
        val at = hitAt[index] ?: return 0f
        return (1f - (clock - at).coerceAtLeast(0L) / FLASH_MS.toFloat()).coerceIn(0f, 1f)
    }

    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    Canvas(
        modifier.fillMaxSize().semantics { contentDescription = "Pads" }.onGloballyPositioned { bounds = it.boundsInWindow() }.pointerInput(pads) {
            val fingers = HashMap<PointerId, Int>()
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    for (change in event.changes) {
                        val id = change.id
                        if (change.pressed) {
                            if (!fingers.containsKey(id)) {
                                val x = (change.position.x / size.width * Pads.COLS).coerceIn(0f, Pads.COLS - 0.001f)
                                val y = (change.position.y / size.height * Pads.ROWS).coerceIn(0f, Pads.ROWS - 0.001f)
                                val col = x.toInt()
                                val row = y.toInt()
                                val index = row * Pads.COLS + col
                                if (pads.getOrNull(index) == null) fingers[id] = -1
                                else {
                                    fingers[id] = index
                                    hitAt[index] = System.nanoTime() / 1_000_000L
                                    hits++
                                    val fromMiddle = max(abs(x - col - 0.5f), abs(y - row - 0.5f)) * 2f
                                    strike(index, Pads.velocity(fromMiddle, dynamic))
                                }
                            }
                            change.consume()
                        } else fingers.remove(id)?.let { index -> if (index >= 0) lift(index) }
                    }
                }
            }
        },
    ) {
        val gap = 6.dp.toPx()
        val cw = size.width / Pads.COLS
        val ch = size.height / Pads.ROWS
        val radius = min(cw, ch) * 0.14f
        val unit = min(cw, ch) - gap
        val room = (cw - gap) * 0.9f
        // one size of lettering for the whole grid: as big as fits the longest name (a name of two words goes on two lines when that helps)
        fun lines(label: String, shrink: Boolean) = if (shrink && ' ' in label) label.replaceFirst(" ", "\n") else label
        fun widthAt(label: String, px: Float) = measurer.measure(label, TextStyle(fontSize = px.toSp(), fontWeight = FontWeight.Bold), maxLines = 2).size.width.toFloat()
        val startPx = unit * 0.27f
        val letterPx = pads.filterNotNull().minOfOrNull { pad ->
            var text = pad.label
            if (widthAt(text, startPx) > room) text = lines(text, true)
            val w = widthAt(text, startPx)
            if (w > room) startPx * room / w else startPx
        } ?: startPx
        pads.forEachIndexed { index, pad ->
            val left = (index % Pads.COLS) * cw + gap / 2
            val top = (index / Pads.COLS) * ch + gap / 2
            val w = cw - gap
            val h = ch - gap
            if (pad == null) {
                drawRoundRect(empty, Offset(left, top), Size(w, h), CornerRadius(radius), style = Stroke(1.5.dp.toPx()))
                return@forEachIndexed
            }
            val glow = glowOf(index)
            val base = toneColor(pad.tone)
            val centre = Offset(left + w / 2, top + h / 2)
            val squash = 1f - 0.05f * glow
            withTransform({ scale(squash, squash, centre) }) {
                // the pad stands a little above the surface: a darker edge under it
                drawRoundRect(lerp(base, Color.Black, 0.35f), Offset(left, top + 3.dp.toPx()), Size(w, h), CornerRadius(radius))
                drawRoundRect(lerp(base, Color.White, 0.5f * glow), Offset(left, top), Size(w, h), CornerRadius(radius))
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(left + 3.dp.toPx(), top + 3.dp.toPx()), Size(w - 6.dp.toPx(), h - 6.dp.toPx()), CornerRadius(radius * 0.7f), style = Stroke(1.dp.toPx()))
                // the name, with a small line under it
                val textColor = if (glow > 0.6f) Color(0xFF1C1C1E) else Color.White
                var label = pad.label
                if (widthAt(label, letterPx) > room) label = lines(label, true)
                val big = measurer.measure(label, TextStyle(fontSize = letterPx.toSp(), fontWeight = FontWeight.Bold, color = textColor, textAlign = TextAlign.Center, lineHeight = (letterPx * 1.05f).toSp()), maxLines = 2)
                val small = if (pad.sub.isEmpty()) null else measurer.measure(pad.sub, TextStyle(fontSize = (unit * 0.14f).toSp(), color = textColor.copy(alpha = 0.85f)), maxLines = 1)
                val total = big.size.height + (small?.size?.height ?: 0)
                var y = centre.y - total / 2f
                drawText(big, topLeft = Offset(centre.x - big.size.width / 2f, y))
                y += big.size.height
                small?.let { drawText(it, topLeft = Offset(centre.x - it.size.width / 2f, y)) }
            }
        }
    }
}
