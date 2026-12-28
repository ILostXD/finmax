package com.finmax.ui.components

import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.finmax.ui.Device
import com.finmax.ui.LocalNav
import com.finmax.ui.Route
import com.finmax.ui.home.BigTitle
import com.finmax.ui.home.HeroDots
import com.finmax.ui.theme.Fm

/** Narrowest poster in a grid: two across on a phone, a little over the TV's size on tablets. */
fun posterMin(tv: Dp): Dp = if (Device.narrow) 150.dp else if (Device.touch) 156.dp else tv

/** A poster's width in a row: [tv] on the TV, bigger where the screen is held in the hand. */
fun posterWidth(tv: Dp): Dp = if (Device.touch) 148.dp else tv

/**
 * Black over the top of a page that scrolls under its bar. It grows with [scrolled] (pixels) instead
 * of switching on, and eases out well below the bar, so no edge shows.
 */
@Composable
fun TopScrim(below: Dp = 124.dp, scrolled: () -> Int) {
    Box(
        Modifier.fillMaxWidth().height(Device.top + below).graphicsLayer {
            val t = (scrolled() / 260.dp.toPx()).coerceIn(0f, 1f)
            alpha = t * t * (3f - 2f * t)
        }.background(
            Brush.verticalGradient(
                0f to Fm.Bg.copy(alpha = 0.92f), 0.3f to Fm.Bg.copy(alpha = 0.84f), 0.5f to Fm.Bg.copy(alpha = 0.64f),
                0.68f to Fm.Bg.copy(alpha = 0.36f), 0.84f to Fm.Bg.copy(alpha = 0.12f), 1f to Color.Transparent,
            ),
        ),
    )
}

private const val Far = 10_000

/** Pixels scrolled, for [TopScrim]; past the first item only "far" matters. */
fun LazyListState.scrolled() = if (firstVisibleItemIndex > 0) Far else firstVisibleItemScrollOffset
fun LazyGridState.scrolled() = if (firstVisibleItemIndex > 0) Far else firstVisibleItemScrollOffset

/** Where a page's content starts on touch, under the bar it scrolls behind. */
val TouchBarHeight: Dp get() = Device.top + 60.dp

/**
 * A page under the top bar. On the TV the bar sits above the content. On touch every such page works
 * like Home: the content runs up behind the bar, black growing over it with [scrolled], and gets the
 * space to keep free at its top. [bar] replaces the usual bar (Search puts its field there).
 */
@Composable
fun BarPage(tab: Route.Tab, scrolled: () -> Int, modifier: Modifier = Modifier, bar: (@Composable () -> Unit)? = null, content: @Composable (top: Dp) -> Unit) {
    if (!Device.touch) Column(modifier.fillMaxSize()) { TopBar(tab); content(0.dp) }
    else Box(modifier.fillMaxSize()) {
        content(TouchBarHeight)
        TopScrim(scrolled = scrolled)
        if (bar != null) bar() else TopBar(tab)
    }
}

/** The same for touch pages without a bar: just the Back button, always in reach. */
@Composable
fun BackBar(scrolled: () -> Int) {
    TopScrim(scrolled = scrolled)
    BackButton(Modifier.padding(start = Fm.SafeH, top = Device.top + 8.dp))
}

/** A row on the TV; on touch devices it wraps onto more lines when the window is too narrow. */
@Composable
fun WrapRow(modifier: Modifier = Modifier, gap: Dp = 10.dp, lineGap: Dp = 10.dp, align: Alignment.Vertical = Alignment.CenterVertically, center: Boolean = false, content: @Composable () -> Unit) {
    if (Device.touch) FlowRow(modifier, if (center) Arrangement.spacedBy(gap, Alignment.CenterHorizontally) else Arrangement.spacedBy(gap), Arrangement.spacedBy(lineGap), itemVerticalAlignment = align) { content() }
    else Row(modifier, Arrangement.spacedBy(gap), align) { content() }
}

/** One outlined [tag] after the facts, with a line between; where it doesn't fit beside them it goes below, without the line. */
@Composable
fun WithTag(tag: String, modifier: Modifier = Modifier, facts: @Composable () -> Unit) = androidx.compose.ui.layout.Layout(
    { Box { facts() }; Hairline(Modifier.height(12.dp), vertical = true, alpha = 0.4f); Badge(tag) }, modifier,
) { parts, limits ->
    val (words, line, badge) = parts.map { it.measure(limits.copy(minWidth = 0, minHeight = 0)) }
    val gap = 10.dp.roundToPx()
    val start = if (words.width == 0) 0 else words.width + 2 * gap + line.width
    if (start + badge.width <= limits.maxWidth) {
        val h = maxOf(words.height, badge.height)
        layout(start + badge.width, h) {
            words.place(0, (h - words.height) / 2)
            if (start > 0) line.place(words.width + gap, (h - line.height) / 2)
            badge.place(start, (h - badge.height) / 2)
        }
    } else {
        val down = words.height + 8.dp.roundToPx()
        layout(maxOf(words.width, badge.width), down + badge.height) { words.place(0, 0); badge.place(0, down) }
    }
}

