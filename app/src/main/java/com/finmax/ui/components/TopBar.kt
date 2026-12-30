package com.finmax.ui.components

import com.finmax.data.TabBar
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.finmax.FinmaxApp
import com.finmax.R
import com.finmax.ui.Device
import com.finmax.ui.LocalNav
import com.finmax.ui.Route
import com.finmax.ui.theme.Fm

/** The finmax wordmark: soft grey-to-amethyst lettering (brand art in res/drawable-nodpi, trimmed tight). */
@Composable
fun Wordmark(height: Dp = 22.dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.finmax_wordmark_frost), contentDescription = "finmax", modifier = modifier.height(height))
}

internal val tabs = listOf(
    Route.Home to "Home",
    Route.Movies to "Movies",
    Route.Shows to "Shows",
    Route.MyList to "My List",
    Route.Discover to "Discover",
)

/** Wordmark on the left, page tabs centred on screen, search/settings/profile on the right. */
@Composable
fun TopBar(current: Route.Tab, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    // Tabs glide sideways; the bar they share stays where it is.
    val shift = LocalPageShift.current
    @Suppress("NAME_SHADOWING") val modifier = modifier.graphicsLayer { translationX = -shift() }
    if (Device.bottomTabs) {
        // The tabs are at the bottom edge (TouchFrame): only the wordmark and the round actions stay up here.
        Row(
            modifier.fillMaxWidth().padding(start = Fm.SafeH, end = Fm.SafeH, top = Device.top + 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Wordmark(20.dp)
            Spacer(Modifier.weight(1f))
            BarActions(current, nav)
        }
        return
    }
    val style = com.finmax.data.tabBarHere(FinmaxApp.instance.settings.state.collectAsState().value)
    if (Device.touch) {
        // A phone held sideways has no room to centre the tabs on the screen: they sit in the middle of what is left.
        Row(modifier.fillMaxWidth().solidBar(style).padding(start = Fm.SafeH, end = Fm.SafeH, top = Device.top + 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Wordmark(20.dp)
            Row(Modifier.weight(1f), Arrangement.Center, Alignment.CenterVertically) {
                Tabs(current, nav, style == TabBar.PILL)
            }
            BarActions(current, nav)
        }
        return
    }
    // Top padding puts the wordmark's centre where the details page has it.
    Box(modifier.fillMaxWidth().padding(start = Fm.SafeH, end = Fm.SafeH, top = TopBarTop, bottom = 6.dp)) {
        Wordmark(20.dp, Modifier.align(Alignment.CenterStart).offset(y = -LogoLift))
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            Tabs(current, nav, style == TabBar.PILL)
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            BarActions(current, nav)
        }
    }
}

private fun Modifier.solidBar(style: TabBar) = if (style != TabBar.SOLID) this else drawBehind {
    drawRect(Fm.Bg)
    drawRect(Fm.Mist.copy(alpha = 0.12f), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
}

/** Which tab the pill's capsule lies on, between two while it glides. Shared: every page draws its own bar, in the same place. */
private val capsule = Animatable(0f)

/** The page tabs; as a [pill] on a glass capsule of their own, with a lighter one gliding to the open tab. */
@Composable
private fun Tabs(current: Route.Tab, nav: com.finmax.ui.Navigator, pill: Boolean) {
    val spots = remember { mutableStateMapOf<Int, Rect>() }
    val open = tabs.indexOfFirst { it.first == nav.openTab }
    if (pill) LaunchedEffect(open) { if (open >= 0) capsule.animateTo(open.toFloat(), spring(dampingRatio = 0.86f, stiffness = 420f)) }
    Row(
        if (!pill) Modifier else Modifier.drawBehind {
            // Drawn around the tabs, so it takes no room of its own.
            val edge = (if (Device.touch) 5.dp else 3.dp).toPx()
            val at = Offset(-edge, -edge)
            val all = Size(size.width + 2 * edge, size.height + 2 * edge)
            val round = CornerRadius(all.height / 2)
            drawRoundRect(Fm.Surface.copy(alpha = 0.82f), at, all, round)
            drawRoundRect(Color.White.copy(alpha = 0.07f), at, all, round)
            drawRoundRect(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f)), at.y, at.y + all.height),
                at, all, round, style = Stroke(1.dp.toPx()),
            )
            val from = spots[capsule.value.toInt().coerceIn(0, tabs.lastIndex)]
            val to = spots[(capsule.value.toInt() + 1).coerceIn(0, tabs.lastIndex)]
            // Search and Settings aren't tabs: no capsule there.
            if (from != null && to != null && tabs.any { it.first == current }) {
                val spot = lerp(from, to, capsule.value - capsule.value.toInt())
                drawRoundRect(Color.White.copy(alpha = 0.15f), spot.topLeft, spot.size, CornerRadius(spot.height / 2))
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, (route, label) ->
            TabItem(label, selected = current == route, if (pill) Modifier.onGloballyPositioned { spots[i] = it.boundsInParent() } else Modifier, marker = !pill) { nav.tab(route) }
        }
    }
}

