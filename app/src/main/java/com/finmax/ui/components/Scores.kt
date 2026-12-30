package com.finmax.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.finmax.FinmaxApp
import com.finmax.data.Ratings
import com.finmax.data.SeerrItem
import com.finmax.data.mediaTypeOf
import com.finmax.data.tmdb
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import kotlin.math.roundToInt

/** The scores to show for a title, as chosen in Settings: stars out of 10, and Rotten Tomatoes in percent. */
@Composable
fun scores(item: BaseItemDto): Pair<Double?, Int?> {
    val key = item.takeIf { it.criticRating == null && (it.type == BaseItemKind.MOVIE || it.type == BaseItemKind.SERIES) }?.tmdb()?.let { "${mediaTypeOf(item.type)}/$it" }
    return scores(item.communityRating?.toDouble(), item.criticRating?.roundToInt(), key)
}

@Composable
fun scores(item: SeerrItem, rating: Double? = item.rating) = scores(rating, null, item.key)

@Composable
private fun scores(stars: Double?, critics: Int?, key: String?): Pair<Double?, Int?> {
    val app = FinmaxApp.instance
    val settings by app.settings.state.collectAsState()
    if (key != null && settings.ratings != Ratings.STARS) LaunchedEffect(key, settings.ratings) { app.critics.load(key) }
    return settings.ratings.of(stars, critics ?: key?.let { app.critics.of(it) })
}

/** "★ 7.8", "RT 93%". */
fun Pair<Double?, Int?>.texts(): List<String> = listOfNotNull(first?.let { "★ %.1f".format(it) }, second?.let(::tomatoes))

fun tomatoes(percent: Int) = "RT $percent%"
