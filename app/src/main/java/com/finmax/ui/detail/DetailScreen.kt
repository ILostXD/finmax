package com.finmax.ui.detail

import androidx.compose.animation.animateContentSize
import com.finmax.ui.components.Ic
import com.finmax.ui.components.friendlyError

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import com.finmax.ui.components.AmbientVideo
import com.finmax.ui.components.GlassBackdrop
import com.finmax.ui.components.popoverBlur
import com.finmax.ui.components.NoAutoScroll
import com.finmax.ui.components.rememberEdgeScroll
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.Hairline
import com.finmax.ui.components.IconButton
import com.finmax.ui.components.Overline
import com.finmax.ui.components.Wordmark
import androidx.compose.foundation.layout.offset
import com.finmax.ui.components.episodeLabel
import com.finmax.ui.home.BigTitle
import com.finmax.ui.home.RatingLine
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.finmax.ui.components.PopoverItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.finmax.FinmaxApp
import com.finmax.data.MediaRepository
import com.finmax.ui.LocalNav
import com.finmax.ui.Route
import com.finmax.ui.components.BackdropImage
import com.finmax.ui.components.Badge
import com.finmax.ui.components.Bone
import com.finmax.ui.components.SkeletonRow
import com.finmax.ui.components.CardStyle
import com.finmax.ui.components.ErrorPanel
import com.finmax.ui.components.FocusTile
import com.finmax.ui.components.Load
import com.finmax.ui.components.MediaCard
import com.finmax.ui.components.MediaRow
import com.finmax.ui.components.MetaLine
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.ProgressStripe
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.SectionTitle
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.loadState
import com.finmax.ui.components.progress
import com.finmax.ui.entryState
import com.finmax.ui.home.formatRuntime
import com.finmax.ui.home.metaParts
import com.finmax.ui.home.open
import com.finmax.ui.library.SidePanel
import androidx.compose.ui.layout.layoutId
import com.finmax.ui.components.DockId
import com.finmax.ui.components.arrive
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.finmax.data.DetailVideo
import com.finmax.data.SyncOnChange
import com.finmax.data.live
import com.finmax.data.notIn
import com.finmax.data.tmdb
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PersonKind
import java.util.UUID

class DetailState(private val repo: MediaRepository, val id: UUID, autoLoad: Boolean = true) : ScreenState() {
    val item = loadState<BaseItemDto>()
    var seasons by mutableStateOf<List<BaseItemDto>>(emptyList())
    var season by mutableStateOf<BaseItemDto?>(null)
    var episodes by mutableStateOf<List<BaseItemDto>>(emptyList())
    var nextUp by mutableStateOf<BaseItemDto?>(null)
    var similar by mutableStateOf<List<BaseItemDto>>(emptyList())
    /** Like this one, but not in the library: from Discover, when it is set up. */
    var others by mutableStateOf<List<com.finmax.data.SeerrItem>>(emptyList())
    var children by mutableStateOf<List<BaseItemDto>>(emptyList())
    private val seen get() = (item.value as? Load.Ok)?.value?.let { com.finmax.data.LiveItems.of(it) }
    val favorite get() = seen?.isFavorite == true
    val played get() = seen?.played == true
    var trailer by mutableStateOf<BaseItemDto?>(null)
    // The parts below the title that are still being asked for.
    var seekingEpisodes by mutableStateOf(false)
    var seekingParts by mutableStateOf(true)
    var seekingSimilar by mutableStateOf(true)
    var seekingOthers by mutableStateOf(FinmaxApp.instance.discover.isConfigured)
    /** The page already faded into the player once; back here it doesn't do it again. */
    var handedOff = false

    // Pre-play choices from the "Audio & Subtitles" panel.
    var mediaSourceId by mutableStateOf<String?>(null)
    var audioIndex by mutableStateOf<Int?>(null)
    var subtitleIndex by mutableStateOf<Int?>(null)
    val list = LazyListState()
    val episodeRow = LazyListState()

    init { if (autoLoad) refresh() }

    fun refresh() = load(item) {
        val it = repo.item(id)
        scope.launch { similar = runCatching { repo.similar(id) }.getOrDefault(emptyList()); seekingSimilar = false }
        scope.launch { trailer = runCatching { repo.localTrailers(id).firstOrNull() }.getOrNull() }
        scope.launch { others = runCatching { moreOnDiscover(it) }.getOrDefault(emptyList()); seekingOthers = false }
        when (it.type) {
            BaseItemKind.SERIES -> scope.launch {
                nextUp = runCatching { repo.nextUp(1, seriesId = id).firstOrNull() }.getOrNull()
                seasons = runCatching { repo.seasons(id) }.getOrDefault(emptyList())
                val target = seasons.firstOrNull { s -> s.id == nextUp?.seasonId } ?: seasons.firstOrNull()
                target?.let(::selectSeason)
                seekingParts = false
            }
            BaseItemKind.BOX_SET -> scope.launch { children = runCatching { repo.collectionItems(id) }.getOrDefault(emptyList()); seekingParts = false }
            BaseItemKind.PLAYLIST -> scope.launch { children = runCatching { repo.playlistItems(id) }.getOrDefault(emptyList()); seekingParts = false }
            else -> seekingParts = false
        }
        it
    }

    private suspend fun moreOnDiscover(item: BaseItemDto): List<com.finmax.data.SeerrItem> {
        val discover = FinmaxApp.instance.discover
        if (!discover.isConfigured || item.type != BaseItemKind.MOVIE && item.type != BaseItemKind.SERIES) return emptyList()
        val title = com.finmax.data.SeerrItem(item.tmdb() ?: return emptyList(), com.finmax.data.mediaTypeOf(item.type), item.name.orEmpty(), "", null, null, null, null, 5)
        return discover.similar(title).notIn(repo.tmdbIds().keys)
    }

