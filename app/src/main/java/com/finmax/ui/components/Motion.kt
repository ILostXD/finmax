package com.finmax.ui.components

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.finmax.ui.Device
import com.finmax.ui.Entry
import com.finmax.ui.LocalEntry
import com.finmax.ui.Move
import com.finmax.ui.Navigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Small things answering a finger or the focus: a visible overshoot, over quickly. */
fun <T> popSpring(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.5f, stiffness = 600f)

/** Things gliding to a new place: a hint of overshoot. */
fun <T> glideSpring(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.76f, stiffness = 420f)

/**
 * Rises into place the first time it shows on this page. Things that appear together follow each other
 * by a few hundredths of a second; coming back to them, they are simply there.
 */
@Composable
fun Modifier.arrive(key: Any?, rise: Dp = 28.dp): Modifier {
    val entry = LocalEntry.current
    val place = currentCompositeKeyHashCode
    val wait = remember(key) { entry.arrival(place to key) } ?: return this
    val t = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { delay(wait); t.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) }
    return graphicsLayer {
        val p = t.value
        alpha = (p * 1.6f).coerceIn(0f, 1f)
        translationY = (1f - p) * rise.toPx()
        val s = 0.92f + 0.08f * p
        scaleX = s; scaleY = s
    }
}

// ---- Pages ---------------------------------------------------------------------------------------

/** How far the page is sideways while tabs change. The top bar moves back by it, so it stays put. */
val LocalPageShift = compositionLocalOf<() -> Float> { { 0f } }

/** 0 while the page is away, 1 once it is here. */
@Composable
fun AnimatedContentScope.pageProgress(nav: Navigator): State<Float> = transition.animateFloat(
    { if (nav.move == Move.FADE || !Device.touch) tween(220) else spring(dampingRatio = 0.88f, stiffness = 340f) }, label = "page",
) { if (it == EnterExitState.Visible) 1f else 0f }

fun AnimatedContentScope.pageShift(nav: Navigator, progress: Float, width: Float): Float {
    val side = when (nav.move) { Move.TAB_RIGHT -> 1; Move.TAB_LEFT -> -1; else -> return 0f }
    val entering = transition.targetState == EnterExitState.Visible
    return (1f - progress) * width * (if (entering) side else -side)
}

/**
 * How a page comes and goes. By finger, a page grows out of the card that opened it (or rises, from a
 * button) over the one before, which steps back, and Back returns it there. Tabs glide sideways. The TV
 * keeps to a fade between pages: Home carries its playing preview over, which must not move.
 */
fun GraphicsLayerScope.pageLook(nav: Navigator, entry: Entry, entering: Boolean, p: Float, shift: Float) {
    val seen = p.coerceIn(0f, 1f)
    when {
        nav.move == Move.TAB_LEFT || nav.move == Move.TAB_RIGHT -> { alpha = seen; translationX = shift }
        nav.move == Move.FADE || !Device.touch -> alpha = seen
        // Only the upper of the two pages travels.
        (nav.move == Move.PUSH) != entering -> {
            val s = 0.94f + 0.06f * p
            scaleX = s; scaleY = s; alpha = 0.45f + 0.55f * seen
        }
        else -> {
            val from = entry.from?.translate(-nav.origin)
            if (from == null) {
                val s = 0.94f + 0.06f * p
                scaleX = s; scaleY = s; translationY = (1f - p) * size.height * 0.07f
                alpha = (seen * 1.5f).coerceAtMost(1f)
            } else {
                val small = from.width / size.width
                val s = lerp(small, 1f, p)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = s; scaleY = s
                translationX = lerp(from.left, 0f, p); translationY = lerp(from.top, 0f, p)
                alpha = (seen * 4f).coerceAtMost(1f)
                if (seen < 0.999f) { clip = true; shape = CardWindow(lerp(from.height / small, size.height, seen), lerp(14.dp.toPx() / small, 0f, seen)) }
            }
        }
    }
}

/** The part of a page showing while it is still the shape of a card. */
private class CardWindow(val height: Float, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(Rect(Offset.Zero, Size(size.width, height)), CornerRadius(corner)))
}

// ---- Pulling past the end ------------------------------------------------------------------------

/**
 * A page pulled past its end gives, and springs back. [pull] is in pixels: above 0 at the top, where the
 * picture grows with it, below 0 at the bottom.
 */
class Stretch(private val scope: CoroutineScope) : NestedScrollConnection {
    var pull by mutableFloatStateOf(0f)
        private set
    private var back: Job? = null
    /** The finger is what holds the page out, not a bounce that is still going. */
    private var held = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || pull == 0f || available.y == 0f) return Offset.Zero
        if (pull * available.y > 0f) return Offset.Zero // further out: onPostScroll, with its resistance
        back?.cancel()
        val next = pull + available.y
        val kept = if (next * pull <= 0f) 0f else next
        val used = kept - pull
        pull = kept
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
        back?.cancel()
        held = true
        pull += available.y * 0.5f / (1f + kotlin.math.abs(pull) / 260f)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val out = held && pull != 0f
        held = false
        if (pull != 0f && back?.isActive != true) settle(0f)
        // Only a page let go while pulled out stays where it is. A flick during a bounce scrolls like any other:
        // eating that one made pages stop dead under the finger.
        return if (out && pull * available.y >= 0f) Velocity(0f, available.y) else Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (kotlin.math.abs(available.y) < 400f) return Velocity.Zero
        settle((available.y * 0.22f).coerceIn(-1500f, 1500f)) // a flick that hits the end bumps it
        return Velocity(0f, available.y)
    }

    private fun settle(speed: Float) {
        back?.cancel()
        back = scope.launch { animate(pull, 0f, speed, spring(dampingRatio = 0.62f, stiffness = 260f)) { v, _ -> pull = v } }
    }
}

@Composable
fun rememberStretch(): Stretch {
    val scope = rememberCoroutineScope()
    return remember { Stretch(scope) }
}
