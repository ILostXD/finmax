package com.finmax.ui.discover

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.finmax.FinmaxApp
import com.finmax.data.OnTheWay
import com.finmax.data.Past
import com.finmax.data.SeerrItem
import com.finmax.data.withDashes
import com.finmax.ui.Device
import com.finmax.ui.LocalEntry
import com.finmax.ui.LocalNav
import com.finmax.ui.Route
import com.finmax.ui.components.BackButton
import com.finmax.ui.components.BakedGlass
import com.finmax.ui.components.CardStyle
import com.finmax.ui.components.FocusSwap
import com.finmax.ui.components.FocusTile
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.HeldRowMs
import com.finmax.ui.components.HeroArt
import com.finmax.ui.components.HeroSlide
import com.finmax.ui.components.NoAutoScroll
import com.finmax.ui.components.PlayButton
import com.finmax.ui.components.RowGlide
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.SectionTitle
import com.finmax.ui.components.SeeAllCard
import com.finmax.ui.components.SkeletonRow
import com.finmax.ui.components.TitleLogo
import com.finmax.ui.components.TouchBrowse
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.posterWidth
import com.finmax.ui.components.rememberEdgeScroll
import com.finmax.ui.components.rememberHeroPicture
import com.finmax.ui.components.rowsListState
import com.finmax.ui.entryState
import com.finmax.ui.home.BigTitle
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private class RequestsState : ScreenState() {
    val list = rowsListState()
    /** The titles behind the keys, for their pictures and pages. */
    val titles = mutableStateMapOf<String, SeerrItem>()
    /** What HolyArrs is downloading, also for others. */
    val server = mutableStateListOf<OnTheWay>()
    var focused by mutableStateOf<String?>(null)
    /** The title of the row with the focus: rows come and go above it. */
    var row by mutableStateOf<String?>(null)
    /** The downloads were asked for once: only then is it clear what the page starts with. */
    var ready by mutableStateOf(false)
    private val asked = HashSet<String>()

    fun find(keys: List<String>) = keys.filter { asked.add(it) }.forEach { key ->
        scope.launch {
            runCatching { FinmaxApp.instance.holyArrs.discover.title(key) }.onSuccess { t -> if (t != null) titles[key] = t.pictured() }.onFailure { asked -= key }
        }
    }
}

/** With a wide picture in any case: the library's where HolyArrs has none, else the poster. */
private suspend fun SeerrItem.pictured(): SeerrItem {
    if (backdropPath != null) return this
    val repo = FinmaxApp.instance.repo
    val own = jellyfinId?.let { id -> runCatching { repo.backdrop(repo.item(java.util.UUID.fromString(id.withDashes()))) }.getOrNull() }
    return copy(backdropPath = own ?: posterPath)
}

/** One title on the page: on its [way], or how it ended ([past]). */
private class Asked(val id: String, val key: String, val name: String, val way: OnTheWay? = null, val past: Past? = null, val note: String? = null, val title: SeerrItem? = null) {
    val here get() = past?.what?.good == true
    /** The next day it comes out somewhere. */
    val out: LocalDate? = listOfNotNull(way?.outAt?.let(::local), day(title?.inCinemas), day(title?.atHome)).filter { it >= LocalDate.now() }.minOrNull()
    private val shown = day(title?.inCinemas)?.let { it < LocalDate.now() } == true
    /** Below its poster. */
    val caption get() = when {
        past != null -> if (past.what.good) day(past.at) else past.what.text
        way!!.notOut -> out?.let(::date) ?: if (shown) "In cinemas now" else "No date yet"
        else -> way.words.substringBefore(". ")
    }
    /** Beside its name, where there is room for a sentence. */
    val sentence get() = when {
        past != null -> if (past.what.good) "${past.what.text} since ${day(past.at).lowercase().replace(" days ago", " days").let { d -> if (d.endsWith("days")) "$d now" else d }}" else past.what.text
        way!!.notOut -> out?.let { (if (it == day(title?.inCinemas)) "In cinemas " else "Comes out ") + date(it).replaceFirstChar { c -> if (c.isUpperCase()) c.lowercaseChar() else c } }
            ?: if (shown) "In cinemas now, not out for home yet" else "Not out yet"
        else -> way.left ?: way.stage
    }
}

private class Shelf(val title: String, val items: List<Asked>, val wide: Boolean = false)

/**
 * Everything asked of HolyArrs. Colour means it is here: a title still to come is grey, and one being
 * downloaded gets its colour from left to right as it arrives, so its picture is the progress bar.
 */
