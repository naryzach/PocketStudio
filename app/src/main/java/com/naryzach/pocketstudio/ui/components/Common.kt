package com.naryzach.pocketstudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.naryzach.pocketstudio.ui.theme.studio
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** "3:07" or "1:02:09". */
fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** "3:07.4": the recording timer, with tenths. */
fun formatClockTenths(ms: Long): String = formatClock(ms) + "." + ((ms.coerceAtLeast(0) % 1000) / 100)

/** A clip's length: tenths of a second for short ones ("0:00.6"), so a trimmed half-second take doesn't read as "0:00". */
fun formatDuration(ms: Long): String = if (ms < 10_000) formatClockTenths(ms) else formatClock(ms)

/** The playhead time, written the same way as the clip's length so "0:03.2 / 0:09.0" and "1:12 / 3:40" both line up. */
fun formatPosition(ms: Long, totalMs: Long): String = if (totalMs < 10_000) formatClockTenths(ms) else formatClock(ms)

fun formatDate(epochMs: Long): String {
    val date = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("MMM d"))
        else -> date.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "%.1f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/** A row of vertical bars: a recording's shape at a glance, used on the library cards. */
@Composable
fun MiniWave(heights: FloatArray, modifier: Modifier = Modifier, color: Color = MaterialTheme.studio.wave) {
    Canvas(modifier.height(28.dp).fillMaxWidth()) {
        if (heights.isEmpty()) return@Canvas
        val barWidth = 3.dp.toPx()
        val gap = 2.dp.toPx()
        val count = (size.width / (barWidth + gap)).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val h = heights[(i * heights.size / count).coerceAtMost(heights.size - 1)]
            val barHeight = (h * size.height).coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                color, Offset(i * (barWidth + gap), (size.height - barHeight) / 2), Size(barWidth, barHeight), CornerRadius(barWidth / 2),
            )
        }
    }
}

/**
 * The full waveform of a take. Tap or drag to move the playhead. The loop region is shaded and markers are drawn as flags;
 * [onSeek] receives a position between 0 and 1.
 */
@Composable
fun Waveform(
    heights: FloatArray,
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 72.dp,
    loopStart: Float? = null,
    loopEnd: Float? = null,
    markers: List<Float> = emptyList(),
    onSeek: ((Float) -> Unit)? = null,
) {
    val colors = MaterialTheme.studio
    val loopColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f)
    val markerColor = MaterialTheme.colorScheme.tertiary
    val playhead = MaterialTheme.colorScheme.onSurface
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(onSeek) {
                if (onSeek == null) return@pointerInput
                detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(onSeek) {
                if (onSeek == null) return@pointerInput
                detectDragGestures { change, _ ->
                    change.consume()
                    onSeek((change.position.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        if (loopStart != null && loopEnd != null && loopEnd > loopStart) {
            drawRoundRect(loopColor, Offset(loopStart * size.width, 0f), Size((loopEnd - loopStart) * size.width, size.height), CornerRadius(8.dp.toPx()))
        } else if (loopStart != null) {
            drawLine(markerColor, Offset(loopStart * size.width, 0f), Offset(loopStart * size.width, size.height), 2.dp.toPx())
        }
        if (heights.isNotEmpty()) {
            val barWidth = 3.dp.toPx()
            val gap = 2.dp.toPx()
            val count = (size.width / (barWidth + gap)).toInt().coerceAtLeast(1)
            for (i in 0 until count) {
                val h = heights[(i * heights.size / count).coerceAtMost(heights.size - 1)]
                val barHeight = (h * size.height).coerceAtLeast(3.dp.toPx())
                val played = (i + 0.5f) / count <= progress
                drawRoundRect(
                    if (played) colors.wavePlayed else colors.wave,
                    Offset(i * (barWidth + gap), (size.height - barHeight) / 2), Size(barWidth, barHeight), CornerRadius(barWidth / 2),
                )
            }
        } else {
            drawLine(colors.wave, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx())
        }
        markers.forEach { m ->
            val x = m * size.width
            drawLine(markerColor, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            drawCircle(markerColor, 4.dp.toPx(), Offset(x, 4.dp.toPx()))
        }
        val x = progress.coerceIn(0f, 1f) * size.width
        drawLine(playhead, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
    }
}

/** A live scrolling waveform for the recording screen: newest sound on the right. */
@Composable
fun LiveWave(recent: FloatArray, modifier: Modifier = Modifier, height: Dp = 96.dp, color: Color) {
    Canvas(modifier.fillMaxWidth().height(height)) {
        val barWidth = 4.dp.toPx()
        val gap = 3.dp.toPx()
        val slots = (size.width / (barWidth + gap)).toInt().coerceAtLeast(1)
        val shown = recent.takeLast(slots)
        val startSlot = slots - shown.size
        drawLine(color.copy(alpha = 0.25f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
        shown.forEachIndexed { i, v ->
            val boosted = Math.sqrt(v.toDouble()).toFloat() // make quiet singing visible
            val barHeight = (boosted * size.height).coerceAtLeast(3.dp.toPx())
            drawRoundRect(
                color, Offset((startSlot + i) * (barWidth + gap), (size.height - barHeight) / 2), Size(barWidth, barHeight), CornerRadius(barWidth / 2),
            )
        }
    }
}

/** Input level bar with a red end for the loudest part, so you can see when you're about to clip. */
@Composable
fun LevelMeter(level: Float, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.studio
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        drawRoundRect(track, size = size, cornerRadius = CornerRadius(5.dp.toPx()))
        val shown = Math.sqrt(level.coerceIn(0f, 1f).toDouble()).toFloat()
        val w = shown * size.width
        val hot = size.width * 0.9f
        drawRoundRect(colors.good, size = Size(minOf(w, hot), size.height), cornerRadius = CornerRadius(5.dp.toPx()))
        if (w > hot) drawRoundRect(colors.record, Offset(hot, 0f), Size(w - hot, size.height), CornerRadius(5.dp.toPx()))
    }
}

@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
        }
    }
}

/** A tinted rounded box for notices and warnings. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.errorContainer, content: Color = MaterialTheme.colorScheme.onErrorContainer) {
    Text(
        text, color = content, style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.fillMaxWidth().background(container, RoundedCornerShape(12.dp)).padding(12.dp),
    )
}
