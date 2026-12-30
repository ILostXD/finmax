package com.finmax.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.data.DiscoverSource
import com.finmax.data.FilterChoice
import com.finmax.data.keeps
import com.finmax.data.MediaRepository
import com.finmax.data.SeerrItem
import com.finmax.data.SeerrPage
import com.finmax.data.SortChoice
import com.finmax.ui.Device
import com.finmax.ui.LocalNav
import com.finmax.ui.Route
import com.finmax.ui.components.BarPage
import com.finmax.ui.components.Bone
import com.finmax.ui.components.ButtonShape
import com.finmax.ui.components.boneCards
import com.finmax.ui.components.CardStyle
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.Ic
import com.finmax.ui.components.IconButton
import com.finmax.ui.components.MediaCard
import com.finmax.ui.components.Overline
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.PopoverItem
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.SearchField
import com.finmax.ui.components.Segments
import com.finmax.ui.components.SegmentsHeight
import com.finmax.ui.components.Surface
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.friendlyError
import com.finmax.ui.components.holdUpStaysInside
import com.finmax.ui.components.playKey
import com.finmax.ui.components.popoverBlur
import com.finmax.ui.components.posterMin
import com.finmax.ui.components.scrolled
import com.finmax.ui.discover.PagedGrid
import com.finmax.ui.discover.SeerrCard
import com.finmax.ui.discover.openSeerr
import com.finmax.ui.entryState
import com.finmax.ui.home.open
import com.finmax.ui.library.SidePanel
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

private enum class Where(val label: String) { ALL("All"), LIBRARY("Library"), DISCOVER("Discover") }

private enum class Kind(val label: String, val types: List<BaseItemKind>) {
    ALL("All", listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.EPISODE, BaseItemKind.BOX_SET)),
    MOVIES("Movies", listOf(BaseItemKind.MOVIE)),
    SHOWS("Shows", listOf(BaseItemKind.SERIES, BaseItemKind.EPISODE)),
}

private enum class Order(val label: String, val library: SortChoice) {
    BEST("Best match", SortChoice.NAME), NAME("A–Z", SortChoice.NAME), NEWEST("Newest", SortChoice.RELEASED), RATING("Rating", SortChoice.RATING),
}

/** One search over the library and, when it's set up, Discover. Without a query: something to pick from. */
private class SearchState(private val repo: MediaRepository, private val source: DiscoverSource?) : ScreenState() {
    var query by mutableStateOf("")
    var where by mutableStateOf(if (source == null) Where.LIBRARY else Where.ALL)
    var kind by mutableStateOf(Kind.ALL)
    var order by mutableStateOf(Order.BEST)
    var watched by mutableStateOf(FilterChoice.ALL)
    var genre by mutableStateOf<String?>(null)
    var genres by mutableStateOf<List<String>>(emptyList())
    var library by mutableStateOf<List<BaseItemDto>>(emptyList())
    var error by mutableStateOf<String?>(null)
    var searching by mutableStateOf(true)
    /** What the results on screen answer; it trails [query] while you type. */
    var answered by mutableStateOf("")
    val found = PagedGrid()
    private var job: Job? = null

    /** The filters in use, in words; watched and genre only count for the library alone. */
    val filters get() = listOfNotNull(
        kind.label.takeIf { kind != Kind.ALL }, order.label.takeIf { order != Order.BEST },
        watched.label.takeIf { where == Where.LIBRARY && watched != FilterChoice.ALL }, genre.takeIf { where == Where.LIBRARY },
    )

    fun reset() { kind = Kind.ALL; order = Order.BEST; watched = FilterChoice.ALL; genre = null; run() }

    val inLibrary get() = where != Where.DISCOVER
    val inDiscover get() = where != Where.LIBRARY

    init {
        run()
        scope.launch { genres = runCatching { repo.genres(null).mapNotNull { it.name } }.getOrDefault(emptyList()) }
    }

    /** Titles that no longer fit the Watched filter leave the results. */
    fun dropChanged() {
        if (where == Where.LIBRARY) library = library.filter { watched.keeps(com.finmax.data.LiveItems.of(it)) }
    }

    fun type(q: String) { query = q; run(350) }