@Composable
private fun BarActions(current: Route.Tab, nav: com.finmax.ui.Navigator) {
    val gap = if (!Device.touch) 10.dp else if (Device.width < 390.dp) 4.dp else 8.dp
    if (Device.touch && com.finmax.FinmaxApp.instance.settings.current.together) {
        IconButton(Ic.Remote, "TV remote", { nav.push(Route.Remote) }, size = TabHeight)
        Spacer(Modifier.width(gap))
    }
    val arrivals = com.finmax.FinmaxApp.instance.arrivals
    // Always there for whoever is signed in to HolyArrs: a button that comes and goes gets looked for in vain.
    val asks = remember(current, arrivals.looked) { com.finmax.FinmaxApp.instance.holyArrs.client.isSignedIn }
    if (asks) {
        Box {
            IconButton(Ic.Download, "Requests", { nav.push(Route.Requests) }, size = TabHeight)
            if (arrivals.onTheWay.any { it.moving }) Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(Fm.Accent, CircleShape))
        }
        Spacer(Modifier.width(gap))
    }
    IconButton(Ic.Search, "Search", { nav.tab(Route.Search) }, active = current == Route.Search, size = TabHeight)
    Spacer(Modifier.width(gap))
    Box {
        IconButton(Ic.Settings, "Settings", { nav.tab(Route.Settings) }, active = current == Route.Settings, size = TabHeight)
        // An app update is waiting (Settings → About & updates).
        if (com.finmax.update.Updater.available != null) {
            Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(Fm.Accent, CircleShape))
        }
    }
    Spacer(Modifier.width(gap))
    Avatar { nav.push(Route.Profiles) }
}

@Composable
internal fun TabItem(label: String, selected: Boolean, modifier: Modifier = Modifier, /** The line under the open tab. */ marker: Boolean = true, onClick: () -> Unit) {
    // In the TV's pill the tabs are smaller: across the room the capsule around them looks bigger than it is.
    val small = !marker && !Device.touch
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(ButtonShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = if (selected) Fm.Text else Fm.TextDim,
            focusedContainerColor = Fm.Focus,
            focusedContentColor = Fm.OnFocus,
            pressedContainerColor = Fm.Focus,
            pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.05f,
        modifier = modifier.padding(horizontal = 2.dp),
    ) {
        // The selected marker is drawn over the bottom padding, so it never shifts the label off centre.
        Box(contentAlignment = Alignment.Center) {
            Text(
                label, style = if (small) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.height(if (small) 28.dp else TabHeight).wrapContentHeight().padding(horizontal = if (small) 13.dp else 16.dp),
            )
            if (selected && marker) {
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(width = 14.dp, height = 2.dp).background(Fm.Accent, CircleShape))
            }
        }
    }
}

/** Top padding of the bar, shared with pages that place content under it. */
val TopBarTop = 20.dp

/** How far the wordmark sits above the line the rest of a top bar centres on (same on every page). */
val LogoLift = 2.dp

/** A tab pill's height (label plus its padding); the bar's round actions match it. */
internal val TabHeight get() = if (Device.touch) 44.dp else 38.dp

