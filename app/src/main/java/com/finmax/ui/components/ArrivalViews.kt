package com.finmax.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.data.Arrived
import com.finmax.data.OnTheWay
import com.finmax.data.withDashes
import com.finmax.ui.Device
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.delay
import java.util.UUID

/** Where the things asked for are, on their title's page: words, and a bar once there is something to measure. */
@Composable
fun ArrivalLines(coming: List<OnTheWay>) = coming.forEach { c ->
    Column(Modifier.padding(top = 16.dp).widthIn(max = 340.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        val what = if (c.copy) "New copy" + c.name.substringAfter("  ", "").let { if (it.isEmpty()) "" else " of $it" } + "  ·  " else ""
        Text(what + c.words, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = Fm.TextDim)
        c.progress?.let { Box(Modifier.clip(CircleShape)) { ProgressStripe(it.toFloat()) } }
    }
}

/** Tells for a few seconds that something arrived. Never over the player: it waits until that is closed. */
@Composable
internal fun BoxScope.ArrivalNews(nav: Navigator) {
    val arrivals = FinmaxApp.instance.arrivals
    suspend fun open(key: String) {
        val id = runCatching { FinmaxApp.instance.repo.tmdbIds()[key]?.let { UUID.fromString(it.withDashes()) } }.getOrNull() ?: return
        if (nav.top.route != Route.Detail(id)) nav.push(Route.Detail(id))
    }
    LaunchedEffect(arrivals.toOpen) {
        val key = arrivals.toOpen ?: return@LaunchedEffect
        open(key)
        arrivals.toOpen = null
    }
    val news = arrivals.news.firstOrNull().takeIf { nav.top.route !is Route.Player && Device.menus == 0 }
    var last by remember { mutableStateOf<Arrived?>(null) }
    if (news != null) last = news
    LaunchedEffect(news) {
        if (news == null) return@LaunchedEffect
        delay(7_000)
        arrivals.news.remove(news)
    }
    val from = if (Device.touch) -1 else 1
    AnimatedVisibility(
        news != null,
        if (Device.touch) Modifier.align(Alignment.TopCenter).padding(top = Device.top + 8.dp, start = 16.dp, end = 16.dp) else Modifier.align(Alignment.BottomEnd).padding(end = Fm.SafeH, bottom = Fm.SafeV),
        enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 2 * from }, exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 * from },
    ) {
        val a = last ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(18.dp)
        Row(
            Modifier.widthIn(max = 420.dp).clip(shape).background(Fm.Surface).border(1.dp, Fm.Mist.copy(alpha = 0.14f), shape)
                .then(if (Device.touch) Modifier.clickable { arrivals.news.remove(a); if (a.good) arrivals.toOpen = a.key } else Modifier)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 18.dp, vertical = 14.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Icon(if (a.good) Ic.CheckCircle else Ic.Clock, null, Modifier.size(24.dp), tint = Fm.Accent)
            Column {
                Text(a.name, style = MaterialTheme.typography.titleSmall, color = Fm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.text, style = MaterialTheme.typography.bodySmall, color = Fm.TextDim)
            }
        }
    }
}