    /** Searches again; [wait] sits out fast typing. */
    fun run(wait: Long = 0) {
        val q = query.trim()
        job?.cancel()
        searching = true
        error = null
        job = scope.launch {
            delay(wait)
            if (inLibrary) runCatching {
                // Watched and genre are the library's own filters: they only show, and count, when searching just there.
                val alone = where == Where.LIBRARY
                repo.items(
                    types = if (q.isEmpty()) kind.types - BaseItemKind.EPISODE - BaseItemKind.BOX_SET else kind.types,
                    search = q.ifEmpty { null }, sort = if (q.isEmpty() && order == Order.BEST) SortChoice.RANDOM else order.library,
                    filter = if (alone) watched else FilterChoice.ALL, genre = if (alone) genre else null, limit = if (q.isEmpty() && !alone) 20 else 60,
                ).items
            }.onSuccess { found ->
                library = if (q.isEmpty() || order != Order.BEST) found
                // Titles before single episodes, and names that start with the words before ones that only contain them.
                else found.sortedBy { Kind.ALL.types.indexOf(it.type) * 2 + if (it.name.orEmpty().startsWith(q, ignoreCase = true)) 0 else 1 }
            }.onFailure { library = emptyList(); error = friendlyError(it) }
            else library = emptyList()
            answered = q
            searching = false
            runCatching { found.grid.scrollToItem(0) }
        }
        found.reset(if (inDiscover && source != null) pages(source, q) else null, wait, if (q.isEmpty()) "Nothing trending right now." else "Nothing on ${source?.label} for \"$q\".")
    }

    /**
     * Discover's results with the type picked and sorted here, since the services can do neither for a
     * search. A sorted list is the first five pages at once: pages added later would jump in above.
     */
    private fun pages(s: DiscoverSource, q: String): suspend (Int) -> SeerrPage {
        val kind = kind
        val order = order
        var next = 1
        val seen = HashSet<String>()
        // HolyArrs lists only 20 trending titles, so without a query the popular ones carry on from there.
        var popular = 0
        suspend fun page(): SeerrPage {
            if (popular == 0) {
                val p = if (q.isEmpty()) s.trending(next++) else s.search(q, next++)
                if (p.hasMore || q.isNotEmpty()) return p
                popular = 1
                return SeerrPage(p.items, true)
            }
            val n = popular++
            val both = coroutineScope {
                listOf(Kind.MOVIES, Kind.SHOWS).filter { kind == Kind.ALL || it == kind }
                    .map { k -> async { runCatching { if (k == Kind.MOVIES) s.popularMovies(n) else s.popularShows(n) } } }.awaitAll()
            }
            // One kind can be turned off on the server; only both failing is an error.
            val got = both.mapNotNull { it.getOrNull() }.ifEmpty { throw both.first().exceptionOrNull()!! }
            return SeerrPage((0 until got.maxOf { it.items.size }).flatMap { i -> got.mapNotNull { it.items.getOrNull(i) } }, got.any { it.hasMore })
        }
        return { page ->
            if (page == 1) { next = 1; popular = 0; seen.clear() }
            val out = mutableListOf<SeerrItem>()
            var more = true
            var fetched = 0
            while (more && fetched < 5 && (order != Order.BEST || out.size < 12)) {
                val p = page()
                fetched++
                more = p.hasMore
                out += p.items.filter { (kind == Kind.ALL || it.isMovie == (kind == Kind.MOVIES)) && seen.add(it.key) }
            }
            when (order) {
                Order.BEST -> Unit
                Order.NAME -> out.sortBy { it.title.lowercase() }
                Order.NEWEST -> out.sortByDescending { it.year.orEmpty() }
                Order.RATING -> out.sortByDescending { it.rating ?: 0.0 }
            }
            SeerrPage(out, more && order == Order.BEST)
        }
    }

    /** What Discover adds: titles already listed from the library aren't shown twice. */
    val others: List<SeerrItem> get() {
        if (where != Where.ALL) return found.items
        val ids = library.map { it.id.toString().replace("-", "") }.toSet()
        return found.items.filter { it.jellyfinId?.replace("-", "") !in ids }
    }
}

/**
 * One page for everything. On the TV the keys sit left of the results; on a phone the field is the
 * bar. All, Library and Discover share one grid, so switching between them moves nothing.
 */
