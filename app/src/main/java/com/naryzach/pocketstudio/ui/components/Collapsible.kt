package com.naryzach.pocketstudio.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** How long a section takes to open and to close: one timed curve for the whole move, so whatever sits below it follows exactly. */
private const val OPEN_MS = 240
private const val CLOSE_MS = 200

private val Open = expandVertically(tween(OPEN_MS, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) + fadeIn(tween(OPEN_MS - 60, delayMillis = 60))
private val Close = shrinkVertically(tween(CLOSE_MS, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(CLOSE_MS / 2))

/**
 * A section that starts closed: one line with a title and, when closed, a short [summary] of what is inside ("96 BPM · Am"),
 * so the rarely-used options stay out of the way but never hide what they currently hold.
 */
@Composable
fun Collapsible(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    initiallyExpanded: Boolean = false,
    stateKey: String = title,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(stateKey) { mutableStateOf(initiallyExpanded) }
    val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(if (expanded) OPEN_MS else CLOSE_MS, easing = FastOutSlowInEasing), label = "arrow")
    // the size is animated once, by the AnimatedVisibility below; a second animation on the card itself ran behind it and left the sections beneath hanging
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (!expanded && !summary.isNullOrBlank()) {
                    Text(
                        summary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                } else Text("", Modifier.weight(1f))
                Icon(Icons.Filled.ExpandMore, if (expanded) "Close $title" else "Open $title", Modifier.rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(expanded, enter = Open, exit = Close) {
                Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
            }
        }
    }
}
