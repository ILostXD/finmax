package com.finmax.ui.home

import com.finmax.ui.components.arrive
import com.finmax.ui.components.Ic

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StarHalf
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.finmax.ui.components.dimmed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.finmax.ui.components.Surface
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.finmax.FinmaxApp
import com.finmax.R
import com.finmax.data.MediaRepository
import com.finmax.ui.LocalNav
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.components.AmbientVideo
import com.finmax.ui.components.BrandBackdrop
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.Hairline
import com.finmax.ui.components.IconButton
import com.finmax.ui.components.MessagePanel
import com.finmax.ui.components.MetaLine
import com.finmax.ui.components.texts
import com.finmax.ui.components.NoAutoScroll
import com.finmax.ui.components.Overline
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.ProgressStripe
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.TopBar
import com.finmax.ui.components.cardMenu
import com.finmax.ui.components.episodeLabel
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.friendlyError
import com.finmax.ui.components.playKey
import com.finmax.ui.components.progress
import com.finmax.ui.components.rememberEdgeScroll
import com.finmax.data.LiveItems
import com.finmax.data.live
import com.finmax.ui.entryState
import com.finmax.ui.theme.DisplayFont
import com.finmax.ui.theme.Fm
import com.finmax.ui.theme.WideFont
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.ImageType

/** How a Home row draws its items: genre tiles, posters that widen on focus, or landscape cards. */
enum class RowKind { GENRES, POSTER, LANDSCAPE }

data class HomeSection(
    val order: Int,
    val key: String,
    val title: String,
    val items: List<BaseItemDto>,
    val kind: RowKind = RowKind.LANDSCAPE,
    /** The page with everything, when the row is longer than a glance. */
    val seeAll: Route? = null,
)

class HomeState(private val repo: MediaRepository, autoLoad: Boolean = true) : ScreenState() {
    val sections = mutableStateListOf<HomeSection>()
    var featured by mutableStateOf<List<BaseItemDto>>(emptyList())
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    /** Backdrop shown on each genre tile, by genre name. */
    val genreArt = mutableStateMapOf<String, String>()

    /** Position in the carousel; grows without bound, read modulo [featured] size. */
    var index by mutableIntStateOf(0)
    /** +1 when the carousel moved to the next title, -1 to the previous. Drives the slide direction. */
    var direction by mutableIntStateOf(1)

    /** Focus is in the rows: the hero slides away and the rows rise under the top bar. */
    var inRows by mutableStateOf(false)
    var focused by mutableStateOf<BaseItemDto?>(null)
    var focusedRow by mutableIntStateOf(0)
    val rows = com.finmax.ui.components.rowsListState()
    private val rowStates = HashMap<String, LazyListState>()
    // Rows prefetch a screenful of cards ahead of scrolling into view, not the default two, so the
    // frame a row arrives in doesn't have to build most of it.
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    fun rowState(key: String) = rowStates.getOrPut(key) {
        LazyListState(prefetchStrategy = androidx.compose.foundation.lazy.LazyListPrefetchStrategy(nestedPrefetchItemCount = 8))
    }

    val slide: BaseItemDto? get() = featured.takeIf { it.isNotEmpty() }?.let { it[index.mod(it.size)] }

    init { if (autoLoad) refresh() }

    /** The Home-row settings the rows were built with; a change (Settings → Home) rebuilds them. */
    private var builtWith: Any? = null
    fun rowSettings(key: Any) {
        if (builtWith != null && builtWith != key) {
            sections.clear() // rows switched off must go, not just the ones rebuilt
            refresh()
        }
        builtWith = key
    }

    fun step(by: Int) {
        if (featured.size < 2) return
        direction = by
        index += by
    }

    private class LiveRow(val order: Int, val key: String, val title: String, val kind: RowKind, val load: suspend () -> List<BaseItemDto>)

    /** The libraries, as last loaded. */
    private var known = emptyList<BaseItemDto>()

    /** Each group's place comes from the user's order (Settings → Home rows); rows within a group follow it. */
    private fun places(s: com.finmax.data.AppSettings): (String, Int) -> Int {
        val place = com.finmax.data.HomeRows.normalized(s.homeOrder).withIndex().associate { (i, k) -> k to i * 10 }
        return { group, sub -> place.getValue(group) + sub }
    }

