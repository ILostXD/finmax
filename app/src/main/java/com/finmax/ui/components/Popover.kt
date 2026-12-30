package com.finmax.ui.components

import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Check
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.ui.theme.Fm
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Extra width over which the blur and tint fade in, to the left of a popover's content. */
private val FadeWidth = 120.dp

/** How long a popover takes to slide and fade in, blur included. */
private const val EnterMs = 320

/**
 * Blurs this content progressively toward the right edge while a [Popover] of [width] is open:
 * sharp on the left, frosted under the menu. Apply it to the page *behind* the popover.
 * (Android 12+; older versions just get the tint from [Popover].)
 */
@Composable
fun Modifier.popoverBlur(active: Boolean, width: Dp = 340.dp): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    @Suppress("NAME_SHADOWING") val active = active && !com.finmax.ui.Device.menuLeaving
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(active) { shown.animateTo(if (active) 1f else 0f, androidx.compose.animation.core.tween(if (active) EnterMs else 200, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val sharp by remember { androidx.compose.runtime.derivedStateOf { shown.value == 0f } }
    if (!active && sharp) return this
    val narrow = com.finmax.ui.Device.narrow
    val content = rememberGraphicsLayer()
    val blurred = rememberGraphicsLayer()
    val masked = rememberGraphicsLayer()
    val reach = with(LocalDensity.current) { (width + FadeWidth).toPx() }
    val fade = with(LocalDensity.current) { FadeWidth.toPx() }
    return drawWithContent {
        val p = shown.value
        content.record { this@drawWithContent.drawContent() }
        drawLayer(content)
        blurred.renderEffect = BlurEffect(40f * p + 0.1f, 40f * p + 0.1f, TileMode.Clamp)
        blurred.record { drawLayer(content) }
        // A phone's menu takes the whole width: all of the page goes soft behind it.
        if (narrow) { drawLayer(blurred); return@drawWithContent }
        masked.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        masked.record {
            drawLayer(blurred)
            val start = size.width - reach
            drawRect(
                Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = start, endX = start + fade),
                blendMode = BlendMode.DstIn,
            )
        }
        masked.alpha = p
        drawLayer(masked)
    }
}

/**
 * Right-hand menu without a container: a tint that fades in from transparent over the page (which
 * should use [popoverBlur]), with the [title] and [content] floating on it. Focus moves into the
 * menu when it opens, unless something inside already took it.
 */
@Composable
fun Popover(
    title: String, width: Dp = 340.dp, footer: (@Composable () -> Unit)? = null,
    /** True while the menu shows but must not take the focus yet. */
    wait: () -> Boolean = { false },
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.DisposableEffect(Unit) { com.finmax.ui.Device.menus++; onDispose { com.finmax.ui.Device.menus-- } }
    if (com.finmax.ui.Device.narrow) return Sheet(title, footer, content)
    val req = remember { FocusRequester() }
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, glideSpring()) }
    LeaveOnBack({ shown.animateTo(0f, LeaveSpec) }) { shown.animateTo(1f, glideSpring()) }
    var hasFocus by remember { mutableStateOf(false) }
    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    LaunchedEffect(Unit) {
        while (wait()) delay(16)
        repeat(10) {
            delay(60)
            if (hasFocus) return@LaunchedEffect
            runCatching { req.requestFocus() }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val startFraction = ((maxWidth - width - FadeWidth) / maxWidth).coerceIn(0f, 1f)
        val endFraction = ((maxWidth - width) / maxWidth).coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxSize().tapOutside(back).graphicsLayer { alpha = shown.value }.background(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    startFraction to Color.Transparent,
                    endFraction to Fm.Bg.copy(alpha = 0.9f),
                    1f to Fm.Bg.copy(alpha = 0.95f),
                ),
            ),
        )
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().widthIn(max = width).fillMaxWidth()
                .graphicsLayer { alpha = shown.value; translationX = (1f - shown.value) * 48.dp.toPx() }
                .padding(start = 8.dp, end = Fm.SafeH - 8.dp, top = Fm.SafeV, bottom = Fm.SafeV)
                .focusRequester(req)
                .onFocusChanged { hasFocus = it.hasFocus }
                // Back goes straight to the page's back handler: left to Compose, the first press only
                // moves focus out of this group and a second one is needed to close.
                .onPreviewKeyEvent { e ->
                    if (e.key != androidx.compose.ui.input.key.Key.Back) return@onPreviewKeyEvent false
                    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) back?.onBackPressed()
                    true
                }
                // The D-pad can't leave the menu for the page behind it.
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            // Lined up with the rows' icons (their pill padding), so the menu reads as one column.
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 14.dp, bottom = 18.dp))
            if (footer == null) content()
            else {
                Column(Modifier.weight(1f)) { content() }
                Box(Modifier.align(Alignment.End).padding(top = 16.dp)) { footer() }
            }
        }
    }
}

