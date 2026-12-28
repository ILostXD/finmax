package com.finmax.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.data.TabBar
import com.finmax.ui.Device
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.remote.RemoteBar
import com.finmax.ui.remote.RemoteBarHeight
import com.finmax.ui.theme.Fm

/**
 * What a phone or tablet puts around the pages: room for the system bars, notch and keyboard, and
 * the tabs at the bottom edge when the window is too narrow for them on top. On a TV it adds nothing.
 */
@Composable
fun TouchFrame(nav: Navigator? = null, content: @Composable () -> Unit) {
    if (!Device.touch) return content()
    val insets = WindowInsets.safeDrawing
    val top = insets.asPaddingValues().calculateTopPadding()
    val stage = remember { Device.stage }
    SideEffect { if (Device.stage === stage) Device.top = top }
    // The player draws edge to edge and keeps its own controls clear of the notch. It stays inside the same
    // boxes as every page: called from anywhere else, all pages would be built anew and nothing could fade.
    val playing = nav?.top?.route is Route.Player
    val typing = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
    val tabs = nav != null && !playing && Device.bottomTabs && nav.top.route != Route.Profiles && nav.top.route != Route.Remote && !typing
    val style = FinmaxApp.instance.settings.state.collectAsState().value.tabBar
    val edge = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bar = if (style == TabBar.PILL) PillHeight + pillLift(edge) else TabsHeight + edge
    val remote = nav != null && !playing && !typing && nav.top.route != Route.Profiles && nav.top.route != Route.Remote && FinmaxApp.instance.link.tvs.any { it.item != null }
    val remoteRoom = if (remote) RemoteBarHeight + 16.dp else 0.dp
    // The glass pill shows the page behind it, blurred: the page is recorded as it draws.
    val page = rememberGraphicsLayer().takeIf { tabs && style == TabBar.PILL && canBlurLive }
    SideEffect { if (Device.stage === stage) Device.bottom = (if (tabs) bar else 0.dp) + remoteRoom }
    Box(Modifier.fillMaxSize().then(if (playing) Modifier else Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal)))) {
        Box(
            Modifier.fillMaxSize().then(
                if (page == null) Modifier else Modifier.drawWithContent {
                    page.record { this@drawWithContent.drawContent() }
                    drawLayer(page)
                },
            ).then(
                if (tabs || playing) Modifier
                // Sign-in and profiles have a glow in the corner: it runs to the screen's edge.
                else Modifier.windowInsetsPadding(if (nav == null || nav.top.route == Route.Profiles) WindowInsets.ime else insets.only(WindowInsetsSides.Bottom)),
            ),
        ) { content() }
        AnimatedVisibility(tabs && Device.menus == 0, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) {
            if (style == TabBar.PILL) PillTabs(nav!!, page, edge) else BottomTabs(nav!!, clear = style == TabBar.FINMAX)
        }
        // On a wide window the bar keeps to the corner: a title's buttons run along the bottom from the left.
        val corner = !Device.bottomTabs
        if (nav != null) AnimatedVisibility(
            remote && Device.menus == 0,
            Modifier.align(if (corner) Alignment.BottomEnd else Alignment.BottomCenter).padding(start = 8.dp, end = if (corner) Device.margin else 8.dp, bottom = 8.dp + if (tabs) bar else edge),
            enter = fadeIn(tween(220)), exit = fadeOut(tween(160)),
        ) { RemoteBar(nav, if (corner) Modifier.widthIn(max = 280.dp) else Modifier) }
    }
}

private val TabsHeight = 60.dp

/** The page runs on behind the tabs: under plain black, or fading away through a gradient when [clear]. */
@Composable
private fun BottomTabs(nav: Navigator, clear: Boolean) {
    Column(Modifier.fillMaxWidth().background(if (clear) ClearTabs else SolidColor(Fm.Bg))) {
        if (clear) Spacer(Modifier.height(36.dp)) else Hairline(alpha = 0.12f)
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).height(TabsHeight).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Over a picture the faint grey would get lost.
            tabs.forEach { (route, label) -> TabButton(nav, route, label, idle = if (clear) Fm.TextDim else Fm.TextFaint, Modifier.weight(1f), height = 52.dp) }
        }
    }
}

internal val Navigator.openTab get() = stack.getOrNull(1)?.route as? Route.Tab ?: Route.Home