    /** Something was watched or marked: brings the next episode, the seasons and the lists here up to date in place. */
    fun sync(): kotlinx.coroutines.Job? {
        val it = (item.value as? Load.Ok)?.value ?: return null
        return scope.launch {
            when (it.type) {
                BaseItemKind.SERIES -> {
                    val was = nextUp?.seasonId
                    runCatching { nextUp = repo.nextUp(1, seriesId = id).firstOrNull() }
                    runCatching { seasons = repo.seasons(id) }
                    // Moved on to the next season: open it. Otherwise stay with the one being looked at.
                    val target = seasons.firstOrNull { s -> s.id == nextUp?.seasonId }.takeIf { nextUp?.seasonId != was }
                        ?: seasons.firstOrNull { s -> s.id == season?.id } ?: seasons.firstOrNull() ?: return@launch
                    if (target.id != season?.id) { selectSeason(target); return@launch }
                    runCatching { repo.episodes(id, target.id) }.onSuccess { all -> if (season?.id == target.id) episodes = all }
                }
                BaseItemKind.BOX_SET -> runCatching { children = repo.collectionItems(id) }
                BaseItemKind.PLAYLIST -> runCatching { children = repo.playlistItems(id) }
                else -> Unit
            }
        }
    }

    /** Pulled down: the title itself too, without starting over with its first season. */
    suspend fun again() {
        runCatching { repo.item(id) }.onSuccess { item.value = Load.Ok(it) }
        sync()?.join()
        (item.value as? Load.Ok)?.value?.let { t -> runCatching { moreOnDiscover(t) }.onSuccess { others = it } }
    }

    fun selectSeason(s: BaseItemDto) {
        if (season?.id == s.id && episodes.isNotEmpty()) return
        season = s
        seekingEpisodes = true
        scope.launch {
            val seriesId = (item.value as? Load.Ok)?.value?.id ?: return@launch
            episodes = runCatching { repo.episodes(seriesId, s.id) }.getOrDefault(emptyList())
            seekingEpisodes = false
            runCatching { episodeRow.scrollToItem(episodes.indexOfFirst { it.id == nextUp?.id }.coerceAtLeast(0)) }
        }
    }

    fun toggleFavorite() = scope.launch { runCatching { repo.setFavorite(id, !favorite) } }

    fun togglePlayed() = scope.launch { runCatching { repo.setPlayed(id, !played) } }
}

/** How long the page must be left alone before it fades into the playing film. */
private const val FILM_IDLE_MS = 5_000L

/** The page's state; it starts loading with the first call. */
internal fun com.finmax.ui.Entry.detailState(id: UUID) =
    holders.getOrPut(DetailState::class.java.name) { DetailState(FinmaxApp.instance.repo, id) } as DetailState

