package com.finmax.ui.discover

import androidx.compose.animation.animateContentSize
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.finmax.FinmaxApp
import com.finmax.data.SeerrDetails
import com.finmax.data.SeerrItem
import com.finmax.data.SeerrPerson
import com.finmax.data.seerrStatusLabel
import com.finmax.data.withDashes
import com.finmax.ui.LocalNav
import com.finmax.ui.components.texts
import com.finmax.ui.components.scores
import com.finmax.ui.components.Badge
import com.finmax.ui.components.FocusTile
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.GlassBackdrop
import com.finmax.ui.components.Ic
import com.finmax.ui.components.MetaLine
import com.finmax.ui.components.NoAutoScroll
import com.finmax.ui.components.Overline
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.PopoverItem
import com.finmax.ui.components.SectionTitle
import com.finmax.ui.components.Wordmark
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.friendlyError
import com.finmax.ui.components.popoverBlur
import com.finmax.ui.home.BigTitle
import com.finmax.ui.library.SidePanel
import com.finmax.ui.components.arrive
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.launch

/**
 * A Discover title's page, laid out like a movie's details page: the art full screen with the
 * facts, then Cast and More like this. Requesting always goes through a confirm panel (with a
 * season picker for shows), so a stray OK never asks Seerr for anything.
 */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SeerrTitleScreen(item: SeerrItem, requestNow: Boolean = false) {
    val seerr = FinmaxApp.instance.discover
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val entry = com.finmax.ui.LocalEntry.current
    var details by remember { mutableStateOf<SeerrDetails?>(null) }
    val similar = remember { mutableStateListOf<SeerrItem>() }
    // What is still being asked for stands there as a skeleton; what turned out not to exist leaves no gap.
    var looking by remember { mutableStateOf(true) }
    var matching by remember { mutableStateOf(true) }
    // Movies request on the press (Cancel request sits next to it); shows still pick their seasons first.
    var asking by remember { mutableStateOf(requestNow && !item.isMovie) }
    var requestId by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun reload() {
        // Fresh status (the list may predate a request made elsewhere) and the page's extra facts.
        runCatching { seerr.details(item) }.onSuccess {
            details = it
            requestId = it.requestId
            SeerrRequests.status[item.key] = it.status
        }
    }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            runCatching { block() }.onFailure { error = friendlyError(it) }
            reload() // Seerr may have approved it on the spot, or reset it after a cancel
            busy = false
        }
    }
    fun requestMovie() = act {
        requestId = seerr.request(item)
        SeerrRequests.status[item.key] = 2
        FinmaxApp.instance.arrivals.asked()
    }
    fun cancelRequest() = requestId?.let { id ->
        act {
            seerr.cancelRequest(id, details?.mediaId)
            SeerrRequests.status[item.key] = 1
            requestId = null
        }
    }
    LaunchedEffect(item.key) {
        launch {
            reload()
            looking = false
            if (requestNow && item.isMovie && SeerrRequests.of(item) <= 1) requestMovie()
        }
        launch { runCatching { seerr.similar(item) }.onSuccess { similar += it.take(20) }; matching = false }
    }
    val coming = FinmaxApp.instance.arrivals.of(item.key)
    // It has just arrived: the page learns where it is, so it can be watched from here.
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(coming.isEmpty()) { if (coming.isNotEmpty()) waited = true else if (waited) reload() }
    val status = SeerrRequests.of(item)
    val d = details
    val list = rememberLazyListState()
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    fun Modifier.snap(index: Int) = onFocusChanged { if (it.hasFocus) scope.launch { list.animateScrollToItem(index) } }
    // Scrolled past the header, the picture darkens and melts into the glass, as on a movie's page.
    val scrolled by remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 160 } }
    val dim by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 0.45f else 0f, androidx.compose.animation.core.tween(600), label = "dim")
    val frost by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, androidx.compose.animation.core.tween(600), label = "frost")
    val libraryId = (d?.jellyfinId ?: item.jellyfinId)?.let { runCatching { java.util.UUID.fromString(it.withDashes()) }.getOrNull() }

    val watchable = libraryId != null && status >= 4

    val touch = com.finmax.ui.Device.touch
    // The button below names every other status itself.
    val tags = listOfNotNull(d?.certification, if (watchable) seerrStatusLabel(status) else null)
    // Where the logo is still to come, all the words wait for it and rise together, instead of some of them jumping in late.
    val waiting = looking && seerr.hasLogos
    val overview = item.overview.ifBlank { d?.overview.orEmpty() }
    /** On the TV the whole text opens beside the page. */
    var cut by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    val words = @Composable {
        Column(Modifier.width(640.dp)) {
            val logo = item.logo ?: d?.logo
            when {
                logo != null -> com.finmax.ui.components.TitleLogo(logo, item.title, 420.dp, 104.dp, Modifier.arrive("logo"))
                // The name standing in for the logo would jump into another shape.
                waiting -> com.finmax.ui.components.Bone(Modifier.size(if (com.finmax.ui.Device.narrow) 260.dp else 380.dp, 84.dp), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                else -> BigTitle(item.title, Modifier.arrive("name"), maxLines = if (touch) 3 else 2, scale = if (com.finmax.ui.Device.narrow) 0.85f else 1.2f)
            }
            // Capitals leave room under the text that a logo doesn't.
            Spacer(Modifier.height(if (logo != null) 14.dp else 4.dp))
            val own = com.finmax.ui.Device.narrow && tags.size > 1 // several tags have a line of their own on a phone
            if (waiting) com.finmax.ui.components.Bone(Modifier.padding(vertical = 5.dp).size(250.dp, 12.dp))
            else com.finmax.ui.components.WrapRow(Modifier.arrive("rating"), lineGap = 8.dp) {
                MetaLine(
                    scores(item, item.rating ?: d?.rating).texts() + listOfNotNull(
                        item.year,
                        d?.runtimeMin?.takeIf { item.isMovie }?.let { if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m" },
                        d?.seasons?.size?.takeIf { it > 0 }?.let { if (it == 1) "1 season" else "$it seasons" },
                    ) + d?.genres.orEmpty().take(2),
                    color = Fm.Text, badge = tags.firstOrNull().takeIf { !own },
                )
                if (!own) tags.drop(1).forEach { Badge(it) }
            }
            if (own) com.finmax.ui.components.WrapRow(Modifier.arrive("tags").padding(top = 10.dp), gap = 8.dp, lineGap = 8.dp) { tags.forEach { Badge(it) } }
            d?.tagline?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Fm.Text, modifier = Modifier.arrive("tagline").padding(top = 12.dp)) }
                ?: if (looking) com.finmax.ui.components.Bone(Modifier.padding(top = 16.dp).size(230.dp, 16.dp)) else Unit
            if (overview.isNotBlank() && !waiting) com.finmax.ui.components.LongText(
                overview, 4, Modifier.arrive("overview").padding(top = 6.dp).width(580.dp).then(if (touch) Modifier.animateContentSize() else Modifier), onCut = { cut = it },
            ) else if (looking) com.finmax.ui.components.BoneLines(1f, 0.96f, 0.6f, modifier = Modifier.padding(top = 14.dp).width(580.dp))
            val facts = listOfNotNull(
                d?.director?.let { "Director" to it },
                d?.cast?.takeIf { it.isNotEmpty() }?.let { c -> "Starring" to c.take(3).joinToString("  ·  ") { it.name } },
            )
            if (looking) com.finmax.ui.components.BoneFacts(Modifier.padding(top = 18.dp))
            if (facts.isNotEmpty()) com.finmax.ui.components.FactRow(facts, Modifier.arrive("facts").padding(top = 14.dp), max = 380.dp)
        }
    }
    val actions = @Composable {
        com.finmax.ui.components.WrapRow(Modifier.arrive("actions"), gap = 12.dp) {
            val first = Modifier.focusMemory("primary", initial = true)
            when {
                watchable -> {
                    com.finmax.ui.components.PlayButton("Watch now", { nav.push(com.finmax.ui.Route.Detail(libraryId!!)) }, first)
                    // A show that's only partly here can still ask for the missing seasons.
                    if (status == 4 && !item.isMovie) GhostButton("Request more", { asking = true }, icon = Ic.Add)
                }
                else -> {
                    // One button whose label follows the status, so requesting doesn't drop the focus.
                    val open = status <= 1
                    PillButton(
                        if (open) (if (item.isMovie) "Request" else "Request…") else requestLabel(status) ?: "", // the line below says how far it is
                        { if (open) { if (item.isMovie) requestMovie() else asking = true } },
                        icon = if (open) Ic.Add else if (status >= 4) Ic.CheckCircle else Ic.Clock,
                        primary = open, modifier = first, // not disabled while busy: a disabled button would lose the focus
                    )
                    if (status in 2..3 && requestId != null) GhostButton("Cancel request", { cancelRequest() }, modifier = Modifier.focusMemory("cancel"))
                    if (status == 4 && !item.isMovie) GhostButton("Request more", { asking = true }, icon = Ic.Add)
                }
            }
            if (cut) GhostButton("Read more", { reading = true }, Modifier.focusMemory("read"))
            val note = error ?: "Waiting for approval in ${seerr.label}.".takeIf { status == 2 && coming.isEmpty() }
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (error != null) Fm.Error else Fm.TextDim) }
        }
        if (coming.isNotEmpty()) Column(Modifier.arrive("coming")) { com.finmax.ui.components.ArrivalLines(coming) }
    }
    val rows = @Composable {
        if (!d?.cast.isNullOrEmpty()) {
            val all = { nav.push(com.finmax.ui.Route.SeerrCast(d!!.cast)) }.takeIf { d!!.cast.size > 9 }
            SectionTitle("Cast", Modifier.arrive("cast"), onOpen = all)
            LazyRow(
                contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(Fm.CardGap),
                modifier = Modifier.focusRestorer(),
            ) { items(d!!.cast, key = { "${it.id}/${it.role}" }) { p -> PersonCard(p, Modifier.focusMemory("p/${p.id}/${p.role}")) { nav.push(com.finmax.ui.Route.SeerrPerson(p)) } }
                if (all != null && !com.finmax.ui.Device.touch) item(key = "all") { com.finmax.ui.components.SeeAllCard(all, Modifier.focusMemory("cast/all").width(92.dp).aspectRatio(2f / 3f)) }
            }
        }
        if (looking) com.finmax.ui.components.SkeletonRow(com.finmax.ui.components.CardStyle.POSTER, 9, captioned = true, cardWidth = 92.dp)
        if (matching) com.finmax.ui.components.SkeletonRow(com.finmax.ui.components.CardStyle.POSTER, 8, cardWidth = com.finmax.ui.components.posterWidth(116.dp))
        if (similar.isNotEmpty()) SeerrRow("More like this", similar, "sim", "More like ${item.title}")
    }

    // The trailer plays in the picture, as the film does on a library title's page.
    val context = androidx.compose.ui.platform.LocalContext.current
    val video = !touch || remember { com.finmax.ui.detail.mayPlayHere(context) }
    var quiet by remember { mutableStateOf(touch && com.finmax.ui.detail.shouldStayQuiet(context)) }
    var showing by remember { mutableStateOf(false) }
    val away by remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 700 } }
    val trailer = @Composable {
        if (video) com.finmax.ui.components.TrailerVideo(
            item, playing = !(if (touch) away else scrolled) && !asking && !reading && nav.menu == null && nav.send == null, muted = quiet, onShown = { showing = it },
        )
    }

    Box(Modifier.fillMaxSize()) {
        if (touch) Box(Modifier.fillMaxSize().popoverBlur(asking)) { com.finmax.ui.components.TouchTitlePage(item.backdrop, list, refresh = { reload() }, film = trailer, corner = {
            com.finmax.ui.detail.SoundButton(showing && !away, quiet) { quiet = false }
        }, head = {
            words()
            Spacer(Modifier.height(20.dp))
            actions()
        }) { item(key = "more") { Column { rows() } } } }
        else Box(Modifier.fillMaxSize().popoverBlur(asking || reading, if (reading) com.finmax.ui.components.ReadWidth else 390.dp)) {
            GlassBackdrop(item.backdrop, soft = item.backdropSmall, dim = dim, live = true, frost = frost, sharp = { trailer() })
            CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
                LazyColumn(state = list, contentPadding = PaddingValues(bottom = 40.dp), modifier = Modifier.fillMaxSize()) {
                    item(key = "head") {
                        Column(
                            Modifier.height(screenHeight).fillMaxWidth().padding(start = Fm.SafeH, end = Fm.SafeH, top = Fm.SafeV, bottom = 34.dp).snap(0),
                        ) {
                            Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                                Wordmark(20.dp, Modifier.padding(bottom = com.finmax.ui.components.LogoLift))
                                Spacer(Modifier.width(26.dp))
                                if (!waiting) Overline(
                                    listOfNotNull("Discover", if (item.isMovie) "Movies" else "Shows", d?.genres?.firstOrNull()).joinToString("   /   "),
                                    color = Fm.TextDim, modifier = Modifier.arrive("path"),
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            words()
                            Spacer(Modifier.height(22.dp))
                            actions()
                        }
                    }
                    // Cast and More like this share one screen, so moving between them never shifts the page.
                    if (!d?.cast.isNullOrEmpty() || similar.isNotEmpty() || looking || matching) item(key = "more") {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides com.finmax.ui.components.rememberEdgeScroll()) {
                            Column(Modifier.snap(1).padding(top = 6.dp)) {
                                rows()
                            }
                        }
                    }
                }
            }
        }
        if (reading) {
            BackHandler {
                reading = false
                scope.launch { kotlinx.coroutines.delay(50); entry.focusKey = "read"; entry.refocus() } // the panel's focus falls to Request as it goes
            }
            com.finmax.ui.components.ReadPanel(item.title, overview)
        }
        if (asking) {
            BackHandler { asking = false }
            RequestPanel(item, d, onCancel = { asking = false }) { id ->
                asking = false
                SeerrRequests.status[item.key] = 2
                requestId = id
                FinmaxApp.instance.arrivals.asked()
                scope.launch { reload() }
            }
        }
    }
}

