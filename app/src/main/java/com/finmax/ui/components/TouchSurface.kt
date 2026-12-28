package com.finmax.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.tv.material3.ClickableSurfaceBorder
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceGlow
import androidx.tv.material3.ClickableSurfaceShape
import com.finmax.ui.Device
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The TV library's clickable surface, which only listens to the remote's OK. On a touch device this
 * adds taps that dip the control a little under the finger (the remote's white focus look would flash
 * on every tap), and takes no focus until a keyboard or remote is used.
 */
@Composable
fun Surface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    shape: ClickableSurfaceShape = ClickableSurfaceDefaults.shape(),
    colors: ClickableSurfaceColors = ClickableSurfaceDefaults.colors(),
    focusedScale: Float = 1.1f,
    border: ClickableSurfaceBorder = ClickableSurfaceDefaults.border(),
    glow: ClickableSurfaceGlow = ClickableSurfaceDefaults.glow(),
    /** A card: the page it opens grows out of it. */
    card: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    androidx.tv.material3.Surface(
        onClick = onClick, modifier = if (Device.touch) modifier.tappable(enabled, card, onClick, onLongClick) else modifier.springs(source, focusedScale),
        onLongClick = onLongClick, enabled = enabled, shape = shape, colors = colors, scale = ClickableSurfaceDefaults.scale(focusedScale = 1f), border = border, glow = glow,
        interactionSource = source, content = content,
    )
}

/** The card being tapped right now, for the page its tap opens. */
object TappedCard {
    var bounds: Rect? = null
        private set
    fun tap(at: LayoutCoordinates?, open: () -> Unit) {
        bounds = at?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }
        try { open() } finally { bounds = null }
    }
}

/** The remote's focus lifts a control with a little overshoot; holding OK presses it back down. */
@Composable
private fun Modifier.springs(source: MutableInteractionSource, focusedScale: Float): Modifier {
    if (focusedScale == 1f) return this
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val lift = animateFloatAsState(
        when { !focused -> 1f; pressed -> 1f + (focusedScale - 1f) * 0.1f; else -> focusedScale },
        if (focused) popSpring() else spring(dampingRatio = 1f, stiffness = 700f), label = "lift",
    )
    return then(RestingBounds).graphicsLayer { scaleX = lift.value; scaleY = lift.value }
}

/**
 * Pages scroll to where a focused control is. Asked from inside the lift, that place moves with the spring,
 * and the whole page shook along on every step sideways; this answers with the control's place at rest.
 */
private object RestingBounds : ModifierNodeElement<RestingBoundsNode>() {
    override fun create() = RestingBoundsNode()
    override fun update(node: RestingBoundsNode) {}
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this
}

private class RestingBoundsNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) = bringIntoView()
}

@Composable
private fun Modifier.tappable(enabled: Boolean, card: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?): Modifier {
    val input = LocalInputModeManager.current
    val scope = rememberCoroutineScope()
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLongClick)
    val focusable = focusProperties { canFocus = input.inputMode != InputMode.Touch }
    if (!enabled) return focusable
    val dip = remember { Animatable(0f) }
    var at by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return focusable.then(if (card) Modifier.onGloballyPositioned { at = it } else Modifier).graphicsLayer {
        // The same few millimetres for a button and for a row across the screen.
        val s = 1f - minOf(0.06f, 14.dp.toPx() / size.width.coerceAtLeast(1f)) * dip.value
        scaleX = s; scaleY = s; alpha = 1f - 0.2f * dip.value.coerceAtLeast(0f)
    }.pointerInput(onLongClick != null) {
        detectTapGestures(
            onPress = {
                // A moment's wait, so starting a scroll on a button doesn't move it.
                val show = scope.launch { delay(70); dip.animateTo(1f, tween(100)) }
                val released = tryAwaitRelease()
                show.cancel()
                scope.launch {
                    if (released && dip.value < 1f) dip.animateTo(1f, tween(60))
                    dip.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 520f))
                }
            },
            onLongPress = if (onLongClick != null) { _ -> long?.invoke() } else null,
            onTap = { TappedCard.tap(at, click) },
        )
    }
}