@Composable
fun SearchScreen() {
    val app = FinmaxApp.instance
    val state = entryState { SearchState(app.repo, app.discover.takeIf { it.isConfigured }) }
    com.finmax.data.TypedFromPhone(true, state::type)
    var filtering by remember { mutableStateOf(false) }
    // Closing the filters hands the focus back to their button.
    val filterButton = remember { FocusRequester() }
    com.finmax.data.SyncOnChange(state) { state.dropChanged() }
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(filtering) {
        if (filtering) opened = true
        else if (opened && !Device.touch) repeat(10) { delay(40); if (runCatching { filterButton.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }
    }
    // Dragging the results puts the keyboard away.
    val focus = LocalFocusManager.current
    val dragged by state.found.grid.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged && Device.touch) focus.clearFocus() }

    val field = @Composable { m: Modifier -> SearchField(state.query, state::type, Hint, m) }
    val controls = @Composable {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (Device.touch && !Device.bottomTabs) field(Modifier.weight(1f))
            val places = app.discover.isConfigured
            if (places) Segments(Where.entries, state.where, { it.label }, if (Device.narrow) Modifier.weight(1f) else Modifier, stretch = Device.narrow) { state.where = it; state.run() }
            val m = Modifier.focusRequester(filterButton)
            if (Device.narrow && places) IconButton(Ic.Sliders, "Filter", { filtering = true }, m, active = state.filters.isNotEmpty(), size = SegmentsHeight)
            else PillButton(state.filters.joinToString("  ·  ").ifEmpty { "Filter" }, { filtering = true }, m, icon = Ic.Sliders)
        }
    }
    Box(Modifier.fillMaxSize().background(Fm.Bg)) {
        BarPage(
            Route.Search, { state.found.grid.scrolled() }, Modifier.popoverBlur(filtering),
            bar = if (Device.bottomTabs) ({ field(Modifier.padding(start = Fm.SafeH, end = Fm.SafeH, top = Device.top + 6.dp)) }) else null,
        ) { top ->
            if (Device.touch) {
                val columns = ((Device.width - Fm.SafeH * 2 + Gap) / (posterMin(0.dp) + Gap)).toInt().coerceAtLeast(2)
                Results(state, columns, PaddingValues(start = Fm.SafeH, end = Fm.SafeH, top = top + 6.dp, bottom = 48.dp + Device.bottom), Modifier.fillMaxSize(), controls)
            } else Row(Modifier.fillMaxSize().padding(start = Fm.SafeH).holdUpStaysInside()) {
                Keyboard(state.query, state::type)
                // The padding leaves room for the first column to grow on focus.
                Results(state, 4, PaddingValues(start = 32.dp, end = Fm.SafeH, top = 8.dp, bottom = 48.dp), Modifier.weight(1f).fadeUnderBar(state), controls)
            }
        }
        if (filtering) Filters(state) { filtering = false }
    }
}

private const val Hint = "Movies & shows"
private val Gap = 14.dp

/** Posters scrolling off the top of the TV's grid melt away instead of ending in a cut line. */
private fun Modifier.fadeUnderBar(state: SearchState) = drawWithContent {
    drawContent()
    val h = 28.dp.toPx()
    val a = (state.found.grid.scrolled() / h).coerceIn(0f, 1f)
    if (a > 0f) drawRect(Brush.verticalGradient(listOf(Fm.Bg.copy(alpha = a), Color.Transparent), endY = h), size = size.copy(height = h))
}

@Composable
private fun Results(state: SearchState, columns: Int, padding: PaddingValues, modifier: Modifier, controls: @Composable () -> Unit) {
    val nav = LocalNav.current
    LazyVerticalGrid(
        state = state.found.grid,
        columns = GridCells.Fixed(columns),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(Gap),
        verticalArrangement = Arrangement.spacedBy(Gap),
        modifier = modifier,
    ) {
        // Read in here, with everything that depends on them: read outside, they lag a frame and "nothing found" flashes.
        val blank = state.answered.isEmpty()
        val others = state.others
        val all = state.where == Where.ALL
        // Full rows only, so Discover's stay close below.
        val library = if (all) state.library.take(columns * if (blank && columns > 2) 1 else 2) else state.library
        fun wide(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
        wide("controls", controls)
        if (library.isNotEmpty()) {
            wide("library") { Heading(if (blank) "From your library" else "In your library") }
            items(library, key = { "l/${it.id}" }) { item ->
                MediaCard(item, CardStyle.POSTER, onClick = { nav.open(item) }, width = 132.dp, modifier = Modifier.focusMemory("r/${item.id}").playKey(item, nav))
            }
            if (!blank && library.size < state.library.size) wide("more") {
                Box { GhostButton("Show all ${state.library.size}", { state.where = Where.LIBRARY; state.run() }) }
            }
        }
        if (others.isNotEmpty()) {
            wide("discover") { Heading(if (blank) "Popular right now" else "On Discover", if (library.isEmpty()) 0.dp else 14.dp) }
            itemsIndexed(others, key = { _, it -> "d/${it.key}" }) { i, item ->
                if (i >= others.size - 12) LaunchedEffect(state.found.items.size) { state.found.more() }
                SeerrCard(item, Modifier.aspectRatio(2f / 3f).focusMemory("g/${item.key}"), onFocus = {}) { nav.openSeerr(item) }
            }
        }
        if (library.isEmpty() && state.searching || others.isEmpty() && state.inDiscover && state.found.waiting) {
            wide("wait") { Box { Bone(Modifier.padding(top = 12.dp, bottom = 4.dp).size(150.dp, 18.dp)) } }
            boneCards()
        }
        // A problem on one side shows even when the other found something; "nothing found" only when both came up empty.
        val empty = library.isEmpty() && others.isEmpty() && !state.searching
        val note = state.error ?: when {
            state.where == Where.LIBRARY -> if (empty) (if (blank) "Nothing matches these filters." else "Nothing in your library for \"${state.answered}\".") else null
            state.found.message == null -> null
            all && !blank && empty -> "Nothing found for \"${state.answered}\"."
            else -> state.found.message
        }
        if (note != null) wide("note") { Text(note, style = MaterialTheme.typography.bodyLarge, color = Fm.TextDim, modifier = Modifier.padding(top = 12.dp)) }
    }
}

@Composable
private fun Heading(text: String, above: Dp = 0.dp) = Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = (if (Device.touch) 0.dp else 8.dp) + above))

