package com.finmax.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.finmax.ui.Device
import com.finmax.ui.theme.Fm

/** Stands softly breathing where something is about to be, in its size. */
@Composable
fun Bone(modifier: Modifier, shape: Shape = RoundedCornerShape(6.dp)) {
    // Read only while drawing: a page full of these costs no recomposition.
    val light = rememberInfiniteTransition(label = "bone").animateFloat(0.05f, 0.13f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "light")
    Box(modifier.testTag("bone").clip(shape).drawBehind { drawRect(Color.White, alpha = light.value) })
}

/** Lines of text to come, each as wide as its share of the column. */
@Composable
fun BoneLines(vararg widths: Float, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(9.dp)) {
    widths.forEach { Bone(Modifier.fillMaxWidth(it).height(12.dp)) }
}

/** A label over its value, as the facts on a title's page. */
@Composable
fun BoneFacts(modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(28.dp)) {
    listOf(80.dp, 190.dp).forEach { w -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Bone(Modifier.size(56.dp, 8.dp)); Bone(Modifier.size(w, 12.dp)) } }
}

/** Cards still loading in a grid: they stand in the grid's own cells, enough for the tallest tablet. */
fun LazyGridScope.boneCards(count: Int = 40, ratio: Float = 2f / 3f, captioned: Boolean = false) = items(count, key = { "bone/$it" }) {
    Column {
        Bone(Modifier.fillMaxWidth().aspectRatio(ratio), CardShape)
        if (captioned) BoneLines(0.8f, 0.5f, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
    }
}

/** A row still loading, with its title. [cardWidth]: the row's own card size where it isn't the usual one. */
@Composable
fun SkeletonRow(
    style: CardStyle = CardStyle.LANDSCAPE, count: Int = 5, captioned: Boolean = false,
    cardWidth: Dp = if (style == CardStyle.POSTER) posterWidth(140.dp) else if (Device.narrow) 272.dp else 248.dp,
) {
    Column {
        Bone(Modifier.padding(start = Fm.SafeH, top = 18.dp).size(180.dp, 20.dp))
        // Runs off the edge like the row it stands for; without the scroll the last card would be squeezed in.
        Row(Modifier.horizontalScroll(rememberScrollState(), enabled = false).padding(horizontal = Fm.SafeH, vertical = 12.dp), Arrangement.spacedBy(Fm.CardGap)) {
            repeat(count) {
                Column(Modifier.width(cardWidth)) {
                    Bone(Modifier.fillMaxWidth().aspectRatio(if (style == CardStyle.LANDSCAPE) 16f / 9f else 2f / 3f), CardShape)
                    if (captioned) BoneLines(0.9f, 0.6f, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
    }
}

/** A title's page before anything about the title is known. */
@Composable
fun TitleBones() {
    val words = @Composable {
        Bone(Modifier.size(if (Device.narrow) 260.dp else 380.dp, if (Device.narrow) 52.dp else 84.dp), RoundedCornerShape(12.dp))
        Spacer(Modifier.height(16.dp))
        Bone(Modifier.size(210.dp, 12.dp))
    }
    val buttons = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Bone(Modifier.size(PlayRowHeight), CircleShape)
            repeat(4) { Bone(Modifier.size(44.dp), CircleShape) }
        }
    }
    val text = @Composable { BoneLines(1f, 0.96f, 0.7f, modifier = Modifier.width(560.dp)) }
    if (Device.touch) TouchTitlePage(null, rememberLazyListState(), head = {
        words(); Spacer(Modifier.height(20.dp)); buttons(); Spacer(Modifier.height(22.dp)); text(); BoneFacts(Modifier.padding(top = 20.dp))
    }) { item { SkeletonRow(CardStyle.POSTER, 10) } }
    else Column(Modifier.fillMaxSize().padding(start = Fm.SafeH, end = Fm.SafeH, top = Fm.SafeV, bottom = 24.dp)) {
        Row(Modifier.height(24.dp)) { Wordmark(20.dp, Modifier.padding(bottom = LogoLift)) }
        Spacer(Modifier.weight(1f))
        words(); Spacer(Modifier.height(20.dp)); text(); BoneFacts(Modifier.padding(top = 20.dp)); Spacer(Modifier.height(24.dp)); buttons()
        Spacer(Modifier.weight(0.6f))
    }
}

/** The carousel's place on a phone or tablet while its titles load. */
@Composable
internal fun HeroBones(height: Dp) = Column(
    Modifier.fillMaxWidth().height(height + 24.dp).padding(horizontal = Fm.SafeH).padding(bottom = 38.dp),
    Arrangement.spacedBy(14.dp, androidx.compose.ui.Alignment.Bottom), if (Device.narrow) androidx.compose.ui.Alignment.CenterHorizontally else androidx.compose.ui.Alignment.Start,
) {
    Bone(Modifier.size(120.dp, 10.dp))
    Bone(Modifier.size(260.dp, 60.dp), RoundedCornerShape(12.dp))
    Bone(Modifier.size(190.dp, 12.dp))
    Bone(Modifier.size(150.dp, 48.dp), CircleShape)
}