    /** The rows whose titles come and go with what is watched, marked or added. */
    private fun liveRows(s: com.finmax.data.AppSettings, views: List<BaseItemDto>, at: (String, Int) -> Int) = buildList {
        fun row(order: Int, key: String, title: String, kind: RowKind, load: suspend () -> List<BaseItemDto>) = add(LiveRow(order, key, title, kind, load))
        if (s.homeMerge && (s.homeContinue || s.homeNextUp)) row(at("resume", 0), "resume", "Continue Watching", RowKind.LANDSCAPE) {
            repo.continueWatching(begun = s.homeContinue, next = s.homeNextUp)
        } else {
            if (s.homeContinue) row(at("resume", 0), "resume", "Continue Watching", RowKind.LANDSCAPE) { repo.resume() }
            if (s.homeNextUp) row(at("nextup", 0), "nextup", "Next Up", RowKind.LANDSCAPE) { repo.nextUp() }
        }
        if (s.homeLatest) views.filter { it.collectionType != CollectionType.BOXSETS }.forEachIndexed { i, v ->
            row(at("latest", i), "latest/${v.id}", "New in ${v.name}", RowKind.POSTER) { repo.latest(v.id) }
        }
        if (s.homeFavorites) row(at("fav", 0), "fav", "My List", RowKind.POSTER) {
            repo.items(types = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), filter = com.finmax.data.FilterChoice.FAVORITES, sort = com.finmax.data.SortChoice.ADDED, limit = 30).items
        }
        if (s.rowOn("watched")) row(at("watched", 0), "watched", "Watched Recently", RowKind.POSTER) { repo.recentlyWatched() }
    }

    private fun put(order: Int, key: String, title: String, items: List<BaseItemDto>, kind: RowKind) {
        val was = sections.indexOfFirst { it.key == key }
        val next = HomeSection(order, key, title, items, kind, seeAll(key, title, items, kind))
        if (was >= 0 && items.isNotEmpty()) { if (sections[was] != next) sections[was] = next; return }
        if (was >= 0) sections.removeAt(was)
        if (items.isEmpty()) return
        val at = sections.indexOfFirst { it.order > order }.let { if (it < 0) sections.size else it }
        sections.add(at, next)
    }

    private fun seeAll(key: String, title: String, items: List<BaseItemDto>, kind: RowKind): Route? {
        if (!com.finmax.ui.components.moreThanFits(items.size, kind == RowKind.LANDSCAPE)) return null
        return when {
            key == "genres" -> Route.Genres(items, genreArt)
            key == "libraries" -> null
            key == "fav" -> Route.MyList
            key == "watched" -> Route.History
            key == "collections" -> Route.Library(null, title, CollectionType.BOXSETS)
            key.startsWith("genre/") -> Route.Genre(key.removePrefix("genre/"), known.firstOrNull { it.collectionType == CollectionType.MOVIES }?.id)
            key.startsWith("latest/") -> known.firstOrNull { "latest/${it.id}" == key }?.let { Route.Library(it.id, title, it.collectionType, com.finmax.data.SortChoice.ADDED) }
            // In a merged row only some may be on: the page then shows what the row showed.
            else -> Route.Titles(title, key, kind == RowKind.LANDSCAPE, items)
        }
    }

    private var syncing: kotlinx.coroutines.Job? = null

    /** Something was watched, marked or added: loads just the rows that depend on it, in place. */
    fun sync(entry: com.finmax.ui.Entry) {
        if (known.isEmpty()) return // the first load is still on its way
        syncing?.cancel()
        syncing = scope.launch {
            val s = FinmaxApp.instance.settings.current
            val rows = liveRows(s, known, places(s)).map { r -> r to async { runCatching { r.load() }.getOrNull() } }.map { (r, a) -> r to a.await() }
            fun keys() = sections.flatMap { sec -> sec.items.map { "${sec.key}/${it.id}" } }
            val before = keys()
            val row = sections.getOrNull(focusedRow)?.key
            // A row that couldn't be loaded stays as it was. All in one go, so focus moves at most once.
            rows.forEach { (r, items) ->
                if (items == null) return@forEach
                val first = sections.find { it.key == r.key }?.items?.firstOrNull()?.id
                put(r.order, r.key, r.title, items, r.kind)
                // A list keeps its place by the card it shows first, so a film just started or added would arrive out
                // of view. On the TV a row of posters left further along stays there, with its open card.
                val list = rowState(r.key)
                val touch = com.finmax.ui.Device.touch
                if (items.firstOrNull()?.id != first && (touch || entry.focusKey?.startsWith("${r.key}/") != true && (r.kind == RowKind.LANDSCAPE || list.firstVisibleItemIndex == 0)))
                    list.requestScrollToItem(0)
            }
            focusedRow = sections.indexOfFirst { it.key == row }.takeIf { it >= 0 } ?: focusedRow.coerceIn(0, sections.lastIndex.coerceAtLeast(0))
            if (inRows) entry.follow(before, keys())
            // The carousel suggests something new: what has just been watched leaves it.
            val now = slide
            val left = featured.filter { LiveItems.of(it)?.played != true }
            if (left.isNotEmpty() && left.size < featured.size) {
                val at = left.indexOfFirst { it.id == now?.id }.takeIf { it >= 0 } ?: index.mod(left.size)
                featured = left
                index = at
            }
        }
    }

    /** Pulled down: everything again, with the rows back at their start. */
    suspend fun again() {
        refresh().join()
        rowStates.values.forEach { it.requestScrollToItem(0) }
    }

    fun refresh(): kotlinx.coroutines.Job {
        error = null
        loading = sections.isEmpty()
        // The featured titles are what Home opens on: ask for them first, not behind every row.
        val hero = scope.async {
            val new = runCatching { repo.featured(8) }.getOrDefault(emptyList())
            if (new.isEmpty()) return@async
            // The title being looked at keeps its place, or its picture would be swapped under the eye.
            val at = if (featured.isEmpty()) 0 else index.mod(featured.size)
            val now = slide
            featured = if (now == null) new else new.filter { it.id != now.id }.take(7).toMutableList().apply { add(at.coerceAtMost(size), now) }
            loading = false
        }
        return scope.launch {
            val picked = HashSet<String>()
            val old = sections.map { it.key }.filter { it.startsWith("genre/") }
            val s = FinmaxApp.instance.settings.current
            val views = runCatching { repo.views() }.getOrElse {
                error = friendlyError(it)
                loading = false
                return@launch
            }
            known = views
            fun add(order: Int, key: String, title: String, kind: RowKind, block: suspend () -> List<BaseItemDto>) = async {
                // A row that couldn't be loaded again stays as it was.
                runCatching { block() }.onSuccess { put(order, key, title, it, kind) }
            }
            val at = places(s)
            val jobs = buildList {
                if (s.rowOn("genres")) add(async {
                    val genres = runCatching { repo.genres(null) }.getOrNull() ?: return@async
                    put(at("genres", 0), "genres", "Genres", if (genres.isEmpty()) genres else listOf(com.finmax.ui.library.PickTileItem) + genres, RowKind.GENRES)
                    // One top-rated title's art per genre, avoiding repeats where a title spans genres.
                    val used = HashSet<java.util.UUID>()
                    genres.take(40).forEach { g ->
                        launch {
                            val name = g.name ?: return@launch
                            val picks = runCatching {
                                repo.items(types = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), genre = name, sort = com.finmax.data.SortChoice.RATING, limit = 12).items
                            }.getOrDefault(emptyList()).filter { !it.backdropImageTags.isNullOrEmpty() }
                            val pick = picks.firstOrNull { it.id !in used } ?: picks.firstOrNull() ?: return@launch
                            used += pick.id
                            repo.backdrop(pick, 480)?.let { genreArt[name] = it }
                        }
                    }
                })
                if (s.rowOn("nextwatch")) add(add(at("nextwatch", 0), "nextwatch", "Your Next Watch", RowKind.POSTER) {
                    val recs = runCatching { repo.recommendations() }.getOrDefault(emptyList())
                        .flatMap { it.items.orEmpty() }.distinctBy { it.id }.take(24)
                    recs.ifEmpty {
                        repo.items(types = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), sort = com.finmax.data.SortChoice.RANDOM, limit = 24).items
                    }
                })
                liveRows(s, views, at).forEach { r -> add(add(r.order, r.key, r.title, r.kind, r.load)) }
                if (s.homePlaylists) add(add(at("playlists", 0), "playlists", "Playlists", RowKind.LANDSCAPE) { repo.playlists() })
                if (s.homeCollections) add(add(at("collections", 0), "collections", "Collections", RowKind.POSTER) {
                    repo.items(types = listOf(BaseItemKind.BOX_SET), sort = com.finmax.data.SortChoice.NAME, limit = 30).items
                })
                if (s.homeGenres) {
                    val movieView = views.firstOrNull { it.collectionType == CollectionType.MOVIES }
                    if (movieView != null) add(async {
                        runCatching { repo.genres(movieView.id) }.getOrDefault(emptyList()).shuffled().take(3).forEachIndexed { i, g ->
                            val items = runCatching {
                                repo.items(parentId = movieView.id, types = listOf(BaseItemKind.MOVIE), genre = g.name, sort = com.finmax.data.SortChoice.RANDOM, limit = 20).items
                            }.getOrDefault(emptyList())
                            if (items.size >= 4) { picked += "genre/${g.name}"; put(at("genrepicks", i), "genre/${g.name}", "${g.name} picks", items, RowKind.POSTER) }
                        }
                    })
                }
                if (s.rowOn("libraries")) add(add(at("libraries", 0), "libraries", "Your Libraries", RowKind.LANDSCAPE) { views })
            }
            hero.await()
            loading = false
            jobs.forEach { it.await() }
            // The genres picked last time make room for the new ones.
            if (old.isNotEmpty() && s.homeGenres) sections.removeAll { it.key in old && it.key !in picked }
            if (sections.isEmpty() && featured.isEmpty()) error = "Your libraries look empty. Add media in Jellyfin, then come back."
        }
    }
}

