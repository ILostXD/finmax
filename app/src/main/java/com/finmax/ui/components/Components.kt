package com.finmax.ui.components

import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import kotlin.math.roundToInt
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.view.KeyEvent
import com.finmax.ui.Navigator
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import coil3.compose.AsyncImage
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import com.finmax.FinmaxApp
import com.finmax.data.live
import com.finmax.ui.LocalEntry
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.delay
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/** Pill-shaped controls and soft, generously rounded cards. */
val ButtonShape = RoundedCornerShape(percent = 50)
val CardShape = RoundedCornerShape(14.dp)

// ---- Scrolling ------------------------------------------------------------------------------

/** Scrolls only when the focused element is (partly) off screen. Avoids TV "pivot" jumps on tall headers. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
val MinimalScroll = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset >= 0 && offset + size <= containerSize -> 0f
        offset < 0 || size > containerSize -> offset
        else -> offset + size - containerSize
    }
}

/**
 * For horizontal rows: keeps a focused card at least [margin] from either edge, so scrolling back
 * to the first card restores the row's original start padding instead of pinning it to the edge.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun rememberEdgeScroll(margin: Dp = Fm.SafeH): androidx.compose.foundation.gestures.BringIntoViewSpec {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { margin.toPx() }
    return remember(px) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
                offset < px -> offset - px
                offset + size > containerSize - px -> offset + size - (containerSize - px)
                else -> 0f
            }
        }
    }
}

/** Never auto-scrolls: the screen positions content itself (Home snaps rows explicitly). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
val NoAutoScroll = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

/** For a grid under its page's title: it stays where it is while the focused card and its caption are in view. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun rememberGridScroll(top: Dp): androidx.compose.foundation.gestures.BringIntoViewSpec {
    val (above, dp) = with(androidx.compose.ui.platform.LocalDensity.current) { top.toPx() to 1.dp.toPx() }
    return remember(above, dp) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val below = dp * if (size > 100 * dp) 56 else 20 // a card has its caption below it
                return when {
                    offset < above -> offset - above
                    offset + size > containerSize - below -> minOf(offset - above, offset + size - (containerSize - below))
                    else -> 0f
                }
            }
        }
    }
}

// ---- Focus helpers -------------------------------------------------------------------------

/**
 * Records this element as the screen's focused element, and re-focuses it when the user comes
 * back to the screen (Back from a detail page lands on the card they left from).
 */
@Composable
fun Modifier.focusMemory(key: String, initial: Boolean = false): Modifier {
    val entry = LocalEntry.current
    val req = remember { FocusRequester() }
    val landed = remember { booleanArrayOf(false) }
    LaunchedEffect(key, entry.restores) {
        val restore = entry.pendingRestore && entry.focusKey == key
        val first = initial && entry.focusKey == null
        if (restore || first) {
            // At once: until a new page takes the focus, the system gives it to the first tab, which lights up.
            // Lazy layouts may not have attached the node yet: retry briefly until focus lands.
            for (attempt in 0 until 20) {
                runCatching { req.requestFocus() }
                if (landed[0]) break
                delay(40)
            }
            entry.pendingRestore = false
        }
    }
    return this.focusRequester(req).onFocusChanged { landed[0] = it.isFocused; if (it.isFocused) entry.focusKey = key }
}

/** Remote Play/Play-Pause on a focused card starts playback without opening the detail page. */
fun Modifier.playKey(item: BaseItemDto, nav: Navigator): Modifier = onPreviewKeyEvent { e ->
    val play = e.nativeKeyEvent.keyCode in setOf(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    if (play && e.nativeKeyEvent.action == KeyEvent.ACTION_UP && item.type in setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.VIDEO)) {
        nav.push(com.finmax.ui.Route.Player(item.id)); true
    } else {
        play
    }
}