@Composable
private fun TabButton(nav: Navigator, route: Route.Tab, label: String, idle: Color, modifier: Modifier, height: Dp) {
    val on = nav.openTab == route
    val hop = animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.38f, stiffness = 480f), label = "hop")
    Surface(
        // Tapping the open tab goes back to its first page.
        onClick = { if (on) while (nav.top.route !is Route.Tab) nav.pop() else nav.tab(route) },
        shape = ClickableSurfaceDefaults.shape(ButtonShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = if (on) Fm.Text else idle,
            focusedContainerColor = Fm.Focus, focusedContentColor = Fm.OnFocus,
            pressedContainerColor = Color.White.copy(alpha = 0.1f), pressedContentColor = Fm.Text,
        ),
        focusedScale = 1f,
        modifier = modifier.semantics { selected = on; role = Role.Tab },
    ) {
        Column(
            Modifier.fillMaxWidth().height(height), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Icon(route.icon(), null, Modifier.size(23.dp).graphicsLayer { val s = 1f + 0.12f * hop.value; scaleX = s; scaleY = s; translationY = -1.5.dp.toPx() * hop.value }, tint = if (on) Fm.Accent else idle)
            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 0.sp), maxLines = 1)
        }
    }
}

private val PillHeight = 64.dp
private val PillInset = 5.dp

/** The pill floats this far above the screen's edge, clear of the home gesture's line. */
private fun pillLift(edge: Dp) = if (edge > 0.dp) edge + 2.dp else 14.dp

/** Tabs on a floating glass pill, as on an iPhone; a lighter capsule glides to the open one. */
@Composable
private fun PillTabs(nav: Navigator, page: GraphicsLayer?, edge: Dp) {
    val glass = rememberGraphicsLayer()
    var frame by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var at by remember { mutableStateOf(Offset.Zero) }
    val open = tabs.indexOfFirst { it.first == nav.openTab }
    // Search and Settings aren't tabs: there the capsule fades where it was.
    var last by remember { mutableIntStateOf(open.coerceAtLeast(0)) }
    if (open >= 0) SideEffect { last = open }
    val slide by animateFloatAsState((if (open >= 0) open else last).toFloat(), spring(dampingRatio = 0.82f, stiffness = 420f), label = "tab")
    val lit by animateFloatAsState(if (open >= 0) 1f else 0f, tween(200), label = "lit")
    Box(
        // The page darkens a little toward the edge, so the pill stands off it.
        Modifier.fillMaxWidth().height(PillHeight + pillLift(edge) + 40.dp).onGloballyPositioned { frame = it.parentLayoutCoordinates?.parentLayoutCoordinates ?: it }
            .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Fm.Bg.copy(alpha = 0.75f))),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = pillLift(edge)).widthIn(max = 460.dp).fillMaxWidth().height(PillHeight)
                .onGloballyPositioned { c -> frame?.takeIf { it.isAttached }?.let { at = it.localPositionOf(c, Offset.Zero) } }
                .clip(ButtonShape)
                .drawBehind {
                    if (page != null) {
                        glass.renderEffect = BlurEffect(22.dp.toPx(), 22.dp.toPx(), TileMode.Clamp)
                        glass.record { translate(-at.x, -at.y) { drawLayer(page) } }
                        drawLayer(glass)
                    }
                    drawRect(if (page != null) Fm.Bg.copy(alpha = 0.5f) else Fm.Surface.copy(alpha = 0.96f))
                    if (page != null) drawRect(Color.White.copy(alpha = 0.07f))
                }
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))), ButtonShape)
                .padding(PillInset)
                .drawBehind {
                    val w = size.width / tabs.size
                    drawRoundRect(Color.White.copy(alpha = 0.13f * lit), Offset(slide * w, 0f), Size(w, size.height), CornerRadius(size.height / 2))
                },
        ) {
            tabs.forEach { (route, label) -> TabButton(nav, route, label, idle = Fm.TextDim, Modifier.weight(1f), height = PillHeight - PillInset * 2) }
        }
    }
}

private val ClearTabs = Brush.verticalGradient(0f to Color.Transparent, 0.2f to Fm.Bg.copy(alpha = 0.28f), 0.42f to Fm.Bg.copy(alpha = 0.7f), 0.7f to Fm.Bg.copy(alpha = 0.92f), 1f to Fm.Bg)

@Composable
private fun Route.Tab.icon() = when (this) {
    Route.Home -> Ic.Home
    Route.Movies -> Ic.Clapperboard
    Route.Shows -> Ic.Tv
    Route.MyList -> Ic.Playlist
    else -> Ic.Sparkles
}
