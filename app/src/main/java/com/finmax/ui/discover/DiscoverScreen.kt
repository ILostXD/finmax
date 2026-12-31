package com.finmax.ui.discover

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.finmax.FinmaxApp
import com.finmax.data.SeerrGenre
import com.finmax.data.SeerrItem
import com.finmax.data.SeerrPage
import com.finmax.data.seerrStatusLabel
import com.finmax.data.withDashes
import com.finmax.ui.LocalNav
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.components.texts
import com.finmax.ui.components.scores
import com.finmax.ui.components.FocusTile
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.GlassBackdrop
import com.finmax.ui.components.Ic
import com.finmax.ui.components.IconButton
import com.finmax.ui.components.MessagePanel
import com.finmax.ui.components.MetaLine
import com.finmax.ui.components.NoAutoScroll
import com.finmax.ui.components.Overline
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.arrive
import com.finmax.ui.components.SectionTitle
import com.finmax.ui.components.SkeletonRow
import com.finmax.ui.components.CardStyle
import com.finmax.ui.components.TopBar
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.friendlyError
import com.finmax.ui.entryState
import com.finmax.ui.home.BigTitle
import com.finmax.ui.home.GenreTile
import com.finmax.ui.home.HeroDots
import com.finmax.ui.home.horizontalSlide
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Requests made in this session, so cards show them before Seerr's lists catch up. */
object SeerrRequests {
    val status = mutableStateMapOf<String, Int>()
    fun of(item: SeerrItem) = status[item.key] ?: item.status
}

/** Opens a Discover title: one already in the library goes to its finmax page, the rest to the Seerr page. */
fun Navigator.openSeerr(item: SeerrItem, requestNow: Boolean = false) {
    val inLibrary = item.jellyfinId?.let { runCatching { java.util.UUID.fromString(it.withDashes()) }.getOrNull() }
    if (inLibrary != null && SeerrRequests.of(item) == 5 && !requestNow) push(Route.Detail(inLibrary)) else push(Route.SeerrTitle(item, requestNow))
}

/** One Discover row. Poster rows page in more titles as you near their end. */
internal class DiscoverRow(
    val key: String,
    val title: String,
    val order: Int,
    private val load: (suspend (Int) -> SeerrPage)? = null,
    val genres: List<SeerrGenre> = emptyList(),
) {
    val items = mutableStateListOf<SeerrItem>()
    val list = LazyListState()
    private var page = 0
    private var hasMore by mutableStateOf(true)
    private var loading = false

    /** The TV's row ends here with a "See all" card; by finger it goes on and its title opens the page. */
    val shown: List<SeerrItem> get() = if (com.finmax.ui.Device.touch) items else items.take(ROW_LENGTH)
    /** Everything in this row as a page, if there is more than the row shows. */
    val seeAll: Route? get() = when {
        genres.isNotEmpty() -> Route.SeerrGenres(title, genres).takeIf { com.finmax.ui.components.moreThanFits(genres.size, false) }
        // Your requests come without a next page: a full row means there may be more.
        key == "requests" && com.finmax.FinmaxApp.instance.run { settings.current.discoverHolyArrs && holyArrs.client.isSignedIn } -> Route.Requests
        key == "requests" -> Route.SeerrRow(title, key).takeIf { items.size >= ROW_LENGTH }
        else -> Route.SeerrRow(title, key).takeIf { hasMore || items.size > ROW_LENGTH }
    }

    suspend fun more() {
        val l = load ?: return
        if (loading || !hasMore) return
        loading = true
        runCatching { l(page + 1) }.onSuccess { p ->
            page++
            hasMore = p.hasMore
            val seen = items.map { it.key }.toHashSet()
            items += p.items.filter { seen.add(it.key) }
        }.onFailure { hasMore = false }
        loading = false
    }
}

private const val ROW_LENGTH = 20

/** What a row's key loads, a page at a time. */
internal fun rowLoader(seerr: com.finmax.data.DiscoverSource, key: String): suspend (Int) -> SeerrPage = when (key) {
    "trending" -> { p -> seerr.trending(p) }
    "pmovies" -> { p -> seerr.popularMovies(p) }
    "umovies" -> { p -> seerr.upcomingMovies(p) }
    "pshows" -> { p -> seerr.popularShows(p) }
    "ushows" -> { p -> seerr.upcomingShows(p) }
    else -> { _ -> SeerrPage(seerr.requests(100), false) }
}