@Composable
fun RequestsScreen() {
    val app = FinmaxApp.instance
    val nav = LocalNav.current
    val entry = LocalEntry.current
    val state = entryState { RequestsState() }
    suspend fun downloads() = runCatching { app.holyArrs.arrivals.downloads(app.holyArrs.canManage) }
        .onSuccess { state.server.clear(); state.server += it }
        .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    LaunchedEffect(state) {
        app.arrivals.refresh()
        while (true) {
            if (app.link.open.value) downloads()
            state.ready = true
            delay(5_000)
        }
    }
    val own = app.arrivals.onTheWay
    val mine = own.map { it.key }.toSet()
    fun asked(w: OnTheWay): Asked {
        val copy = w.copy || state.titles[w.key]?.let { it.isMovie && it.jellyfinId != null } == true
        return Asked("w/${w.key}/${w.name}/${w.copy}", w.key, w.name, w, note = if (copy) "New copy" else if (w.key !in mine) "Not one of your requests" else null, title = state.titles[w.key])
    }
    // A download of one's own is in both lists; its own entry knows more.
    val others = if (!app.arrivals.looked) emptyList() else state.server.filter { s -> own.none { it.key == s.key && (it.progress != null || it.moving) } }.distinctBy { it.key + it.name }
    val going = own.filter { it.moving || it.progress != null } + others
    val waiting = own.filter { o -> !o.moving && o.progress == null && others.none { it.key == o.key } }
    val shelves = listOf(
        Shelf("Downloading", going.map(::asked), wide = true),
        Shelf("Being looked for", waiting.filter { !it.notOut }.map(::asked)),
        Shelf("Lately", app.arrivals.recent.map { Asked("p/${it.what.key}/${it.what.name}/${it.at}", it.what.key, it.what.name, past = it) }),
        Shelf("Still to come out", waiting.filter { it.notOut }.map(::asked).sortedBy { it.out ?: LocalDate.MAX }),
    ).map { Shelf(it.title, it.items.distinctBy { a -> a.id }, it.wide) }.filter { it.items.isNotEmpty() }
    val all = shelves.flatMap { it.items }
    LaunchedEffect(all.map { it.key }) { state.find(all.map { it.key }.distinct()) }
    // What arrived moves to another row: the focus goes to its neighbour.
    val before = remember { arrayOf(emptyList<String>()) }
    LaunchedEffect(all.map { it.id }) { val now = all.map { it.id }; if (now.isNotEmpty()) entry.follow(before[0], now); before[0] = now }

    val loading = !app.arrivals.looked || !state.ready
    val opening = remember { booleanArrayOf(false) }
    val scope = rememberCoroutineScope()
    fun open(a: Asked) {
        if (opening[0]) return
        opening[0] = true
        scope.launch {
            // Asked again: it may have arrived since, and then it opens in the library.
            val t = runCatching { app.holyArrs.discover.title(a.key) }.getOrNull() ?: state.titles[a.key]
            opening[0] = false
            if (t != null && nav.top === entry) nav.openSeerr(t)
        }
    }
    val everything = { nav.push(Route.SeerrRow("Your requests", "requests")) }
    if (Device.touch) Touch(state, shelves, loading, ::open, everything) { downloads(); app.arrivals.look() } else Tv(state, if (loading) emptyList() else shelves, loading, ::open, everything)
}