/** One title in a [TouchHero]. */
class HeroSlide(
    val key: String,
    val art: String?,
    val overline: String,
    val title: String,
    val logo: String?,
    val facts: List<String>,
    val badge: String?,
    val overview: String,
    /** Drawn instead of [art]. */
    val picture: (@Composable (Modifier) -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
    val actions: @Composable () -> Unit,
)

private fun heroHeight() = if (Device.narrow) min(Device.height * 0.69f, Device.width * 1.5f) else min(Device.height * 0.86f, 520.dp)

/** The TV's carousel for fingers: swipe between titles, or let the dot run out. Scrolls away with the page. */
@Composable
private fun TouchHero(slides: List<HeroSlide>, stretch: Stretch) {
    val pager = rememberPagerState { slides.size }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val dwell = remember { Animatable(0f) }
    LaunchedEffect(pager.settledPage, dragged, slides.size) {
        dwell.snapTo(0f)
        if (dragged || slides.size < 2) return@LaunchedEffect
        dwell.animateTo(1f, tween(9_000, easing = LinearEasing))
        pager.animateScrollToPage((pager.settledPage + 1) % slides.size, animationSpec = spring(dampingRatio = 0.9f, stiffness = 170f))
    }
    val narrow = Device.narrow
    val height = heroHeight()
    Column {
        HorizontalPager(pager, key = { slides[it].key }, modifier = Modifier.fillMaxWidth().stretched(height, stretch)) { page ->
            val s = slides[page]
            // How far this page is from the middle, in pages; read only while drawing.
            val away = { (pager.currentPage - page) + pager.currentPageOffsetFraction }
            Box(Modifier.fillMaxSize().clipToBounds().then(s.onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier)) {
                // The picture moves slower than the page, as if it stood further back.
                val behind = Modifier.fillMaxSize().graphicsLayer { translationX = away() * size.width * 0.4f }
                if (s.picture != null) s.picture.invoke(behind) else AsyncImage(s.art, null, contentScale = ContentScale.Crop, modifier = behind)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Fm.Bg.copy(alpha = 0.45f), 0.22f to Color.Transparent, 0.42f to Color.Transparent, 0.8f to Fm.Bg.copy(alpha = 0.85f), 1f to Fm.Bg)))
                if (!narrow) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Fm.Bg.copy(alpha = 0.7f), 0.65f to Color.Transparent)))
                Column(
                    Modifier.align(if (narrow) Alignment.BottomCenter else Alignment.BottomStart).graphicsLayer { alpha = (1f - kotlin.math.abs(away()) * 1.7f).coerceIn(0f, 1f) }.padding(horizontal = Fm.SafeH).padding(bottom = 14.dp).widthIn(max = 560.dp),
                    horizontalAlignment = if (narrow) Alignment.CenterHorizontally else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Overline(s.overline)
                    TouchTitle(s.title, s.logo, center = narrow, max = if (Device.height < 480.dp) 64.dp else 96.dp)
                    MetaLine(s.facts, color = Fm.Text, badge = s.badge)
                    if (!narrow && Device.height >= 480.dp) Text(s.overview, style = MaterialTheme.typography.bodyLarge, color = Fm.TextDim, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { s.actions() }
                }
            }
        }
        HeroDots(pager.currentPage, slides.size, { dwell.value }, Modifier.align(if (narrow) Alignment.CenterHorizontally else Alignment.Start).padding(start = if (narrow) 0.dp else Fm.SafeH, top = 6.dp, bottom = 6.dp))
    }
}

/** [height] tall, plus however far the page is pulled down, so a picture filling it grows. */
private fun Modifier.stretched(height: Dp, stretch: Stretch) = layout { m, c ->
    val h = height.roundToPx() + stretch.pull.coerceAtLeast(0f).toInt()
    val p = m.measure(c.copy(minHeight = h, maxHeight = h))
    layout(p.width, h) { p.place(0, 0) }
}

/** The title's logo, or its name in the display face. */
@Composable
private fun TouchTitle(title: String, logo: String?, center: Boolean, max: Dp) {
    if (logo != null) {
        TitleLogo(logo, title, 300.dp, max)
    } else BigTitle(title, textAlign = if (center) TextAlign.Center else null, scale = if (Device.narrow) 0.8f else 1f)
}

