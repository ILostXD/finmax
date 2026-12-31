package com.finmax.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.finmax.ui.Device
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How far a page has to be pulled (as drawn, after its resistance) before letting go loads it again. */
internal val RefreshPull = 56.dp
private val Drop = 42.dp
/** A reload that is over at once still shows that it happened. */
private const val LEAST_MS = 700L

/**
 * What a page pulled down at its top does when it is let go. The ring's place follows the finger while the page
 * is held, and [rest] once it isn't: 0 is out of sight above the screen, 1 is where it turns.
 */
class Refresher(private val scope: CoroutineScope, internal val triggerPx: Float, internal var action: suspend () -> Unit) {
    var busy by mutableStateOf(false)
        private set
    private val rest = Animatable(0f)

    internal fun place(stretch: Stretch): Float {
        val finger = if (stretch.byHand) stretch.pull / triggerPx else 0f
        val p = maxOf(finger, rest.value)
        return if (p > 1f) 1f + (p - 1f) * 0.35f else p.coerceAtLeast(0f)
    }

    internal fun ready(stretch: Stretch) = !busy && stretch.byHand && stretch.pull >= triggerPx

    internal fun start(from: Float) {
        if (busy) return
        busy = true
        scope.launch {
            rest.snapTo(from / triggerPx)
            coroutineScope {
                launch { rest.animateTo(1f, spring(dampingRatio = 1f, stiffness = 400f)) }
                launch { delay(LEAST_MS) }
                try { action() } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("FINMAX", "refresh", e) }
            }
            rest.animateTo(0f, tween(220))
            busy = false
        }
    }
}

/** The ring itself, over everything else on the page. */
@Composable
internal fun BoxScope.RefreshRing(stretch: Stretch) {
    val r = stretch.refresher ?: return
    val shown by remember(r) { derivedStateOf { r.place(stretch) > 0f } }
    val ready by remember(r) { derivedStateOf { r.ready(stretch) } }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(ready) { if (ready) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    if (!shown) return
    val turning = r.busy
    val turn = if (turning) rememberInfiniteTransition(label = "turn") else null
    val angle = turn?.animateFloat(0f, 360f, infiniteRepeatable(tween(850, easing = LinearEasing)), label = "angle")
    val reach = turn?.animateFloat(FULL, 70f, infiniteRepeatable(tween(620), RepeatMode.Reverse), label = "reach")
    Box(
        Modifier.align(Alignment.TopCenter).graphicsLayer {
            val p = r.place(stretch)
            val above = -Drop.toPx()
            translationY = above + ((TouchBarHeight + 10.dp).toPx() - above) * p
            alpha = (p * 3f).coerceIn(0f, 1f)
        }.size(Drop).background(Fm.Surface, CircleShape).border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape)
            .semantics { contentDescription = if (turning) "Refreshing" else "Pull to refresh" }
            .drawBehind {
                if (angle != null && reach != null) ring(angle.value, reach.value, 0f)
                else r.place(stretch).let { p -> ring((p - 1f) * 160f, FULL * p.coerceAtMost(1f), p.coerceAtMost(1f)) }
            },
    )
}

private const val FULL = 285f

/** An open circle of [sweep] degrees, with a head of size [arrow] (0 to 1) at its front end. */
private fun DrawScope.ring(turned: Float, sweep: Float, arrow: Float) {
    val w = 2.6.dp.toPx()
    val radius = 8.5.dp.toPx()
    rotate(turned - 90f) {
        drawArc(
            Fm.Accent, 0f, sweep, useCenter = false, topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2, radius * 2),
            style = Stroke(w, cap = if (arrow > 0f) StrokeCap.Butt else StrokeCap.Round),
        )
        if (arrow > 0f) rotate(sweep) {
            val a = 5.dp.toPx() * arrow
            val x = center.x + radius
            drawPath(Path().apply { moveTo(x - a, center.y - 0.5f); lineTo(x + a, center.y - 0.5f); lineTo(x, center.y + a * 1.2f); close() }, Fm.Accent)
        }
    }
}

/**
 * A page by finger that can be pulled down to load again: [page] gives with the finger, [over] (its bar) stays.
 * Without [refresh], and on the TV, both are simply laid over each other.
 */
@Composable
internal fun Pulled(refresh: (suspend () -> Unit)?, modifier: Modifier = Modifier, over: @Composable BoxScope.() -> Unit = {}, page: @Composable () -> Unit) {
    if (refresh == null || !Device.touch) return Box(modifier.fillMaxSize()) { page(); over() }
    val stretch = rememberStretch(refresh)
    Box(modifier.fillMaxSize().nestedScroll(stretch)) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = stretch.pull }) { page() }
        over()
        RefreshRing(stretch)
    }
}
