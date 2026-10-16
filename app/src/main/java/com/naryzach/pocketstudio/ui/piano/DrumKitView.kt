package com.naryzach.pocketstudio.ui.piano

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val FLASH_MS = 260L

/**
 * The drum kit as a cartoon seen from above: hi-hats, crash, ride, toms and snare as large circles, the kick drum as a rectangle with its pedal,
 * and a clap pad. Any number of fingers; a harder hit nearer the middle of a drum. A finger hits the drum it lands on once, and sliding it on to
 * another does not hit that one. A drum lights and squashes a little when hit, then settles back.
 */
@Composable
internal fun DrumKitView(held: Set<Int>, onHit: (Int, Float) -> Unit, onRelease: (Int) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val hit by rememberUpdatedState(onHit)
    val lift by rememberUpdatedState(onRelease)
    val view = LocalView.current
    var bounds by remember { mutableStateOf<Rect?>(null) }
    DisposableEffect(bounds) {
        bounds?.let { b -> ViewCompat.setSystemGestureExclusionRects(view, listOf(android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))) }
        onDispose { ViewCompat.setSystemGestureExclusionRects(view, emptyList()) }
    }

    // when each drum was last hit, and a clock that only runs while something is still fading
    val hitAt = remember { mutableStateMapOf<Int, Long>() }
    var clock by remember { mutableLongStateOf(0L) }
    var hits by remember { mutableIntStateOf(0) }
    LaunchedEffect(hits) {
        while (true) {
            val now = androidx.compose.runtime.withFrameMillis { it }
            clock = now
            if (hitAt.values.all { now - it > FLASH_MS }) break
        }
    }
    fun glowOf(midi: Int): Float {
        if (midi in held) return 1f
        val at = hitAt[midi] ?: return 0f
        return (1f - (clock - at).coerceAtLeast(0L) / FLASH_MS.toFloat()).coerceIn(0f, 1f)
    }

    val floor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    Canvas(
        modifier.fillMaxSize().onGloballyPositioned { bounds = it.boundsInWindow() }.pointerInput(Unit) {
            val fingers = HashMap<PointerId, Int>()
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    for (change in event.changes) {
                        val id = change.id
                        if (change.pressed) {
                            if (!fingers.containsKey(id)) {
                                val stage = Stage(size.width.toFloat(), size.height.toFloat())
                                val picked = KitLayout.pick((change.position.x - stage.ox) / stage.u, (change.position.y - stage.oy) / stage.u)
                                if (picked == null) fingers[id] = -1
                                else {
                                    val midi = picked.piece.pad.midi
                                    fingers[id] = midi
                                    hitAt[midi] = System.nanoTime() / 1_000_000L
                                    hits++
                                    hit(midi, (0.95f - 0.4f * picked.distance.coerceIn(0f, 1f)).coerceIn(0.5f, 0.95f))
                                }
                            }
                            change.consume()
                        } else fingers.remove(id)?.let { midi -> if (midi >= 0 && fingers.values.none { it == midi }) lift(midi) }
                    }
                }
            }
        },
    ) {
        val st = Stage(size.width, size.height)
        // the rug the kit stands on
        drawRoundRect(floor, Offset(st.x(0f), st.y(0f)), Size(st.s(KitLayout.WIDTH), st.s(KitLayout.HEIGHT)), CornerRadius(st.s(0.1f)))
        KitLayout.pieces.forEach { p ->
            val glow = glowOf(p.pad.midi)
            when (p.look) {
                KitLayout.Look.CRASH, KitLayout.Look.RIDE -> cymbal(st, p.x, p.y, p.rx, glow, measurer, p.pad.label)
                KitLayout.Look.HAT_CLOSED -> hat(st, p, open = false, glow, measurer)
                KitLayout.Look.HAT_OPEN -> hat(st, p, open = true, glow, measurer)
                KitLayout.Look.TOM -> drum(st, p, Kit.tom, glow, measurer)
                KitLayout.Look.FLOOR_TOM -> drum(st, p, Kit.floorTom, glow, measurer)
                KitLayout.Look.SNARE -> drum(st, p, Kit.snare, glow, measurer)
                KitLayout.Look.KICK -> kick(st, p, glow, measurer)
                KitLayout.Look.PAD -> clapPad(st, p, glow, measurer)
            }
        }
    }
}

/** The colors of the kit. They are the same in the light and dark themes, like the ivory of the piano keys. */
private object Kit {
    val cream = Color(0xFFF6EFDD)
    val ink = Color(0xFF3B342A)
    val metal = Color(0xFF9AA0AA)
    val metalLight = Color(0xFFD3D8E0)
    val goldLight = Color(0xFFEFCB6B)
    val goldDark = Color(0xFFB9861C)
    val goldRim = Color(0xFF8A6210)
    val tom = Color(0xFF3F7CB8)
    val floorTom = Color(0xFF356C9F)
    val snare = Color(0xFF5B6B8C)
    val kick = Color(0xFFB4532A)
    val pad = Color(0xFF7C5CE0)
}