// ---- Buttons -------------------------------------------------------------------------------

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
    /** Only the icon, in a bigger circle; [text] is still read out. The same button either way, so switching keeps the focus. */
    round: Boolean = false,
) {
    // By finger there is no focus to turn the main action white, so it rests white.
    val filled = primary && com.finmax.ui.Device.touch
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(ButtonShape),
        colors = ClickableSurfaceDefaults.colors(
            // Every button rests on the same translucent fill and turns white when focused.
            containerColor = if (filled) Fm.Focus else Color.White.copy(alpha = 0.08f),
            contentColor = if (filled) Fm.OnFocus else Fm.Text,
            focusedContainerColor = Fm.Focus,
            focusedContentColor = Fm.OnFocus,
            disabledContainerColor = Color.White.copy(alpha = 0.04f),
            disabledContentColor = Fm.TextFaint,
            pressedContainerColor = if (filled) Fm.Mist else Fm.Focus,
            pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.1f,
    ) {
        if (round && icon != null) Box(Modifier.size(RoundPlay), contentAlignment = Alignment.Center) {
            MorphIcon(icon, text, Modifier.size(RoundPlay * 0.5f))
        } else Row(
            Modifier.height(ButtonHeight).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) MorphIcon(icon, null, Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

private val RoundPlay = 60.dp
/** The height of a row with a play button in it, whichever style it has, so nothing around it moves. */
val PlayRowHeight = RoundPlay

/** Whether play buttons are round, without text (Settings → Details pages → Play button). */
@Composable
fun roundPlay() = com.finmax.FinmaxApp.instance.settings.state.collectAsState().value.playStyle == com.finmax.data.PlayStyle.ROUND

/** Every button that starts something playing, in the style the user picked. */
@Composable
fun PlayButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    PillButton(label, onClick, modifier, icon = Ic.Play, primary = true, round = roundPlay())

/**
 * Editorial text action ("LEARN MORE  ⟶" in the reference art): tracked uppercase label with a
 * hairline arrow, on the same translucent fill as the icon buttons.
 */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    arrow: Boolean = false,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(ButtonShape),
        colors = ClickableSurfaceDefaults.colors(
            // Same translucent fill as IconButton and the secondary pills.
            containerColor = Color.White.copy(alpha = 0.08f),
            contentColor = Fm.Text,
            focusedContainerColor = Fm.Focus,
            focusedContentColor = Fm.OnFocus,
            pressedContainerColor = Fm.Focus,
            pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.1f,
    ) {
        Row(
            Modifier.height(ButtonHeight).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) MorphIcon(icon, null, Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            if (arrow) {
                Box(Modifier.padding(start = 4.dp).width(22.dp).height(1.dp).background(LocalContentColor.current))
            }
        }
    }
}

/** Height shared by every pill and icon button, so a row of actions lines up. */
val ButtonHeight = 44.dp

/** Height of [Segments]; a round button beside them matches it. */
val SegmentsHeight = 44.dp

/** Width over height of the logos seen so far, so one shown again has its size from the start. */
private val logoShapes = HashMap<String, Float>()

/** A title's logo at its own size inside the given limits, so whatever sits above it stays close. */
@Composable
fun TitleLogo(url: String, name: String?, maxWidth: Dp, maxHeight: Dp, modifier: Modifier = Modifier) {
    var shape by remember(url) { mutableStateOf(logoShapes[url]) }
    var broken by remember(url) { mutableStateOf(false) }
    if (broken) return com.finmax.ui.home.BigTitle(name.orEmpty(), modifier)
    AsyncImage(
        url, name, contentScale = ContentScale.Fit, onError = { broken = true },
        onSuccess = {
            val s = it.painter.intrinsicSize
            if (s.isSpecified && s.height > 0f) { logoShapes[url] = s.width / s.height; shape = s.width / s.height }
        },
        modifier = modifier.layout { m, c ->
            val w = minOf(maxWidth.roundToPx(), c.maxWidth)
            val h = maxHeight.roundToPx()
            val r = shape ?: (w.toFloat() / h)
            val p = m.measure(if (r > w.toFloat() / h) Constraints.fixed(w, (w / r).roundToInt()) else Constraints.fixed((h * r).roundToInt(), h))
            layout(p.width, p.height) { p.place(0, 0) }
        },
    )
}

/** A few exclusive choices in one pill, the current one lit. [stretch] shares out the whole width. */
@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, stretch: Boolean = false, onPick: (T) -> Unit) {
    // The lit part glides to the option picked. Pixels: x is its left edge, y its width.
    val spots = remember { androidx.compose.runtime.mutableStateMapOf<Int, Offset>() }
    val spot = spots[options.indexOf(selected)]
    val lit = remember { mutableStateOf<androidx.compose.animation.core.Animatable<Offset, androidx.compose.animation.core.AnimationVector2D>?>(null) }
    LaunchedEffect(spot) {
        if (spot == null) return@LaunchedEffect
        lit.value?.animateTo(spot, glideSpring()) ?: run { lit.value = androidx.compose.animation.core.Animatable(spot, Offset.VectorConverter) }
    }
    Row(
        modifier.height(SegmentsHeight).background(Color.White.copy(alpha = 0.08f), ButtonShape).drawBehind {
            lit.value?.value?.let { drawRoundRect(Color.White.copy(alpha = 0.14f), Offset(it.x, 0f), androidx.compose.ui.geometry.Size(it.y, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 2)) }
        },
    ) {
        options.forEachIndexed { i, o ->
            val on = o == selected
            Surface(
                onClick = { onPick(o) },
                modifier = (if (stretch) Modifier.weight(1f) else Modifier).onPlaced { c -> spots[i] = Offset(c.positionInParent().x, c.size.width.toFloat()) }.semantics { this.selected = on; role = Role.Tab },
                shape = ClickableSurfaceDefaults.shape(ButtonShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent, contentColor = if (on) Fm.Text else Fm.TextDim,
                    focusedContainerColor = Fm.Focus, focusedContentColor = Fm.OnFocus,
                    pressedContainerColor = Fm.Focus, pressedContentColor = Fm.OnFocus,
                ),
                focusedScale = 1.05f,
            ) {
                Box((if (stretch) Modifier.fillMaxWidth() else Modifier).height(SegmentsHeight).padding(horizontal = if (stretch) 0.dp else 20.dp), contentAlignment = Alignment.Center) {
                    Text(label(o), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/** Round icon action, [size] across (pills' height by default; the top bar uses its tabs' height). */
@Composable
fun IconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false, size: Dp = ButtonHeight, primary: Boolean = false) {
    // By finger there is no focus to turn the main action white, so it rests white.
    val filled = primary && com.finmax.ui.Device.touch
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (filled) Fm.Focus else Color.White.copy(alpha = 0.08f),
            contentColor = if (filled) Fm.OnFocus else if (active) Fm.Accent else Fm.Text,
            focusedContainerColor = Fm.Focus,
            focusedContentColor = Fm.OnFocus,
            pressedContainerColor = Fm.Focus,
            pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.15f,
    ) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            MorphIcon(icon, label, Modifier.size(size * 0.5f), key = active)
        }
    }
}

/**
 * An icon that morphs when it changes (+ into a check, or the same icon switching on): the old one
 * turns and shrinks away while the new one turns and grows in. [key] also triggers it, for buttons
 * whose icon stays the same and only switches state.
 */
@Composable
fun MorphIcon(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, key: Any? = null) {
    androidx.compose.animation.AnimatedContent(
        targetState = icon to key,
        transitionSpec = {
            (fadeIn(tween(200, 60)) + androidx.compose.animation.scaleIn(popSpring(), initialScale = 0.3f)) togetherWith
                (fadeOut(tween(160)) + androidx.compose.animation.scaleOut(tween(220, easing = FastOutSlowInEasing), targetScale = 0.3f)) using
                androidx.compose.animation.SizeTransform(clip = false)
        },
        contentAlignment = Alignment.Center,
        label = "morph",
    ) { (ic, _) ->
        val turn by transition.animateFloat({ popSpring() }, label = "turn") {
            when (it) {
                androidx.compose.animation.EnterExitState.PreEnter -> -90f
                androidx.compose.animation.EnterExitState.Visible -> 0f
                androidx.compose.animation.EnterExitState.PostExit -> 90f
            }
        }
        Icon(ic, contentDescription, modifier.graphicsLayer { rotationZ = turn })
    }
}

/** Generic focusable tile with the FINMAX focus treatment: parchment ring, orchid bloom, gentle lift. */
@Composable
fun FocusTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CardShape,
    focusedScale: Float = 1.07f,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    glow: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocused?.invoke() },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Fm.Surface, focusedContainerColor = Fm.SurfaceHigh, pressedContainerColor = Fm.SurfaceHigh),
        focusedScale = focusedScale,
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.5.dp, Fm.Focus), shape = shape)),
        card = true,
        glow = if (glow) ClickableSurfaceDefaults.glow(focusedGlow = Glow(Fm.Amethyst.copy(alpha = 0.6f), 16.dp)) else ClickableSurfaceDefaults.glow(),
        content = content,
    )
}

