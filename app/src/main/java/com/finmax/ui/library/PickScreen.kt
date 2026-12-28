package com.finmax.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.data.LiveItems
import com.finmax.data.MediaRepository
import com.finmax.data.PickMood
import com.finmax.data.PickRules
import com.finmax.data.PickTime
import com.finmax.data.Pickable
import com.finmax.ui.LocalNav
import com.finmax.ui.components.CardStyle
import com.finmax.ui.components.FocusTile
import com.finmax.ui.components.Ic
import com.finmax.ui.components.MediaCard
import com.finmax.ui.components.MessagePanel
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.ScreenState
import com.finmax.ui.components.boneCards
import com.finmax.ui.components.WrapRow
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.friendlyError
import com.finmax.ui.components.playKey
import com.finmax.ui.entryState
import com.finmax.ui.home.formatRuntime
import com.finmax.ui.home.open
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/** Home's way to "Pick for me": the first tile of the Genres row. */
val PickTileItem = BaseItemDto(id = java.util.UUID(0, 0x1F1C), type = BaseItemKind.GENRE, name = "Pick for me")

@Composable
fun PickTile(onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    FocusTile(onClick, modifier.size(156.dp, 86.dp), shape = com.finmax.ui.home.HomeCardShape, focusedScale = 1.06f, onFocused = onFocused, glow = false) {
        Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Icon(Ic.Sparkles, null, Modifier.size(22.dp), tint = Fm.Accent)
            Text("Pick for me", style = MaterialTheme.typography.titleSmall, color = Fm.Text)
        }
    }
}

private class PickState(private val repo: MediaRepository) : ScreenState() {
    var time by mutableStateOf(PickTime.TWO); private set
    var mood by mutableStateOf(PickMood.ANY); private set
    var moods by mutableStateOf(listOf(PickMood.ANY)); private set
    /** Null while looking. */
    var picks by mutableStateOf<List<BaseItemDto>?>(null); private set
    var more by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    val grid = LazyGridState()

    private var names = emptyList<String>()
    private var pool = emptyList<BaseItemDto>()
    private var pooled: PickMood? = null
    private val seen = HashSet<String>()
    private var job: Job? = null

    init { look() }

    fun choose(t: PickTime = time, m: PickMood = mood) {
        if (t == time && m == mood) return
        time = t; mood = m
        seen.clear()
        look()
    }

    private fun candidates() = pool.map {
        val d = LiveItems.of(it) ?: it.userData
        Pickable(
            it.id.toString(), it.type == BaseItemKind.SERIES, it.runTimeTicks?.takeIf { t -> t > 0 }?.let { t -> (t / 600_000_000).toInt() }, it.genres.orEmpty(),
            begun = (d?.playbackPositionTicks ?: 0) > 0, disliked = d?.likes == false,
        )
    }

    /** Three titles not shown yet; from the top again when all have been. */
    fun look() {
        job?.cancel()
        error = null
        val mood = mood
        job = scope.launch {
            runCatching {
                if (names.isEmpty()) { names = repo.genreNames(); moods = PickRules.moods(names) }
                if (pooled != mood) {
                    picks = null
                    pool = repo.unwatched(PickRules.genresFor(mood, names).takeIf { mood != PickMood.ANY })
                    pooled = mood
                }
                val all = candidates()
                var ids = PickRules.pick(all, time, mood, seen)
                if (ids.isEmpty() && seen.isNotEmpty()) { seen.clear(); ids = PickRules.pick(all, time, mood, seen) }
                seen += ids
                more = ids.size == PickRules.COUNT && PickRules.pick(all, time, mood, emptySet<String>() + ids).isNotEmpty()
                val byId = pool.associateBy { it.id.toString() }
                picks = ids.mapNotNull { byId[it] }
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                error = friendlyError(it)
            }
        }
    }
}

/** Say how much time there is and what mood fits; get three unwatched titles. */
@Composable
fun PickScreen() {
    val repo = FinmaxApp.instance.repo
    val nav = LocalNav.current
    val state = entryState { PickState(repo) }
    GridPage("Pick for me", WideCell, state.grid, controls = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("How much time do you have?", style = MaterialTheme.typography.titleSmall, color = Fm.TextDim)
            WrapRow(Modifier, gap = 10.dp) {
                PickTime.entries.forEach { t -> PillButton(t.label, { state.choose(t = t) }, Modifier.focusMemory("time/$t", initial = t == PickTime.TWO), icon = Ic.Check.takeIf { state.time == t }) }
            }
            Text("What are you in the mood for?", style = MaterialTheme.typography.titleSmall, color = Fm.TextDim, modifier = Modifier.padding(top = 4.dp))
            WrapRow(Modifier, gap = 10.dp) {
                state.moods.forEach { m -> PillButton(m.label, { state.choose(m = m) }, Modifier.focusMemory("mood/$m"), icon = Ic.Check.takeIf { state.mood == m }) }
            }
        }
    }) {
        val picks = state.picks
        val e = state.error
        when {
            e != null -> wide("error") { MessagePanel("Couldn't load this", e, actionLabel = "Try again", onAction = { state.look() }) }
            picks == null -> boneCards(3, 16f / 9f)
            picks.isEmpty() -> wide("empty") { MessagePanel("Nothing fits", "No unwatched title matches both. Try more time or another mood.") }
            else -> {
                items(picks, key = { it.id }) { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MediaCard(item, CardStyle.LANDSCAPE, onClick = { nav.open(item) }, modifier = Modifier.focusMemory("t/${item.id}").playKey(item, nav).fillMaxWidth())
                        val length = item.runTimeTicks?.takeIf { it > 0 }?.let { formatRuntime(it / 10_000) + if (item.type == BaseItemKind.SERIES) " an episode" else "" }
                        Text(
                            listOfNotNull(length, item.genres?.take(2)?.joinToString(", ")?.takeIf { it.isNotEmpty() }).joinToString("  ·  "),
                            style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.more) wide("more") { WrapRow { PillButton("Show others", { state.look() }, Modifier.focusMemory("others"), icon = Ic.Refresh) } }
            }
        }
    }
}