/** The kit's own units on the screen: one unit is [u] pixels, and the picture is centered with [ox], [oy] left over around it. */
private class Stage(width: Float, height: Float) {
    val u = min(height / KitLayout.HEIGHT, width / KitLayout.WIDTH)
    val ox = (width - KitLayout.WIDTH * u) / 2f
    val oy = (height - KitLayout.HEIGHT * u) / 2f
    fun x(v: Float) = ox + v * u
    fun y(v: Float) = oy + v * u
    fun s(v: Float) = v * u
}

// ---- the pieces, seen from above ------------------------------------------------------------------------------------------------

private fun DrawScope.label(measurer: TextMeasurer, text: String, cx: Float, cy: Float, size: Float, color: Color) {
    if (text.isEmpty()) return
    val layout = measurer.measure(text, TextStyle(fontSize = size.toSp(), fontWeight = FontWeight.Bold, color = color))
    drawText(layout, topLeft = Offset(cx - layout.size.width / 2f, cy - layout.size.height / 2f))
}

private fun DrawScope.labelSize(st: Stage) = maxOf(st.s(0.05f), 12.dp.toPx())

/** A soft shadow under a piece, so it sits on the rug; a cymbal is higher up, so its shadow falls further. */
private fun DrawScope.shadow(st: Stage, cx: Float, cy: Float, r: Float, height: Float = 1f) =
    drawCircle(Color.Black.copy(alpha = 0.13f + 0.04f * (height - 1f)), r, Offset(cx + st.s(0.008f) * height, cy + st.s(0.016f) * height))

/** A cymbal from above: gold, with rings and a bell in the middle. */
private fun DrawScope.cymbal(
    st: Stage, x: Float, y: Float, r: Float, glow: Float, measurer: TextMeasurer, text: String,
    offset: Offset = Offset.Zero, shade: Float = 0f,
) {
    val cx = st.x(x) + offset.x
    val cy = st.y(y) + offset.y
    val rad = st.s(r)
    withTransform({ scale(1f - 0.05f * glow, 1f - 0.05f * glow, Offset(cx, cy)) }) {
        shadow(st, cx, cy, rad, height = 2.2f)
        if (glow > 0f) drawCircle(Kit.goldLight.copy(alpha = 0.55f * glow), rad * 1.12f, Offset(cx, cy))
        drawCircle(Kit.goldRim, rad, Offset(cx, cy))
        drawCircle(
            Brush.radialGradient(
                listOf(lerp(Kit.goldLight, Color.White, 0.5f * glow), lerp(lerp(Kit.goldDark, Color.Black, shade), Kit.goldLight, 0.5f * glow)),
                center = Offset(cx - rad * 0.25f, cy - rad * 0.25f), radius = rad * 1.4f,
            ),
            rad * 0.95f, Offset(cx, cy),
        )
        drawCircle(Kit.goldRim.copy(alpha = 0.3f), rad * 0.78f, Offset(cx, cy), style = Stroke(st.s(0.004f)))
        drawCircle(Kit.goldRim.copy(alpha = 0.3f), rad * 0.58f, Offset(cx, cy), style = Stroke(st.s(0.004f)))
        drawCircle(Kit.goldLight.copy(alpha = 0.75f), rad * 0.3f, Offset(cx, cy))
        drawCircle(Kit.goldRim.copy(alpha = 0.45f), rad * 0.3f, Offset(cx, cy), style = Stroke(st.s(0.005f)))
        label(measurer, text, cx, cy, labelSize(st), Kit.ink)
    }
}

/** The hi-hat: two cymbals on one stand. Closed, they are one disc; open, the top one is lifted off the other, which shows beside it. */
private fun DrawScope.hat(st: Stage, p: KitLayout.Piece, open: Boolean, glow: Float, measurer: TextMeasurer) {
    val gap = if (open) st.s(0.05f) else st.s(0.012f)
    // the cymbal underneath peeks out from behind the one on top
    cymbal(st, p.x, p.y, p.rx, 0f, measurer, "", offset = Offset(gap, gap), shade = 0.25f)
    cymbal(st, p.x, p.y, p.rx, glow, measurer, p.pad.label, offset = Offset(-gap * 0.4f, -gap * 0.4f))
}

/** A tom or the snare from above: the shell as a colored ring with lugs, the hoop, and the head with the name of the drum on it. */
private fun DrawScope.drum(st: Stage, p: KitLayout.Piece, shell: Color, glow: Float, measurer: TextMeasurer) {
    val cx = st.x(p.x)
    val cy = st.y(p.y)
    val r = st.s(p.rx)
    val squash = 1f - 0.04f * glow
    withTransform({ scale(squash, squash, Offset(cx, cy)) }) {
        shadow(st, cx, cy, r)
        if (p.look == KitLayout.Look.SNARE) {
            // the strainer that switches the wires on and off, on the side of the shell (turned to wherever this drum was left)
            withTransform({ rotate(p.angle, Offset(cx, cy)) }) {
                drawRoundRect(Kit.metalLight, Offset(cx + r * 0.9f, cy - r * 0.14f), Size(r * 0.2f, r * 0.28f), CornerRadius(r * 0.05f))
            }
        }
        drawCircle(lerp(shell, Color.Black, 0.25f), r, Offset(cx, cy))
        drawCircle(shell, r * 0.97f, Offset(cx, cy))
        for (i in 0 until 8) {
            val a = (i * 45 + 22.5f + p.angle) * PI.toFloat() / 180f
            drawCircle(Kit.metalLight, r * 0.045f, Offset(cx + cos(a) * r * 0.9f, cy + sin(a) * r * 0.9f))
        }
        drawCircle(if (p.look == KitLayout.Look.SNARE) Kit.metalLight else Kit.metal, r * 0.84f, Offset(cx, cy))
        drawCircle(lerp(Kit.cream, shell, 0.5f * glow), r * 0.78f, Offset(cx, cy))
        drawCircle(shell.copy(alpha = 0.3f), r * 0.58f, Offset(cx, cy), style = Stroke(st.s(0.004f)))
        label(measurer, p.pad.label, cx, cy, labelSize(st), Kit.ink)
    }
}