// ---- Media cards ---------------------------------------------------------------------------

enum class CardStyle { LANDSCAPE, POSTER }

/** Repository for card artwork; screenshot tests provide one without a running app. */
val LocalMediaRepo = androidx.compose.runtime.staticCompositionLocalOf<com.finmax.data.MediaRepository?> { null }

val BaseItemDto.progress: Float?
    get() = userData?.takeIf { !it.played || it.playbackPositionTicks > 0 }?.playedPercentage?.toFloat()?.div(100f)?.takeIf { it in 0.01f..0.99f }

fun BaseItemDto.episodeLabel(): String? =
    if (type == BaseItemKind.EPISODE && parentIndexNumber != null && indexNumber != null) "S$parentIndexNumber:E$indexNumber" else null

@Composable
fun MediaCard(
    loaded: BaseItemDto,
    style: CardStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = if (style == CardStyle.LANDSCAPE) 248.dp else 140.dp,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    overlayText: Boolean = true,
    focusedScale: Float = 1.07f,
    glow: Boolean = true,
    /** The page with the whole row this card is in, for its menu. */
    seeAll: com.finmax.ui.Route? = null,
    row: String? = null,
) {
    val item = loaded.live()
    val hold = onLongClick ?: loaded.cardMenu(com.finmax.ui.LocalNav.current, seeAll, row)
    val repo = LocalMediaRepo.current ?: FinmaxApp.instance.repo
    val url = remember(item.id, style) { if (style == CardStyle.LANDSCAPE) repo.landscape(item) else repo.poster(item) }
    // Thumb art usually has the title baked in; only overlay the logo on plain backdrops.
    val logo = remember(item.id) {
        val hasThumb = item.imageTags?.containsKey(org.jellyfin.sdk.model.api.ImageType.THUMB) == true
        if (style == CardStyle.LANDSCAPE && item.type != BaseItemKind.EPISODE && !hasThumb) repo.logo(item, 400) else null
    }
    FocusTile(
        onClick = onClick,
        onFocused = onFocused,
        onLongClick = hold,
        focusedScale = focusedScale,
        glow = glow,
        modifier = modifier.arrive(item.id).width(width).aspectRatio(if (style == CardStyle.LANDSCAPE) 16f / 9f else 2f / 3f),
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        val label = item.episodeLabel()
        val thumbHasTitle = item.type != BaseItemKind.EPISODE && item.imageTags?.containsKey(org.jellyfin.sdk.model.api.ImageType.THUMB) == true
        val showText = url == null || (overlayText && style == CardStyle.LANDSCAPE && !thumbHasTitle)
        if (showText) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = if (url == null) 0f else 0.85f)),
                ),
            )
            Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                when {
                    logo != null -> AsyncImage(
                        model = logo,
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                        modifier = Modifier.height(34.dp).fillMaxWidth(0.7f),
                    )
                    item.type == BaseItemKind.EPISODE -> {
                        Text(item.seriesName ?: "", style = MaterialTheme.typography.labelSmall, color = Fm.TextDim, maxLines = 1)
                        Text(
                            listOfNotNull(label, item.name).joinToString("  "),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    else -> Text(item.name ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (item.userData?.played == true) {
            Icon(
                Ic.CheckCircle, "Watched", tint = Fm.Accent,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp).background(Fm.Bg, CircleShape),
            )
        }
        item.userData?.unplayedItemCount?.takeIf { it > 0 && item.type == BaseItemKind.SERIES }?.let {
            Text(
                "$it", style = MaterialTheme.typography.labelSmall, color = Fm.Bg,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Fm.Accent, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
        item.progress?.let { ProgressStripe(it, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
fun ProgressStripe(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).background(Fm.Mist.copy(alpha = 0.22f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(Fm.Accent))
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MediaRow(
    title: String,
    items: List<BaseItemDto>,
    style: CardStyle,
    rowKey: String,
    onOpen: (BaseItemDto) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    onFocused: ((BaseItemDto) -> Unit)? = null,
    initialFocus: Boolean = false,
    showTitle: Boolean = true,
    cardWidth: Dp? = null,
    /** The page with everything in this row; offered only when there is more than a screenful. */
    seeAll: com.finmax.ui.Route? = null,
) {
    val nav = com.finmax.ui.LocalNav.current
    val all = seeAll?.takeIf { moreThanFits(items.size, style == CardStyle.LANDSCAPE) }
    val open = all?.let { { nav.push(it) } }
    val cardW = cardWidth ?: if (style == CardStyle.LANDSCAPE) 248.dp else posterWidth(140.dp)
    Column(modifier) {
        if (showTitle) SectionTitle(title, onOpen = open)
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(Fm.CardGap),
            modifier = Modifier.focusRestorer(),
        ) {
            items(items, key = { it.id }) { item ->
                MediaCard(
                    loaded = item,
                    style = style,
                    width = cardW,
                    seeAll = all,
                    row = rowKey,
                    onClick = { onOpen(item) },
                    onFocused = { onFocused?.invoke(item) },
                    modifier = Modifier.focusMemory("$rowKey/${item.id}", initial = initialFocus && item == items.first()).playKey(item, nav),
                )
            }
            if (open != null && !com.finmax.ui.Device.touch) item(key = "all") {
                SeeAllCard(open, Modifier.focusMemory("$rowKey/all").width(cardW).aspectRatio(if (style == CardStyle.LANDSCAPE) 16f / 9f else 2f / 3f))
            }
        }
    }
}

/** Whether a row holds more than a glance shows, so a page of its own is worth offering. */
fun moreThanFits(count: Int, wide: Boolean) = count > if (wide) 3 else 5

/** The last card of a long row on the TV. By finger the row's title does this. */
@Composable
fun SeeAllCard(onClick: () -> Unit, modifier: Modifier = Modifier, focusedScale: Float = 1.07f) {
    FocusTile(onClick, modifier, focusedScale = focusedScale) {
        Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Icon(Ic.Grid, null, Modifier.size(24.dp))
            Text("See all", style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, /** By finger the whole line opens the row as a page. */ onOpen: (() -> Unit)? = null) {
    val touch = com.finmax.ui.Device.touch
    val opens = onOpen != null && touch
    Row(
        // By finger every title line is as tall as one that can be tapped, with the words at its foot: the
        // space down to the cards is the same with and without an arrow.
        (if (opens) modifier.fillMaxWidth().clickable(onClickLabel = "See all", role = androidx.compose.ui.semantics.Role.Button, onClick = onOpen!!) else modifier)
            .then(if (touch) Modifier.heightIn(min = 48.dp).padding(horizontal = Fm.SafeH) else Modifier.padding(start = Fm.SafeH, top = 18.dp)),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = Fm.Text)
        if (opens) TitleArrow()
    }
}

/** An arrow as heavy as the title's letters; the icon set's lines are much thinner. */
@Composable
private fun TitleArrow() = androidx.compose.foundation.Canvas(Modifier.padding(bottom = 7.dp).size(7.dp, 12.dp)) {
    val w = 2.6.dp.toPx()
    val path = androidx.compose.ui.graphics.Path().apply { moveTo(w / 2, w / 2); lineTo(size.width - w / 2, size.height / 2); lineTo(w / 2, size.height - w / 2) }
    drawPath(path, Fm.Text, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

/** Tracked uppercase label ("PREMIERE", "DIRECTOR") used above facts and section titles. */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier, color: Color = Fm.Accent) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, modifier = modifier, maxLines = 1)
}

/** Thin parchment rule, the hairline that structures the reference layouts. */
@Composable
fun Hairline(modifier: Modifier = Modifier, vertical: Boolean = false, alpha: Float = 0.18f) {
    Box(
        (if (vertical) modifier.fillMaxHeight().width(1.dp) else modifier.fillMaxWidth().height(1.dp))
            .background(Fm.Mist.copy(alpha = alpha)),
    )
}

// ---- Loading / error / empty states ---------------------------------------------------------

@Composable
fun MessagePanel(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(if (com.finmax.ui.Device.narrow) 24.dp else 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyLarge, color = Fm.TextDim, textAlign = TextAlign.Center, modifier = Modifier.width(520.dp))
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(8.dp))
            val req = remember { FocusRequester() }
            PillButton(actionLabel, onAction, Modifier.focusRequester(req), primary = true)
            LaunchedEffect(Unit) { delay(50); runCatching { req.requestFocus() } }
        }
    }
}

@Composable
fun ErrorPanel(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) =
    MessagePanel("Couldn't load this", message, modifier, "Try again", onRetry)

/**
 * Full-bleed artwork treated like frosted glass: the picture stays sharp on the far side and melts
 * into a blurred, lightly tinted copy of itself where the text sits, instead of fading to black.
 * [soft] is a small render of the same art (cheap to blur); it falls back to [url].
 * [textSide] is where the text sits.
 */
@Composable
fun GlassBackdrop(
    url: String?,
    modifier: Modifier = Modifier,
    soft: String? = url,
    textSide: Alignment.Horizontal = Alignment.Start,
    dim: Float = 0f,
    sharp: @Composable BoxScope.() -> Unit = {},
    blur: Dp = 42.dp,
    /** How far past the default the glass reaches into the art, as a fraction of the width. */
    reach: Float = 0f,
    /** 0..1: lifts the glass so the sharp layer (a video) fills the screen, for the hand-off to the player. */
    clear: Float = 0f,
    /**
     * The glass is a blurred copy of what's actually behind it (art or a playing video, drawn twice)
     * instead of a separate blurred still, so a video never sits under the still's blur.
     */
    live: Boolean = false,
    /** 0..1: the sharp picture dissolves fully into the glass (the page scrolled past its header). */
    frost: Float = 0f,
    /** Where the bottom glass starts and where it's fully glass, as fractions of the height. */
    bottomFade: ClosedFloatingPointRange<Float> = 0.62f..1f,
) {
    Box(modifier.fillMaxSize().background(Fm.Bg)) {
        if (url == null) {
            BrandBackdrop()
            return@Box
        }
        if (live) {
            LiveGlass(url, soft, textSide, dim, sharp, blur, reach, clear, frost, bottomFade)
            return@Box
        }
        StaticGlass(url, soft, textSide, dim, sharp, blur, reach, clear, bottomFade)
    }
}

/**
 * The still-art glass, kept as one offscreen layer: its ~10 full-screen passes (art, blur, tints,
 * masks) are drawn once and then reused as a single texture while anything else on the page
 * animates. Redrawing them every frame held the Chromecast's GPU at ~100 ms a frame.
 */
@Composable
private fun StaticGlass(
    url: String, soft: String?, textSide: Alignment.Horizontal, dim: Float, sharp: @Composable BoxScope.() -> Unit,
    blur: Dp, reach: Float, clear: Float, bottomFade: ClosedFloatingPointRange<Float>,
) {
    Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        // 1. Blurred copy fills the screen: the "glass" the text sits on.
        BlurredImage(soft ?: url, blur, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Fm.Bg.copy(alpha = 0.42f)))
        // Deeper tint where the text sits, so light artwork still reads (still glass, not black).
        val shade = if (textSide == Alignment.End) {
            Brush.horizontalGradient((0.45f - reach) to Color.Transparent, 1f to Fm.Bg.copy(alpha = 0.5f))
        } else {
            Brush.horizontalGradient(0f to Fm.Bg.copy(alpha = 0.5f), (0.6f + reach) to Color.Transparent)
        }
        Box(Modifier.fillMaxSize().background(shade))
        // 2. Sharp art, masked so it dissolves into the glass toward the text side.
        val glass = Color.Black.copy(alpha = clear)
        val fade = if (textSide == Alignment.End) {
            Brush.horizontalGradient((0.38f - reach) to Color.Black, (0.78f - reach) to glass)
        } else {
            Brush.horizontalGradient((0.3f + reach) to glass, (0.7f + reach) to Color.Black)
        }
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(bottomFade.start to Color.Black, bottomFade.endInclusive to glass), blendMode = BlendMode.DstIn)
                },
        ) {
            AsyncImage(url, null, contentScale = ContentScale.Crop, alignment = Alignment.Center, modifier = Modifier.fillMaxSize())
            sharp()
        }
        // 3. A whisper of shade at the very top keeps the top bar legible on bright art.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Fm.Bg.copy(alpha = 0.35f * (1f - clear)), 0.2f to Color.Transparent)))
        if (dim > 0f) Box(Modifier.fillMaxSize().background(Fm.Bg.copy(alpha = dim)))
    }
}

