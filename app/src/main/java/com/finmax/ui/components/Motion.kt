package com.finmax.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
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
import com.finmax.ui.Route
import com.finmax.ui.Navigator
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Small things answering a finger or the focus: a visible overshoot, over quickly. With a remote the focus
 * moves several times a second, so there it lands almost at once and hardly swings.
 */
fun <T> popSpring(): FiniteAnimationSpec<T> =
    if (Device.touch) spring(dampingRatio = 0.5f, stiffness = 600f) else spring(dampingRatio = 0.8f, stiffness = 1100f)

/** Things gliding to a new place: a hint of overshoot. */
fun <T> glideSpring(): FiniteAnimationSpec<T> =
    if (Device.touch) spring(dampingRatio = 0.76f, stiffness = 420f) else spring(dampingRatio = 0.92f, stiffness = 600f)

/** How long a held arrow key waits between two steps: fast, but every step is still seen. */
const val HeldStepMs = 90L
const val HeldRowMs = 150L

/** ... and for paging a carousel. */
internal const val HeldSlideMs = 350L

/**
 * For a page of rows: the ones a screen above and below stay built, so a step up or down only moves what
 * is there. Building the next row during the glide held up its first frames, which cover most of the way.
 */
@OptIn(ExperimentalFoundationApi::class)
fun rowsListState() = LazyListState(cacheWindow = LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 1f))

/** Dims a row by laying the page's plain background over it: fading it needs an extra layer the size of the row on every frame. */
fun Modifier.dimmed(lit: () -> Float) = drawWithContent {
    drawContent()
    val shade = 1f - lit()
    if (shade > 0f) drawRect(Fm.Bg, alpha = shade)
}

/**
 * Moves a list of rows so that one of them is at the top. Every frame aims at where that row is now, so a
 * row changing height on the way can't make it overshoot, and a new target carries on at the speed the
 * list already has: pressing Down three times is one movement, not three starts.
 */
class RowGlide(private val list: LazyListState) {
    private var speed = 0f // px per second towards the end of the list
    private var speedAt = 0L

    suspend fun to(index: Int) {
        fun offsetOf() = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.offset?.toFloat()
        if (offsetOf() == null && index == list.firstVisibleItemIndex - 1) {
            // A 1 px scroll can be applied without a new layout pass, so the row above only joins the
            // visible items on the next frame. Checking before that made every other Up jump instead of glide.
            list.scroll { scrollBy(-1f) }
            withFrameNanos { }
        }
        val way = offsetOf() ?: return list.animateScrollToItem(index)
        // Already there; one on its way to another row would still take the list along.
        if (kotlin.math.abs(way) < 1f) return list.stopScroll()
        val carried = if (SystemClock.uptimeMillis() - speedAt < 100) speed / way else 0f
        var done = 0f
        list.scroll {
            animate(0f, 1f, carried.coerceIn(0f, 12f), spring(1f, 480f, 0.001f)) { p, v ->
                val left = offsetOf() ?: 0f
                speed = way * v
                speedAt = SystemClock.uptimeMillis()
                scrollBy(if (p >= 1f || done >= 0.999f) left else left * (p - done) / (1f - done))
                done = p
            }
        }
        speed = 0f
    }
}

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
        entry.route is Route.Player -> Unit // stays put under the other page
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
class Stretch(private val scope: CoroutineScope, /** What letting go of it does, pulled far enough at the top. */ val refresher: Refresher? = null) : NestedScrollConnection {
    var pull by mutableFloatStateOf(0f)
        private set
    private var back: Job? = null
    /** The finger is what holds the page out, not a bounce that is still going. */
    private var held = false
    /** Pulled down by the finger (also while it springs back from that), not bumped by a flick that hit the top. */
    var byHand by mutableStateOf(false)
        private set

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || pull == 0f || available.y == 0f) return Offset.Zero
        if (pull * available.y > 0f) return Offset.Zero // further out: onPostScroll, with its resistance
        back?.cancel()
        val next = pull + available.y
        val kept = if (next * pull <= 0f) 0f else next
        val used = kept - pull
        pull = kept
        if (kept <= 0f) byHand = false
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
        back?.cancel()
        held = true
        pull += available.y * 0.5f / (1f + kotlin.math.abs(pull) / 260f)
        byHand = pull > 0f
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val out = held && pull != 0f
        held = false
        if (out && refresher?.ready(this) == true) refresher.start(pull)
        if (pull != 0f && back?.isActive != true) settle(0f)
        // Only a page let go while pulled out stays where it is. A flick during a bounce scrolls like any other:
        // eating that one made pages stop dead under the finger.
        return if (out && pull * available.y >= 0f) Velocity(0f, available.y) else Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (kotlin.math.abs(available.y) < 400f) return Velocity.Zero
        byHand = false
        settle((available.y * 0.22f).coerceIn(-1500f, 1500f)) // a flick that hits the end bumps it
        return Velocity(0f, available.y)
    }

    private fun settle(speed: Float) {
        back?.cancel()
        back = scope.launch { animate(pull, 0f, speed, spring(dampingRatio = 0.62f, stiffness = 260f)) { v, _ -> pull = v; if (v <= 0f) byHand = false } }
    }
}

@Composable
fun rememberStretch(/** Makes it a page that loads again when pulled down. */ refresh: (suspend () -> Unit)? = null): Stretch {
    val scope = rememberCoroutineScope()
    val far = with(androidx.compose.ui.platform.LocalDensity.current) { RefreshPull.toPx() }
    return remember { Stretch(scope, refresh?.let { Refresher(scope, far, it) }) }.also { s -> if (refresh != null) s.refresher?.action = refresh }
}