private val LeaveSpec = androidx.compose.animation.core.tween<Float>(150, easing = androidx.compose.animation.core.FastOutLinearInEasing)

/**
 * Back plays the menu out before the page's own Back handler takes it away. Where that handler only goes a
 * step back inside the menu, the menu comes in again with the new step.
 */
@Composable
private fun LeaveOnBack(out: suspend () -> Unit, comeBack: suspend () -> Unit) {
    val dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher ?: return
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.DisposableEffect(dispatcher, owner) {
        var leaving = false
        val mine = object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (leaving) return
                leaving = true
                scope.launch {
                    com.finmax.ui.Device.menuLeaving = true
                    out()
                    isEnabled = false
                    dispatcher.onBackPressed()
                    delay(50)
                    isEnabled = true
                    leaving = false
                    com.finmax.ui.Device.menuLeaving = false
                    comeBack()
                }
            }
        }
        dispatcher.addCallback(owner, mine)
        onDispose { mine.remove(); com.finmax.ui.Device.menuLeaving = false }
    }
}

/** Touch: a tap beside the menu closes it, like Back. */
private fun Modifier.tapOutside(back: androidx.activity.OnBackPressedDispatcher?): Modifier =
    if (!com.finmax.ui.Device.touch) this else pointerInput(back) { detectTapGestures { back?.onBackPressed() } }

/**
 * [Popover] on a phone: the same menu, without a container, rising from the bottom edge over the
 * blurred page. It follows the finger down from anywhere on it (its list first scrolls to its top) and
 * closes on a flick, a long enough pull, or a tap above it.
 */
@Composable
private fun Sheet(title: String, footer: (@Composable () -> Unit)?, content: @Composable () -> Unit) {
    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val drag = remember { SheetDrag(scope, with(density) { 300.dp.toPx() }) { back?.onBackPressed() } }
    LaunchedEffect(Unit) { shown.animateTo(1f, glideSpring()) }
    LeaveOnBack({ if (drag.pull < drag.height) shown.animateTo(0f, LeaveSpec) }) { drag.pull = 0f; shown.animateTo(1f, glideSpring()) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().tapOutside(back).graphicsLayer { alpha = shown.value * (1f - drag.pull / drag.height).coerceIn(0f, 1f) }.background(Fm.Bg.copy(alpha = 0.5f)))
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .heightIn(max = com.finmax.ui.Device.height * 0.8f)
                .onSizeChanged { drag.height = it.height.coerceAtLeast(1) }
                .pointerInput(Unit) { drag.watch(this) }
                .graphicsLayer { translationY = (1f - shown.value) * size.height + drag.pull }
                // Darker toward the menu, starting well above it, so it has no edge.
                .drawBehind {
                    val rise = 140.dp.toPx()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.5f to Fm.Bg.copy(alpha = 0.5f), 1f to Fm.Bg.copy(alpha = 0.86f), startY = -rise, endY = 60.dp.toPx()),
                        topLeft = Offset(0f, -rise), size = androidx.compose.ui.geometry.Size(size.width, size.height + rise * 2),
                    )
                }
                // Taps on the sheet itself stay on it.
                .pointerInput(Unit) { detectTapGestures { } }
                .nestedScroll(drag)
                .draggable(rememberDraggableState { drag.move(it) }, Orientation.Vertical, onDragStarted = { drag.hold() }, onDragStopped = { drag.release() })
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(bottom = 12.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).width(36.dp).height(4.dp).background(Color.White.copy(alpha = 0.4f), ButtonShape))
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp))
            }
            // A column, like the TV's menu: in a box, a menu made of several parts had them on top of each other.
            Column(Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)) { content() }
            if (footer != null) Box(Modifier.align(Alignment.End).padding(top = 12.dp, end = 16.dp)) { footer() }
        }
    }
}