private const val GlassDownscale = 8f

/** Android can only blur what is on screen since version 12; before that a blurred layer shows up as plain blocks. */
internal var canBlurLive = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

/** [GlassBackdrop] with live glass: art and video are recorded once and drawn blurred, then sharp and masked. */
@Composable
private fun LiveGlass(
    url: String, soft: String?, textSide: Alignment.Horizontal, dim: Float, sharp: @Composable BoxScope.() -> Unit,
    blur: Dp, reach: Float, clear: Float, frost: Float, bottomFade: ClosedFloatingPointRange<Float>,
) {
    // Glass copies, each recorded at 1/8 size: across the screen, at the bottom edge, and unmasked for frost.
    val acrossLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val bottomLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val frostLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    // Older Android: the glass is the still art, blurred once in software, instead of what is behind it.
    val stillLayer = if (canBlurLive) null else androidx.compose.ui.graphics.rememberGraphicsLayer()
    val blurPx = with(androidx.compose.ui.platform.LocalDensity.current) { blur.toPx() }
    val right = textSide == Alignment.End
    Box(
        Modifier.fillMaxSize().drawWithContent {
            // The Chromecast's GPU manages only a few full-screen passes per video frame (nine took
            // ~110 ms a frame). So: the picture is drawn sharp once, and the blurred, tinted glass goes
            // on top as small layers scaled up, their fade toward the art baked in at 1/8 size.
            // Glass over sharp with alpha (1 - m) equals sharp masked by m over glass. The sharp mask m
            // is the product of a horizontal and a bottom fade; two glass coats with alpha (1 - mh) and
            // (1 - mv) give 1 - mh * mv, the same picture.
            this@drawWithContent.drawContent()
            val full = size
            val k = GlassDownscale
            val small = androidx.compose.ui.unit.IntSize((full.width / k).roundToInt().coerceAtLeast(1), (full.height / k).roundToInt().coerceAtLeast(1))
            val effect = androidx.compose.ui.graphics.BlurEffect(blurPx / k, blurPx / k, androidx.compose.ui.graphics.TileMode.Clamp)
            // Gradients get explicit full-screen ends: inside the small layer, relative ones would
            // stretch over the layer's 1/8 size instead of the screen.
            val w = full.width
            val shade = if (right) Brush.horizontalGradient((0.45f - reach) to Color.Transparent, 1f to Fm.Bg.copy(alpha = 0.5f), startX = 0f, endX = w)
                else Brush.horizontalGradient(0f to Fm.Bg.copy(alpha = 0.5f), (0.6f + reach) to Color.Transparent, startX = 0f, endX = w)
            fun coat(layer: androidx.compose.ui.graphics.layer.GraphicsLayer, sharpMask: Brush?, alpha: Float) {
                if (alpha <= 0f) return
                if (stillLayer == null) layer.renderEffect = effect
                // Its own buffer, or the DstOut cut below would cut into the screen behind it.
                layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                layer.alpha = alpha
                layer.record(size = small) {
                    scale(1f / k, 1f / k, pivot = Offset.Zero) {
                        if (stillLayer != null) drawLayer(stillLayer) else this@drawWithContent.drawContent()
                        drawRect(Fm.Bg.copy(alpha = 0.42f), size = full)
                        drawRect(shade, size = full)
                        // Cut the glass away where the sharp picture shows.
                        if (sharpMask != null) drawRect(sharpMask, size = full, blendMode = BlendMode.DstOut)
                    }
                }
                scale(k, k, pivot = Offset.Zero) { drawLayer(layer) }
            }
            val glass = 1f - clear
            val across = if (right) Brush.horizontalGradient((0.38f - reach) to Color.Black, (0.78f - reach) to Color.Transparent, startX = 0f, endX = w)
                else Brush.horizontalGradient((0.3f + reach) to Color.Transparent, (0.7f + reach) to Color.Black, startX = 0f, endX = w)
            coat(acrossLayer, across, glass)
            // The bottom fade only reaches the lower part: draw that coat there alone.
            clipRect(top = full.height * (bottomFade.start - 0.02f)) {
                coat(bottomLayer, Brush.verticalGradient(bottomFade.start to Color.Black, bottomFade.endInclusive to Color.Transparent, startY = 0f, endY = full.height), glass)
            }
            // Frost melts the sharp picture away: plain glass over everything.
            coat(frostLayer, null, glass * frost)
            drawRect(Brush.verticalGradient(listOf(Fm.Bg.copy(alpha = 0.35f * glass), Color.Transparent), endY = full.height * 0.2f), size = full.copy(height = full.height * 0.2f))
            if (dim > 0f) drawRect(Fm.Bg.copy(alpha = dim))
        },
    ) {
        AsyncImage(url, null, contentScale = ContentScale.Crop, alignment = Alignment.Center, modifier = Modifier.fillMaxSize())
        sharp()
        // Only recorded, for the coats above; it never shows by itself.
        if (stillLayer != null) BlurredImage(soft ?: url, blur, Modifier.fillMaxSize().drawWithContent { stillLayer.record { this@drawWithContent.drawContent() } })
    }
}