private class DiscoverState : ScreenState() {
    val seerr = FinmaxApp.instance.discover
    val rows = mutableStateListOf<DiscoverRow>()
    var hero by mutableStateOf<List<SeerrItem>>(emptyList())
    var index by mutableIntStateOf(0)
    var direction by mutableIntStateOf(1)
    var inRows by mutableStateOf(false)
    var focusedRow by mutableIntStateOf(0)
    var focused by mutableStateOf<SeerrItem?>(null)
    /** A genre tile has focus: its art fills the background and its name heads the rows. */
    var focusedGenre by mutableStateOf<SeerrGenre?>(null)
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    val list = com.finmax.ui.components.rowsListState()

    val slide get() = hero.takeIf { it.isNotEmpty() }?.let { it[index.mod(it.size)] }

    /** Logos by title, empty for a title without one; missing while it isn't known yet. */
    val logos = mutableStateMapOf<String, String>()
    /** Ratings the lists leave out: HolyArrs names some only on the title itself. */
    val ratings = mutableStateMapOf<String, Double>()
    private val asked = HashSet<String>()

    /** Reads the logos around the focused card and at the start of the next rows, before they are needed. */
    fun readLogos(ready: (String) -> Unit) {
        if (!seerr.hasLogos) return
        val row = rows.getOrNull(focusedRow)?.items.orEmpty()
        val at = row.indexOfFirst { it.key == focused?.key }.coerceAtLeast(0)
        val near = (listOf(at) + (at + 1..at + 5) + (at - 1)).mapNotNull(row::getOrNull)
        val below = (1..2).flatMap { rows.getOrNull(focusedRow + it)?.items.orEmpty().take(3) }
        (near + below).filter { asked.add(it.key) }.forEach { item ->
            scope.launch {
                runCatching { seerr.details(item) }.onFailure { asked -= item.key }.onSuccess { d ->
                    d.rating?.let { ratings[item.key] = it }
                    launch { com.finmax.FinmaxApp.instance.critics.load(item.key) }
                    val url = d.logo.orEmpty()
                    if (url.isNotEmpty()) ready(url)
                    logos[item.key] = url
                }
            }
        }
    }

    init { if (seerr.isConfigured) refresh() }

    fun step(by: Int) {
        if (hero.size < 2) return
        direction = by
        index += by
    }

    private fun put(row: DiscoverRow) {
        if (row.items.isEmpty() && row.genres.isEmpty()) return
        rows.removeAll { it.key == row.key }
        val at = rows.indexOfFirst { it.order > row.order }.let { if (it < 0) rows.size else it }
        rows.add(at, row)
    }

    fun refresh(): kotlinx.coroutines.Job {
        error = null
        loading = true
        return scope.launch {
            // The carousel first: trending titles with artwork.
            val trending = DiscoverRow("trending", "Trending today", 1, rowLoader(seerr, "trending"))
            runCatching { seerr.version() }.onFailure { error = friendlyError(it) }
            trending.more()
            // With their genre and logo, so nothing changes while it is being read; what takes long is left out.
            val slides = trending.items.filter { it.backdropPath != null }.take(7)
            // Asked again without an answer, what is on the page stays.
            if (slides.isNotEmpty() || hero.isEmpty()) hero = slides.map { s ->
                async {
                    val critics = launch { withTimeoutOrNull(1_500) { com.finmax.FinmaxApp.instance.critics.load(s.key) } }
                    val d = withTimeoutOrNull(1_500) { runCatching { seerr.details(s) }.getOrNull() }
                    critics.join()
                    s.copy(logoPath = d?.logoPath, genre = d?.genres?.firstOrNull(), rating = s.rating ?: d?.rating)
                }
            }.awaitAll()
            put(trending)
            loading = false
            fun poster(key: String, title: String, order: Int) = launch {
                put(DiscoverRow(key, title, order, rowLoader(seerr, key)).apply { more() })
            }
            launch {
                val reqs = runCatching { seerr.requests() }.getOrDefault(emptyList())
                put(DiscoverRow("requests", "Your requests", 99).apply { items += reqs })
            }
            poster("pmovies", "Popular movies", 3)
            poster("umovies", "Coming soon to cinemas", 4)
            poster("pshows", "Popular shows", 5)
            poster("ushows", "Upcoming shows", 7)
            launch { runCatching { seerr.genres("movie") }.onSuccess { put(DiscoverRow("mgenres", "Movies by genre", 2, genres = it)) } }
            launch { runCatching { seerr.genres("tv") }.onSuccess { put(DiscoverRow("tgenres", "Shows by genre", 6, genres = it)) } }
        }
    }
}

