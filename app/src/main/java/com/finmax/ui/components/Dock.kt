package com.finmax.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.finmax.ui.Device
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What a button of a [Dock] is, as its layoutId. Without one it is round and always gets a place in the bar.
 */
enum class DockId {
    /** Carries text: goes along only where the bar has room left. */
    TEXT,
    /** Turns into [IN_BAR] on its way up. */
    ON_PAGE,
    /** Only shows in the bar, in place of [ON_PAGE]. */
    IN_BAR,
}

/**
 * A title page's buttons. They belong to the page and scroll with it until they are about to go under the
 * top bar; then each springs into its place there, and back out when the page comes down again.
 *
 * They are drawn once, over the page. [Gap] keeps their place among the page's content.
 */
class Dock(private val list: LazyListState, private val stretch: Stretch) {
    /** The scrolling list's first item, which holds the [Gap]. */
    var head: LayoutCoordinates? = null
    private var at by mutableStateOf<Offset?>(null)
    private var rows by mutableIntStateOf(0)
    var docked by mutableStateOf(list.firstVisibleItemIndex > 0)
        private set
    private val moves = List(12) { Animatable(if (docked) 1f else 0f) }
    private val onPage = moves.map { derivedStateOf { it.value <= 0.002f } }
    private val inBar = moves.map { derivedStateOf { it.value >= 0.998f } }

    /** How far each button has risen into the page as it opened. */
    private val come = List(moves.size) { Animatable(0f) }
    /** When the row's turn comes among the page's parts; null once it is there. */
    private var turn by mutableStateOf<Long?>(if (docked) null else -1L)

    /** Where the buttons' place on the page is now, from the top of the screen. */
    private fun pageY() = when {
        list.firstVisibleItemIndex > 0 -> -1e5f
        else -> at?.let { it.y - list.firstVisibleItemScrollOffset + stretch.pull.coerceAtMost(0f) }
    }

    @Composable
    fun Gap() {
        val entry = com.finmax.ui.LocalEntry.current
        remember { turn = entry.arrival("buttons") }
        Spacer(Modifier.fillMaxWidth().height(with(LocalDensity.current) { rows.toDp() })
            .onGloballyPositioned { c -> head?.takeIf { it.isAttached }?.let { at = it.localPositionOf(c, Offset.Zero) } })
    }