/** Every filter in one menu; each choice applies at once behind it. */
@Composable
private fun Filters(state: SearchState, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    SidePanel("Filter", footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Reset", state::reset)
            PillButton("Done", onClose, primary = true)
        }
    }) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            fun <T> group(name: String, options: List<T>, current: T, label: (T) -> String, pick: (T) -> Unit) {
                item(key = name) { Overline(name, Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp)) }
                items(options, key = { "$name/${label(it)}" }) { o -> PopoverItem(label(o), { pick(o); state.run() }, Modifier.fillMaxWidth(), primary = o == current) }
            }
            group("Type", Kind.entries, state.kind, { it.label }) { state.kind = it }
            group("Sort by", Order.entries, state.order, { it.label }) { state.order = it }
            if (state.where == Where.LIBRARY) {
                group("Watched", FilterChoice.entries, state.watched, { it.label }) { state.watched = it }
                if (state.genres.isNotEmpty()) group("Genre", listOf<String?>(null) + state.genres, state.genre, { it ?: "All genres" }) { state.genre = it }
            }
        }
    }
}

// ---- Typing on the TV ----------------------------------------------------------------------------

/** What you've typed, over a block of keys that all line up with it. */
@Composable
private fun Keyboard(query: String, onQuery: (String) -> Unit) {
    Column(Modifier.padding(top = 8.dp).width(276.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().height(SegmentsHeight).background(Color.White.copy(alpha = 0.08f), ButtonShape).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Search, null, Modifier.padding(end = 10.dp).size(20.dp), tint = Fm.TextDim)
            // The end of a long search is what's being typed.
            if (query.isNotEmpty()) Text((if (query.length > 20) "…" else "") + query.takeLast(20), style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Box(Modifier.padding(horizontal = 2.dp).size(2.dp, 20.dp).background(Fm.Accent, ButtonShape))
            if (query.isEmpty()) Text(Hint, style = MaterialTheme.typography.titleMedium, color = Fm.TextFaint, maxLines = 1)
        }
        KeyRow {
            Key(Modifier.weight(1f), "Space", Ic.Space) { onQuery("$query ") }
            Key(Modifier.weight(1f), "Delete", Ic.Backspace) { onQuery(query.dropLast(1)) }
        }
        "abcdefghijklmnopqrstuvwxyz1234567890".chunked(6).forEach { row ->
            KeyRow { row.forEach { c -> Key(Modifier.weight(1f).focusMemory("k/$c", initial = c == 'a'), c.toString()) { onQuery(query + c) } } }
        }
        if (query.isNotEmpty()) Key(Modifier.fillMaxWidth(), "Clear") { onQuery("") }
    }
}

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), content = content)

@Composable
private fun Key(modifier: Modifier, label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Fm.Surface, contentColor = Fm.TextDim,
            focusedContainerColor = Fm.Focus, focusedContentColor = Fm.OnFocus,
            pressedContainerColor = Fm.Focus, pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.1f,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, label, Modifier.size(20.dp)) else Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}