fun Navigator.open(item: BaseItemDto) = when (item.type) {
    BaseItemKind.COLLECTION_FOLDER, BaseItemKind.USER_VIEW -> push(Route.Library(item.id, item.name ?: "", item.collectionType))
    else -> push(Route.Detail(item.id))
}

private const val AUTO_ADVANCE_MS = 10_000L
private val RowsTop = 64.dp
internal val HomeCardShape = RoundedCornerShape(8.dp)

/** How long a card must hold focus before its video starts. */
private const val VIDEO_DWELL_MS = 1_500L
// Creating the preview's player blocks the main thread for 100-450 ms on the Chromecast: arm it only
// after the row glide and card resize (about 300 ms) have finished, or the glide stalls and then jumps.
private const val VIDEO_ARM_MS = 700L

/**
 * The one card preview on Home. It lives in a layer over the whole page (not inside the card), so
 * on hand-off it can grow from the card to full screen while it keeps playing.
 */
@androidx.compose.runtime.Stable
private class PreviewHost {
    var item by mutableStateOf<BaseItemDto?>(null)
        private set
    var resumeMs: Long? = null
        private set
    var reveal by mutableStateOf(false)
    /** Set when the card is opened while its preview plays: the details page carries the video on. */
    var carry = false
    /** The focused card's bounds in the window. */
    var bounds by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    val grow = Animatable(0f)

    suspend fun show(item: BaseItemDto, resumeMs: Long?) {
        grow.snapTo(0f)
        reveal = false
        carry = false
        this.resumeMs = resumeMs
        this.item = item
    }

    fun clear(id: java.util.UUID? = item?.id) {
        if (item?.id != id) return
        item = null
        reveal = false
    }
}

private val LocalPreview = androidx.compose.runtime.staticCompositionLocalOf<PreviewHost?> { null }

/** The card that last handed off to the player: Back lands on it again, and it must not replay until focus moves on. */
private var handedOff: java.util.UUID? = null
private fun <T> move() = spring<T>(dampingRatio = 1f, stiffness = 700f)

/**
 * One card row's motion. The row always has one card open, focused or not, so going up and down moves
 * the page and nothing in it. A single progress value opens the new card, closes the old one and slides
 * the row so the new card lands at the start. The slide is planned up front and re-anchored on the
 * new card every frame, so the cards changing size never feed back into the scroll (that feedback
 * is what made it overshoot and spring back).
 */
@androidx.compose.runtime.Stable
private class RowMotion(open: Int) {
    private var target by mutableIntStateOf(open)
    private val progress = Animatable(1f)
    private var start = emptyMap<Int, Float>()

    /** 0 = resting, 1 = fully open. Read it in layout or draw only. */
    fun openness(i: Int): Float {
        val s = start[i] ?: 0f
        return s + ((if (i == target) 1f else 0f) - s) * progress.value
    }

    private fun retarget(to: Int) {
        start = (start.keys + target).associateWith { openness(it) }.filterValues { it > 0f }
        target = to
    }

    /** The row's titles changed while the focus was elsewhere: this one is open now. */
    suspend fun open(i: Int) {
        if (i == target) return
        start = emptyMap()
        target = i
        progress.snapTo(1f)
    }

    /** How far the row still had to slide when [progress] was at 0. */
    private var way = 0f

    suspend fun moveTo(to: Int, list: LazyListState) {
        val seen = list.layoutInfo.visibleItemsInfo
        val from = seen.firstOrNull { it.index == to }?.offset?.toFloat()
            // Not laid out yet (a held key ran ahead of the row): it comes in from the edge it lies behind.
            ?: if (to > list.firstVisibleItemIndex) list.layoutInfo.viewportEndOffset.toFloat() else -(seen.firstOrNull()?.size ?: 0).toFloat()
        // The row keeps the speed it has: a second press carries on instead of starting from standstill.
        val carried = if (progress.isRunning && from != 0f) (way * progress.velocity / from).coerceIn(0f, 16f) else 0f
        retarget(to)
        way = from
        progress.snapTo(0f)
        list.requestScrollToItem(to, -from.roundToInt())
        progress.animateTo(1f, slide, carried) { list.requestScrollToItem(to, -(from * (1f - value)).roundToInt()) }
    }

    private companion object {
        val slide = spring(dampingRatio = 1f, stiffness = 700f, visibilityThreshold = 0.0015f)
    }
}

/**
 * Home: a horizontal carousel of random titles fills the screen (Left on Play / Right on the last
 * button page through it). Down slides it away and the rows rise on a plain dark background, like
 * Netflix: genre tiles, Your Next Watch, Continue Watching and the rest. Up from the first row (or
 * Back) brings the carousel back.
 */
