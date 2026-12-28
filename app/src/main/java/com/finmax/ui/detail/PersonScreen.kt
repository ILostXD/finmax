package com.finmax.ui.detail

import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import com.finmax.ui.components.rememberGridScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.finmax.FinmaxApp
import com.finmax.data.MediaRepository
import com.finmax.data.SeerrItem
import com.finmax.data.SeerrPerson
import com.finmax.data.SeerrPersonInfo
import com.finmax.data.careerOf
import com.finmax.data.jobOf
import com.finmax.data.notIn
import com.finmax.data.tmdb
import com.finmax.data.withDashes
import com.finmax.ui.Device
import com.finmax.ui.LocalEntry
import com.finmax.ui.LocalNav
import com.finmax.ui.components.BackBar
import com.finmax.ui.components.Bone
import com.finmax.ui.components.BoneLines
import com.finmax.ui.components.boneCards
import com.finmax.ui.components.CardMenu
import com.finmax.ui.components.CardStyle
import com.finmax.ui.components.ErrorPanel
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.Load
import com.finmax.ui.components.LogoLift
import com.finmax.ui.components.MediaCard
import com.finmax.ui.components.Overline
import com.finmax.ui.components.Popover
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.TouchBarHeight
import com.finmax.ui.components.Wordmark
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.holdUpStaysInside
import com.finmax.ui.components.loadState
import com.finmax.ui.components.playKey
import com.finmax.ui.components.popoverBlur
import com.finmax.ui.components.posterMin
import com.finmax.ui.components.readByRemote
import com.finmax.ui.components.scrolled
import com.finmax.ui.discover.SeerrCard
import com.finmax.ui.discover.openSeerr
import com.finmax.ui.home.open
import com.finmax.ui.library.wide
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import java.time.LocalDate
import java.util.UUID

/**
 * Someone from the library ([id]) or from Discover ([from]). The library knows their titles here and often little
 * else; Discover, when it is set up, adds the biography and everything else they were in.
 */
internal class PersonState(private val repo: MediaRepository, id: UUID?, val from: SeerrPerson?) : ScreenState() {
    val person = loadState<BaseItemDto?>()
    private val discover = FinmaxApp.instance.discover.takeIf { it.isConfigured }
    /** Library and Discover have both answered: the page can come in whole. */
    val whole = loadState<Unit>()
    private var credits: List<SeerrItem> = emptyList()
    var info by mutableStateOf<SeerrPersonInfo?>(null)
    var titles by mutableStateOf<List<BaseItemDto>>(emptyList())
    var others by mutableStateOf<List<SeerrItem>>(emptyList())
    /** The library has answered: from here on it is known where the page starts. */
    var settled by mutableStateOf(false)
    var career by mutableStateOf("")
    /** Still asking Discover what else they were in. */
    var looking by mutableStateOf(discover != null)
    private var roles by mutableStateOf<Map<UUID, String>>(emptyMap())
    val grid = LazyGridState()

    init {
        load(person) {
            id?.let { repo.item(it) }.also { p ->
                val asked = (from?.id ?: p?.tmdb())?.takeIf { it > 0 }?.let(::askDiscover)
                if (asked == null) { looking = false; if (from != null) settled = true }
                load(whole) { asked?.join() }
            }
        }
        if (id != null) scope.launch {
            show(runCatching { repo.items(types = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), personIds = listOf(id), limit = 200).items }.getOrDefault(emptyList()))
            settled = true
        }
    }

    private fun askDiscover(tmdbId: Int): Job? {
        val d = discover ?: return null
        val about = scope.launch { info = runCatching { d.person(tmdbId) }.getOrNull(); count() }
        scope.launch {
            val all = runCatching { d.credits(tmdbId) }.getOrDefault(emptyList())
            val here = runCatching { repo.tmdbIds() }.getOrDefault(emptyMap()).mapValues { (_, id) -> UUID.fromString(id.withDashes()) }
            roles = all.mapNotNull { t -> (here[t.key] ?: return@mapNotNull null) to (t.role ?: return@mapNotNull null) }.toMap()
            val ids = all.mapNotNull { here[it.key] }.distinct()
            if (from != null) {
                if (ids.isNotEmpty()) show(runCatching { repo.items(ids = ids, limit = ids.size).items }.getOrDefault(emptyList()))
                settled = true
            }
            others = all.notIn(here.keys)
            looking = false
            credits = all
            count()
        }
        return about
    }

    private fun count() { career = (info?.career ?: careerOf(credits)).line }

    /** Newest first: what they're doing lately leads. */
    private fun show(found: List<BaseItemDto>) { titles = found.sortedByDescending { it.premiereDate ?: it.dateCreated } }

    fun role(t: BaseItemDto) = roles[t.id]
}