/** Home and Discover on a phone or tablet: the hero, then rows, scrolling as one page under the bar. */
@Composable
fun TouchBrowse(tab: Route.Tab, list: LazyListState, slides: List<HeroSlide>, loading: Boolean, /** Instead of the usual top bar. */ bar: (@Composable () -> Unit)? = null, rows: LazyListScope.() -> Unit) {
    val stretch = rememberStretch()
    val hero = slides.isNotEmpty() || loading
    Box(Modifier.fillMaxSize().background(Fm.Bg).nestedScroll(stretch)) {
        LazyColumn(state = list, overscrollEffect = null, contentPadding = PaddingValues(top = if (hero) 0.dp else TouchBarHeight, bottom = 28.dp + Device.bottom), modifier = Modifier.fillMaxSize().graphicsLayer { translationY = stretch.pull.coerceAtMost(0f) }) {
            // Always there, even while empty: rows that load first would otherwise keep their place and push the hero off the top.
            item(key = "hero") { if (slides.isNotEmpty()) TouchHero(slides, stretch) else if (loading) HeroBones(heroHeight()) else Spacer(Modifier.height(1.dp)) }
            rows()
        }
        TopScrim { if (!hero) Far else list.scrolled() }
        if (bar != null) bar() else TopBar(tab)
    }
}

/** Round Back button for pages without a tab bar; a phone's own back gesture does the same. */
@Composable
fun BackButton(modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    Box(modifier.background(Fm.Bg.copy(alpha = 0.45f), ButtonShape)) { IconButton(Ic.Back, "Back", { nav.pop() }) }
}

/**
 * A title's page on a phone or tablet: the picture on top fading into the page, the title and
 * actions over its lower edge, then everything else as one scroll.
 */
@Composable
fun TouchTitlePage(
    art: String?, list: LazyListState,
    /** Over the picture and under its shade: the playing film. */
    film: @Composable () -> Unit = {},
    /** Top right, across from Back. */
    corner: @Composable () -> Unit = {},
    /** The page's buttons, for a [head] that calls [Dock.Gap] where they belong: they move into the bar in time. */
    buttons: (@Composable () -> Unit)? = null,
    head: @Composable ColumnScope.(Dock) -> Unit, sections: LazyListScope.() -> Unit,
) {
    val stretch = rememberStretch()
    val dock = rememberDock(list, stretch)
    val picture = if (Device.narrow) min(Device.height * 0.6f, Device.width * 1.25f) else min(Device.height * 0.78f, Device.width * 0.56f)
    Box(Modifier.fillMaxSize().background(Fm.Bg).nestedScroll(stretch)) {
        val shift by remember(list) { derivedStateOf { if (list.firstVisibleItemIndex > 0) 4000 else list.firstVisibleItemScrollOffset } }
        // The picture stays behind and moves at half speed, dimming as the text comes over it.
        Box(Modifier.fillMaxWidth().stretched(picture, stretch).graphicsLayer { translationY = -shift * 0.5f; alpha = (1f - shift / size.height).coerceIn(0f, 1f) }) {
            if (art != null) AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            film()
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Fm.Bg.copy(alpha = 0.35f), 0.25f to Color.Transparent, 0.45f to Color.Transparent, 1f to Fm.Bg)))
            if (!Device.narrow) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Fm.Bg.copy(alpha = 0.75f), 0.7f to Color.Transparent)))
        }
        LazyColumn(state = list, overscrollEffect = null, contentPadding = PaddingValues(bottom = 32.dp + Device.bottom), modifier = Modifier.fillMaxSize().graphicsLayer { translationY = stretch.pull.coerceAtMost(0f) }) {
            item(key = "head") {
                Column(Modifier.fillMaxWidth().onGloballyPositioned { dock.head = it }) {
                    Spacer(Modifier.stretched(picture * (if (Device.narrow) 0.66f else 0.4f), stretch))
                    Column(Modifier.fillMaxWidth().padding(horizontal = Fm.SafeH)) { head(dock) }
                }
            }
            sections()
        }
        // Text scrolling up fades out before it reaches the Back button.
        // Behind buttons in the bar the page is hidden completely, or its text shows through them.
        val solid by androidx.compose.animation.core.animateFloatAsState(if (buttons != null && dock.docked) 1f else 0f, tween(260), label = "solid")
        Box(Modifier.fillMaxWidth().height(Device.top + 92.dp).graphicsLayer { alpha = solid }.background(Brush.verticalGradient(0f to Fm.Bg, 0.62f to Fm.Bg, 1f to Color.Transparent)))
        BackBar { shift }
        Box(Modifier.align(Alignment.TopEnd).padding(end = Fm.SafeH, top = Device.top + 8.dp)) {
            androidx.compose.animation.AnimatedVisibility(!dock.docked, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(tween(120))) { corner() }
        }
        if (buttons != null) dock.Buttons(content = buttons)
    }
}

/** Search by touch: a field that opens the device's own keyboard. */
@Composable
fun SearchField(query: String, onQuery: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().height(48.dp).background(Fm.Surface, ButtonShape).padding(start = 18.dp, end = 4.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Icon(Ic.Search, null, Modifier.size(20.dp), tint = Fm.TextFaint)
        BasicTextField(
            query, onQuery, Modifier.weight(1f), singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(color = Fm.Text), cursorBrush = SolidColor(Fm.Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.titleMedium, color = Fm.TextFaint, maxLines = 1)
                    field()
                }
            },
        )
        if (query.isNotEmpty()) IconButton(androidx.compose.material.icons.Icons.Rounded.Close, "Clear", { onQuery("") }, size = 40.dp)
    }
}
