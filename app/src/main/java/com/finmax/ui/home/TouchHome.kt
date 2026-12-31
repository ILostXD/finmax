package com.finmax.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.finmax.FinmaxApp
import com.finmax.data.MediaRepository
import com.finmax.ui.Device
import com.finmax.ui.LocalNav
import com.finmax.ui.Navigator
import com.finmax.data.live
import com.finmax.ui.Route
import com.finmax.ui.components.texts
import com.finmax.ui.components.CardStyle
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.HeroSlide
import com.finmax.ui.components.IconButton
import com.finmax.ui.components.Ic
import com.finmax.ui.components.MediaRow
import com.finmax.ui.components.MessagePanel
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.SkeletonRow
import com.finmax.ui.components.TouchBrowse
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/** Home on a phone or tablet: the same titles and rows as on the TV, in one scrolling page. */
@Composable
internal fun TouchHome(state: HomeState, repo: MediaRepository) {
    val nav = LocalNav.current
    val scores = state.featured.map { com.finmax.ui.components.scores(it) }
    val slides = remember(state.featured, scores) {
        state.featured.mapIndexed { i, item ->
            HeroSlide(
                key = item.id.toString(), art = repo.backdrop(item),
                overline = listOfNotNull("Featured", typeLabel(item)).joinToString("  ·  "),
                title = item.name ?: "", logo = repo.logo(item),
                facts = listOfNotNull(item.genres?.firstOrNull(), item.productionYear?.toString()) + scores[i].texts(),
                badge = item.officialRating, overview = item.overview ?: "",
            ) { SlideActions(item, repo, nav) }
        }
    }
    TouchBrowse(Route.Home, state.rows, slides, state.loading, refresh = state::again, onSlide = { state.index = it }) {
        if (state.loading && state.sections.isEmpty()) items(2) { SkeletonRow(CardStyle.POSTER, 6) }
        state.error?.takeIf { state.sections.isEmpty() }?.let { e ->
            item { MessagePanel("Nothing to show yet", e, actionLabel = "Try again", onAction = { state.refresh() }) }
        }
        items(state.sections, key = { it.key }) { section ->
            if (section.kind == RowKind.GENRES) LazyRow(
                state = state.rowState(section.key),
                contentPadding = PaddingValues(horizontal = Fm.SafeH, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(Fm.CardGap),
            ) {
                itemsIndexed(section.items, key = { _, g -> g.id }) { i, g ->
                    if (g.id == com.finmax.ui.library.PickTileItem.id) com.finmax.ui.library.PickTile({ nav.push(Route.Pick) })
                    else GenreTile(g.name ?: "", state.genreArt[g.name], i, onClick = { nav.push(Route.Genre(g.name ?: "", null)) }, onFocused = {})
                }
                section.seeAll?.let { all -> item(key = "all") { com.finmax.ui.components.SeeAllCard({ nav.push(all) }, Modifier.size(156.dp, 86.dp)) } }
            } else {
                val poster = section.kind == RowKind.POSTER
                MediaRow(
                    section.title, section.items, if (poster) CardStyle.POSTER else CardStyle.LANDSCAPE, section.key, onOpen = { nav.open(it) },
                    state = state.rowState(section.key), cardWidth = if (!Device.narrow) null else if (poster) 148.dp else 272.dp, seeAll = section.seeAll,
                )
            }
        }
    }
}

@Composable
private fun SlideActions(slide: BaseItemDto, repo: MediaRepository, nav: Navigator) {
    val item = slide.live()
    val fav = item.userData?.isFavorite == true
    val resumable = (item.userData?.playbackPositionTicks ?: 0) > 0
    com.finmax.ui.components.PlayButton(
        if (resumable) "Resume" else "Play now",
        { if (item.type == BaseItemKind.SERIES) nav.push(Route.Detail(item.id)) else nav.push(Route.Player(item.id)) },
    )
    GhostButton("Details", { nav.push(Route.Detail(item.id)) })
    IconButton(
        if (fav) Ic.Check else Ic.Add, if (fav) "In My List" else "Add to My List",
        { FinmaxApp.instance.appScope.launch { runCatching { repo.setFavorite(item.id, !fav) } } }, active = fav,
    )
}