@Composable
fun BackdropImage(url: String?, modifier: Modifier = Modifier, dim: Float = 0f, textSide: Alignment.Horizontal = Alignment.Start) =
    GlassBackdrop(url, modifier, textSide = textSide, dim = dim)

/**
 * The same frosted glass as [GlassBackdrop], drawn only inside a panel ([fromRight] wide, at the
 * right edge), so a list can float over the artwork without a dark box behind it.
 */
@Composable
fun GlassPanelBackground(soft: String?, fromRight: Dp, modifier: Modifier = Modifier) {
    if (soft == null) return
    Box(
        modifier.fillMaxSize().drawWithContent {
            clipRect(left = size.width - fromRight.toPx()) { this@drawWithContent.drawContent() }
        },
    ) {
        BlurredImage(soft, 42.dp, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Fm.Bg.copy(alpha = 0.55f)))
    }
}

/**
 * The brand field: black with a Royal Amethyst glow rising from the
 * bottom right. Used where there is no artwork (sign-in, profiles, empty states).
 */
@Composable
fun BrandBackdrop(modifier: Modifier = Modifier, top: Boolean = true) {
    Box(
        modifier.fillMaxSize().background(Fm.Bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(Fm.Amethyst.copy(alpha = 0.7f), Color.Transparent), center = Offset(size.width * 0.9f, size.height * 1.05f), radius = size.width * 0.6f))
            if (top) drawRect(Brush.radialGradient(listOf(Fm.Mist.copy(alpha = 0.10f), Color.Transparent), center = Offset(size.width * 0.05f, size.height * 0.0f), radius = size.width * 0.45f))
        },
    )
}

