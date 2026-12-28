package com.finmax.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.UUID

sealed interface Route {
    /** Top-level destinations reachable from the top bar. */
    sealed interface Tab : Route
    data object Home : Tab
    data object Movies : Tab
    data object Shows : Tab
    data object MyList : Tab
    data object Search : Tab
    data object Discover : Tab
    data object Settings : Tab

    data class Library(
        /** Null: everything of this type on the server. */
        val id: UUID?, val name: String, val type: org.jellyfin.sdk.model.api.CollectionType? = null,
        val sort: com.finmax.data.SortChoice = com.finmax.data.SortChoice.NAME,
    ) : Route
    /** A Home or title page row opened as a page; [shown] is what the row had, so nothing seen there disappears. */
    data class Titles(val title: String, val key: String, val wide: Boolean, val shown: List<org.jellyfin.sdk.model.api.BaseItemDto>) : Route
    data class Genres(val genres: List<org.jellyfin.sdk.model.api.BaseItemDto>, val art: Map<String, String>) : Route
    data class Cast(val people: List<org.jellyfin.sdk.model.api.BaseItemPerson>) : Route
    /** Everything watched, newest first. */
    data object History : Route
    /** "Pick for me": time and mood in, three unwatched titles out. */
    data object Pick : Route
    data class Genre(val name: String, val parentId: UUID?) : Route
    data class Detail(val id: UUID) : Route
    /** A cast or crew member: their photo, biography and everything of theirs in the library. */
    data class Person(val id: UUID) : Route
    /** A Discover title not (fully) in the library: its page, with the request button. */
    data class SeerrTitle(val item: com.finmax.data.SeerrItem, val requestNow: Boolean = false) : Route
    data class SeerrPerson(val person: com.finmax.data.SeerrPerson) : Route
    data class SeerrGenre(val genre: com.finmax.data.SeerrGenre) : Route
    /** A Discover row opened as a page; [items] when the row already holds them all. */
    data class SeerrRow(val title: String, val key: String, val items: List<com.finmax.data.SeerrItem>? = null) : Route
    /** What was asked of HolyArrs: on its way, waiting, and done lately. */
    data object Requests : Route
    data class SeerrGenres(val title: String, val genres: List<com.finmax.data.SeerrGenre>) : Route
    data class SeerrCast(val people: List<com.finmax.data.SeerrPerson>) : Route
    data class Player(
        val itemId: UUID,
        val fromStart: Boolean = false,
        val mediaSourceId: String? = null,
        val audioIndex: Int? = null,
        val subtitleIndex: Int? = null,
        /** Where to start; null resumes from the saved position (or the start with [fromStart]). */
        val startMs: Long? = null,
        /** Playing through a playlist: the queue is its items instead of the show's episodes. */
        val playlistId: UUID? = null,
        /** Set when playback moved to mpv (styled subtitles); otherwise the setting decides. */
        val mpv: Boolean = false,
    ) : Route
    data object Profiles : Route
    /** The phone as the TV's remote. */
    data object Remote : Route
}

/**
 * Back stack entry. [holders] keeps per-screen state objects alive while the entry is on the
 * stack (so returning to a screen restores its data and scroll position without reloading).
 */
class Entry(val route: Route, /** The tapped card (in the window) this page grows out of. */ val from: androidx.compose.ui.geometry.Rect? = null) {
    val holders = HashMap<String, Any>()
    var focusKey: String? = null
    var pendingRestore = false
    var restores by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    /** Something over the page took the focus and is gone: give it back to where it was. */
    fun refocus() { pendingRestore = true; restores++ }

    /** A list went from [before] to [after] (focus keys): if the focused card left it, focus its neighbour. */
    fun follow(before: List<String>, after: List<String>) {
        val at = focusKey ?: return
        if (at !in before || at in after) return
        focusKey = com.finmax.data.WatchRules.neighbour(at, before, after) ?: return
        refocus()
    }

    private val arrived = HashSet<Any>()
    private var wave = 0L
    private var inWave = 0

    /** How long something new on the page waits before it rises in, or null if it has been here before. */
    fun arrival(key: Any): Long? {
        if (!arrived.add(key)) return null
        val now = android.os.SystemClock.uptimeMillis()
        if (now - wave > 250) { wave = now; inWave = 0 }
        return (inWave++ * 35L).coerceAtMost(280L)
    }

    fun close() = holders.values.forEach { (it as? AutoCloseable)?.close() }
}

/** What the last change of page was, which decides how it moves. */
enum class Move { FADE, PUSH, POP, TAB_LEFT, TAB_RIGHT }

class Navigator {
    var move = Move.FADE
        private set
    /** Where the pages' top left corner is in the window. */
    var origin = androidx.compose.ui.geometry.Offset.Zero

    /** Open over the page: what a held card offers. */
    var menu by androidx.compose.runtime.mutableStateOf<com.finmax.ui.components.CardMenu?>(null)

    /** Open over the page: which TV should play this. */
    var send by androidx.compose.runtime.mutableStateOf<com.finmax.ui.remote.SendTo?>(null)

    val stack = mutableStateListOf(Entry(Route.Home))
    val top get() = stack.last()

    fun push(route: Route) {
        if (route == top.route) return // a double tap opens a page once
        // The player's picture is a hole in the window: it can't be scaled or moved along.
        move = if (route is Route.Player || top.route is Route.Player) Move.FADE else Move.PUSH
        stack.add(Entry(route, com.finmax.ui.components.TappedCard.bounds))
    }

    /** @return false when already at the root (caller decides whether to exit). */
    fun pop(): Boolean {
        if (stack.size <= 1) return false
        move = if (top.route is Route.Player) Move.FADE else Move.POP
        stack.removeAt(stack.lastIndex).close()
        top.pendingRestore = true
        return true
    }

    /** Tabs don't stack: Home stays at the root and at most one other tab sits above it. */
    fun tab(tab: Route.Tab) {
        if (top.route == tab) return
        val side = TabOrder.indexOf(tab) - TabOrder.indexOf(stack.getOrNull(1)?.route as? Route.Tab ?: Route.Home)
        while (stack.size > 1) stack.removeAt(stack.lastIndex).close()
        if (tab != Route.Home) stack.add(Entry(tab)) else top.pendingRestore = true
        move = if (side > 0) Move.TAB_RIGHT else if (side < 0) Move.TAB_LEFT else Move.POP
    }

    fun replace(route: Route) {
        stack.removeAt(stack.lastIndex).close()
        push(route)
        move = Move.FADE
    }

    fun reset() {
        stack.forEach { it.close() }
        stack.clear()
        stack.add(Entry(Route.Home))
    }
}

private val TabOrder = listOf(Route.Home, Route.Movies, Route.Shows, Route.MyList, Route.Discover, Route.Search, Route.Settings)

val LocalNav = staticCompositionLocalOf<Navigator> { error("No navigator") }
val LocalEntry = staticCompositionLocalOf<Entry> { error("No entry") }

/** Screen state that lives as long as the back stack entry (a lightweight ViewModel substitute). */
@Composable
@Suppress("UNCHECKED_CAST")
inline fun <reified T : Any> entryState(key: String = T::class.java.name, crossinline create: () -> T): T {
    val entry = LocalEntry.current
    return entry.holders.getOrPut(key) { create() } as T
}
