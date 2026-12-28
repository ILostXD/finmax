package com.finmax.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.data.LiveItems
import com.finmax.data.SeerrItem
import com.finmax.data.live
import com.finmax.ui.Device
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.discover.openSeerr
import com.finmax.ui.home.open
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/** What holding OK (or a finger) on a card offers. One of [item] (library) and [seerr] (Discover) is set. */
class CardMenu(
    val item: BaseItemDto? = null,
    val seerr: SeerrItem? = null,
    /** The page with everything in the card's row. */
    val seeAll: Route? = null,
    /** The card's row on Home. */
    val row: String? = null,
) {
    /** OK is still down from opening the menu: until it is let go, the card keeps the focus, or the release would press the menu's first row. */
    var held by mutableStateOf(!Device.touch)
}

private val playable = setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO)
private val places = setOf(BaseItemKind.COLLECTION_FOLDER, BaseItemKind.USER_VIEW, BaseItemKind.GENRE)

/** What to do when this card is held, or null for cards that aren't a title. */
fun BaseItemDto.cardMenu(nav: Navigator, seeAll: Route? = null, row: String? = null): (() -> Unit)? =
    if (type in places) null else ({ nav.menu = CardMenu(this, seeAll = seeAll, row = row) })

@Composable
fun CardMenuPanel(menu: CardMenu, nav: Navigator) {
    val app = FinmaxApp.instance
    val page = remember { nav.top }
    val card = remember { page.focusKey }
    var removed by remember { mutableStateOf<(suspend () -> Unit)?>(null) }

    /** Closes, gives the focus back to the card, then does [act]: its list may change and look for the card's neighbour. */
    fun close(act: (suspend () -> Unit)? = null) {
        val left = removed != null
        nav.menu = null
        app.appScope.launch {
            delay(50) // the menu's focus falls to some other control as it goes, which would be remembered instead
            page.focusKey = card
            if (nav.top === page) page.refocus()
            runCatching { act?.invoke() }
            if (left) LiveItems.changed()
        }
    }
    fun go(where: () -> Unit) { close(); where() }
    BackHandler { close() }
    // Held in Search: the keyboard would cover the menu's last entries.
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (Device.touch) keyboard?.hide() }

    val title = menu.item?.let { if (it.type == BaseItemKind.EPISODE) listOfNotNull(it.episodeLabel(), it.name).joinToString("  ") else it.name } ?: menu.seerr?.title.orEmpty()
    Popover(title, CleanupWidth, wait = { menu.held }) {
        val gone = removed
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (Device.touch) 2.dp else 6.dp)) {
            if (gone != null) Removed({ close() }, { removed = null; close(gone) })
            else {
                menu.item?.let { Choices(it.live(), menu, nav, ::go, ::close) { removed = it } }
                menu.seerr?.let { PopoverItem("Details", { go { nav.openSeerr(it) } }, Modifier.fillMaxWidth(), icon = Ic.Info) }
                menu.seeAll?.let { PopoverItem("See all", { go { nav.push(it) } }, Modifier.fillMaxWidth(), icon = Ic.Grid) }
            }
        }
    }
}

@Composable
private fun Removed(onClose: () -> Unit, onUndo: () -> Unit) {
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(30); runCatching { done.requestFocus() } }
    Text(
        "Removed. If you play it again, it starts from the beginning.", style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
    )
    PopoverItem("Close", onClose, Modifier.fillMaxWidth().focusRequester(done), icon = Ic.Check)
    PopoverItem("Undo", onUndo, Modifier.fillMaxWidth(), icon = Ic.Undo)
}

@Composable
private fun Choices(
    item: BaseItemDto, menu: CardMenu, nav: Navigator, go: (() -> Unit) -> Unit, close: ((suspend () -> Unit)?) -> Unit,
    /** Taken off the list; called with what puts it back. */
    onRemoved: (suspend () -> Unit) -> Unit,
) {
    val app = FinmaxApp.instance
    val repo = app.repo
    val wide = Modifier.fillMaxWidth()
    val data = item.userData
    val position = data?.playbackPositionTicks ?: 0
    if (item.type in playable) {
        PopoverItem(if (position > 0) "Resume" else "Play", { go { nav.push(Route.Player(item.id)) } }, wide, icon = Ic.Play)
        if (position > 0) PopoverItem("Play from the beginning", { go { nav.push(Route.Player(item.id, fromStart = true)) } }, wide, icon = Ic.Replay)
    }
    PopoverItem("Details", { go { nav.open(item) } }, wide, icon = Ic.Info)
    item.seriesId?.takeIf { item.type == BaseItemKind.EPISODE }?.let { s -> PopoverItem("Go to the show", { go { nav.push(Route.Detail(s)) } }, wide, icon = Ic.Tv) }
    // An episode waiting in Next Up has no position; there the card itself is what is taken away.
    val nextUp = position == 0L && menu.row in setOf("resume", "nextup")
    if (position > 0 || nextUp) {
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        PopoverItem(if (menu.row == "nextup") "Remove from Next Up" else "Remove from Continue Watching", {
            if (!busy) {
                busy = true
                app.appScope.launch {
                    runCatching { repo.stopWatching(item) }.onSuccess { onRemoved(it) }.onFailure { error = friendlyError(it) }
                    busy = false
                }
            }
        }, wide, icon = Ic.ListRemove)
        error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Fm.Error, modifier = Modifier.padding(horizontal = 14.dp)) }
    }
    val fav = data?.isFavorite == true
    PopoverItem(if (fav) "Remove from My List" else "Add to My List", { close { repo.setFavorite(item.id, !fav) } }, wide, icon = if (fav) Ic.Check else Ic.Add)
    if (item.type != BaseItemKind.BOX_SET && item.type != BaseItemKind.PLAYLIST) {
        val played = data?.played == true
        PopoverItem(if (played) "Mark as not watched" else "Mark as watched", { close { repo.setPlayed(item.id, !played) } }, wide, icon = Ic.DoneAll)
    }
    if (item.type in playable || item.type == BaseItemKind.SERIES) {
        val likes = data?.likes
        PopoverItem("I like this", { close { repo.setLikes(item.id, if (likes == true) null else true) } }, wide, icon = Ic.ThumbsUp, primary = likes == true)
        PopoverItem("Not for me", { close { repo.setLikes(item.id, if (likes == false) null else false) } }, wide, icon = Ic.ThumbsDown, primary = likes == false)
    }
}