internal fun com.finmax.ui.Entry.personState(id: UUID?, from: SeerrPerson? = null) =
    holders.getOrPut("person/${id ?: from?.id}") { PersonState(FinmaxApp.instance.repo, id, from) } as PersonState

private val dateFormat = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy")
private fun date(iso: String?) = iso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/**
 * A person's page: who they are, what of theirs is in the library, and with Discover set up everything else they
 * were in. On the TV the facts stand on the left; by finger they open the page.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PersonScreen(id: UUID?, from: SeerrPerson? = null) {
    val repo = FinmaxApp.instance.repo
    val state = LocalEntry.current.personState(id, from)
    val nav = LocalNav.current
    val person = (state.person.value as? Load.Ok<BaseItemDto?>)?.value
    (state.person.value as? Load.Failed)?.let { ErrorPanel(it.message, { }); return }
    val touch = Device.touch
    val info = state.info
    val name = person?.name ?: info?.name ?: from?.name ?: ""
    val biography = (person?.overview?.takeIf { it.isNotBlank() } ?: info?.biography)?.replace('\u00A0', ' ') // they keep words together that may part
    var reading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val entry = LocalEntry.current

    val waiting = state.whole.value is Load.Loading
    val photo = @Composable {
        Box(Modifier.width(if (!touch) 132.dp else if (Device.narrow) 124.dp else 170.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(Fm.Surface)) {
            val picture = person?.let { repo.personImage(it.id, it.imageTags?.get(ImageType.PRIMARY), 500) } ?: info?.photo ?: from?.photo
            picture?.let { AsyncImage(it, name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
    }
    val facts = @Composable {
        (jobOf(info?.department) ?: " ".takeIf { waiting })?.let { Overline(it, Modifier.padding(bottom = 4.dp)) } // its line is kept free, or the name would move down
        if (name.isEmpty() && waiting) Bone(Modifier.padding(top = 6.dp).size(170.dp, 26.dp))
        else Text(name, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (state.career.isNotEmpty()) Text(state.career, style = MaterialTheme.typography.bodySmall, color = Fm.Text, modifier = Modifier.padding(top = 6.dp))
        val born = person?.premiereDate?.toLocalDate() ?: date(info?.birthday)
        if (born == null && waiting) BoneLines(0.8f, 0.55f, 0.7f, modifier = Modifier.padding(top = 14.dp))
        if (born != null) {
            val died = person?.endDate?.toLocalDate() ?: date(info?.deathday)
            val age = java.time.Period.between(born, died ?: LocalDate.now()).years
            Spacer(Modifier.height(12.dp))
            Overline(if (died != null) "Lived" else "Born")
            Text(
                born.format(dateFormat) + (died?.let { " – " + it.format(dateFormat) } ?: "") + "  ·  age $age",
                style = MaterialTheme.typography.bodySmall, color = Fm.Text,
            )
            (person?.productionLocations?.firstOrNull() ?: info?.place)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Fm.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Fm.Bg)) {
        Box(Modifier.fillMaxSize().popoverBlur(reading, BiographyWidth)) {
            Row(Modifier.fillMaxSize().padding(start = if (touch) 0.dp else Fm.SafeH, top = if (touch) 0.dp else Fm.SafeV)) {
                if (!touch) Column(Modifier.width(280.dp).fillMaxHeight().padding(bottom = Fm.SafeV)) {
                    Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) { Wordmark(20.dp, Modifier.padding(bottom = LogoLift)) }
                    Spacer(Modifier.height(18.dp))
                    photo()
                    Spacer(Modifier.height(14.dp))
                    facts()
                    if (biography == null && waiting) BoneLines(1f, 0.95f, 1f, 0.9f, 0.6f, modifier = Modifier.padding(top = 18.dp))
                    biography?.let {
                        // Takes what is left of the height; the rest is behind the button.
                        var cut by remember(it) { mutableStateOf(false) }
                        Text(
                            it, style = MaterialTheme.typography.bodySmall, color = Fm.TextDim, overflow = TextOverflow.Ellipsis,
                            onTextLayout = { l -> cut = l.hasVisualOverflow },
                            modifier = Modifier.padding(top = 10.dp).weight(1f, fill = false),
                        )
                        if (cut) GhostButton("Read more", { reading = true }, Modifier.padding(top = 8.dp).offset(x = (-6).dp).focusMemory("bio"))
                    }
                }
                CompositionLocalProvider(LocalBringIntoViewSpec provides if (touch) LocalBringIntoViewSpec.current else rememberGridScroll(48.dp)) { LazyVerticalGrid(
                    state = state.grid,
                    columns = GridCells.Adaptive(posterMin(118.dp)),
                    contentPadding = PaddingValues(start = if (touch) Fm.SafeH else 36.dp, end = Fm.SafeH, top = if (touch) TouchBarHeight + 4.dp else 4.dp, bottom = 48.dp + Device.bottom),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f).holdUpStaysInside(),
                ) {
                    if (touch) wide("who") {
                        Column(Modifier.animateContentSize()) {
                            Row {
                                photo()
                                Column(Modifier.padding(start = 18.dp).weight(1f)) { facts() }
                            }
                            biography?.let { Biography(it) }
                            if (biography == null && waiting) BoneLines(1f, 0.95f, 1f, 0.9f, 0.6f, modifier = Modifier.padding(top = 24.dp, bottom = 12.dp))
                        }
                    }
                    if (state.titles.isNotEmpty()) wide("here") { Heading("In your library", state.titles.size) }
                    itemsIndexed(state.titles, key = { _, t -> t.id }) { i, t ->
                        Titled(t.name ?: "", state.role(t) ?: t.productionYear?.toString()) {
                            MediaCard(t, CardStyle.POSTER, onClick = { nav.open(t) }, modifier = Modifier.focusMemory("p/${t.id}", initial = i == 0).playKey(t, nav).fillMaxWidth())
                        }
                    }
                    if (state.others.isNotEmpty() && state.settled) wide("others") { Heading("More on Discover", state.others.size) }
                    if (state.settled) itemsIndexed(state.others, key = { _, t -> t.key }) { i, t ->
                        Titled(t.title, t.role ?: t.year) {
                            SeerrCard(
                                t, Modifier.fillMaxWidth().aspectRatio(2f / 3f).focusMemory("sp/${t.key}", initial = i == 0 && state.titles.isEmpty()), onFocus = {},
                                onHold = { nav.menu = CardMenu(seerr = t) },
                            ) { nav.openSeerr(t) }
                        }
                    }
                    if (!state.settled || state.looking) {
                        wide("wait") { Box { Bone(Modifier.padding(top = if (touch) 24.dp else 8.dp, bottom = 6.dp).size(170.dp, 20.dp)) } }
                        boneCards(captioned = true)
                    }
                } }
            }
        }
        if (touch) BackBar { state.grid.scrolled() }
        if (reading && biography != null) {
            BackHandler {
                reading = false
                // As it goes, the panel's focus falls to the first poster.
                scope.launch { delay(50); entry.focusKey = "bio"; entry.refocus() }
            }
            Popover(name, BiographyWidth) {
                val scroll = rememberScrollState()
                Text(biography, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, modifier = Modifier.readByRemote(scroll).padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

private val BiographyWidth = 460.dp

@Composable
private fun Heading(text: String, count: Int) {
    Row(Modifier.padding(top = if (Device.touch) 18.dp else 2.dp), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = Fm.Text)
        Text("$count", style = MaterialTheme.typography.titleSmall, color = Fm.TextFaint, modifier = Modifier.padding(bottom = 2.dp))
    }
}

/** A poster with its title and the part played in it below, like the cast's cards. */
@Composable
private fun Titled(title: String, part: String?, card: @Composable () -> Unit) {
    Column {
        card()
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(part ?: "", style = MaterialTheme.typography.labelMedium, color = Fm.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** By finger: a few lines, and all of it after a tap. */
@Composable
private fun Biography(text: String) {
    var open by remember(text) { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    Column(
        Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .then(if (cut || open) Modifier.clickable(onClickLabel = if (open) "Read less" else "Read more") { open = !open } else Modifier),
    ) {
        Text(
            text, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, maxLines = if (open) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow },
        )
        if (cut || open) Text(if (open) "Read less" else "Read more", style = MaterialTheme.typography.titleSmall, color = Fm.Accent, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
    }
}