@Composable
fun DetailScreen(id: UUID) {
    val repo = FinmaxApp.instance.repo
    val state = com.finmax.ui.LocalEntry.current.detailState(id)
    SyncOnChange(state) { state.sync() }
    when (val l = state.item.value) {
        Load.Loading -> Box(Modifier.fillMaxSize().background(Fm.Bg)) { com.finmax.ui.components.TitleBones() }
        is Load.Failed -> ErrorPanel(l.message, { state.refresh() }, Modifier.padding(top = 80.dp))
        is Load.Ok -> Detail(l.value.live(), state, repo)
    }
}

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun Detail(item: BaseItemDto, state: DetailState, repo: MediaRepository) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf<DetailMenu?>(null) }
    val menuOpen = menu != null
    val entry = com.finmax.ui.LocalEntry.current
    val scope = rememberCoroutineScope()
    /** Closes the open menu and gives the focus back to the button that opened it, not to Play. */
    fun closeMenu() {
        val button = when (menu) { DetailMenu.TRACKS -> "tracks"; DetailMenu.TEXT -> "read"; else -> "more" }
        menu = null
        scope.launch {
            delay(50) // the menu's focus falls to Play as it goes, which would be remembered instead
            entry.focusKey = button
            entry.refocus()
        }
    }
    val isSeries = item.type == BaseItemKind.SERIES
    val isPlaylist = item.type == BaseItemKind.PLAYLIST
    val isPlayable = item.type in setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO)
    val playTarget = when {
        isSeries -> (state.nextUp ?: state.episodes.firstOrNull())?.live()
        // A playlist carries on with the first title not watched to the end.
        isPlaylist -> (state.children.firstOrNull { com.finmax.data.LiveItems.of(it)?.played != true } ?: state.children.firstOrNull())?.live()
        else -> item.takeIf { isPlayable }
    }
    val playlistId = item.id.takeIf { isPlaylist }
    val cast = item.people.orEmpty().filter { it.type == PersonKind.ACTOR }.take(24)

    if (com.finmax.ui.Device.touch) {
        Box(Modifier.fillMaxSize().popoverBlur(menuOpen)) { TouchDetail(item, state, repo, playTarget, cast, playlistId, menuOpen, onMenu = { menu = it }) }
        menu?.let { m -> DetailMenus(m, item, state, repo, playTarget, playlistId, { menu = it }, ::closeMenu) }
        return
    }

    val scrolled by remember {
        androidx.compose.runtime.derivedStateOf { state.list.firstVisibleItemIndex > 0 || state.list.firstVisibleItemScrollOffset > 160 }
    }
    // The page positions itself: the header snaps back to the very top, each section snaps to the
    // top edge when it takes focus (the last ones as far as they go, keeping the bottom margin).
    // Item order of the list below; sections scrolled off screen aren't in the layout info, so
    // positions come from here.
    val keys = buildList {
        add("head")
        if (isSeries && state.seasons.isNotEmpty()) add("seasons")
        if (state.children.isNotEmpty()) add("children")
        if (state.seekingParts) add("parts")
        if (cast.isNotEmpty() || state.similar.isNotEmpty() || state.seekingSimilar) add("more")
        if (state.others.isNotEmpty() || state.seekingOthers) add("others")
    }
    fun Modifier.snapOnFocus(key: String) = onFocusChanged { f ->
        if (f.hasFocus) scope.launch { state.list.animateScrollToItem(keys.indexOf(key).coerceAtLeast(0)) }
    }
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
    val dim by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 0.45f else 0f, androidx.compose.animation.core.tween(600), label = "dim")
    // Scrolled past the header: the picture melts fully into the glass as it darkens.
    val frost by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, androidx.compose.animation.core.tween(600), label = "frost")

    // Like Netflix, a movie's page plays the film itself (from where you stopped) behind the text;
    // left alone, the text fades away and the player takes the running video over.
    val settings by FinmaxApp.instance.settings.state.collectAsState()
    val film = isPlayable && !state.handedOff && settings.detailVideo == DetailVideo.CLIPS &&
        item.mediaSources?.firstOrNull()?.supportsDirectPlay != false
    val filmFromMs = ((item.userData?.playbackPositionTicks ?: 0) / 10_000 - settings.resumeRewindSec * 1000L).coerceAtLeast(0)
    val leave = remember { androidx.compose.animation.core.Animatable(0f) }
    var lastKey by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    // A series' Play button waits for the next episode, and the focus lands on "+" meanwhile. It moves to
    // Play when that arrives, unless the user has already gone somewhere.
    val late = remember { playTarget == null }
    var steered by remember { mutableStateOf(false) }
    LaunchedEffect(playTarget != null) { if (late && playTarget != null && !steered) { entry.focusKey = null; entry.refocus() } }
    val handOff: (() -> Long) -> Unit = { handOver ->
        scope.launch {
            while (true) {
                // Only once the page is left alone, at the top, with nothing open.
                while (System.currentTimeMillis() - lastKey < FILM_IDLE_MS || scrolled || menuOpen || nav.menu != null) delay(250)
                try {
                    leave.animateTo(1f, androidx.compose.animation.core.tween(1200, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                    break
                } catch (e: kotlinx.coroutines.CancellationException) {
                    if (!isActive) throw e // a key press snapped the page back: wait for quiet again
                }
            }
            state.handedOff = true
            nav.push(Route.Player(item.id, false, state.mediaSourceId, state.audioIndex, state.subtitleIndex, startMs = handOver().takeIf { it >= 0 }))
        }
    }

    Box(
        Modifier.fillMaxSize().background(Fm.Bg).onPreviewKeyEvent {
            lastKey = System.currentTimeMillis()
            if (it.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) steered = true
            if (leave.value > 0f && !state.handedOff) scope.launch { leave.snapTo(0f) }
            false
        },
    ) {
      Box(Modifier.fillMaxSize().popoverBlur(menuOpen, when (menu) { DetailMenu.REPORT -> com.finmax.ui.components.ReportWidth; DetailMenu.TEXT -> com.finmax.ui.components.ReadWidth; else -> 380.dp })) {
        GlassBackdrop(
            repo.backdrop(item), soft = repo.backdrop(item, 320), dim = dim * (1f - leave.value), clear = leave.value,
            live = true, frost = frost * (1f - leave.value),
            sharp = {
                AmbientVideo(
                    item, playing = !scrolled && !menuOpen, fit = leave.value,
                    resumeMs = filmFromMs.takeIf { film },
                    onHandOff = handOff.takeIf { film },
                )
            },
        )
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides NoAutoScroll) {
        LazyColumn(
            state = state.list, contentPadding = PaddingValues(bottom = 36.dp),
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - leave.value },
        ) {
            item(key = "head") {
                Column(
                    Modifier.height(screenHeight).fillMaxWidth()
                        .padding(start = Fm.SafeH, end = Fm.SafeH, top = Fm.SafeV, bottom = 24.dp)
                        .onFocusChanged { if (it.hasFocus) scope.launch { state.list.animateScrollToItem(0) } },
                ) {
                    Header(item)
                    Spacer(Modifier.weight(1f))
                    var cut by remember(item.id) { mutableStateOf(false) }
                    TitleBlock(item, repo, cast.take(3).mapNotNull { it.name }, onCut = { cut = it })
                    Spacer(Modifier.height(20.dp))
                    com.finmax.ui.components.WrapRow(Modifier.arrive("actions")) {
                        ActionButtons(item, state, playTarget, isSeries, isPlayable, playlistId, onMenu = { menu = it }, onEpisodes = {
                            scope.launch { state.list.animateScrollToItem(1) }
                        })
                        if (cut) GhostButton("Read more", { menu = DetailMenu.TEXT }, Modifier.focusMemory("read"))
                    }
                    NextEpisode(playTarget, isSeries)
                    playTarget?.progress?.let { p -> LeftToWatch(playTarget, p) }
                    OnTheWayTo(item)
                    Spacer(Modifier.weight(0.6f))
                }
            }
            if (isSeries && state.seasons.isNotEmpty()) {
                item(key = "seasons") {
                    Section(Modifier.snapOnFocus("seasons")) {
                        Episodes(state)
                    }
                }
            }
            if (state.children.isNotEmpty()) {
                item(key = "children") {
                    Section(Modifier.snapOnFocus("children")) {
                        Children(item, state)
                    }
                }
            }
            if (state.seekingParts) item(key = "parts") { PartsBones(isSeries) }
            // Cast and More like this share one screen (sized to fit with room below), so moving
            // between them never shifts the page.
            if (cast.isNotEmpty() || state.similar.isNotEmpty() || state.seekingSimilar) {
                item(key = "more") {
                    Section(Modifier.snapOnFocus("more").padding(top = 6.dp)) {
                        if (cast.isNotEmpty()) Cast(cast, repo) { nav.push(Route.Person(it)) }
                        if (state.seekingSimilar) SkeletonRow(CardStyle.POSTER, 8, cardWidth = 116.dp)
                        if (state.similar.isNotEmpty()) {
                            SectionTitle("More like this")
                            MediaRow("", state.similar, CardStyle.POSTER, "similar", onOpen = { nav.open(it) }, showTitle = false, cardWidth = 116.dp, seeAll = moreLikeThis(item, state))
                        }
                    }
                }
            }
            if (state.others.isNotEmpty() || state.seekingOthers) item(key = "others") {
                Section(Modifier.snapOnFocus("others").padding(top = 6.dp)) { if (state.seekingOthers) SkeletonRow(CardStyle.POSTER, 8, cardWidth = 116.dp) else MoreOnDiscover(item, state) }
            }
        }
        }
      }
        menu?.let { m -> DetailMenus(m, item, state, repo, playTarget, playlistId, { menu = it }, ::closeMenu) }
    }
}

/** The panels a title's page opens over itself. */
private enum class DetailMenu { TRACKS, MORE, PLAYLIST, REPORT, TEXT }

@Composable
private fun DetailMenus(
    open: DetailMenu, item: BaseItemDto, state: DetailState, repo: MediaRepository, playTarget: BaseItemDto?, playlistId: UUID?,
    onMenu: (DetailMenu) -> Unit, close: () -> Unit,
) {
    if (open != DetailMenu.REPORT) BackHandler { close() }
    when (open) {
        DetailMenu.TRACKS -> TrackPicker(item, state, onDone = close)
        DetailMenu.MORE -> MorePanel(item, state, repo, playTarget, playlistId, onMenu, close)
        DetailMenu.TEXT -> com.finmax.ui.components.ReadPanel(item.name ?: "", item.overview ?: "")
        DetailMenu.PLAYLIST -> PlaylistPicker(item, repo, onDone = close)
        DetailMenu.REPORT -> {
            val file = item.mediaSources?.let { all -> all.firstOrNull { it.id == state.mediaSourceId } ?: all.firstOrNull() }
            com.finmax.ui.components.ReportPanel(item, file?.path.takeIf { item.type != BaseItemKind.SERIES }, null, onClose = close)
        }
    }
}