private const val AUTO_ADVANCE_MS = 9_000
private val RowsTop = 232.dp

/**
 * Discover, through Seerr (Jellyseerr/Overseerr), built like Home: a carousel of what's trending,
 * then rows that rise in on Down (only the focused one lit), genre tiles that open a full grid,
 * and Search. Every title shows where it stands (requested, downloading, in your library).
 */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DiscoverScreen() {
    val state = entryState { DiscoverState() }
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val heroRight = FinmaxApp.instance.settings.current.heroRight

    if (!state.seerr.isConfigured) {
        Box(Modifier.fillMaxSize()) {
            if (!com.finmax.ui.Device.touch) com.finmax.ui.components.BrandBackdrop()
            Column {
                TopBar(Route.Discover)
                val holyArrs = FinmaxApp.instance.settings.current.discoverHolyArrs
                MessagePanel(
                    if (holyArrs) "Sign in to HolyArrs" else "Discover needs Seerr",
                    if (holyArrs) "Discover is set to use HolyArrs, and you aren't signed in."
                    else "Connect Jellyseerr or Overseerr to see what's trending and request titles that aren't in your library.",
                    Modifier.padding(top = 60.dp),
                    actionLabel = "Set up in Settings",
                    onAction = {
                        com.finmax.ui.settings.SettingsLink.section =
                            if (holyArrs) com.finmax.ui.settings.Section.HOLYARRS else com.finmax.ui.settings.Section.DISCOVER
                        nav.tab(Route.Settings)
                    },
                )
            }
        }
        return
    }

    if (com.finmax.ui.Device.touch) return TouchDiscover(state, nav)

    val primaryReq = remember { FocusRequester() }
    val rowsReq = remember { FocusRequester() }
    var topBarFocused by remember { mutableStateOf(false) }
    val glide = remember { com.finmax.ui.components.RowGlide(state.list) }
    val stepped = remember { longArrayOf(0L) }
    val slide = state.slide
    val browsing = state.inRows || (slide == null && !state.loading)

    val dwell = remember { Animatable(0f) }
    val paused = state.inRows || topBarFocused || state.hero.size < 2
    val art = com.finmax.ui.components.rememberHeroPicture(
        slide?.backdrop,
        remember(state.hero, state.index) { if (state.hero.size < 2) emptyList() else listOf(state.index + 1, state.index + 2, state.index - 1).mapNotNull { state.hero[it.mod(state.hero.size)].backdrop } },
    )
    LaunchedEffect(state.index, paused) {
        dwell.snapTo(0f)
        if (paused) return@LaunchedEffect
        dwell.animateTo(1f, tween(AUTO_ADVANCE_MS, easing = LinearEasing))
        dwell.snapTo(0f) // or the next dot would open full for a frame
        state.step(1)
    }
    val rowsHold = remember { booleanArrayOf(false) }
    val aiming = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    /** Only the last one counts, and not once the rows have the focus: a late one would pull it back from where quick presses went. */
    fun focusSoon(req: FocusRequester) {
        aiming[0]?.cancel()
        aiming[0] = scope.launch {
            repeat(15) {
                androidx.compose.runtime.withFrameNanos { }
                if (req === rowsReq && rowsHold[0] || runCatching { req.requestFocus() }.getOrDefault(false)) return@launch
                delay(20)
            }
        }
    }
    fun enterRows() {
        if (rowsHold[0]) return
        if (state.rows.isEmpty()) return
        state.inRows = true
        state.focusedRow = 0
        scope.launch { state.list.scrollToItem(0) }
        focusSoon(rowsReq)
    }
    fun backToHero() {
        if (slide == null) return
        state.inRows = false
        state.focusedRow = 0
        scope.launch { state.list.scrollToItem(0) }
        focusSoon(primaryReq)
    }
    BackHandler(enabled = state.inRows && slide != null) { backToHero() }

    val rowsIn by animateFloatAsState(if (browsing) 1f else 0f, androidx.compose.animation.core.spring(1f, 300f, 0.002f), label = "rows")

    Box(Modifier.fillMaxSize().background(Fm.Bg)) {
        // ---- Art: the carousel's slide, then the focused title once in the rows ----
        if (!browsing && slide != null) {
            com.finmax.ui.components.HeroArt(art, mirrored = heroRight, direction = state.direction)
        } else {
            RowsArt(state)
        }

        TopBar(Route.Discover, Modifier.onFocusChanged { topBarFocused = it.hasFocus })

        // ---- Hero ----
        if (slide == null && state.loading) com.finmax.ui.home.HeroPlaceholder(heroRight, Modifier.align(if (heroRight) Alignment.TopEnd else Alignment.TopStart))
        if (slide != null) Column(
            (if (heroRight) Modifier.align(Alignment.TopEnd).padding(end = Fm.SafeH, top = 68.dp) else Modifier.padding(start = Fm.SafeH, top = 68.dp))
                .width(580.dp)
                .graphicsLayer { alpha = 1f - rowsIn; translationY = -rowsIn * 60.dp.toPx() },
            horizontalAlignment = if (heroRight) Alignment.End else Alignment.Start,
        ) {
            AnimatedContent(
                slide, contentKey = { it.key }, transitionSpec = { horizontalSlide(state.direction, delayMs = 40) },
                label = "hero", modifier = Modifier.height(322.dp),
            ) { item -> HeroInfo(item, heroRight) }
            Spacer(Modifier.height(12.dp))
            HeroActions(slide, nav, primaryReq, onStep = { state.step(it) }, onDown = ::enterRows)
            Spacer(Modifier.height(10.dp))
            HeroDots(state.index, state.hero.size, { dwell.value }, Modifier.padding(start = 6.dp))
        } else if (state.error != null) {
            MessagePanel("${state.seerr.label} isn't answering", state.error!!, Modifier.align(Alignment.Center), actionLabel = "Try again", onAction = { state.refresh() })
        }

        // ---- What the focused card is, above the rows ----
        LaunchedEffect(state.focused?.key, state.focusedRow, state.rows.size) {
            state.readLogos { SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(it).build()) }
        }
        if (browsing) RowsHeader(state, Modifier.padding(start = Fm.SafeH, top = 70.dp).graphicsLayer { alpha = rowsIn })

        // ---- Rows ----
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
            LazyColumn(
                state = state.list,
                contentPadding = PaddingValues(bottom = 360.dp),
                modifier = Modifier.fillMaxSize().padding(top = RowsTop)
                    .graphicsLayer { alpha = rowsIn; translationY = (1f - rowsIn) * size.height }
                    .focusRequester(rowsReq)
                    .onFocusChanged { rowsHold[0] = it.hasFocus; if (it.hasFocus) state.inRows = true }
                    .onPreviewKeyEvent { e ->
                        val k = e.nativeKeyEvent
                        val vertical = k.keyCode == KeyEvent.KEYCODE_DPAD_UP || k.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                        val up = k.keyCode == KeyEvent.KEYCODE_DPAD_UP && k.action == KeyEvent.ACTION_DOWN
                        val down = k.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && k.action == KeyEvent.ACTION_DOWN
                        when {
                            vertical && k.action == KeyEvent.ACTION_DOWN && k.repeatCount > 0 &&
                                (k.eventTime - stepped[0] < com.finmax.ui.components.HeldRowMs || kotlin.math.abs(state.focusedRow - state.list.firstVisibleItemIndex) > 1) -> true
                            down && state.focusedRow == state.rows.lastIndex -> true
                            // Holding Up stops at the first row; a fresh press goes back to the carousel.
                            up && state.focusedRow == 0 && k.repeatCount > 0 -> true
                            up && state.focusedRow == 0 && slide != null -> { backToHero(); true }
                            else -> false
                        }
                    },
            ) {
                if (state.loading && state.rows.isEmpty()) item { SkeletonRow(CardStyle.POSTER, 7) }
                itemsIndexed(state.rows, key = { _, r -> r.key }) { i, row ->
                    val active by remember(i) { derivedStateOf { state.focusedRow == i } }
                    val lit by animateFloatAsState(if (active) 1f else 0.32f, tween(240), label = "lit")
                    Column(Modifier.graphicsLayer { alpha = lit }) {
                        SectionTitle(row.title)
                        DiscoverRowContent(row, nav) { item, genre ->
                            state.focusedGenre = genre
                            if (item != null) state.focused = item
                            if (state.focusedRow != i || state.list.firstVisibleItemIndex != i) {
                                state.focusedRow = i
                                stepped[0] = android.os.SystemClock.uptimeMillis()
                                scope.launch { glide.to(i) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Discover on a phone or tablet: the same carousel and rows, in one scrolling page. */
@Composable
private fun TouchDiscover(state: DiscoverState, nav: Navigator) {
    val slides = state.hero.map { item ->
        com.finmax.ui.components.HeroSlide(
            key = item.key, art = item.backdrop, overline = overline(item),
            title = item.title, logo = item.logo, facts = facts(item),
            badge = null, overview = item.overview,
        ) {
            val status = SeerrRequests.of(item)
            if (status >= 5 && item.jellyfinId != null) com.finmax.ui.components.PlayButton("Watch now", { nav.openSeerr(item) })
            // Opens the title's page, where Request is one more tap: a stray touch here must not send one.
            GhostButton("More info", { nav.push(Route.SeerrTitle(item)) })
        }
    }
    com.finmax.ui.components.TouchBrowse(Route.Discover, state.list, slides, state.loading, refresh = { state.refresh().join() }) {
        state.error?.takeIf { slides.isEmpty() }?.let { e ->
            item { MessagePanel("${state.seerr.label} isn't answering", e, actionLabel = "Try again", onAction = { state.refresh() }) }
        }
        if (state.loading && state.rows.isEmpty()) items(2) { SkeletonRow(CardStyle.POSTER, 7) }
        itemsIndexed(state.rows, key = { _, r -> r.key }) { _, row ->
            Column {
                SectionTitle(row.title, onOpen = row.seeAll?.let { { nav.push(it) } })
                DiscoverRowContent(row, nav) { _, _ -> }
                // By finger nothing takes focus: load more as the row's end comes into view.
                val nearEnd by remember(row) { derivedStateOf { (row.list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= row.items.size - 6 } }
                LaunchedEffect(nearEnd, row.items.size) { if (nearEnd && row.items.isNotEmpty()) row.more() }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DiscoverRowContent(row: DiscoverRow, nav: Navigator, onFocused: (SeerrItem?, SeerrGenre?) -> Unit) {
    // The list above turns automatic scrolling off; this row still has to follow focus sideways.
    CompositionLocalProvider(LocalBringIntoViewSpec provides com.finmax.ui.components.rememberEdgeScroll()) {
    LazyRow(
        state = row.list,
        contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(Fm.CardGap),
        modifier = Modifier.focusRestorer(),
    ) {
        if (row.genres.isNotEmpty()) {
            itemsIndexed(row.genres, key = { _, g -> g.id }) { i, g ->
                GenreTile(g.name, g.backdrop, i, onClick = { nav.push(Route.SeerrGenre(g)) }, onFocused = { onFocused(null, g) },
                    modifier = Modifier.focusMemory("${row.key}/${g.id}"))
            }
        } else {
            itemsIndexed(row.shown, key = { _, it -> it.key }) { i, item ->
                SeerrCard(
                    item,
                    Modifier.width(com.finmax.ui.components.posterWidth(128.dp)).aspectRatio(2f / 3f).focusMemory("${row.key}/${item.key}"),
                    onFocus = { onFocused(item, null) },
                    onHold = row.seeAll?.let { all -> { nav.menu = com.finmax.ui.components.CardMenu(seerr = item, seeAll = all) } },
                ) { nav.openSeerr(item) }
            }
        }
        if (!com.finmax.ui.Device.touch) row.seeAll?.let { all ->
            item(key = "all") {
                val size = if (row.genres.isNotEmpty()) Modifier.size(156.dp, 86.dp) else Modifier.width(128.dp).aspectRatio(2f / 3f)
                com.finmax.ui.components.SeeAllCard({ nav.push(all) }, Modifier.focusMemory("${row.key}/all").then(size).onFocusChanged {
                    if (it.isFocused) onFocused(row.shown.lastOrNull(), row.genres.lastOrNull())
                })
            }
        }
    }
    }
}

/** Request (or where it stands) / More info. Left on the first and Right on the last page the carousel. */
@Composable
private fun HeroActions(item: SeerrItem, nav: Navigator, primaryReq: FocusRequester, onStep: (Int) -> Unit, onDown: () -> Unit) {
    var firstFocused by remember { mutableStateOf(false) }
    var lastFocused by remember { mutableStateOf(false) }
    val status = SeerrRequests.of(item)
    val stepped = remember { longArrayOf(0L) }
    // A held key pages at a pace the slides can follow.
    fun step(by: Int, e: KeyEvent) {
        if (e.repeatCount > 0 && e.eventTime - stepped[0] < com.finmax.ui.components.HeldSlideMs) return
        stepped[0] = e.eventTime
        onStep(by)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(com.finmax.ui.components.PlayRowHeight).onPreviewKeyEvent { e ->
            if (e.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            when (e.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> if (firstFocused) { step(-1, e.nativeKeyEvent); true } else false
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (lastFocused) { step(1, e.nativeKeyEvent); true } else false
                KeyEvent.KEYCODE_DPAD_DOWN -> { onDown(); true }
                else -> false
            }
        },
    ) {
        val primary = Modifier.focusRequester(primaryReq).onFocusChanged { firstFocused = it.isFocused }.focusMemory("hero/primary", initial = true)
        // One button whose label changes with the slide: swapping buttons would drop the focus.
        val (label, icon) = when {
            status >= 5 && item.jellyfinId != null -> "Watch now" to Ic.Play
            status <= 1 -> "Request" to Ic.Add
            else -> (requestLabel(status) ?: "") to (if (status >= 4) Ic.CheckCircle else Ic.Clock)
        }
        PillButton(label, { nav.openSeerr(item, requestNow = status <= 1) }, icon = icon, primary = true, modifier = primary, round = icon == Ic.Play && com.finmax.ui.components.roundPlay())
        GhostButton("More info", { nav.push(Route.SeerrTitle(item)) }, modifier = Modifier.onFocusChanged { lastFocused = it.isFocused }.focusMemory("hero/info"))
    }
}

/** The words over and the facts under a slide's name: the same on every slide, and as on Home. */
private fun overline(item: SeerrItem) = "Trending  ·  " + if (item.isMovie) "Movie" else "Series"
@Composable
private fun facts(item: SeerrItem) = listOfNotNull(item.genre, item.year) + scores(item).texts()

@Composable
private fun HeroInfo(item: SeerrItem, right: Boolean) {
    Column(Modifier.height(322.dp), verticalArrangement = Arrangement.Bottom, horizontalAlignment = if (right) Alignment.End else Alignment.Start) {
        Overline(overline(item))
        Spacer(Modifier.height(10.dp))
        item.logo?.let { com.finmax.ui.components.TitleLogo(it, item.title, 600.dp, 130.dp) }
            ?: BigTitle(item.title, maxLines = 2, textAlign = if (right) androidx.compose.ui.text.style.TextAlign.End else null)
        Spacer(Modifier.height(12.dp))
        MetaLine(facts(item), color = Fm.Text)
        if (item.overview.isNotBlank()) Text(
            item.overview, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, maxLines = 3, overflow = TextOverflow.Ellipsis,
            textAlign = if (right) androidx.compose.ui.text.style.TextAlign.End else null, modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** The focused title's art behind the rows, or the genre's: glass under the info on the left and under the rows. */
@Composable
private fun RowsArt(state: DiscoverState) {
    val genre = state.focusedGenre
    val item = state.focused
    val beside = remember(genre, item, state.focusedRow) {
        val row = state.rows.getOrNull(state.focusedRow)
        if (genre != null) row?.genres.orEmpty().let { all -> all.indexOf(genre).let { i -> listOf(i + 1, i - 1).mapNotNull { all.getOrNull(it)?.backdrop } } }
        else row?.items.orEmpty().let { all -> all.indexOfFirst { it.key == item?.key }.let { i -> listOf(i + 1, i - 1).mapNotNull { all.getOrNull(it)?.backdropMedium } } }
    }
    val art = com.finmax.ui.components.rememberHeroPicture(
        if (genre != null) genre.backdrop else item?.backdropMedium, beside, com.finmax.ui.components.BakedGlass.Rows, restMs = 260,
    )
    com.finmax.ui.components.HeroArt(art, mirrored = false, direction = 0)
}

@Composable
private fun RowsHeader(state: DiscoverState, modifier: Modifier) =
    com.finmax.ui.components.FocusSwap(state.focusedGenre ?: state.focused, modifier, key = { (it as? SeerrGenre)?.let { g -> "genre/${g.mediaType}/${g.id}" } ?: (it as? SeerrItem)?.key }) { shown ->
    Column(Modifier.width(640.dp).height(150.dp), verticalArrangement = Arrangement.Bottom) {
        if (shown is SeerrGenre) {
            BigTitle(shown.name, maxLines = 1, caps = false)
            Text(if (shown.mediaType == "movie") "Movies" else "Shows", style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        val item = shown as? SeerrItem
        if (item == null) {
            BigTitle("Discover", maxLines = 1, caps = false)
            Text("Pick a genre, or anything that catches your eye.", style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim)
            return@Column
        }
        // The name only where there is no logo or it takes long; once there, it stays until the focus moves.
        var named by remember(item.key) { mutableStateOf(!state.seerr.hasLogos) }
        LaunchedEffect(item.key) { delay(400); if (state.logos[item.key] == null) named = true }
        val logo = state.logos[item.key]
        if (named || logo == "") BigTitle(item.title, maxLines = 1)
        else if (logo != null) com.finmax.ui.components.TitleLogo(logo, item.title, 380.dp, 60.dp, Modifier.padding(bottom = 6.dp))
        MetaLine(
            listOfNotNull(if (item.isMovie) "Movie" else "Series", item.year) + scores(item, item.rating ?: state.ratings[item.key]).texts(),
            Modifier.padding(top = 6.dp), color = Fm.Text, // no tag: the card itself carries the request's sign
        )
        if (item.overview.isNotBlank()) Text(item.overview, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    }
}

/**
 * Poster card from Seerr. A pill top left says Movie or Series (and marks the card as Seerr's, as
 * in Jellyseerr); a round badge top right says it's requested (clock) or in the library (check).
 */
@Composable
internal fun SeerrCard(item: SeerrItem, modifier: Modifier, onFocus: () -> Unit, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    FocusTile(onClick = onClick, onLongClick = onHold, onFocused = onFocus, modifier = if (com.finmax.ui.Device.touch) modifier.arrive(item.key) else modifier) {
        item.poster?.let { AsyncImage(it, item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            ?: Text(item.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.align(Alignment.Center).padding(8.dp))
        TypePill(item.isMovie, Modifier.align(Alignment.TopStart).padding(7.dp))
        StatusBadge(SeerrRequests.of(item), Modifier.align(Alignment.TopEnd).padding(6.dp))
        com.finmax.FinmaxApp.instance.arrivals.of(item.key).firstNotNullOfOrNull { it.progress }?.let {
            com.finmax.ui.components.ProgressStripe(it.toFloat(), Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun TypePill(movie: Boolean, modifier: Modifier) {
    Box(modifier.background((if (movie) Fm.Amethyst else Fm.AmethystDeep).copy(alpha = 0.9f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp)) {
        Text(
            if (movie) "MOVIE" else "SERIES", color = androidx.compose.ui.graphics.Color.White,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp), letterSpacing = androidx.compose.ui.unit.TextUnit(0.6f, androidx.compose.ui.unit.TextUnitType.Sp)),
        )
    }
}

/**
 * Where a title stands, in words. HolyArrs says how far a request of one's own is ([key]); of any other it only
 * says that it is wanted, which is not yet a download as with Seerr's "Processing".
 */
internal fun requestLabel(status: Int, key: String? = null): String? {
    val app = com.finmax.FinmaxApp.instance
    return key?.let { k -> app.arrivals.of(k).firstOrNull { !it.copy }?.words }
        ?: seerrStatusLabel(if (status == 3 && app.settings.current.discoverHolyArrs) 2 else status)
}

@Composable
internal fun StatusBadge(status: Int, modifier: Modifier = Modifier) {
    val icon = when (status) {
        5, 4 -> Ic.CheckCircle
        3, 2 -> Ic.Clock
        else -> return
    }
    Box(modifier.size(22.dp).background(Fm.Noir.copy(alpha = 0.78f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, requestLabel(status), Modifier.size(15.dp), tint = Fm.Accent)
    }
}