/** Ease-in-out for fades, so the change is spread over the whole duration. */
val FadeEasing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.6f, 1f)

/**
 * Text that follows focus (the facts under a row, a grid's title line). It changes in the same frame as the
 * focus and softly brightens when the focus had been resting; while someone skims, every title's text is
 * simply there. It never fades out first: that left the space empty for as long as the skimming lasted.
 */
@Composable
fun <T> FocusSwap(target: T, modifier: Modifier = Modifier, key: (T) -> Any? = { it }, content: @Composable (T) -> Unit) {
    val changed = remember { longArrayOf(0L) }
    val alpha = remember(key(target)) {
        val now = android.os.SystemClock.uptimeMillis()
        val rested = now - changed[0] > 500
        changed[0] = now
        androidx.compose.animation.core.Animatable(if (rested) 0.55f else 1f)
    }
    LaunchedEffect(alpha) { if (alpha.value < 1f) alpha.animateTo(1f, tween(180)) }
    Box(modifier.graphicsLayer { this.alpha = alpha.value }) { content(target) }
}

/**
 * Text that changes by itself, not under the user's hand (the title of the art behind the profiles): the old
 * fades out, then the new fades in. Size is never animated: on the Chromecast that would re-lay out
 * everything below on every frame.
 */
@Composable
fun <T> SlowSwap(target: T, modifier: Modifier = Modifier, key: (T) -> Any? = { it }, content: @Composable (T) -> Unit) {
    androidx.compose.animation.AnimatedContent(
        target, modifier, contentKey = key,
        transitionSpec = {
            // Out first, then in, both eased evenly: a front-loaded curve finished in ~130 ms and read as a pop,
            // and a short fade-out vanished inside the frames the Chromecast drops right after a key press.
            fadeIn(tween(450, 220, FadeEasing)) togetherWith
                fadeOut(tween(300, easing = FadeEasing)) using androidx.compose.animation.SizeTransform(clip = false) { _, _ -> androidx.compose.animation.core.snap() }
        },
        contentAlignment = Alignment.TopStart,
        label = "slowSwap",
    ) { content(it) }
}