/** The picture fills the circle (no grey ring); focus draws a white ring inside it, so it never grows. */
@Composable
private fun Avatar(onClick: () -> Unit) {
    val url = runCatching { FinmaxApp.instance.repo.userImage() }.getOrNull()
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Fm.SurfaceHigh, focusedContainerColor = Fm.SurfaceHigh, pressedContainerColor = Fm.SurfaceHigh),
        focusedScale = 1f,
        modifier = Modifier.onFocusChanged { focused = it.isFocused },
    ) {
        Box(Modifier.size(TabHeight).clip(CircleShape), contentAlignment = Alignment.Center) {
            if (url != null) {
                AsyncImage(url, "Profile", contentScale = ContentScale.Crop, modifier = Modifier.size(TabHeight))
            } else {
                Icon(Ic.Person, "Profile", Modifier.size(20.dp))
            }
            if (focused) Box(Modifier.size(TabHeight).border(2.5.dp, Fm.Focus, CircleShape))
        }
    }
}

/** Small "Movie · 2003 · 3h 20m · PG-13" style line used across hero, details and info strips. */
@Composable
fun MetaLine(parts: List<String>, modifier: Modifier = Modifier, color: Color = Fm.TextDim, badge: String? = null) = FactLine(
    parts.filter { it.isNotBlank() }.map { p -> { Text(p, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    modifier, tag = badge?.let { { Badge(it) } }, // the age rating, outlined like everywhere else
)

/**
 * Facts with dots between and an outlined [tag] at the end, always on one line: where they don't all fit,
 * the last facts are left out, so that nothing ends up alone on a line below.
 */
@Composable
fun FactLine(facts: List<@Composable () -> Unit>, modifier: Modifier = Modifier, gap: Dp = 8.dp, tag: (@Composable () -> Unit)? = null) {
    val all = facts + listOfNotNull(tag)
    androidx.compose.ui.layout.Layout({
        all.forEachIndexed { i, part ->
            if (i > 0) Box(Modifier.size(3.dp).background(Fm.TextFaint, CircleShape))
            Box { part() }
        }
    }, modifier) { parts, limits ->
        // Every part but the first comes with the dot before it.
        val space = gap.roundToPx()
        fun width(i: Int) = parts[2 * i].maxIntrinsicWidth(androidx.compose.ui.unit.Constraints.Infinity) + if (i == 0) 0 else 2 * space + parts[2 * i - 1].maxIntrinsicWidth(androidx.compose.ui.unit.Constraints.Infinity)
        val shown = all.indices.toMutableList()
        while (shown.size > (if (tag != null) 2 else 1) && shown.sumOf { width(it) } > limits.maxWidth) shown.removeAt(shown.lastIndex - if (tag != null) 1 else 0)
        var room = limits.maxWidth
        val placed = shown.flatMapIndexed { n, i ->
            val after = if (limits.hasBoundedWidth) shown.drop(n + 1).sumOf { width(it) } else 0
            val dot = if (n == 0) null else parts[2 * i - 1].measure(androidx.compose.ui.unit.Constraints())
            val lead = if (dot == null) 0 else dot.width + 2 * space
            val part = parts[2 * i].measure(androidx.compose.ui.unit.Constraints(maxWidth = if (limits.hasBoundedWidth) (room - after - lead).coerceAtLeast(0) else limits.maxWidth))
            if (limits.hasBoundedWidth) room -= lead + part.width
            listOfNotNull(dot, part)
        }
        val h = placed.maxOfOrNull { it.height } ?: 0
        layout((placed.sumOf { it.width } + (placed.size - 1).coerceAtLeast(0) * space).coerceIn(limits.minWidth, limits.maxWidth), h.coerceAtLeast(limits.minHeight)) {
            var x = 0
            placed.forEach { it.place(x, (h - it.height) / 2); x += it.width + space }
        }
    }
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        letterSpacing = 0.8.sp,
        color = Fm.TextDim,
        modifier = modifier.clip(CircleShape).border(1.dp, Fm.Mist.copy(alpha = 0.3f), CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
fun VSpace(h: Int) = Spacer(Modifier.height(h.dp))