@Composable
fun HomeScreen() {
    val repo = FinmaxApp.instance.repo
    val s = FinmaxApp.instance.settings.state.collectAsState().value
    val state = entryState { HomeState(repo) }
    val rowsKey = listOf(s.homeOrder, s.homeHidden, s.homeMerge, s.homeContinue, s.homeNextUp, s.homeLatest, s.homeFavorites, s.homeCollections, s.homeGenres, s.homePlaylists)
    androidx.compose.runtime.LaunchedEffect(rowsKey) { state.rowSettings(rowsKey) }
    val entry = com.finmax.ui.LocalEntry.current
    com.finmax.data.SyncOnChange(state) { state.sync(entry) }
    if (com.finmax.ui.Device.touch) TouchHome(state, repo) else HomeContent(state, repo, s.heroRight)
}

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun HomeContent(state: HomeState, repo: MediaRepository, heroRight: Boolean = true) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val preview = remember { PreviewHost() }

    val playReq = remember { FocusRequester() }
    val rowsReq = remember { FocusRequester() }
    val topBarReq = remember { FocusRequester() }
    var topBarFocused by remember { mutableStateOf(false) }
    val glide = remember { com.finmax.ui.components.RowGlide(state.rows) }
    val stepped = remember { longArrayOf(0L) }

    val slide = state.slide
    // While the featured titles are still on their way their place is kept, so nothing jumps when they arrive.
    val browsing = state.inRows || (slide == null && !state.loading)

    // Warm the image cache so carousel slides arrive with their logos.
    LaunchedEffect(state.featured) {
        val loader = SingletonImageLoader.get(context)
        state.featured.forEach { f ->
            repo.logo(f)?.let { loader.enqueue(ImageRequest.Builder(context).data(it).size(1200, 280).build()) }
        }
    }
    val art = com.finmax.ui.components.rememberHeroPicture(
        slide?.let { repo.backdrop(it) },
        remember(state.featured, state.index) { if (state.featured.size < 2) emptyList() else listOf(state.index + 1, state.index + 2, state.index - 1).mapNotNull { repo.backdrop(state.featured[it.mod(state.featured.size)]) } },
    )
    // The current dot fills over AUTO_ADVANCE_MS; when it is full the carousel moves on.
    val dwell = remember { Animatable(0f) }
    val paused = state.inRows || topBarFocused || state.featured.size < 2
    LaunchedEffect(state.index, paused) {
        dwell.snapTo(0f)
        if (paused) return@LaunchedEffect
        dwell.animateTo(1f, tween(AUTO_ADVANCE_MS.toInt(), easing = androidx.compose.animation.core.LinearEasing))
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
        state.inRows = true
        state.focusedRow = 0
        scope.launch { state.rows.scrollToItem(0) }
        focusSoon(rowsReq)
    }
    fun backToHero() {
        state.inRows = false
        state.focusedRow = 0
        scope.launch { state.rows.scrollToItem(0) }
        focusSoon(playReq)
    }
    // Rows load in any order; until the user enters them, keep the first one (genres) on top.
    LaunchedEffect(state.sections.size) { if (!state.inRows) state.rows.scrollToItem(0) }
    BackHandler(enabled = state.inRows && slide != null) { backToHero() }
    BackHandler(enabled = !state.inRows && !topBarFocused) { runCatching { topBarReq.requestFocus() } }

    val rowsInState = animateFloatAsState(if (browsing) 1f else 0f, spring(1f, 300f, 0.002f), label = "rows")
    val rowsIn by rowsInState
    // Only flips at the end of the transition, so the screen doesn't recompose every frame of it.
    val covered by remember { androidx.compose.runtime.derivedStateOf { rowsInState.value >= 1f } }

    Box(Modifier.fillMaxSize().background(Fm.Bg)) {
        // ---- Hero artwork; the rows sit on plain dark, like the Movies and Shows pages ----
        if (covered) {
            // Covered by the rows' plain background: skip the full-screen blur entirely.
        } else if (slide == null) {
            BrandBackdrop()
        } else {
            // Mirrored, so the art's subject sits on the left and the glass under the text on the right.
            com.finmax.ui.components.HeroArt(art, mirrored = heroRight, direction = state.direction)
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = rowsIn }.background(Fm.Bg))

        TopBar(Route.Home, Modifier.focusRequester(topBarReq).onFocusChanged { topBarFocused = it.hasFocus })

        // ---- Hero carousel ----
        when {
            slide == null && state.loading -> HeroPlaceholder(heroRight, Modifier.align(if (heroRight) Alignment.TopEnd else Alignment.TopStart))
            slide != null -> Column(
                (if (heroRight) Modifier.align(Alignment.TopEnd).padding(end = Fm.SafeH, top = 68.dp) else Modifier.padding(start = Fm.SafeH, top = 68.dp))
                    .width(580.dp)
                    .graphicsLayer {
                        alpha = 1f - rowsIn
                        translationY = -rowsIn * 60.dp.toPx()
                    },
                horizontalAlignment = if (heroRight) Alignment.End else Alignment.Start,
            ) {
                // Only the words travel with the carousel; the buttons stay put so focus never drops.
                AnimatedContent(
                    targetState = slide,
                    contentKey = { it.id },
                    transitionSpec = { horizontalSlide(state.direction, delayMs = 40) },
                    label = "hero",
                    modifier = Modifier.height(322.dp),
                ) { item -> SlideInfo(item, repo, heroRight) }
                Spacer(Modifier.height(12.dp))
                HeroActions(
                    slide = slide,
                    repo = repo,
                    nav = nav,
                    playReq = playReq,
                    onStep = { state.step(it) },
                    onDown = { if (state.sections.isNotEmpty()) enterRows() },
                )
                Spacer(Modifier.height(10.dp))
                HeroDots(state.index, state.featured.size, { dwell.value }, Modifier.padding(start = 6.dp))
            }
            state.error != null && state.sections.isEmpty() -> MessagePanel(
                "Nothing to show yet", state.error!!, Modifier.align(Alignment.Center),
                actionLabel = "Try again", onAction = { state.refresh() },
            )
        }

        CompositionLocalProvider(LocalPreview provides preview) {
        // ---- Rows: off screen below until Down, then they rise under the top bar ----
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
            LazyColumn(
                state = state.rows,
                contentPadding = PaddingValues(bottom = 360.dp),
                modifier = Modifier.fillMaxSize().padding(top = RowsTop)
                    .graphicsLayer {
                        alpha = rowsIn
                        translationY = (1f - rowsIn) * size.height
                    }
                    .focusRequester(rowsReq)
                    // Not on screen, not in reach: Down from the top bar must not land in rows still loading.
                    .focusProperties { onEnter = { if (!browsing) cancelFocusChange() } }.focusGroup()
                    .onFocusChanged { rowsHold[0] = it.hasFocus; if (it.hasFocus) state.inRows = true }
                    .onPreviewKeyEvent { e ->
                        val k = e.nativeKeyEvent
                        val vertical = k.keyCode == KeyEvent.KEYCODE_DPAD_UP || k.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                        val up = k.keyCode == KeyEvent.KEYCODE_DPAD_UP && k.action == KeyEvent.ACTION_DOWN
                        val down = k.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && k.action == KeyEvent.ACTION_DOWN
                        when {
                            // A held key steps steadily, and never further than the list has followed.
                            vertical && k.action == KeyEvent.ACTION_DOWN && k.repeatCount > 0 &&
                                (k.eventTime - stepped[0] < com.finmax.ui.components.HeldRowMs || kotlin.math.abs(state.focusedRow - state.rows.firstVisibleItemIndex) > 1) -> true
                            // Nothing below the last row: swallow Down so focus search can't bounce around.
                            down && state.focusedRow == state.sections.lastIndex -> true
                            up && state.inRows && state.focusedRow == 0 && slide != null -> { backToHero(); true }
                            else -> false
                        }
                    },
            ) {
                itemsIndexed(state.sections, key = { _, s -> s.key }) { i, section ->
                    // Only the focused row is lit, like Netflix; the next one peeks in dimmed.
                    val active by remember(i) { androidx.compose.runtime.derivedStateOf { state.focusedRow == i } }
                    val lit = animateFloatAsState(if (active) 1f else 0.32f, move(), label = "lit")
                    Box(Modifier.dimmed { lit.value }) {
                    HomeRow(
                        section = section,
                        repo = repo,
                        genreArt = state.genreArt,
                        listState = state.rowState(section.key),
                        onFocused = { item ->
                            if (section.kind != RowKind.GENRES) state.focused = item
                            if (state.focusedRow != i || state.rows.firstVisibleItemIndex != i) {
                                state.focusedRow = i
                                stepped[0] = android.os.SystemClock.uptimeMillis()
                                scope.launch { glide.to(i) }
                            }
                        },
                    )
                    }
                }
            }
        }
        }

        // ---- Card preview: over the focused card; on hand-off it grows to full screen ----
        preview.item?.let { item ->
            androidx.compose.runtime.key(item.id) {
                Box(
                    Modifier
                        .layout { m, c ->
                            val b = preview.bounds
                            val g = preview.grow.value
                            val w = androidx.compose.ui.util.lerp(b.width, c.maxWidth.toFloat(), g).roundToInt().coerceAtLeast(1)
                            val h = androidx.compose.ui.util.lerp(b.height, c.maxHeight.toFloat(), g).roundToInt().coerceAtLeast(1)
                            val placeable = m.measure(Constraints.fixed(w, h))
                            layout(c.maxWidth, c.maxHeight) {
                                placeable.place(androidx.compose.ui.util.lerp(b.left, 0f, g).roundToInt(), androidx.compose.ui.util.lerp(b.top, 0f, g).roundToInt())
                            }
                        }
                        .graphicsLayer {
                            shape = RoundedCornerShape((8f * (1f - preview.grow.value)).dp)
                            clip = true
                        }
                        // The video covers the inner half of the card's 2 dp focus ring: redraw only that half (1 dp), or
                        // the ring visibly thickens the moment the preview layer appears. Gone once full screen.
                        .border(1.dp * (1f - preview.grow.value), Fm.Focus, RoundedCornerShape((8f * (1f - preview.grow.value)).dp)),
                ) {
                    AmbientVideo(
                        item, playing = true, settleMs = 0, reveal = preview.reveal,
                        resumeMs = preview.resumeMs,
                        carryOver = { preview.carry.also { preview.carry = false } },
                        onHandOff = { position ->
                            handedOff = item.id
                            scope.launch {
                                preview.grow.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                                nav.push(Route.Player(item.id, startMs = position()))
                                preview.clear()
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Where the featured title will be, while it loads: quiet shapes, only once the wait is noticeable. */
@Composable
internal fun HeroPlaceholder(right: Boolean, modifier: Modifier) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(300); shown.animateTo(1f, tween(400)) }
    Column(
        modifier.padding(start = if (right) 0.dp else Fm.SafeH, end = if (right) Fm.SafeH else 0.dp, top = 68.dp).width(580.dp).graphicsLayer { alpha = shown.value },
        horizontalAlignment = if (right) Alignment.End else Alignment.Start,
    ) {
        @Composable fun bar(w: Dp, h: Dp) = com.finmax.ui.components.Bone(Modifier.size(w, h), CircleShape)
        Column(Modifier.height(322.dp), Arrangement.spacedBy(12.dp, Alignment.Bottom), if (right) Alignment.End else Alignment.Start) {
            com.finmax.ui.components.Bone(Modifier.size(380.dp, 96.dp), HomeCardShape)
            bar(520.dp, 12.dp); bar(560.dp, 12.dp); bar(430.dp, 12.dp)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.height(com.finmax.ui.components.PlayRowHeight), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            bar(60.dp, 60.dp); bar(86.dp, 44.dp); bar(44.dp, 44.dp)
        }
    }
}

internal fun horizontalSlide(direction: Int, delayMs: Int = 0) = ContentTransform(
    slideInHorizontally(tween(420, delayMs, com.finmax.ui.components.QuickOut)) { w -> w * direction / 5 } + fadeIn(tween(260, delayMs)),
    slideOutHorizontally(tween(300, easing = com.finmax.ui.components.QuickOut)) { w -> -w * direction / 5 } + fadeOut(tween(180)),
    // Unclipped, or a title sliding in is cut off at the edge of its column.
    sizeTransform = androidx.compose.animation.SizeTransform(clip = false),
)

/**
 * One dot per carousel title, no container or numbers. The current one stretches into a pill that
 * fills with amethyst as its time runs out ([fill], read only while drawing).
 */
@Composable
internal fun HeroDots(index: Int, count: Int, fill: () -> Float, modifier: Modifier = Modifier) {
    if (count < 2) return
    val current = index.mod(count)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == current) 28.dp else 6.dp, com.finmax.ui.components.glideSpring(), label = "dot")
            Box(
                Modifier.width(w).height(6.dp).clip(CircleShape).background(Fm.Mist.copy(alpha = 0.55f))
                    .drawBehind { if (i == current) drawRect(Fm.Accent, size = size.copy(width = size.width * fill())) },
            )
        }
    }
}