/** Whether a page may play its video on this connection: not on mobile data, unless Settings allows it. */
internal fun mayPlayHere(c: android.content.Context) = FinmaxApp.instance.settings.current.videoOnMobileData ||
    c.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered != true

/** No sound from a page's video while music plays or the phone is on silent. */
internal fun shouldStayQuiet(c: android.content.Context) = c.getSystemService(android.media.AudioManager::class.java)
    ?.let { it.isMusicActive || it.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL } == true

/** Sound on or off for the video in a title's picture. [quiet]: it started silent, because the phone is. */
@Composable
internal fun SoundButton(visible: Boolean, quiet: Boolean, onTouched: () -> Unit) {
    val settings by FinmaxApp.instance.settings.state.collectAsState()
    val on = settings.detailVideoSound && !quiet
    androidx.compose.animation.AnimatedVisibility(visible, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Box(Modifier.background(Fm.Bg.copy(alpha = 0.45f), CircleShape)) {
            IconButton(if (on) Ic.Volume else Ic.VolumeOff, if (on) "Turn sound off" else "Turn sound on", {
                onTouched()
                FinmaxApp.instance.settings.update { it.copy(detailVideoSound = !on) }
            })
        }
    }
}

/**
 * The details page on a phone or tablet: the TV page's parts, stacked in one scroll. The film plays in the
 * picture as on the TV, and Play carries on from it. Left alone it fills the screen only where the window
 * is wide already: turning an upright phone's screen sideways unasked would be rude.
 */
@Composable
private fun TouchDetail(
    item: BaseItemDto, state: DetailState, repo: MediaRepository, playTarget: BaseItemDto?, cast: List<org.jellyfin.sdk.model.api.BaseItemPerson>,
    playlistId: UUID?, menuOpen: Boolean, onMenu: (DetailMenu) -> Unit,
) {
    val nav = LocalNav.current
    // The panels drawn over every page (rating, "Play on TV") count too, or the film goes full screen under them.
    @Suppress("NAME_SHADOWING") val menuOpen = menuOpen || nav.menu != null || nav.send != null
    val isSeries = item.type == BaseItemKind.SERIES
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings by FinmaxApp.instance.settings.state.collectAsState()
    val video = settings.detailVideo != DetailVideo.OFF && remember { mayPlayHere(context) }
    val film = video && playTarget === item && !state.handedOff && settings.detailVideo == DetailVideo.CLIPS &&
        item.mediaSources?.firstOrNull()?.supportsDirectPlay != false
    val fromMs = ((item.userData?.playbackPositionTicks ?: 0) / 10_000 - settings.resumeRewindSec * 1000L).coerceAtLeast(0)
    var quiet by remember { mutableStateOf(shouldStayQuiet(context)) }
    /** Set once the film shows: hands the running player over and says where it is. */
    var running by remember { mutableStateOf<(() -> Long)?>(null) }
    val scrolled by remember { androidx.compose.runtime.derivedStateOf { state.list.firstVisibleItemIndex > 0 || state.list.firstVisibleItemScrollOffset > 700 } }
    fun takeOver(): Long? = running.takeIf { film && state.mediaSourceId == null }?.invoke()?.takeIf { it >= 0 }?.also { state.handedOff = true }
    val wide = com.finmax.ui.Device.width > com.finmax.ui.Device.height
    LaunchedEffect(running != null, wide, scrolled, menuOpen) {
        if (running == null || !wide || scrolled || menuOpen) return@LaunchedEffect
        val touched = (context as? com.finmax.MainActivity)?.lastInput
        delay(12_000)
        while (System.currentTimeMillis() - (touched?.longValue ?: 0) < FILM_IDLE_MS) delay(250)
        takeOver()?.let { nav.push(Route.Player(item.id, false, null, state.audioIndex, state.subtitleIndex, startMs = it)) }
    }
    com.finmax.ui.components.TouchTitlePage(repo.backdrop(item), state.list, refresh = state::again, film = {
        if (video) AmbientVideo(
            item, playing = !scrolled && !menuOpen, resumeMs = fromMs.takeIf { film },
            handOffMs = 0, onHandOff = { go: () -> Long -> running = go }.takeIf { film }, muted = quiet,
        )
    }, corner = {
        SoundButton(running != null && !scrolled, quiet) { quiet = false }
    }, buttons = {
        ActionButtons(
            item, state, playTarget, isSeries,
            isPlayable = item.type in setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO),
            playlistId, onMenu, onEpisodes = null, takeOver = ::takeOver,
        )
    }, head = { dock ->
        TitleBlock(item, repo, cast.take(3).mapNotNull { it.name }) {
            dock.Gap()
            NextEpisode(playTarget, isSeries)
            playTarget?.progress?.let { p -> LeftToWatch(playTarget, p) }
            OnTheWayTo(item)
        }
    }) {
        if (isSeries && state.seasons.isNotEmpty()) item(key = "seasons") { Column { Episodes(state) } }
        if (state.children.isNotEmpty()) item(key = "children") { Column { Children(item, state) } }
        if (state.seekingParts) item(key = "parts") { PartsBones(isSeries) }
        if (cast.isNotEmpty()) item(key = "cast") { Column { Cast(cast, repo) { nav.push(Route.Person(it)) } } }
        if (state.similar.isNotEmpty()) item(key = "similar") {
            Column {
                MediaRow("More like this", state.similar, CardStyle.POSTER, "similar", onOpen = { nav.open(it) }, seeAll = moreLikeThis(item, state))
            }
        }
        if (state.others.isNotEmpty()) item(key = "others") { Column { MoreOnDiscover(item, state) } }
        if (state.seekingSimilar || state.seekingOthers) item(key = "wait") { SkeletonRow(CardStyle.POSTER, 10) }
    }
}

/** Episodes, or what a collection or playlist holds, on their way. */
@Composable
private fun PartsBones(isSeries: Boolean) = SkeletonRow(if (isSeries) CardStyle.LANDSCAPE else CardStyle.POSTER, 6)