/** By finger: what matters most now fills the top, the rest are rows of posters under it. */
@Composable
private fun Touch(state: RequestsState, shelves: List<Shelf>, loading: Boolean, open: (Asked) -> Unit, everything: () -> Unit, refresh: suspend () -> Unit) {
    // The top belongs to what is moving; without that, to what has just arrived, and then to what comes next.
    val top = shelves.firstOrNull { it.wide }?.items
        ?: shelves.flatMap { it.items }.filter { it.here }.take(5).ifEmpty { shelves.lastOrNull()?.items.orEmpty().take(5) }
    val slides = (if (loading) emptyList() else top).map { a ->
        val t = state.titles[a.key]
        HeroSlide(
            key = a.id, art = null, overline = if (a.way?.progress != null || a.way?.moving == true) "Downloading" else if (a.here) "Ready to watch" else "Requested", title = a.name, logo = t?.logo,
            facts = listOfNotNull(a.note), badge = null, overview = t?.overview.orEmpty(),
            picture = { m -> Arriving(t?.let { if (Device.narrow) it.poster?.replace("/w342/", "/w780/") else it.backdrop }, a, m) }, onClick = { open(a) },
        ) {
            if (a.here) PlayButton("Watch now", { open(a) }) else HowFar(a, MaterialTheme.typography.displayMedium)
        }
    }
    TouchBrowse(Route.Discover, state.list, slides, loading, refresh = refresh, bar = {
        Row(Modifier.padding(start = Fm.SafeH, top = Device.top + 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            BackButton()
            Text("Requests", style = MaterialTheme.typography.titleLarge)
        }
    }) {
        if (loading) items(2) { SkeletonRow(CardStyle.POSTER, 7) }
        else if (shelves.isEmpty()) item(key = "none") { Nothing(Modifier.padding(horizontal = Fm.SafeH, vertical = 24.dp)) }
        if (!loading) shelves.filter { !it.wide }.forEach { shelf -> item(key = shelf.title) { Column { SectionTitle(shelf.title); Posters(shelf, state, open) } } }
        if (!loading) item(key = "all") { GhostButton("All requests", everything, Modifier.padding(start = Fm.SafeH, top = 18.dp)) }
    }
}

/** On the TV the focused title fills the screen behind its name, over the rows, as in Discover. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Tv(state: RequestsState, shelves: List<Shelf>, loading: Boolean, open: (Asked) -> Unit, everything: () -> Unit) {
    val scope = rememberCoroutineScope()
    val glide = remember { RowGlide(state.list) }
    val stepped = remember { longArrayOf(0L) }
    val all = shelves.flatMap { it.items }
    val focused = all.firstOrNull { it.id == state.focused } ?: all.firstOrNull()
    val art = rememberHeroPicture(focused?.let { state.titles[it.key]?.backdropMedium }, emptyList(), BakedGlass.Rows, restMs = 260)
    val here = shelves.indexOfFirst { it.title == state.row }.coerceAtLeast(0)
    LaunchedEffect(here, shelves.size) { if (state.row != null && state.list.firstVisibleItemIndex != here) glide.to(here) }
    Box(Modifier.fillMaxSize().background(Fm.Bg)) {
        HeroArt(art, mirrored = false, direction = 0)
        Text("Requests", style = MaterialTheme.typography.titleLarge, color = Fm.TextDim, modifier = Modifier.padding(start = Fm.SafeH, top = Fm.SafeV))
        if (!loading && shelves.isEmpty()) Column(Modifier.padding(start = Fm.SafeH, top = 150.dp).width(460.dp), Arrangement.spacedBy(22.dp)) {
            Nothing(Modifier)
            GhostButton("All requests", everything, Modifier.focusMemory("all", initial = true))
        }
        FocusSwap(focused, Modifier.padding(start = Fm.SafeH, top = 62.dp), key = { it?.id }) { a ->
            Column(Modifier.width(620.dp).height(158.dp), Arrangement.spacedBy(12.dp, Alignment.Bottom)) {
                if (a == null) return@Column
                state.titles[a.key]?.logo?.let { TitleLogo(it, a.name, 320.dp, 84.dp) } ?: BigTitle(a.name, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    HowFar(all.firstOrNull { it.id == a.id } ?: a, MaterialTheme.typography.displaySmall)
                    a.note?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Fm.Accent) }
                }
            }
        }
        // A list with a cache window crashes when its last item goes (foundation's CacheWindowLogic), so it goes as a whole.
        if (loading || shelves.isNotEmpty()) CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
            LazyColumn(
                state = state.list, contentPadding = PaddingValues(bottom = 360.dp),
                modifier = Modifier.fillMaxSize().padding(top = 226.dp).onPreviewKeyEvent { e ->
                    val k = e.nativeKeyEvent
                    val down = k.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    if (k.action != KeyEvent.ACTION_DOWN || !down && k.keyCode != KeyEvent.KEYCODE_DPAD_UP) false
                    else k.repeatCount > 0 && k.eventTime - stepped[0] < HeldRowMs || here == if (down) shelves.lastIndex else 0
                },
            ) {
                if (loading) { item { SkeletonRow(CardStyle.LANDSCAPE, 4) }; item { SkeletonRow(CardStyle.POSTER, 7) } }
                itemsIndexed(shelves, key = { _, s -> s.title }) { i, shelf ->
                    val lit by animateFloatAsState(if (here == i) 1f else 0.32f, tween(240), label = "lit")
                    Column(Modifier.graphicsLayer { alpha = lit }) {
                        SectionTitle(shelf.title)
                        val seen = { a: Asked? ->
                            if (a != null) state.focused = a.id
                            if (state.row != shelf.title || state.list.firstVisibleItemIndex != i) {
                                state.row = shelf.title
                                stepped[0] = android.os.SystemClock.uptimeMillis()
                                scope.launch { glide.to(i) }
                            }
                        }
                        Posters(shelf, state, open, all.firstOrNull()?.id, seen, everything.takeIf { i == shelves.lastIndex })
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Posters(shelf: Shelf, state: RequestsState, open: (Asked) -> Unit, first: String? = null, seen: (Asked?) -> Unit = {}, everything: (() -> Unit)? = null) =
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberEdgeScroll()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(Fm.CardGap),
            modifier = Modifier.focusRestorer(),
        ) {
            itemsIndexed(shelf.items, key = { _, a -> a.id }) { _, a ->
                val card = Modifier.focusMemory(a.id, initial = a.id == first)
                val title = state.titles[a.key]
                if (shelf.wide) FocusTile({ open(a) }, card.size(268.dp, 151.dp), onFocused = { seen(a) }) {
                    Arriving(title?.backdropMedium, a, Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Fm.Bg.copy(alpha = 0.85f))))
                    Text(a.name, style = MaterialTheme.typography.titleSmall, color = Fm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
                } else Column(Modifier.width(posterWidth(128.dp))) {
                    FocusTile({ open(a) }, card.fillMaxWidth().aspectRatio(2f / 3f), onFocused = { seen(a) }) {
                        if (title?.poster == null) Text(a.name, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(8.dp))
                        Arriving(title?.poster, a, Modifier.fillMaxSize())
                    }
                    Text(a.caption, style = MaterialTheme.typography.labelMedium, color = Fm.TextDim, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                }
            }
            if (everything != null) item(key = "all") {
                SeeAllCard(everything, Modifier.focusMemory("all").width(128.dp).aspectRatio(2f / 3f).onFocusChanged { if (it.isFocused) seen(null) })
            }
        }
    }

/** The picture of [a]: grey until it is here, in colour as far as it has been downloaded. */
@Composable
private fun Arriving(url: String?, a: Asked, modifier: Modifier) {
    if (a.here) return AsyncImage(url, a.name, contentScale = ContentScale.Crop, modifier = modifier)
    val target = a.way?.progress?.toFloat() ?: 0f
    var drawn by remember(a.id) { mutableStateOf(false) }
    LaunchedEffect(url) { drawn = url != null }
    // Once, when the page opens, the colour runs in up to where it is; after that it creeps on.
    val part by animateFloatAsState(if (drawn) target else 0f, tween(1_100, easing = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)), label = "arriving")
    Box(modifier) {
        AsyncImage(url, a.name, contentScale = ContentScale.Crop, colorFilter = Grey, modifier = Modifier.fillMaxSize())
        if (target > 0f) AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().drawWithContent {
            val x = size.width * part
            clipRect(right = x) { this@drawWithContent.drawContent() }
            if (part < 1f && url != null) {
                // The edge glows, and fades out downwards, where a name or a number stands on the picture.
                val glow = minOf(size.width * 0.22f, 90.dp.toPx())
                val fade = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.75f), 0.45f to Color.White.copy(alpha = 0.6f), 0.72f to Color.Transparent)
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Fm.Accent.copy(alpha = 0.32f)), x - glow, x), Offset(x - glow, 0f), Size(glow, size.height))
                drawRect(fade, Offset(x - 0.75.dp.toPx(), 0f), Size(1.5.dp.toPx(), size.height))
            }
        })
    }
}

