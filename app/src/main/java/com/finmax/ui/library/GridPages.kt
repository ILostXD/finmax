package com.finmax.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.data.FilterChoice
import com.finmax.data.LiveItems
import com.finmax.data.MediaRepository
import com.finmax.data.SortChoice
import com.finmax.data.SyncOnChange
import com.finmax.ui.Device
import com.finmax.ui.LocalEntry
import com.finmax.ui.LocalNav
import com.finmax.ui.Route
import com.finmax.ui.components.BackBar
import com.finmax.ui.components.CardStyle
import com.finmax.ui.components.MediaCard
import com.finmax.ui.components.MessagePanel
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.boneCards
import com.finmax.ui.components.TouchBarHeight
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.friendlyError
import com.finmax.ui.components.playKey
import com.finmax.ui.components.posterMin
import com.finmax.ui.components.scrolled
import com.finmax.ui.entryState
import com.finmax.ui.home.GenreTile
import com.finmax.ui.home.open
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** A plain page with a title over a grid that scrolls under it: what a row opens into. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun GridPage(title: String, cell: Dp, state: LazyGridState, controls: (@Composable () -> Unit)? = null, refresh: (suspend () -> Unit)? = null, content: LazyGridScope.() -> Unit) {
    val touch = Device.touch
    // Up in the first rows brings the title back too.
    val still = if (touch) androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current else com.finmax.ui.components.rememberGridScroll(if (controls != null) 136.dp else 104.dp)
    com.finmax.ui.components.Pulled(refresh, over = { if (touch) BackBar { state.scrolled() } }) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides still) { LazyVerticalGrid(
            state = state,
            columns = GridCells.Adaptive(cell),
            contentPadding = PaddingValues(start = Fm.SafeH, end = Fm.SafeH, top = if (touch) TouchBarHeight else 0.dp, bottom = 48.dp + Device.bottom),
            horizontalArrangement = Arrangement.spacedBy(Fm.CardGap),
            verticalArrangement = Arrangement.spacedBy(Fm.CardGap + 4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            wide("title") {
                Column(Modifier.padding(top = if (touch) 8.dp else Fm.SafeV, bottom = 6.dp)) {
                    Text(title, style = MaterialTheme.typography.displayMedium)
                    if (controls != null) Box(Modifier.padding(top = 14.dp)) { controls() }
                }
            }
            content()
        } }
    }
}

internal fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Landscape cards: three across on the TV, one or two on a phone. */
internal val WideCell get() = if (Device.narrow) 300.dp else 250.dp

/** Titles that arrive a page at a time; [load] gets how many are already here and answers nothing at the end. */
internal class TitlesState(shown: List<BaseItemDto>, private val load: suspend (Int) -> List<BaseItemDto>) : ScreenState() {
    val items = mutableStateListOf<BaseItemDto>().apply { addAll(shown) }
    val grid = LazyGridState()
    var error by mutableStateOf<String?>(null)
    var done by mutableStateOf(false)
    private var job: Job? = null

    init { more() }

    fun more() {
        if (job?.isActive == true || done) return
        error = null
        job = scope.launch {
            runCatching { load(items.size) }.onSuccess { got ->
                val seen = items.map { it.id }.toHashSet()
                val new = got.filter { seen.add(it.id) }
                items += new
                if (new.isEmpty()) done = true
            }.onFailure { error = friendlyError(it) }
        }
    }

    /** Something was watched or marked: the list loads again in place. */
    fun sync(entry: com.finmax.ui.Entry): Job {
        val after = job
        return scope.launch {
            after?.join()
            runCatching { load(0) }.onSuccess { now ->
                error = null; done = false
                val before = items.map { "t/${it.id}" }
                items.clear(); items += now
                entry.follow(before, now.map { "t/${it.id}" })
            }
        }.also { job = it }
    }
}

private suspend fun MediaRepository.titles(key: String, start: Int): List<BaseItemDto> = when {
    key == "resume" -> if (start > 0) emptyList() else continueWatching(200)
    key == "nextup" -> if (start > 0) emptyList() else nextUp(200)
    key == "playlists" -> if (start > 0) emptyList() else playlists()
    key.startsWith("similar/") -> similar(java.util.UUID.fromString(key.removePrefix("similar/")), 60)
    // Your Next Watch is a suggestion: after the row's own titles, more that haven't been watched, in any order.
    else -> items(types = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), sort = SortChoice.RANDOM, filter = FilterChoice.UNWATCHED, limit = 60).items
}

@Composable
fun TitlesScreen(r: Route.Titles) {
    val repo = FinmaxApp.instance.repo
    val nav = LocalNav.current
    val entry = LocalEntry.current
    val live = r.key in setOf("resume", "nextup", "playlists")
    val state = entryState { TitlesState(r.shown) { repo.titles(r.key, if (live && it == r.shown.size) 0 else it) } }
    if (live) SyncOnChange(state) { state.sync(entry) }
    GridPage(r.title, if (r.wide) WideCell else posterMin(140.dp), state.grid, refresh = { state.sync(entry).join() }) {
        itemsIndexed(state.items, key = { _, it -> it.id }) { i, item ->
            if (i >= state.items.size - 18) LaunchedEffect(state.items.size) { state.more() }
            MediaCard(
                item, if (r.wide) CardStyle.LANDSCAPE else CardStyle.POSTER, onClick = { nav.open(item) }, row = r.key,
                modifier = Modifier.focusMemory("t/${item.id}", initial = i == 0).playKey(item, nav).then(if (r.wide) Modifier.fillMaxWidth() else Modifier),
            )
        }
        state.error?.let { e -> wide("error") { MessagePanel("Couldn't load this", e, actionLabel = "Try again", onAction = { state.more() }) } }
        if (state.items.isEmpty() && !state.done && state.error == null) boneCards(ratio = if (r.wide) 16f / 9f else 2f / 3f)
        if (state.items.isEmpty() && state.done) wide("empty") { MessagePanel("Nothing here", "There is nothing left in this list.") }
    }
}

