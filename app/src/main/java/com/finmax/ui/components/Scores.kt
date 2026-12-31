package com.finmax.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.R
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

/** "★ 7.8", "RT 93%"; [FactText] draws both with an icon. */
fun Pair<Double?, Int?>.texts(): List<String> = listOfNotNull(first?.let { "★ %.1f".format(it) }, second?.let(::tomatoes))

private fun tomatoes(percent: Int) = "RT $percent%"

/** One fact in a line. The star is an icon: the typeface has none, and the one from another sat too low. A Rotten Tomatoes score comes with their tomato (60% and up) or splat instead of the letters. */
@Composable
fun FactText(text: String, color: Color) {
    val score = text.takeIf { it.startsWith("RT ") && it.endsWith("%") }?.drop(3)
    val percent = score?.dropLast(1)?.toIntOrNull()
    if (text.startsWith("★ ")) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Filled.Star, "Rating", Modifier.size(13.dp), tint = color)
        Text(text.drop(2), style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    } else if (percent == null) Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    else Tomatoes(percent, color)
}

@Composable
fun Tomatoes(percent: Int, color: Color) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    val fresh = percent >= 60
    Image(painterResource(if (fresh) R.drawable.ic_rt_fresh else R.drawable.ic_rt_rotten), if (fresh) "Rotten Tomatoes, fresh" else "Rotten Tomatoes, rotten", Modifier.size(14.dp))
    Text("$percent%", style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
}