/** The kick drum from above is a rectangle: the shell lying on its side with a hoop at each end and its pedal toward the drummer (at the bottom). */
private fun DrawScope.kick(st: Stage, p: KitLayout.Piece, glow: Float, measurer: TextMeasurer) {
    val cx = st.x(p.x)
    val cy = st.y(p.y)
    val w = st.s(p.rx)
    val h = st.s(p.ry)
    val squash = 1f - 0.03f * glow
    withTransform({ scale(squash, squash, Offset(cx, cy)) }) {
        // the pedal: a footboard below the drum on a short arm
        drawRoundRect(Kit.metal, Offset(cx - st.s(0.012f), cy + h - st.s(0.01f)), Size(st.s(0.024f), st.s(0.04f)))
        drawRoundRect(Kit.metal, Offset(cx - st.s(0.075f), cy + h + st.s(0.02f)), Size(st.s(0.15f), st.s(0.04f)), CornerRadius(st.s(0.015f)))
        // the shell, lit down the middle so it reads as a cylinder
        val corner = CornerRadius(st.s(0.05f))
        drawRoundRect(Color.Black.copy(alpha = 0.14f), Offset(cx - w + st.s(0.008f), cy - h + st.s(0.016f)), Size(w * 2, h * 2), corner)
        val dark = lerp(Kit.kick, Color.Black, 0.3f)
        drawRoundRect(
            Brush.horizontalGradient(listOf(dark, Kit.kick, lerp(lerp(Kit.kick, Color.White, 0.3f), Kit.cream, 0.4f * glow), Kit.kick, dark), startX = cx - w, endX = cx + w),
            Offset(cx - w, cy - h), Size(w * 2, h * 2), corner,
        )
        // a hoop at each end, with its lugs
        val hoop = h * 0.26f
        for (top in listOf(true, false)) {
            val y0 = if (top) cy - h else cy + h - hoop
            drawRoundRect(Kit.metal, Offset(cx - w, y0), Size(w * 2, hoop), CornerRadius(st.s(0.05f)))
            for (f in listOf(-0.7f, -0.35f, 0f, 0.35f, 0.7f)) {
                drawCircle(Kit.metalLight, st.s(0.012f), Offset(cx + w * f, y0 + hoop / 2f))
            }
        }
        // the name, on a plate in the middle
        val plate = Size(w * 0.9f, h * 0.7f)
        drawRoundRect(lerp(Kit.cream, Kit.kick, 0.5f * glow), Offset(cx - plate.width / 2f, cy - plate.height / 2f), plate, CornerRadius(st.s(0.03f)))
        label(measurer, p.pad.label, cx, cy, labelSize(st), Kit.ink)
    }
}

/** The clap is not a part of a drum kit, so it is a little electronic pad beside it. */
private fun DrawScope.clapPad(st: Stage, p: KitLayout.Piece, glow: Float, measurer: TextMeasurer) {
    val cx = st.x(p.x)
    val cy = st.y(p.y)
    val r = st.s(p.rx)
    val squash = 1f - 0.05f * glow
    withTransform({ rotate(p.angle, Offset(cx, cy)); scale(squash, squash, Offset(cx, cy)) }) {
        drawRoundRect(lerp(Kit.pad, Color.Black, 0.3f), Offset(cx - r, cy - r + st.s(0.014f)), Size(r * 2, r * 2), CornerRadius(r * 0.3f))
        drawRoundRect(lerp(Kit.pad, Color.White, 0.45f * glow), Offset(cx - r, cy - r), Size(r * 2, r * 2), CornerRadius(r * 0.3f))
        drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(cx - r * 0.82f, cy - r * 0.82f), Size(r * 1.64f, r * 1.64f), CornerRadius(r * 0.2f), style = Stroke(st.s(0.004f)))
        // two sparks, as if clapping
        for (side in listOf(-1f, 1f)) {
            drawLine(Color.White.copy(alpha = 0.8f), Offset(cx + side * r * 0.35f, cy - r * 0.45f), Offset(cx + side * r * 0.55f, cy - r * 0.65f), st.s(0.007f), StrokeCap.Round)
        }
        label(measurer, p.pad.label, cx, cy + r * 0.12f, labelSize(st), Color.White)
    }
}
