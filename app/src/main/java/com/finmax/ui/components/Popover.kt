package com.finmax.ui.components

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
fun Popover(title: String, width: Dp = 340.dp, footer: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    androidx.compose.runtime.DisposableEffect(Unit) { com.finmax.ui.Device.menus++; onDispose { com.finmax.ui.Device.menus-- } }
    if (com.finmax.ui.Device.narrow) return Sheet(title, footer, content)
    val req = remember { FocusRequester() }
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, glideSpring()) }
    var hasFocus by remember { mutableStateOf(false) }
    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    LaunchedEffect(Unit) {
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
                Box(Modifier.weight(1f)) { content() }
                Box(Modifier.align(Alignment.End).padding(top = 16.dp)) { footer() }
            }
        }
    }
}

/** Touch: a tap beside the menu closes it, like Back. */
private fun Modifier.tapOutside(back: androidx.activity.OnBackPressedDispatcher?): Modifier =
    if (!com.finmax.ui.Device.touch) this else pointerInput(back) { detectTapGestures { back?.onBackPressed() } }

/**
 * [Popover] on a phone: the same menu, without a container, rising from the bottom edge over the
 * blurred page. It follows the finger down
 * from its handle and closes on a flick, a long enough pull, or a tap above it.
 */
@Composable
private fun Sheet(title: String, footer: (@Composable () -> Unit)?, content: @Composable () -> Unit) {
    val back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    val pull = remember { androidx.compose.animation.core.Animatable(0f) }
    var height by remember { androidx.compose.runtime.mutableIntStateOf(1) }
    LaunchedEffect(Unit) { shown.animateTo(1f, glideSpring()) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().tapOutside(back).graphicsLayer { alpha = shown.value * (1f - pull.value / height).coerceIn(0f, 1f) }.background(Fm.Bg.copy(alpha = 0.5f)))
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .heightIn(max = com.finmax.ui.Device.height * 0.8f)
                .onSizeChanged { height = it.height.coerceAtLeast(1) }
                .graphicsLayer { translationY = (1f - shown.value) * size.height + pull.value }
                // Darker toward the menu, starting well above it, so it has no edge.
                .drawBehind {
                    val rise = 140.dp.toPx()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.5f to Fm.Bg.copy(alpha = 0.5f), 1f to Fm.Bg.copy(alpha = 0.86f), startY = -rise, endY = 60.dp.toPx()),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, -rise), size = androidx.compose.ui.geometry.Size(size.width, size.height + rise * 2),
                    )
                }
                // Taps on the sheet itself stay on it.
                .pointerInput(Unit) { detectTapGestures { } }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(bottom = 12.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().draggable(
                    rememberDraggableState { d -> scope.launch { pull.snapTo((pull.value + d).coerceAtLeast(0f)) } }, Orientation.Vertical,
                    onDragStopped = { speed ->
                        if (speed > 1200f || (speed > -300f && pull.value > height / 3f)) {
                            pull.animateTo(height.toFloat(), androidx.compose.animation.core.spring(stiffness = 500f), initialVelocity = speed)
                            back?.onBackPressed()
                        } else pull.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 500f), initialVelocity = speed)
                    },
                ),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).width(36.dp).height(4.dp).background(Color.White.copy(alpha = 0.4f), ButtonShape))
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp))
            }
            Box(Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)) { content() }
            if (footer != null) Box(Modifier.align(Alignment.End).padding(top = 12.dp, end = 16.dp)) { footer() }
        }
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