/** A row of Discover titles on a title's page; [all] names the page it opens into. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SeerrRow(title: String, items: List<SeerrItem>, key: String, all: String) {
    val nav = LocalNav.current
    val page = com.finmax.ui.Route.SeerrRow(all, "similar", items).takeIf { com.finmax.ui.components.moreThanFits(items.size, false) }
    val open = page?.let { { nav.push(it) } }
    SectionTitle(title, Modifier.arrive(title), onOpen = open)
    LazyRow(
        contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(Fm.CardGap),
        modifier = Modifier.focusRestorer(),
    ) {
        items(items, key = { it.key }) { s ->
            SeerrCard(
                s, Modifier.width(com.finmax.ui.components.posterWidth(116.dp)).aspectRatio(2f / 3f).focusMemory("$key/${s.key}").let { if (com.finmax.ui.Device.touch) it else it.arrive(s.key) }, onFocus = {},
                onHold = { nav.menu = com.finmax.ui.components.CardMenu(seerr = s, seeAll = page) },
            ) { nav.openSeerr(s) }
        }
        if (open != null && !com.finmax.ui.Device.touch) item(key = "all") { com.finmax.ui.components.SeeAllCard(open, Modifier.focusMemory("$key/all").width(116.dp).aspectRatio(2f / 3f)) }
    }
}

@Composable
fun SeerrCastScreen(people: List<SeerrPerson>) {
    val nav = LocalNav.current
    com.finmax.ui.library.GridPage("Cast", 104.dp, com.finmax.ui.entryState { androidx.compose.foundation.lazy.grid.LazyGridState() }) {
        items(people.size, key = { "${people[it].id}/${people[it].role}" }) { i ->
            PersonCard(people[i], Modifier.focusMemory("p/${people[i].id}/${people[i].role}", initial = i == 0)) { nav.push(com.finmax.ui.Route.SeerrPerson(people[i])) }
        }
    }
}

@Composable
private fun PersonCard(p: SeerrPerson, focus: Modifier = Modifier, onClick: () -> Unit) {
    Column(Modifier.arrive(p.id).width(92.dp)) {
        FocusTile(onClick = onClick, modifier = focus.fillMaxWidth().aspectRatio(2f / 3f)) {
            p.photo?.let { AsyncImage(it, p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                ?: Text(p.name.take(1), style = MaterialTheme.typography.displaySmall, color = Fm.TextFaint, modifier = Modifier.align(Alignment.Center))
        }
        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(p.role.orEmpty(), style = MaterialTheme.typography.labelMedium, color = Fm.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Confirms a request. Movies: one button. Shows: every season to tick (those already requested or
 * in the library are shown, not offered), with All seasons on top.
 */