/** A new copy, or more seasons, that HolyArrs is getting for this title. */
@Composable
private fun OnTheWayTo(item: BaseItemDto) {
    val id = item.tmdb() ?: return
    if (item.type != BaseItemKind.MOVIE && item.type != BaseItemKind.SERIES) return
    com.finmax.ui.components.ArrivalLines(FinmaxApp.instance.arrivals.of("${com.finmax.data.mediaTypeOf(item.type)}/$id"))
}

@Composable
private fun LeftToWatch(target: BaseItemDto, p: Float) {
    val resumeTicks = target.userData?.playbackPositionTicks ?: 0
    Row(Modifier.arrive("left").padding(top = 16.dp).width(340.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).clip(CircleShape)) { ProgressStripe(p) }
        val left = ((target.runTimeTicks ?: 0) - resumeTicks) / 10_000
        Text("  ${formatRuntime(left)} left", style = MaterialTheme.typography.labelMedium, color = Fm.TextDim)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Episodes(state: DetailState) {
    val nav = LocalNav.current
    SectionTitle("Episodes")
    LazyRow(
        contentPadding = PaddingValues(start = Fm.SafeH - 10.dp, end = Fm.SafeH, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.focusRestorer(),
    ) {
        items(state.seasons, key = { it.id }) { s ->
            SeasonTab(
                s.name ?: "Season ${s.indexNumber}",
                selected = s.id == state.season?.id,
                onClick = { state.selectSeason(s) },
                modifier = Modifier.focusMemory("season/${s.id}"),
            )
        }
    }
    val lines = descriptionLines(state.episodes)
    LazyRow(
        state = state.episodeRow,
        contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(Fm.CardGap + 4.dp),
        modifier = Modifier.focusRestorer(),
    ) {
        if (state.episodes.isEmpty() && state.seekingEpisodes) items(5) { Bone(Modifier.width(EpisodeWidth).aspectRatio(16f / 9f), com.finmax.ui.components.CardShape) }
        items(state.episodes, key = { it.id }) { ep -> EpisodeCard(ep, lines) { nav.push(Route.Detail(ep.id)) } }
    }
}

@Composable
private fun Children(item: BaseItemDto, state: DetailState) {
    val nav = LocalNav.current
    if (item.type == BaseItemKind.PLAYLIST) {
        SectionTitle("In this playlist")
        // Picking a title plays the playlist from there.
        MediaRow("", state.children, CardStyle.LANDSCAPE, "children", onOpen = { nav.push(Route.Player(it.id, playlistId = item.id)) })
    } else {
        SectionTitle("In this collection")
        MediaRow("", state.children, CardStyle.POSTER, "children", onOpen = { nav.open(it) }, showTitle = false)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Cast(cast: List<org.jellyfin.sdk.model.api.BaseItemPerson>, repo: MediaRepository, onOpen: (UUID) -> Unit) {
    val nav = LocalNav.current
    val all = { nav.push(Route.Cast(cast)) }.takeIf { cast.size > 9 }
    SectionTitle("Cast", onOpen = all)
    LazyRow(
        contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(Fm.CardGap),
        modifier = Modifier.focusRestorer(),
    ) {
        items(cast, key = { it.id.toString() + it.role }) { p -> PersonCard(p, repo, Modifier.focusMemory("p/${p.id}/${p.role}")) { onOpen(p.id) } }
        if (all != null && !com.finmax.ui.Device.touch) item(key = "all") { com.finmax.ui.components.SeeAllCard(all, Modifier.focusMemory("cast/all").width(92.dp).aspectRatio(2f / 3f)) }
    }
}

private fun moreLikeThis(item: BaseItemDto, state: DetailState) = Route.Titles("More like ${item.name}", "similar/${item.id}", false, state.similar)

@Composable
private fun MoreOnDiscover(item: BaseItemDto, state: DetailState) =
    com.finmax.ui.discover.SeerrRow("More like this on Discover", state.others, "others", "More like ${item.name}")

/** The whole cast as a page. */
@Composable
fun CastScreen(people: List<org.jellyfin.sdk.model.api.BaseItemPerson>) {
    val nav = LocalNav.current
    val repo = FinmaxApp.instance.repo
    com.finmax.ui.library.GridPage("Cast", 104.dp, com.finmax.ui.entryState { androidx.compose.foundation.lazy.grid.LazyGridState() }) {
        items(people.size, key = { people[it].id.toString() + people[it].role }) { i ->
            PersonCard(people[i], repo, Modifier.focusMemory("p/${people[i].id}/${people[i].role}", initial = i == 0)) { nav.push(Route.Person(people[i].id)) }
        }
    }
}

/** A section below the header. Rows inside scroll themselves sideways only as far as needed. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Section(modifier: Modifier, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rememberEdgeScroll()) {
        Column(modifier) { content() }
    }
}

/** Wordmark and a "MOVIES / DRAMA" breadcrumb across the top of the header. */
@Composable
private fun Header(item: BaseItemDto, modifier: Modifier = Modifier) {
    Row(modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Wordmark(20.dp, Modifier.offset(y = -com.finmax.ui.components.LogoLift))
        Spacer(Modifier.width(26.dp))
        val crumbs = listOfNotNull(
            when (item.type) {
                BaseItemKind.MOVIE -> "Movies"
                BaseItemKind.SERIES, BaseItemKind.EPISODE -> "Shows"
                BaseItemKind.BOX_SET -> "Collections"
                else -> null
            },
            item.genres?.firstOrNull(),
        )
        if (crumbs.isNotEmpty()) Overline(crumbs.joinToString("   /   "), color = Fm.TextDim)
    }
}

@Composable
private fun TitleBlock(item: BaseItemDto, repo: MediaRepository, starring: List<String>, onCut: (Boolean) -> Unit = {}, actions: (@Composable () -> Unit)? = null) {
    val narrow = com.finmax.ui.Device.narrow
    val logo = remember(item.id) { if (item.type == BaseItemKind.EPISODE) null else repo.logo(item) }
    Column(Modifier.width(if (com.finmax.ui.Device.touch) 760.dp else 600.dp)) {
        if (item.type == BaseItemKind.EPISODE) {
            Overline(listOfNotNull(item.seriesName, item.episodeLabel()).joinToString("  ·  "))
            Spacer(Modifier.height(8.dp))
        }
        if (logo != null) {
            AsyncImage(logo, item.name, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart, modifier = Modifier.arrive("logo").height(104.dp).width(420.dp))
        } else {
            BigTitle(item.name ?: "", Modifier.arrive("name"), maxLines = if (com.finmax.ui.Device.touch) 3 else 2, scale = if (com.finmax.ui.Device.narrow) 0.85f else 1.2f)
        }
        // Capitals leave room under the text that a logo doesn't, so a text title sits closer.
        Spacer(Modifier.height(if (logo != null) 14.dp else 4.dp))
        val tags = listOfNotNull(item.officialRating) + techBadges(item)
        // On a phone several would spill over one by one: there they have a line of their own. One alone stays up here.
        val own = narrow && tags.size > 1
        com.finmax.ui.components.WrapRow(Modifier.arrive("rating"), lineGap = 8.dp) {
            val alone = tags.singleOrNull().takeIf { narrow }
            RatingLine(item, ends = endsAt(item), tag = if (narrow) alone else item.officialRating)
            if (!narrow) techBadges(item).forEach { Badge(it) }
        }
        if (own) {
            com.finmax.ui.components.WrapRow(Modifier.arrive("tags").padding(top = 10.dp), gap = 8.dp, lineGap = 8.dp) { tags.forEach { Badge(it) } }
        }
        if (actions != null) Column(Modifier.padding(top = 18.dp, bottom = 6.dp)) { actions() }
        item.taglines?.firstOrNull()?.let {
            Text(it, style = MaterialTheme.typography.titleMedium, color = Fm.Text, modifier = Modifier.arrive("tagline").padding(top = 12.dp))
        }
        item.overview?.takeIf { it.isNotBlank() }?.let {
            com.finmax.ui.components.LongText(it, if (com.finmax.ui.Device.touch) 4 else 3, Modifier.arrive("overview").padding(top = 6.dp).width(560.dp).animateContentSize(), onCut)
        }
        Facts(item, starring, Modifier.arrive("facts").padding(top = 14.dp))
    }
}

/** "Ends 20:12" for anything with a runtime, counting from the resume point. */
private fun endsAt(item: BaseItemDto): String? {
    val runtimeMs = (item.runTimeTicks ?: 0) / 10_000
    if (runtimeMs < 60_000 || item.type == BaseItemKind.SERIES) return null
    val left = runtimeMs - (item.userData?.playbackPositionTicks ?: 0) / 10_000
    return "Ends " + java.time.LocalTime.now().plusSeconds(left / 1000)
        .format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
}

/** Compact label/value facts that used to live in the side column. */
@Composable
private fun Facts(item: BaseItemDto, starring: List<String>, modifier: Modifier = Modifier) {
    val people = item.people.orEmpty()
    fun names(kind: PersonKind, n: Int = 2) = people.filter { it.type == kind }.mapNotNull { it.name }.distinct().take(n).joinToString(", ").takeIf { it.isNotEmpty() }
    val top = listOfNotNull(
        when (item.type) {
            BaseItemKind.SERIES -> item.productionYear?.let { y ->
                val end = if (item.status == "Continuing") "present" else item.endDate?.year?.takeIf { it != y }?.toString()
                "Years" to listOfNotNull(y.toString(), end).joinToString(" – ")
            }
            BaseItemKind.EPISODE -> item.premiereDate?.let { "Aired" to it.format(longDate) }
            else -> item.premiereDate?.format(longDate)?.let { "Premiere" to it }
        },
        names(PersonKind.DIRECTOR)?.let { "Director" to it },
        names(PersonKind.WRITER)?.let { "Written by" to it },
        item.studios?.firstOrNull()?.name?.let { (if (item.type == BaseItemKind.SERIES) "Network" else "Studio") to it },
    ).take(3)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (top.isNotEmpty()) com.finmax.ui.components.FactRow(top)
        if (starring.isNotEmpty()) {
            Column {
                Overline("Starring")
                Text(starring.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = Fm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The round Play button has no text, so which episode it plays is said below it. */
@Composable
private fun NextEpisode(target: BaseItemDto?, isSeries: Boolean) {
    val settings by FinmaxApp.instance.settings.state.collectAsState()
    if (!isSeries || target == null || settings.playStyle != com.finmax.data.PlayStyle.ROUND) return
    Text(
        listOfNotNull(target.episodeLabel(), target.name).joinToString("  ·  "), style = MaterialTheme.typography.titleSmall,
        color = Fm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.arrive("next").padding(top = 12.dp),
    )
}

/** The buttons on their own; the row around them is a plain one on the TV and a [com.finmax.ui.components.Dock] on touch. */
@Composable
private fun ActionButtons(
    item: BaseItemDto,
    state: DetailState,
    playTarget: BaseItemDto?,
    isSeries: Boolean,
    isPlayable: Boolean,
    playlistId: UUID?,
    onMenu: (DetailMenu) -> Unit,
    onEpisodes: (() -> Unit)?,
    /** The film already plays on this page: hands it to the player and gives its position. */
    takeOver: () -> Long? = { null },
) {
    val nav = LocalNav.current
    val resumeTicks = playTarget?.userData?.playbackPositionTicks ?: 0
    val text = Modifier.layoutId(DockId.TEXT)
    val narrow = com.finmax.ui.Device.narrow
    if (playTarget != null) {
        val label = buildString {
            append(if (resumeTicks > 0) "Resume" else "Play")
            if (isSeries) playTarget.parentIndexNumber?.let { append(" S$it:E${playTarget.indexNumber}") }
        }
        val play = { nav.push(Route.Player(playTarget.id, false, state.mediaSourceId, state.audioIndex, state.subtitleIndex, startMs = takeOver(), playlistId = playlistId)) }
        if (com.finmax.ui.components.roundPlay()) {
            com.finmax.ui.components.PlayButton(label, play, Modifier.focusMemory("play", initial = true))
        } else {
            com.finmax.ui.components.PlayButton(label, play, Modifier.layoutId(DockId.ON_PAGE).focusMemory("play", initial = true))
            if (com.finmax.ui.Device.touch) IconButton(Ic.Play, label, play, Modifier.layoutId(DockId.IN_BAR), primary = true)
        }
        if (resumeTicks > 0 && !narrow) {
            GhostButton("From start", {
                nav.push(Route.Player(playTarget.id, true, state.mediaSourceId, state.audioIndex, state.subtitleIndex, playlistId = playlistId))
            }, icon = Ic.Replay, modifier = text.focusMemory("fromstart"))
        }
    }
    state.trailer?.takeIf { !narrow }?.let { t ->
        GhostButton("Trailer", { nav.push(Route.Player(t.id, fromStart = true)) }, icon = Ic.Play, modifier = text.focusMemory("trailer"))
    }
    if (onEpisodes != null && isSeries && state.seasons.isNotEmpty()) GhostButton("Episodes", onEpisodes, text, arrow = true)
    if (!narrow && item.type == BaseItemKind.EPISODE && item.seriesId != null) {
        GhostButton("Series", { nav.push(Route.Detail(item.seriesId!!)) }, text, arrow = true)
    }
    val settings by FinmaxApp.instance.settings.state.collectAsState()
    if (com.finmax.ui.Device.touch && playTarget != null && settings.together) IconButton(Ic.Remote, "Play on TV", {
        nav.send = com.finmax.ui.remote.SendTo(playTarget.id, { null }, state.mediaSourceId, state.audioIndex, state.subtitleIndex) { nav.push(Route.Remote) }
    })
    // Play with its label needs the width of two round buttons.
    if (isPlayable && !tight()) IconButton(Ic.Subtitles, "Audio & Subtitles", { onMenu(DetailMenu.TRACKS) }, Modifier.focusMemory("tracks"))
    IconButton(
        if (state.favorite) Ic.Check else Ic.Add,
        if (state.favorite) "In My List" else "Add to My List",
        { state.toggleFavorite() },
        Modifier.focusMemory("fav"),
        active = state.favorite,
    )
    if (!narrow && item.type != BaseItemKind.BOX_SET) {
        IconButton(
            Ic.DoneAll, if (state.played) "Watched" else "Mark watched", { state.togglePlayed() },
            Modifier.focusMemory("played"), active = state.played,
        )
    }
    if (isPlayable || isSeries || narrow && item.type != BaseItemKind.BOX_SET) IconButton(Ic.More, "More", { onMenu(DetailMenu.MORE) }, Modifier.focusMemory("more"))
}

@Composable
private fun tight() = com.finmax.ui.Device.narrow && !com.finmax.ui.components.roundPlay()

/** What the button row leaves out: on a phone also what has a button of its own elsewhere. */
@Composable
private fun MorePanel(item: BaseItemDto, state: DetailState, repo: MediaRepository, playTarget: BaseItemDto?, playlistId: UUID?, onMenu: (DetailMenu) -> Unit, close: () -> Unit) {
    val nav = LocalNav.current
    val app = FinmaxApp.instance
    val wide = Modifier.fillMaxWidth()
    val isPlayable = item.type in setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO)
    val isSeries = item.type == BaseItemKind.SERIES
    fun act(block: () -> Unit) { close(); block() }
    com.finmax.ui.components.Popover("More", 380.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (com.finmax.ui.Device.touch) 2.dp else 6.dp)) {
            if (com.finmax.ui.Device.narrow) {
                if (playTarget != null && (playTarget.userData?.playbackPositionTicks ?: 0) > 0) PopoverItem("Play from the beginning", {
                    act { nav.push(Route.Player(playTarget.id, true, state.mediaSourceId, state.audioIndex, state.subtitleIndex, playlistId = playlistId)) }
                }, wide, icon = Ic.Replay)
                state.trailer?.let { t -> PopoverItem("Trailer", { act { nav.push(Route.Player(t.id, fromStart = true)) } }, wide, icon = Ic.Clapperboard) }
                item.seriesId?.takeIf { item.type == BaseItemKind.EPISODE }?.let { s -> PopoverItem("Go to the show", { act { nav.push(Route.Detail(s)) } }, wide, icon = Ic.Tv) }
                PopoverItem(if (state.played) "Mark as not watched" else "Mark as watched", { act { state.togglePlayed() } }, wide, icon = Ic.DoneAll)
            }
            if (isPlayable && tight()) PopoverItem("Audio & Subtitles", { onMenu(DetailMenu.TRACKS) }, wide, icon = Ic.Subtitles)
            if (isPlayable) PopoverItem("Add to playlist", { onMenu(DetailMenu.PLAYLIST) }, wide, icon = Ic.ListPlus)
            if (isPlayable || isSeries) {
                val likes = item.live().userData?.likes
                fun rate(v: Boolean) = act { app.appScope.launch { runCatching { repo.setLikes(item.id, v.takeIf { likes != v }) } } }
                PopoverItem("I like this", { rate(true) }, wide, icon = Ic.ThumbsUp, primary = likes == true)
                PopoverItem("Not for me", { rate(false) }, wide, icon = Ic.ThumbsDown, primary = likes == false)
            }
            if (item.type in setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.SERIES) && app.holyArrs.client.isSignedIn) {
                PopoverItem("Report a problem", { onMenu(DetailMenu.REPORT) }, wide, icon = Ic.Flag)
            }
        }
    }
}

private val longDate = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy")

@Composable
private fun SeasonTab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    com.finmax.ui.components.Surface(
        onClick = onClick,
        modifier = modifier,
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(com.finmax.ui.components.ButtonShape),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = if (selected) Fm.Text else Fm.TextDim,
            focusedContainerColor = Fm.Focus,
            focusedContentColor = Fm.OnFocus,
            pressedContainerColor = Fm.Focus,
            pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.05f,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = if (com.finmax.ui.Device.touch) 11.dp else 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium)
            Box(
                Modifier.padding(top = 3.dp).size(width = 14.dp, height = 2.dp)
                    .background(if (selected) Fm.Accent else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(1.dp)),
            )
        }
    }
}

@Composable
private fun PersonCard(p: org.jellyfin.sdk.model.api.BaseItemPerson, repo: MediaRepository, focus: Modifier = Modifier, onClick: () -> Unit) {
    Column(Modifier.arrive(p.id).width(92.dp)) {
        FocusTile(onClick = onClick, modifier = focus.fillMaxWidth().aspectRatio(2f / 3f)) {
            repo.personImage(p.id, p.primaryImageTag)?.let { AsyncImage(it, p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                ?: Text(p.name?.take(1) ?: "", style = MaterialTheme.typography.displaySmall, color = Fm.TextFaint, modifier = Modifier.align(Alignment.Center))
        }
        Text(p.name ?: "", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(p.role ?: "", style = MaterialTheme.typography.labelMedium, color = Fm.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val EpisodeWidth get() = if (com.finmax.ui.Device.narrow) 250.dp else 290.dp

/**
 * How many lines the longest description of these episodes takes, three at most. Every card keeps that much:
 * cards of different heights would move everything below while the row is swiped.
 */
@Composable
private fun descriptionLines(episodes: List<BaseItemDto>): Int {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(0)
    val style = MaterialTheme.typography.bodySmall
    val width = with(androidx.compose.ui.platform.LocalDensity.current) { EpisodeWidth.roundToPx() }
    return remember(episodes, style, width) {
        var most = 0
        for (e in episodes) {
            val text = e.overview?.takeIf { it.isNotBlank() } ?: continue
            most = maxOf(most, measurer.measure(text, style, maxLines = 3, constraints = androidx.compose.ui.unit.Constraints(maxWidth = width)).lineCount)
            if (most == 3) break
        }
        most
    }
}

@Composable
private fun EpisodeCard(ep: BaseItemDto, lines: Int, onClick: () -> Unit) {
    val width = EpisodeWidth
    Column(Modifier.width(width)) {
        MediaCard(ep, CardStyle.LANDSCAPE, onClick = onClick, width = width, overlayText = false, modifier = Modifier.focusMemory("ep/${ep.id}"))
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("%02d".format(ep.indexNumber ?: 0), style = MaterialTheme.typography.headlineSmall, color = Fm.Accent)
            Text(ep.name ?: "", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 2.dp))
        }
        Text(
            listOfNotNull(ep.runTimeTicks?.let { formatRuntime(it / 10_000) }, ep.premiereDate?.format(longDate)).joinToString("  ·  "),
            style = MaterialTheme.typography.labelMedium, color = Fm.TextFaint, modifier = Modifier.padding(top = 2.dp),
        )
        if (lines > 0) Text(ep.overview ?: "", style = MaterialTheme.typography.bodySmall, color = Fm.TextDim, minLines = lines, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun techBadges(item: BaseItemDto): List<String> {
    val video = item.mediaStreams?.firstOrNull { it.type == MediaStreamType.VIDEO }
    val audio = item.mediaStreams?.firstOrNull { it.type == MediaStreamType.AUDIO && it.isDefault } ?: item.mediaStreams?.firstOrNull { it.type == MediaStreamType.AUDIO }
    return listOfNotNull(
        video?.width?.let { w -> when { w >= 3800 -> "4K"; w >= 1900 -> "HD"; w >= 1200 -> "720p"; else -> "SD" } },
        video?.videoRangeType?.serialName?.takeIf { it != "SDR" && it != "Unknown" },
        audio?.channels?.let { c -> when { c >= 8 -> "7.1"; c >= 6 -> "5.1"; c == 2 -> "Stereo"; else -> null } },
        "CC".takeIf { item.mediaStreams?.any { it.type == MediaStreamType.SUBTITLE } == true },
        item.mediaSourceCount?.takeIf { it > 1 }?.let { "$it versions" },
    )
}

@Composable
private fun TrackPicker(item: BaseItemDto, state: DetailState, onDone: () -> Unit) {
    val sources = item.mediaSources.orEmpty()
    val source = sources.firstOrNull { it.id == state.mediaSourceId } ?: sources.firstOrNull()
    val streams = source?.mediaStreams.orEmpty()
    SidePanel("Audio & Subtitles", width = 380.dp, footer = { PillButton("Done", onDone) }) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sources.size > 1) {
                item { Label("Version") }
                items(sources, key = { "v" + it.id }) { s ->
                    PopoverItem(s.name ?: s.id ?: "", {
                        state.mediaSourceId = s.id
                        state.audioIndex = null
                        state.subtitleIndex = null
                    }, primary = s.id == source?.id, modifier = Modifier.fillMaxWidth())
                }
            }
            item { Label("Audio") }
            items(streams.filter { it.type == MediaStreamType.AUDIO }, key = { "a" + it.index }) { s ->
                val selected = (state.audioIndex ?: source?.defaultAudioStreamIndex) == s.index
                PopoverItem(s.displayTitle ?: s.language ?: "Track ${s.index}", { state.audioIndex = s.index }, primary = selected,
                    modifier = Modifier.fillMaxWidth().focusMemory("pa/${s.index}", initial = selected))
            }
            item { Label("Subtitles") }
            item(key = "soff") {
                PopoverItem("Off", { state.subtitleIndex = -1 }, primary = state.subtitleIndex == -1, modifier = Modifier.fillMaxWidth())
            }
            items(streams.filter { it.type == MediaStreamType.SUBTITLE }, key = { "s" + it.index }) { s ->
                val selected = (state.subtitleIndex ?: source?.defaultSubtitleStreamIndex) == s.index
                PopoverItem(
                    listOfNotNull(s.displayTitle ?: s.language, "external".takeIf { s.isExternal }).joinToString("  ·  "),
                    { state.subtitleIndex = s.index }, primary = selected, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Adds the title to one of the user's playlists, or to a new one. */
@Composable
private fun PlaylistPicker(item: BaseItemDto, repo: MediaRepository, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var lists by remember { mutableStateOf<List<BaseItemDto>?>(null) }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { lists = runCatching { repo.playlists() }.getOrDefault(emptyList()) }
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { block() }.onSuccess { onDone() }.onFailure { error = friendlyError(it) }
            busy = false
        }
    }
    fun create() { if (name.isNotBlank()) run { repo.createPlaylist(name.trim(), item.id) } }
    SidePanel("Add to playlist", width = 380.dp) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (lists == null) items(3) { Bone(Modifier.fillMaxWidth().height(44.dp), CircleShape) }
            items(lists.orEmpty(), key = { it.id }) { p ->
                PopoverItem(
                    p.name ?: "Playlist", { run { repo.addToPlaylist(p.id, item.id) } },
                    modifier = Modifier.fillMaxWidth().focusMemory("pl/${p.id}", initial = p == lists?.firstOrNull()),
                )
            }
            item { Label("New playlist") }
            item {
                com.finmax.ui.login.FmTextField(
                    name, { name = it }, "Name", Modifier.fillMaxWidth(), requestFocus = lists?.isEmpty() == true, onDone = ::create,
                )
            }
            item { PillButton("Create and add", ::create, primary = name.isNotBlank()) }
            error?.let { e -> item { Text(e, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim) } }
        }
    }
}

@Composable
private fun Label(text: String) = Overline(text, Modifier.padding(start = 14.dp, top = 12.dp, bottom = 2.dp))
