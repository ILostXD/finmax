package com.finmax.ui.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.data.SeerrGenre
import com.finmax.data.SeerrItem
import com.finmax.data.SeerrPage
import com.finmax.ui.LocalNav
import com.finmax.ui.Route
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.BarPage
import com.finmax.ui.components.boneCards
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.friendlyError
import com.finmax.ui.components.holdUpStaysInside
import com.finmax.ui.components.scrolled
import com.finmax.ui.entryState
import com.finmax.ui.home.BigTitle
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A paged Seerr list for a grid: [more] fetches the next page; a new [reset] drops the old one. */
internal class PagedGrid : ScreenState() {
    val items = mutableStateListOf<SeerrItem>()
    val grid = LazyGridState()
    var message by mutableStateOf<String?>(null)
    var focused by mutableStateOf<SeerrItem?>(null)
    /** Nothing here yet, and nothing said about it either. */
    val waiting get() = items.isEmpty() && message == null
    private var load: (suspend (Int) -> SeerrPage)? = null
    private var page = 0
    private var hasMore = false
    private var job: Job? = null

    fun reset(newLoad: (suspend (Int) -> SeerrPage)?, debounceMs: Long = 0, emptyText: String = "Nothing here yet."): Job? {
        job?.cancel()
        load = newLoad
        page = 0
        hasMore = newLoad != null
        message = null
        if (newLoad == null) { items.clear(); return null }
        return scope.launch {
            delay(debounceMs)
            fetch() // the old list stays up until the new one is here
            if (items.isEmpty() && message == null) message = emptyText
            runCatching { grid.scrollToItem(0) }
        }.also { job = it }
    }

    fun more() {
        if (job?.isActive == true || !hasMore) return
        job = scope.launch { fetch() }
    }

    private suspend fun fetch() {
        val l = load ?: return
        runCatching { l(page + 1) }
            .onSuccess { p ->
                if (page == 0) items.clear()
                page++
                hasMore = p.hasMore
                val seen = items.map { it.key }.toHashSet()
                items += p.items.filter { seen.add(it.key) }
            }
            .onFailure { if (page == 0) items.clear(); hasMore = false; message = friendlyError(it) }
    }
}

/** Every title in one genre, as a poster grid that keeps loading as you go down. */
@Composable
fun SeerrGenreScreen(genre: SeerrGenre) {
    val seerr = FinmaxApp.instance.discover
    SeerrGrid("${genre.name}  ·  ${if (genre.mediaType == "movie") "Movies" else "Shows"}") { seerr.genre(genre, it) }
}

/** A Discover row as a page, with everything the service has. */
@Composable
fun SeerrRowScreen(r: Route.SeerrRow) {
    val load = r.items?.let { all -> { _: Int -> SeerrPage(all, false) } } ?: rowLoader(FinmaxApp.instance.discover, r.key)
    SeerrGrid(r.title) { load(it) }
}

@Composable
fun SeerrGenresScreen(r: Route.SeerrGenres) {
    val nav = LocalNav.current
    com.finmax.ui.library.GridPage(r.title, if (com.finmax.ui.Device.narrow) 150.dp else 190.dp, entryState { LazyGridState() }) {
        itemsIndexed(r.genres, key = { _, g -> g.id }) { i, g ->
            com.finmax.ui.home.GenreTile(g.name, g.backdrop, i, { nav.push(Route.SeerrGenre(g)) }, {}, Modifier.focusMemory("g/${g.id}", initial = i == 0).fillMaxWidth())
        }
    }
}

@Composable
private fun SeerrGrid(title: String, load: suspend (Int) -> SeerrPage) {
    val state = entryState { PagedGrid().apply { reset(load) } }
    Box(Modifier.fillMaxSize()) {
        Backdrop(state.focused)
        BarPage(Route.Discover, { state.grid.scrolled() }, refresh = { state.reset(load)?.join() }) { top ->
            Grid(
                state, title,
                Modifier.padding(start = if (com.finmax.ui.Device.touch) 0.dp else Fm.SafeH - 32.dp).holdUpStaysInside(), top,
            )
        }
    }
}

@Composable
private fun Backdrop(item: SeerrItem?) {
    val art = com.finmax.ui.components.rememberHeroPicture(item?.backdropMedium, emptyList(), com.finmax.ui.components.BakedGlass.Grid, restMs = 260)
    com.finmax.ui.components.HeroArt(art, mirrored = false, direction = 0)
}

@Composable
private fun Grid(state: PagedGrid, title: String, modifier: Modifier, top: androidx.compose.ui.unit.Dp) {
    val nav = LocalNav.current
    LazyVerticalGrid(
        state = state.grid,
        columns = GridCells.Adaptive(com.finmax.ui.components.posterMin(132.dp)),
        contentPadding = PaddingValues(start = if (com.finmax.ui.Device.touch) Fm.SafeH else 32.dp, end = Fm.SafeH, top = top, bottom = 60.dp + com.finmax.ui.Device.bottom),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier,
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(title, style = MaterialTheme.typography.displayMedium, modifier = Modifier.padding(bottom = 8.dp))
        }
        state.message?.let { m ->
            item(span = { GridItemSpan(maxLineSpan) }) { Text(m, style = MaterialTheme.typography.bodyLarge, color = Fm.TextDim) }
        }
        itemsIndexed(state.items, key = { _, it -> it.key }) { i, item ->
            // By finger nothing takes focus: the last cards coming into view load the next page.
            if (com.finmax.ui.Device.touch && i >= state.items.size - 12) androidx.compose.runtime.LaunchedEffect(state.items.size) { state.more() }
            SeerrCard(
                item, Modifier.aspectRatio(2f / 3f).focusMemory("g/${item.key}", initial = i == 0),
                onFocus = {
                    state.focused = item
                    if (i >= state.items.size - 12) state.more()
                },
            ) { nav.openSeerr(item) }
        }
        if (state.waiting) boneCards()
    }
}