@Composable
private fun RequestPanel(item: SeerrItem, d: SeerrDetails?, onCancel: () -> Unit, onDone: (Int?) -> Unit) {
    val seerr = FinmaxApp.instance.discover
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val open = d?.seasons.orEmpty().filter { it.status <= 1 }
    val picked = remember(d) { mutableStateListOf<Int>().apply { addAll(open.map { it.number }) } }
    fun send() {
        if (sending) return
        sending = true
        error = null
        scope.launch {
            val all = !item.isMovie && picked.size == open.size && open.size == d?.seasons?.size
            runCatching { seerr.request(item, if (item.isMovie || all) null else picked.sorted()) }
                .onSuccess { onDone(it) }
                .onFailure { error = friendlyError(it) }
            sending = false
        }
    }
    SidePanel(if (item.isMovie) "Request movie" else "Request seasons", width = 390.dp) {
        androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                    Box(Modifier.width(64.dp).aspectRatio(2f / 3f).background(Fm.Surface, com.finmax.ui.components.CardShape)) {
                        item.poster?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    }
                    Column {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(item.year, if (item.isMovie) "Movie" else "Series").joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = Fm.TextDim)
                    }
                }
            }
            if (!item.isMovie) {
                if (d == null) item { Text("Loading seasons…", style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim) }
                else {
                    item {
                        val allOn = picked.size == open.size && open.isNotEmpty()
                        PopoverItem(
                            "All seasons", { if (allOn) picked.clear() else { picked.clear(); picked.addAll(open.map { it.number }) } },
                            icon = if (allOn) Ic.CheckCircle else Ic.Square, modifier = Modifier.fillMaxWidth().focusMemory("req/all", initial = true),
                        )
                    }
                    items(d.seasons, key = { it.number }) { s ->
                        val taken = s.status > 1
                        val on = s.number in picked
                        PopoverItem(
                            listOfNotNull(s.name.ifBlank { "Season ${s.number}" }, "${s.episodes} episodes".takeIf { s.episodes > 0 }, requestLabel(s.status)).joinToString("  ·  "),
                            { if (on) picked.remove(s.number) else picked.add(s.number) },
                            icon = when { taken -> Ic.Check; on -> Ic.CheckCircle; else -> Ic.Square },
                            enabled = !taken, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            item {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val label = when {
                        sending -> "Requesting…"
                        item.isMovie -> "Request"
                        picked.isEmpty() -> "Pick seasons"
                        picked.size == open.size -> "Request all"
                        else -> "Request ${picked.size} season${if (picked.size == 1) "" else "s"}"
                    }
                    PillButton(
                        label, { if (item.isMovie || picked.isNotEmpty()) send() }, icon = Ic.Add, primary = true,
                        enabled = item.isMovie || picked.isNotEmpty(),
                        modifier = if (item.isMovie) Modifier.focusMemory("req/send", initial = true) else Modifier,
                    )
                    GhostButton("Cancel", onCancel)
                }
            }
            error?.let { e -> item { Text(e, style = MaterialTheme.typography.bodyMedium, color = Fm.Error) } }
        }
    }
}