/** How far a [Sheet] is pulled down, by its own drag or by its list once that is at its top. */
private class SheetDrag(private val scope: kotlinx.coroutines.CoroutineScope, /** This fast (px per second) closes it from anywhere. */ private val flick: Float, private val close: () -> Unit) : NestedScrollConnection {
    var pull by androidx.compose.runtime.mutableFloatStateOf(0f)
    var height by androidx.compose.runtime.mutableIntStateOf(1)
    private var going: kotlinx.coroutines.Job? = null

    private val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()

    /**
     * Measures the finger from outside the part that moves. Everything inside goes along with the finger, so
     * there it seems to stand still, and a flick would count as letting go.
     */
    suspend fun watch(input: androidx.compose.ui.input.pointer.PointerInputScope) = input.awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        tracker.resetTracking()
        tracker.addPointerInputChange(first)
        do {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
            tracker.addPointerInputChange(change)
        } while (change.pressed)
    }

    /** A finger catches the sheet, also on its way back or out. */
    fun hold() { going?.cancel() }

    fun move(by: Float) { pull = (pull + by).coerceAtLeast(0f) }

    fun release() {
        going?.cancel()
        val speed = tracker.calculateVelocity().y
        val out = speed > flick || (speed > -flick / 4 && pull > height / 3f)
        going = scope.launch {
            androidx.compose.animation.core.animate(pull, if (out) height.toFloat() else 0f, speed, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 500f)) { v, _ -> pull = v.coerceAtLeast(0f) }
            if (out) { pull = height.toFloat(); close() }
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || pull == 0f) return Offset.Zero
        hold()
        val before = pull
        move(available.y)
        return Offset(0f, pull - before)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        hold()
        move(available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pull == 0f) return Velocity.Zero
        release()
        return available
    }
}

/**
 * A row in a [Popover]: just text until focused (then the focus pill), a check and accent colour
 * when [primary] (selected). Same parameters as [PillButton] so pickers can swap freely.
 */
@Composable
fun PopoverItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    com.finmax.ui.components.Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(ButtonShape),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = if (primary) Fm.Accent else Fm.Text,
            focusedContainerColor = Fm.Focus,
            focusedContentColor = Fm.OnFocus,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Fm.TextFaint,
            pressedContainerColor = Fm.Focus,
            pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.02f,
    ) {
        androidx.compose.foundation.layout.Row(
            Modifier.heightIn(min = if (com.finmax.ui.Device.touch) 52.dp else 0.dp).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            val lead = icon ?: if (primary) Ic.Check else null
            if (lead != null) {
                androidx.tv.material3.Icon(lead, null, Modifier.padding(0.dp).width(18.dp))
            } else {
                Box(Modifier.width(18.dp))
            }
            Text(text, style = if (com.finmax.ui.Device.touch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, maxLines = if (com.finmax.ui.Device.touch) 2 else 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

/** Long text: it scrolls by finger; with a remote it takes the focus itself, and Up and Down read through it until its end. */
@Composable
fun Modifier.readByRemote(scroll: androidx.compose.foundation.ScrollState): Modifier {
    if (com.finmax.ui.Device.touch) return verticalScroll(scroll)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    return border(2.dp, if (focused) Fm.Focus else Color.Transparent, RoundedCornerShape(14.dp))
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { e ->
            val k = e.nativeKeyEvent
            val by = when (k.keyCode) { android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 1; android.view.KeyEvent.KEYCODE_DPAD_UP -> -1; else -> 0 }
            if (k.action != android.view.KeyEvent.ACTION_DOWN || by == 0 || !(if (by > 0) scroll.canScrollForward else scroll.canScrollBackward)) false
            else { scope.launch { scroll.animateScrollTo((scroll.value + by * 420).coerceIn(0, scroll.maxValue)) }; true }
        }
        .focusable()
        .verticalScroll(scroll)
}