@Composable
fun GenresScreen(r: Route.Genres) {
    val nav = LocalNav.current
    val state = entryState { LazyGridState() }
    GridPage("Genres", if (Device.narrow) 150.dp else 190.dp, state) {
        itemsIndexed(r.genres.filter { it.id != PickTileItem.id }, key = { _, g -> g.id }) { i, g ->
            GenreTile(g.name ?: "", r.art[g.name], i, { nav.push(Route.Genre(g.name ?: "", null)) }, {}, Modifier.focusMemory("t/${g.id}", initial = i == 0).fillMaxWidth())
        }
    }
}

// ---- History ------------------------------------------------------------------------------------

private enum class Kind(val label: String, val types: List<BaseItemKind>) {
    ALL("All", listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE)),
    MOVIES("Movies", listOf(BaseItemKind.MOVIE)),
    SHOWS("Shows", listOf(BaseItemKind.EPISODE)),
}

private class HistoryState(private val repo: MediaRepository) : ScreenState() {
    val items = mutableStateListOf<BaseItemDto>()
    var kind by mutableStateOf(Kind.ALL)
    var total by mutableStateOf<Int?>(null)
    var error by mutableStateOf<String?>(null)
    val grid = LazyGridState()
    private var job: Job? = null

    init { more() }

    private suspend fun load(start: Int, limit: Int) =
        repo.items(types = kind.types, sort = SortChoice.PLAYED, filter = FilterChoice.WATCHED, start = start, limit = limit)

    fun show(k: Kind) {
        if (kind == k) return
        job?.cancel()
        kind = k; items.clear(); total = null
        more()
    }

    fun more() {
        if (job?.isActive == true || total?.let { items.size >= it } == true) return
        error = null
        job = scope.launch {
            runCatching { load(items.size, 60) }.onSuccess { r ->
                val seen = items.map { it.id }.toHashSet()
                items += r.items.filter { seen.add(it.id) }
                total = if (r.items.isEmpty()) items.size else r.totalRecordCount
            }.onFailure { error = friendlyError(it) }
        }
    }

    fun sync(entry: com.finmax.ui.Entry): Job {
        val after = job
        return scope.launch {
            after?.join()
            runCatching { load(0, items.size.coerceAtLeast(60)) }.onSuccess { r ->
                val before = items.map { "t/${it.id}" }
                items.clear(); items += r.items; total = r.totalRecordCount; error = null
                entry.follow(before, items.map { "t/${it.id}" })
            }
        }.also { job = it }
    }
}

private val dayThisYear = DateTimeFormatter.ofPattern("EEEE, d MMMM")
private val dayBefore = DateTimeFormatter.ofPattern("d MMMM yyyy")

/** The heading a day of watching gets. */
internal fun dayName(day: LocalDate?, today: LocalDate): String = when {
    day == null -> "Earlier"
    ChronoUnit.DAYS.between(day, today) <= 0 -> "Today"
    ChronoUnit.DAYS.between(day, today) == 1L -> "Yesterday"
    day.year == today.year -> day.format(dayThisYear)
    else -> day.format(dayBefore)
}

/** Everything watched, newest first, a heading per day. Jellyfin keeps only the last time per title. */
@Composable
fun HistoryScreen() {
    val repo = FinmaxApp.instance.repo
    val nav = LocalNav.current
    val entry = LocalEntry.current
    val state = entryState { HistoryState(repo) }
    SyncOnChange(state) { state.sync(entry) }
    GridPage("History", WideCell, state.grid, refresh = { state.sync(entry).join() }, controls = {
        com.finmax.ui.components.WrapRow(Modifier, gap = 10.dp) {
            Kind.entries.forEach { k -> PillButton(k.label, { state.show(k) }, Modifier.focusMemory("kind/$k", initial = k == Kind.ALL), icon = com.finmax.ui.components.Ic.Check.takeIf { state.kind == k }) }
        }
    }) {
        val today = LocalDate.now()
        // The day comes from the loaded copy: a title marked just now stays where it is until the list loads again.
        val days = state.items.groupBy { dayName(it.userData?.lastPlayedDate?.toLocalDate(), today) }
        days.forEach { (day, titles) ->
            wide("day/$day") { Text(day, style = MaterialTheme.typography.headlineSmall, color = Fm.Text, modifier = Modifier.padding(top = 10.dp)) }
            items(titles, key = { it.id }) { item ->
                if (item.id == state.items.last().id) LaunchedEffect(state.items.size) { state.more() }
                MediaCard(
                    item, CardStyle.LANDSCAPE, onClick = { nav.open(item) },
                    modifier = Modifier.focusMemory("t/${item.id}").playKey(item, nav).fillMaxWidth(),
                )
            }
        }
        val e = state.error
        when {
            e != null -> wide("error") { MessagePanel("Couldn't load this", e, actionLabel = "Try again", onAction = { state.more() }) }
            state.total == null && state.items.isEmpty() -> boneCards(ratio = 16f / 9f)
            state.items.isEmpty() -> wide("empty") { MessagePanel("Nothing watched yet", "Movies and episodes you finish show up here.") }
        }
    }
}