    @Composable
    fun Buttons(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        val top = with(density) { (Device.top + 8.dp).toPx() }
        LaunchedEffect(top) {
            val near = with(density) { top + (44 + 40).dp.toPx() }
            val away = near + with(density) { 20.dp.toPx() } // so it can't flicker at the edge
            snapshotFlow { pageY() }.collect { y -> if (y != null) docked = if (docked) y < away else y < near }
        }
        LaunchedEffect(turn) {
            val wait = turn ?: return@LaunchedEffect
            if (wait < 0) return@LaunchedEffect
            delay(wait)
            come.forEachIndexed { i, c -> launch { delay(i * 35L); c.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) } }
        }
        LaunchedEffect(docked) {
            moves.forEachIndexed { i, m ->
                launch {
                    if (docked) delay(i * 22L)
                    m.animateTo(if (docked) 1f else 0f, spring(dampingRatio = 0.74f, stiffness = 300f))
                }
            }
        }
        val gapOnPage = if (Device.narrow) 8.dp else 10.dp
        Layout(content, modifier.fillMaxSize().then(LetPageScroll)) { all, c ->
            val side = Fm.SafeH.roundToPx()
            val width = minOf(760.dp.roundToPx(), c.maxWidth - 2 * side)
            val ids = all.map { it.layoutId as? DockId }
            val items = all.map { it.measure(Constraints(maxWidth = width)) }
            // On the page: a row that wraps, centred on its tallest button.
            val page = Array(items.size) { Offset.Zero }
            var y = 0
            var line = mutableListOf<Int>()
            fun wrap() {
                val tall = line.maxOfOrNull { items[it].height } ?: return
                var x = 0
                line.forEach { page[it] = Offset(x.toFloat(), y + (tall - items[it].height) / 2f); x += items[it].width + gapOnPage.roundToPx() }
                y += tall + 10.dp.roundToPx(); line = mutableListOf()
            }
            items.forEachIndexed { i, p ->
                if (ids[i] == DockId.IN_BAR) return@forEachIndexed
                if (line.isNotEmpty() && line.sumOf { items[it].width + gapOnPage.roundToPx() } + p.width > width) wrap()
                line += i
            }
            wrap()
            rows = (y - 10.dp.roundToPx()).coerceAtLeast(0)

            // In the bar: right-aligned beside Back. The round ones shrink a little if they must; text needs spare room.
            val gap = 6.dp.toPx()
            val room = c.maxWidth - 2 * side - 44.dp.toPx() - 10.dp.toPx()
            val round = items.indices.filter { ids[it] == null || ids[it] == DockId.IN_BAR }
            val size = minOf(44.dp.toPx(), (room - gap * (round.size - 1)) / round.size.coerceAtLeast(1))
            fun scale(i: Int) = size / items[i].height.coerceAtLeast(1)
            var left = room - round.size * (size + gap) + gap
            val barred = round.toMutableSet()
            items.indices.filter { ids[it] == DockId.TEXT }.forEach { i ->
                val w = items[i].width * scale(i) + gap
                if (w <= left) { barred += i; left -= w }
            }
            val bar = arrayOfNulls<Float>(items.size)
            var x = (c.maxWidth - side).toFloat()
            barred.sortedDescending().forEach { i -> x -= items[i].width * scale(i); bar[i] = x; x -= gap }
            val twin = ids.indexOf(DockId.IN_BAR)
            val origin = ids.indexOf(DockId.ON_PAGE)
            if (twin >= 0 && origin >= 0) { page[twin] = page[origin]; bar[origin] = bar[twin] }

            layout(c.maxWidth, c.maxHeight) {
                items.forEachIndexed { i, p ->
                    val n = (if (i == twin && origin >= 0) origin else i).coerceAtMost(moves.lastIndex)
                    val leaves = bar[i] == null || i == origin
                    if (i == twin && onPage[n].value || leaves && inBar[n].value) return@forEachIndexed
                    p.placeWithLayer(0, 0) {
                        val t = moves[n].value
                        val now = pageY()
                        transformOrigin = TransformOrigin(0f, 0f)
                        // Flung far past, a button comes from just above the bar instead of from miles away.
                        val from = ((now ?: 0f) + page[i].y).let { if (t > 0f) it.coerceAtLeast(top - 72.dp.toPx()) else it }
                        val s = if (bar[i] == null) 1f else lerp(1f, scale(i), t)
                        scaleX = s; scaleY = s
                        translationX = lerp(side + page[i].x, bar[i] ?: (side + page[i].x), t)
                        translationY = lerp(from, top + (44.dp.toPx() - size) / 2f, t)
                        val seen = t.coerceIn(0f, 1f)
                        alpha = when { now == null -> 0f; i == twin -> seen; leaves -> (1f - 2f * seen).coerceAtLeast(0f); else -> 1f }
                        if (turn != null && t < 1f) {
                            val c = come[n].value
                            alpha *= (c * 1.6f).coerceIn(0f, 1f)
                            translationY += (1f - c) * (1f - seen) * 28.dp.toPx()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun rememberDock(list: LazyListState, stretch: Stretch) = remember(list, stretch) { Dock(list, stretch) }

/** The buttons lie over the page; a drag that starts on one still scrolls it. */
private object LetPageScroll : ModifierNodeElement<LetPageScroll.Node>() {
    class Node : Modifier.Node(), PointerInputModifierNode {
        override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {}
        override fun onCancelPointerInput() {}
        override fun sharePointerInputWithSiblings() = true
    }
    override fun create() = Node()
    override fun update(node: Node) {}
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this
}