private val Grey = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f); timesAssign(ColorMatrix().apply { setToScale(0.62f, 0.62f, 0.62f, 1f) }) })

/** "43%" large, and what is left beside it; only words where there is nothing to count. */
@Composable
private fun HowFar(a: Asked, number: TextStyle) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    a.way?.progress?.takeIf { it < 1.0 }?.let { Text("${(it * 100).toInt()}%", style = number.copy(fontFeatureSettings = "tnum"), color = Fm.Text) }
    Text(a.sentence, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), color = Fm.TextDim)
}

@Composable
private fun Nothing(modifier: Modifier) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    Text("Nothing on its way", style = MaterialTheme.typography.headlineMedium)
    Text("Request something in Discover, or replace a bad copy, and you can watch it arrive here.", style = MaterialTheme.typography.bodyLarge, color = Fm.TextDim)
}

private fun local(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

private fun day(at: Long): String {
    val days = ChronoUnit.DAYS.between(local(at), LocalDate.now())
    return when { days <= 0 -> "Today"; days == 1L -> "Yesterday"; else -> "$days days ago" }
}

private fun day(date: String?): LocalDate? = date?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

private fun date(on: LocalDate): String {
    val days = ChronoUnit.DAYS.between(LocalDate.now(), on)
    return when { days == 0L -> "Today"; days == 1L -> "Tomorrow"; days <= 30 -> "In $days days"; else -> on.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) }
}
