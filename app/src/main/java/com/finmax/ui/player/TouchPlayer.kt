package com.finmax.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.playback.PlayerController
import com.finmax.ui.Device
import com.finmax.ui.components.IconButton
import com.finmax.ui.components.Ic
import com.finmax.ui.components.episodeLabel
import com.finmax.ui.theme.Fm
import org.jellyfin.sdk.model.api.BaseItemKind

private const val SKIP_MS = 10_000L

/** While the player is open: no system bars, and a phone turns sideways. [left] says the player is really gone. */
@Composable
internal fun TouchPlayerWindow(activity: Activity, left: () -> Boolean) {
    DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        val phone = activity.resources.configuration.smallestScreenWidthDp < 600
        if (phone) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            if (left()) { // not when the next episode replaces this one
                bars.show(WindowInsetsCompat.Type.systemBars())
                if (phone) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

/** The bare picture: a tap shows or hides the controls, a double tap on a side skips 10 seconds. */
@Composable
internal fun TapLayer(onTap: () -> Unit, onSkip: (Long) -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val skip by rememberUpdatedState(onSkip)
    var side by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(count) {
        if (count == 0) return@LaunchedEffect
        shown.snapTo(1f)
        shown.animateTo(0f, tween(350, delayMillis = 350))
    }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(
                onTap = { tap() },
                onDoubleTap = { at ->
                    val part = at.x / size.width
                    if (part in 0.35f..0.65f) tap() else {
                        side = if (part < 0.5f) -1 else 1
                        count++
                        skip(side * SKIP_MS)
                    }
                },
            )
        },
    ) {
        Text(
            if (side < 0) "−10 s" else "+10 s", style = MaterialTheme.typography.titleLarge, color = Fm.Text,
            modifier = Modifier.align(if (side < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 72.dp)
                .graphicsLayer { alpha = shown.value }.background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

/** The player's controls for fingers: title and Back on top, play in the middle, timeline and choices below. */
@Composable
internal fun TouchControls(
    pc: PlayerController, position: Long, duration: Long, waiting: Boolean, onUse: () -> Unit,
    thumb: @Composable (Long) -> Unit, chips: @Composable () -> Unit, onBack: () -> Unit,
) {
    val item = pc.item
    fun use(block: () -> Unit) { onUse(); block() }
    fun skip(by: Long) = use { pc.player.seekTo((pc.positionMs + by).coerceIn(0, duration.coerceAtLeast(0))) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxWidth().height(120.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(200.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = Fm.SafeH.coerceAtMost(24.dp), vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                IconButton(Ic.Back, "Back", onBack)
                Column(Modifier.weight(1f)) {
                    val episode = item?.type == BaseItemKind.EPISODE
                    Text((if (episode) item?.seriesName else null) ?: item?.name ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (episode) Text(
                        listOfNotNull(item?.episodeLabel(), item?.name).joinToString("  "),
                        style = MaterialTheme.typography.labelMedium, color = Fm.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(Ic.Replay, "Play from beginning", { use { pc.player.seekTo(0); pc.player.play() } })
            }
            Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(if (Device.narrow) 28.dp else 48.dp), Alignment.CenterVertically) {
                SkipButton("−10", "Back 10 seconds") { skip(-SKIP_MS) }
                if (waiting) Box(Modifier.size(76.dp).clip(CircleShape)) { Spinner() }
                else IconButton(
                    if (pc.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (pc.isPlaying) "Pause" else "Play",
                    { use { if (pc.player.isPlaying) pc.player.pause() else pc.player.play() } }, size = 76.dp,
                )
                SkipButton("+10", "Forward 10 seconds") { skip(SKIP_MS) }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                Timeline(position, duration, pc.player.bufferedPosition, onUse, thumb) { to -> use { pc.player.seekTo(to) } }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.horizontalScroll(rememberScrollState())) { chips() }
                }
            }
        }
    }
}

@Composable
private fun SkipButton(text: String, label: String, onClick: () -> Unit) =
    com.finmax.ui.components.PillButton(text, onClick, Modifier.semantics { contentDescription = label })

/** Touch or drag anywhere on the bar: the time and picture follow the finger, and letting go jumps there. */
@Composable
internal fun Timeline(position: Long, duration: Long, buffered: Long, onUse: () -> Unit, thumb: @Composable (Long) -> Unit, onSeek: (Long) -> Unit) {
    var target by remember { mutableStateOf<Long?>(null) }
    val total by rememberUpdatedState(duration)
    val use by rememberUpdatedState(onUse)
    val seek by rememberUpdatedState(onSeek)
    val at = target ?: position
    Row(verticalAlignment = Alignment.CenterVertically) {
        TimeText(at, duration, Alignment.CenterStart)
        BoxWithConstraints(
            Modifier.weight(1f).padding(horizontal = 14.dp).height(48.dp).pointerInput(Unit) {
                fun time(x: Float) = (x / size.width * total).toLong().coerceIn(0, (total - 1_000).coerceAtLeast(0))
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (total <= 0) return@awaitEachGesture
                    down.consume()
                    target = time(down.position.x)
                    use()
                    val done = horizontalDrag(down.id) { c -> c.consume(); target = time(c.position.x); use() }
                    if (done) target?.let { seek(it) }
                    target = null
                }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            val f = if (duration > 0) (at.toFloat() / duration).coerceIn(0f, 1f) else 0f
            SeekBar(at, duration, focused = target != null, buffered = buffered)
            val knob = if (target != null) 20.dp else 14.dp
            Box(Modifier.offset(x = maxWidth * f - knob / 2).size(knob).background(Fm.Text, CircleShape))
            target?.let { t ->
                Box(Modifier.offset(x = (maxWidth * f - 84.dp).coerceIn(0.dp, (maxWidth - 168.dp).coerceAtLeast(0.dp)), y = (-78).dp)) { thumb(t) }
            }
        }
        TimeText(duration - at, duration, Alignment.CenterEnd)
    }
}