/**
 * Play / Details / My List for the current title. Left on Play and Right on the last button page
 * through titles; Down opens the rows.
 */
@Composable
private fun HeroActions(
    slide: BaseItemDto,
    repo: MediaRepository,
    nav: Navigator,
    playReq: FocusRequester,
    onStep: (Int) -> Unit,
    onDown: () -> Unit,
) {
    val item = slide.live()
    val fav = item.userData?.isFavorite == true
    var firstFocused by remember { mutableStateOf(false) }
    var lastFocused by remember { mutableStateOf(false) }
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
        val resumable = (item.userData?.playbackPositionTicks ?: 0) > 0
        com.finmax.ui.components.PlayButton(
            if (resumable) "Resume" else "Play now",
            { if (item.type == BaseItemKind.SERIES) nav.push(Route.Detail(item.id)) else nav.push(Route.Player(item.id)) },
            modifier = Modifier.focusRequester(playReq).onFocusChanged { firstFocused = it.isFocused }.focusMemory("hero/play", initial = true),
        )
        GhostButton("Details", { nav.push(Route.Detail(item.id)) }, modifier = Modifier.focusMemory("hero/details"))
        IconButton(
            if (fav) Ic.Check else Ic.Add,
            if (fav) "In My List" else "Add to My List",
            { FinmaxApp.instance.appScope.launch { runCatching { repo.setFavorite(item.id, !fav) } } },
            active = fav,
            modifier = Modifier.onFocusChanged { lastFocused = it.isFocused }.focusMemory("hero/fav"),
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HomeRow(
    section: HomeSection,
    repo: MediaRepository,
    genreArt: Map<String, String>,
    listState: LazyListState,
    onFocused: (BaseItemDto) -> Unit,
) {
    val nav = LocalNav.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Held as state objects and read only where needed (key handling, each card's preload, the info
    // line), so moving focus doesn't recompose the whole row.
    val focusedIndex = remember { mutableIntStateOf(-1) }
    val rowFocused = remember { mutableStateOf(false) }
    val stepped = remember { longArrayOf(0L) }
    val genres = section.kind == RowKind.GENRES
    // Poster rows pin the focused card to the row start and widen it (Netflix). Genre tiles and the
    // already-wide Continue Watching / Next Up cards just scroll as far as needed (Prime Video).
    val pinned = section.kind == RowKind.POSTER
    val sizes = remember(section.kind, section.key) { cardSizes(section) }
    val here = com.finmax.ui.LocalEntry.current
    // Coming back to the page, the card that had the focus is the wide one. Near the row's end that isn't
    // the first in view, and widening that one instead pushed the focused card out of the list.
    val motion = remember {
        val at = if (here.focusKey == "${section.key}/all") section.items.size else section.items.indexOfFirst { "${section.key}/${it.id}" == here.focusKey }
        RowMotion(if (at >= 0) at else listState.firstVisibleItemIndex)
    }
    // Where focus lands when it enters the row: the card it last left, else the first. Without this the
    // focus search picks whichever card is geometrically nearest, usually the second.
    val entry = remember { FocusRequester() }
    // The card at the row's start. A row scrolled off screen is recomposed fresh (its focus index is
    // gone) but its scroll position is kept, so the view is the source of truth.
    val startIndex by remember {
        androidx.compose.runtime.derivedStateOf { listState.layoutInfo.visibleItemsInfo.firstOrNull { it.offset >= 0 }?.index ?: 0 }
    }
    // The row changed under the focus (something was watched): the focused card may have another place now.
    LaunchedEffect(section.items) {
        val at = section.items.indexOfFirst { "${section.key}/${it.id}" == here.focusKey }
        // The list holds on to the card that was at its start, so one that moved to the front is out of view.
        if (at >= 0 && !pinned) {
            androidx.compose.runtime.withFrameNanos {}
            val view = listState.layoutInfo
            if (view.visibleItemsInfo.none { it.index == at && it.offset >= 0 && it.offset + it.size <= view.viewportEndOffset }) listState.scrollToItem(at)
        }
        if (focusedIndex.intValue < 0) return@LaunchedEffect
        if (at >= 0 && at != focusedIndex.intValue) {
            focusedIndex.intValue = at
            if (pinned && rowFocused.value) motion.moveTo(at, listState)
        } else if (at < 0) {
            focusedIndex.intValue = focusedIndex.intValue.coerceAtMost(section.items.lastIndex)
            if (pinned) motion.open(focusedIndex.intValue)
        }
    }
    Column(
        Modifier.onFocusChanged { rowFocused.value = it.hasFocus }.onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            val horizontal = k.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || k.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
            if (horizontal && k.action == KeyEvent.ACTION_DOWN) {
                // A held key steps at a pace the row can follow.
                if (k.repeatCount > 0 && k.eventTime - stepped[0] < com.finmax.ui.components.HeldStepMs) return@onPreviewKeyEvent true
                stepped[0] = k.eventTime
            }
            // Right past the last card stays put instead of jumping to whatever lies beyond (the top bar).
            k.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && k.action == KeyEvent.ACTION_DOWN && focusedIndex.intValue == section.items.lastIndex + (if (section.seeAll != null) 1 else 0)
        },
    ) {
        if (!genres) {
            Text(section.title, style = MaterialTheme.typography.titleMedium, color = Fm.Text, modifier = Modifier.padding(start = Fm.SafeH, top = 6.dp))
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides if (pinned) NoAutoScroll else rememberEdgeScroll()) {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(if (genres) 12.dp else 10.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier.focusRestorer(entry),
            ) {
                itemsIndexed(section.items, key = { _, it -> it.id }) { i, item ->
                    val isEntry by remember(i) { androidx.compose.runtime.derivedStateOf { i == startIndex } }
                    // Cards left of the focused one (the remembered one, else what the view shows) are dimmed;
                    // keyed off focus, not scroll, so the dim lifts as soon as the card is chosen.
                    val peek by remember(i) {
                        androidx.compose.runtime.derivedStateOf { pinned && i < (focusedIndex.intValue.takeIf { it >= 0 } ?: startIndex) }
                    }
                    val focus = Modifier.focusMemory("${section.key}/${item.id}").then(if (isEntry) Modifier.focusRequester(entry) else Modifier)
                    val focused = {
                        if (item.id != handedOff) handedOff = null
                        focusedIndex.intValue = i
                        onFocused(item)
                        if (pinned) scope.launch { motion.moveTo(i, listState) }
                    }
                    if (item.id == com.finmax.ui.library.PickTileItem.id) com.finmax.ui.library.PickTile({ nav.push(Route.Pick) }, focus, onFocused = { focused() })
                    else if (genres) {
                        GenreTile(
                            item.name ?: "", genreArt[item.name], i,
                            onClick = { nav.push(Route.Genre(item.name ?: "", null)) },
                            onFocused = { focused() },
                            modifier = focus,
                        )
                    } else {
                        HomeCard(
                            item, repo, sizes,
                            openness = { motion.openness(i) },
                            peek = peek,
                            landscapeOnly = section.kind == RowKind.LANDSCAPE,
                            // Load the wide art ahead of the focus so it is there when the card opens.
                            preload = remember(i) {
                                androidx.compose.runtime.derivedStateOf { i == 0 || (if (focusedIndex.intValue >= 0) i - focusedIndex.intValue in -1..2 else i == startIndex) }
                            }.value,
                            onClick = { nav.open(item) },
                            onHold = item.cardMenu(nav, section.seeAll, section.key),
                            onFocused = { focused() },
                            modifier = focus.playKey(item, nav),
                        )
                    }
                }
                section.seeAll?.let { all ->
                    item(key = "all") {
                        val i = section.items.size
                        val isEntry by remember(i) { androidx.compose.runtime.derivedStateOf { i == startIndex } }
                        com.finmax.ui.components.SeeAllCard(
                            { nav.push(all) },
                            Modifier.focusMemory("${section.key}/all").then(if (isEntry) Modifier.focusRequester(entry) else Modifier)
                                .size(if (genres) 156.dp else sizes.restW, if (genres) 86.dp else sizes.restH)
                                .onFocusChanged {
                                    if (!it.isFocused) return@onFocusChanged
                                    focusedIndex.intValue = i
                                    onFocused(section.items.last())
                                    if (pinned) scope.launch { motion.moveTo(i, listState) }
                                },
                            focusedScale = 1f,
                        )
                    }
                }
            }
        }
        if (section.kind == RowKind.POSTER) RowInfo(section, focusedIndex, startIndex)
    }
}

/**
 * Netflix-style facts for the open card, under its row. Always there, also while another row has the focus
 * (dimmed with the row): left out, the space looked like something was missing, and without the space the
 * page jumped under the glide.
 */
@Composable
private fun RowInfo(section: HomeSection, focusedIndex: androidx.compose.runtime.IntState, startIndex: Int) {
    // On "See all" there is no title to tell about; the last one's facts keep the line's height, unseen.
    val title = section.items.getOrNull(focusedIndex.intValue.takeIf { it >= 0 } ?: startIndex)
    val item = title ?: section.items.lastOrNull() ?: return
    val shown = animateFloatAsState(if (title != null) 1f else 0f, tween(140), label = "rowInfo")
    Box(Modifier.graphicsLayer { alpha = shown.value }) {
        com.finmax.ui.components.FocusSwap(item, key = { it.id }) { CardInfo(it.live(), section.kind) }
    }
}

/** Resting and focused card sizes for a row. */
private class CardSizes(val restW: Dp, val restH: Dp, val openW: Dp, val openH: Dp)

private fun cardSizes(section: HomeSection): CardSizes = when (section.kind) {
    RowKind.POSTER -> {
        // Posters widen into landscape art at the same height.
        val h = 236.dp
        CardSizes(h * (2f / 3f), h, h * (16f / 9f), h)
    }
    // Landscape cards (Continue Watching, Next Up) are already wide: one even size, the focus ring marks the card.
    else -> CardSizes(288.dp, 162.dp, 288.dp, 162.dp)
}

/**
 * Netflix-style card. Poster rows show the poster and open into the title's landscape art (with its
 * logo) at the same height; landscape rows show the art and grow. The size change runs on the same
 * timing as the row's glide, so the focused card arrives at the row start fully open.
 */
@Composable
private fun HomeCard(
    loaded: BaseItemDto,
    repo: MediaRepository,
    size: CardSizes,
    openness: () -> Float,
    /** Cut off at the row's left edge: darkened, like the rows that aren't focused. */
    peek: Boolean,
    landscapeOnly: Boolean,
    preload: Boolean,
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = loaded.live()
    val context = LocalContext.current
    // Fixed-size requests: the card resizing must not make Coil reload the art each frame.
    fun request(url: String?) = url?.let { ImageRequest.Builder(context).data(it).size(coil3.size.Size.ORIGINAL).build() }
    val poster = remember(item.id) { if (landscapeOnly) null else request(repo.poster(item)) }
    val wide = remember(item.id) { request(repo.landscape(item, 720) ?: repo.backdrop(item, 720)) }
    // Thumb art usually has the title baked in; plain backdrops and episode stills get the show's logo.
    val thumb = item.type != BaseItemKind.EPISODE && item.imageTags?.containsKey(ImageType.THUMB) == true
    val logo = remember(item.id) { if (thumb) null else request(repo.logo(item, 500)) }
    val wideOnly = landscapeOnly || poster == null
    var focused by remember { mutableStateOf(false) }
    val lit = animateFloatAsState(if (peek) 0.32f else 1f, tween(120), label = "peek")
    // Video replaces the art once the card has held focus a moment. Unwatched episodes get none (spoilers).
    val resumeMs = (item.userData?.playbackPositionTicks ?: 0L) / 10_000
    val video = resumeMs > 0 || item.type != BaseItemKind.EPISODE
    // The preview is armed shortly after focus (not on every card a held key passes) so the video
    // loads during the dwell, and revealed at the end of it.
    val preview = LocalPreview.current
    LaunchedEffect(focused) {
        if (!focused) { preview?.clear(item.id); return@LaunchedEffect }
        if (preview == null || !video || handedOff == item.id) return@LaunchedEffect
        delay(VIDEO_ARM_MS)
        preview.show(item, resumeMs.takeIf { it > 0 })
        delay(VIDEO_DWELL_MS - VIDEO_ARM_MS)
        preview.reveal = true
    }
    androidx.compose.runtime.DisposableEffect(item.id) { onDispose { preview?.clear(item.id) } }
    Surface(
        onClick = {
            preview?.let { if (it.item?.id == item.id && it.reveal) it.carry = true }
            onClick()
        },
        onLongClick = onHold,
        modifier = modifier
            .layout { measurable, _ ->
                // Read only in layout and draw (never in composition), so the motion doesn't recompose cards.
                val t = openness()
                val w = lerp(size.restW, size.openW, t).roundToPx()
                val h = lerp(size.restH, size.openH, t).roundToPx()
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .graphicsLayer { alpha = lit.value }
            .onGloballyPositioned { if (focused) preview?.bounds = it.boundsInRoot() }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            },
        shape = ClickableSurfaceDefaults.shape(HomeCardShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Fm.Surface, focusedContainerColor = Fm.Surface, pressedContainerColor = Fm.Surface),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Fm.Focus), shape = HomeCardShape)),
        focusedScale = 1f,
    ) {
        if (poster != null) {
            AsyncImage(poster, item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (wide != null && (wideOnly || preload)) {
            // The wide art takes over early in the opening so the poster never visibly stretches.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (wideOnly) 1f else (openness() * 2.5f).coerceAtMost(1f) }) {
                AsyncImage(wide, item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
                if (logo != null) {
                    AsyncImage(
                        logo, item.name, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                        modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).fillMaxHeight(0.26f).fillMaxWidth(0.5f),
                    )
                } else if (landscapeOnly && !thumb) {
                    // Thumb art has the title painted in; anything else needs the name.
                    Text(
                        item.seriesName ?: item.name ?: "", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        } else if (poster == null) {
            Text(
                item.name ?: "", style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            )
        }
        if (landscapeOnly) {
            (timeLeft(item) ?: item.episodeLabel())?.let {
                Text(
                    it, style = MaterialTheme.typography.labelMedium, color = Fm.Text,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 12.dp, vertical = 12.dp),
                )
            }
        }
        item.progress?.let { ProgressStripe(it, Modifier.align(Alignment.BottomCenter)) }
    }
}

/** What Netflix shows under the focused card: facts and synopsis, or for an episode where you are in it. */
@Composable
private fun CardInfo(item: BaseItemDto, kind: RowKind) {
    Column(Modifier.padding(start = Fm.SafeH, bottom = 10.dp).width(560.dp)) {
        if (kind == RowKind.LANDSCAPE) {
            val episode = item.type == BaseItemKind.EPISODE
            Text((if (episode) item.seriesName else null) ?: item.name ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (episode) {
                Text(
                    listOfNotNull(item.episodeLabel(), item.name).joinToString("  "),
                    style = MaterialTheme.typography.labelMedium, color = Fm.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            val left = timeLeft(item)
            if (left != null) {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item.progress?.let { p -> Box(Modifier.width(160.dp).clip(CircleShape)) { ProgressStripe(p) } }
                    Text(left, style = MaterialTheme.typography.labelMedium, color = Fm.Text)
                }
            } else if (!episode) {
                MetaLine(metaParts(item) - listOfNotNull(item.officialRating), color = Fm.TextDim, badge = item.officialRating, modifier = Modifier.padding(top = 4.dp))
            }
        } else {
            MetaLine(metaParts(item) - listOfNotNull(item.officialRating), color = Fm.Text, badge = item.officialRating)
            // Always three lines tall, so the next row sits at the same distance whatever the synopsis length.
            Text(
                item.overview ?: "", style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim,
                minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

private fun timeLeft(item: BaseItemDto): String? {
    val total = item.runTimeTicks ?: return null
    val at = item.userData?.playbackPositionTicks?.takeIf { it > 0 } ?: return null
    return formatRuntime((total - at).coerceAtLeast(0) / 10_000) + " left"
}

@OptIn(ExperimentalTextApi::class)
private val CondensedFont = FontFamily(
    Font(
        R.font.bricolage_grotesque, weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800), FontVariation.Setting("opsz", 96f), FontVariation.width(75f)),
    ),
)

/** Each tile gets its own lettering, cycling through the cuts of the brand face, like Netflix's genre logos. */
private fun genreStyle(index: Int, long: Boolean): TextStyle {
    val k = if (long) 0.72f else 1f
    return when (index.mod(4)) {
        0 -> TextStyle(fontFamily = CondensedFont, fontWeight = FontWeight.ExtraBold, fontSize = 27.sp * k, lineHeight = 25.sp * k, letterSpacing = 0.5.sp)
        1 -> TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontSize = 23.sp * k, lineHeight = 22.sp * k, letterSpacing = (-0.5).sp)
        2 -> TextStyle(fontFamily = WideFont, fontWeight = FontWeight.Bold, fontSize = 14.sp * k, lineHeight = 17.sp * k, letterSpacing = 3.sp)
        else -> TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Medium, fontSize = 26.sp * k, lineHeight = 24.sp * k, letterSpacing = (-1).sp)
    }
}

/**
 * Genre tile: a title's art from that genre, softly blurred and darkened toward the centre so the
 * lettering reads, under a frosted sheen and hairline rim.
 */
@Composable
internal fun GenreTile(name: String, art: String?, index: Int, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = (if (com.finmax.ui.Device.touch) modifier.arrive(name) else modifier).width(156.dp).height(86.dp).onFocusChanged { if (it.isFocused) onFocused() },
        card = true,
        shape = ClickableSurfaceDefaults.shape(HomeCardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Fm.SurfaceHigh, contentColor = Fm.Text,
            focusedContainerColor = Fm.SurfaceHigh, focusedContentColor = Fm.Text,
            pressedContainerColor = Fm.SurfaceHigh,
            pressedContentColor = Fm.Text,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)), shape = HomeCardShape),
            focusedBorder = Border(BorderStroke(2.dp, Fm.Focus), shape = HomeCardShape),
        ),
        focusedScale = 1.06f,
    ) {
        if (art != null) com.finmax.ui.components.BlurredImage(art, 3.dp, Modifier.fillMaxSize(), across = 156.dp)
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Fm.Bg.copy(alpha = 0.3f))
                drawRect(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.12f)), radius = size.width * 0.6f))
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.Transparent), endY = size.height * 0.5f))
            },
        )
        val label = if (index.mod(4) == 3) name.lowercase() else name.uppercase()
        Text(
            label, style = genreStyle(index, name.length > 9), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 10.dp),
        )
    }
}

