package com.finmax.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.ui.Device
import com.finmax.ui.theme.Fm

/**
 * A description of any length, held to [lines]. By finger the rest opens in place; on the TV [onCut] says
 * that there is more, for a "Read more" button that opens [ReadPanel].
 */
@Composable
fun LongText(text: String, lines: Int, modifier: Modifier = Modifier, onCut: (Boolean) -> Unit = {}) {
    val style = MaterialTheme.typography.bodyMedium
    if (!Device.touch) {
        Text(text, modifier, style = style, color = Fm.TextDim, maxLines = lines, overflow = TextOverflow.Ellipsis, onTextLayout = { onCut(it.hasVisualOverflow) })
        return
    }
    var open by rememberSaveable(text) { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    val label = if (open) "Read less" else "Read more"
    Column(modifier.clip(RoundedCornerShape(10.dp)).then(if (cut || open) Modifier.clickable(onClickLabel = label) { open = !open } else Modifier)) {
        Text(
            // One line too many is simply shown: the button would take its place.
            text, style = style, color = Fm.TextDim, maxLines = if (open) Int.MAX_VALUE else if (cut) lines else lines + 1, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow },
        )
        if (cut || open) Text(label, style = MaterialTheme.typography.titleSmall, color = Fm.Accent, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
    }
}

/** How much of the page [ReadPanel] covers. */
val ReadWidth = 460.dp

/** The whole of a long text, beside the page it belongs to. */
@Composable
fun ReadPanel(title: String, text: String) = Popover(title, ReadWidth) {
    val scroll = rememberScrollState()
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, modifier = Modifier.readByRemote(scroll).padding(horizontal = 14.dp, vertical = 8.dp))
}

/**
 * For touch pages without a bar: what scrolls out fades away at the edges instead of being cut off. [top] is
 * how far down the fade reaches. Goes before the `verticalScroll` it belongs to.
 */
fun Modifier.fadeEdges(scroll: ScrollState, top: Dp = 40.dp, bottom: Dp = 40.dp): Modifier = if (!Device.touch) this else
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        // Grows with the distance, so nothing fades while there is nothing beyond the edge.
        fun edge(hidden: Int) = Color.Black.copy(alpha = 1f - (hidden / 48.dp.toPx()).coerceIn(0f, 1f))
        val (t, b) = top.toPx() to bottom.toPx()
        if (t > 0f && scroll.value > 0) drawRect(Brush.verticalGradient(0f to edge(scroll.value), 0.4f to edge(scroll.value), 1f to Color.Black, endY = t), size = size.copy(height = t), blendMode = BlendMode.DstIn)
        val below = scroll.maxValue - scroll.value
        if (b > 0f && below > 0) drawRect(
            Brush.verticalGradient(listOf(Color.Black, edge(below)), startY = size.height - b, endY = size.height),
            topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - b), size = size.copy(height = b), blendMode = BlendMode.DstIn,
        )
    }