@Composable
private fun SlideInfo(item: BaseItemDto, repo: MediaRepository, right: Boolean) {
    val logo = remember(item.id) { repo.logo(item) }
    // On the right (mirrored art) everything hugs the right edge.
    val align = if (right) TextAlign.End else TextAlign.Start
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = if (right) Alignment.End else Alignment.Start) {
        Overline(listOfNotNull("Featured", typeLabel(item)).joinToString("  ·  "))
        Spacer(Modifier.height(12.dp))
        if (logo != null) {
            com.finmax.ui.components.TitleLogo(logo, item.name, 600.dp, 140.dp)
        } else {
            BigTitle(item.name ?: "", textAlign = align)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            listOfNotNull(item.genres?.take(3)?.joinToString(", ")?.takeIf { it.isNotEmpty() }, item.productionYear?.toString()).joinToString("  ·  "),
            style = MaterialTheme.typography.labelMedium, color = Fm.TextDim, textAlign = align,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            item.overview ?: "", style = MaterialTheme.typography.bodyLarge, color = Fm.TextDim,
            maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = align,
        )
        Spacer(Modifier.height(12.dp))
        RatingLine(item)
    }
}

/** Large expanded title for items without logo art; scales down for long names. [caps] are for a title's own name, not for headings. */
@Composable
fun BigTitle(name: String, modifier: Modifier = Modifier, maxLines: Int = 2, textAlign: TextAlign? = null, scale: Float = 1f, caps: Boolean = true) {
    val base = when {
        name.length <= 10 -> MaterialTheme.typography.displayLarge
        name.length <= 22 -> MaterialTheme.typography.displayMedium
        else -> MaterialTheme.typography.displaySmall
    }
    val style = if (scale == 1f) base else base.copy(fontSize = base.fontSize * scale, lineHeight = base.lineHeight * scale)
    Text(if (caps) name.uppercase() else name, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = textAlign, modifier = modifier)
}

/** ★★★½☆ 7.4 · 2h 35m · Ends 20:12 · PG-13 */
@Composable
fun RatingLine(item: BaseItemDto, modifier: Modifier = Modifier, ends: String? = null, /** The outlined tag at its end. */ tag: String? = item.officialRating) {
    val parts = mutableListOf<@Composable () -> Unit>()
    val (stars, critics) = com.finmax.ui.components.scores(item)
    stars?.let { r ->
        parts += {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                val halves = Math.round(r).toInt() // 0..10 half-stars
                repeat(5) { i ->
                    val icon = when {
                        halves >= (i + 1) * 2 -> Icons.Filled.Star
                        halves == i * 2 + 1 -> Icons.AutoMirrored.Filled.StarHalf
                        else -> Icons.Filled.StarBorder
                    }
                    Icon(icon, null, Modifier.size(13.dp), tint = Fm.Mist)
                }
                Text("  %.1f".format(r), style = MaterialTheme.typography.labelMedium, color = Fm.Text)
            }
        }
    }
    critics?.let { parts += { com.finmax.ui.components.Tomatoes(it, Fm.Text) } }
    val runtime = item.runTimeTicks?.takeIf { it >= 600_000_000 }?.let { formatRuntime(it / 10_000) }
        ?: item.childCount?.takeIf { item.type == BaseItemKind.SERIES }?.let { "$it Season${if (it == 1) "" else "s"}" }
    runtime?.let {
        parts += { Text(it, style = MaterialTheme.typography.labelMedium, color = Fm.Text) }
        if (ends != null) parts += { Text(ends, style = MaterialTheme.typography.labelMedium, color = Fm.TextDim) }
    }
    com.finmax.ui.components.FactLine(parts, modifier, tag = tag?.let { { com.finmax.ui.components.Badge(it) } })
}

internal fun typeLabel(item: BaseItemDto) = when (item.type) {
    BaseItemKind.MOVIE -> "Movie"
    BaseItemKind.SERIES -> "Series"
    BaseItemKind.EPISODE -> "Episode"
    BaseItemKind.BOX_SET -> "Collection"
    else -> null
}

@Composable
fun metaParts(item: BaseItemDto): List<String> = listOfNotNull(
    when (item.type) {
        BaseItemKind.MOVIE -> "Movie"
        BaseItemKind.SERIES -> "Series"
        BaseItemKind.EPISODE -> item.parentIndexNumber?.let { s -> "S$s:E${item.indexNumber ?: "?"}" }
        BaseItemKind.BOX_SET -> "Collection"
        else -> null
    },
    item.genres?.firstOrNull(),
    item.productionYear?.toString(),
    item.runTimeTicks?.takeIf { it >= 600_000_000 }?.let { formatRuntime(it / 10_000) },
    item.childCount?.takeIf { item.type == BaseItemKind.SERIES }?.let { "$it Season${if (it == 1) "" else "s"}" },
    item.officialRating,
) + com.finmax.ui.components.scores(item).texts()

fun formatRuntime(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}
