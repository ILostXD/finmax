package com.finmax.ui.settings

import com.finmax.ui.components.fadeEdges
import com.finmax.data.tabBarHere
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.data.AppSettings
import com.finmax.data.PlayStyle
import com.finmax.data.SegmentAction
import com.finmax.data.TabBar
import com.finmax.ui.Device
import com.finmax.ui.components.BrandBackdrop
import com.finmax.ui.components.GhostButton
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.Wordmark
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.glideSpring
import com.finmax.ui.theme.Fm

private class Page(val title: String, val text: String, val rows: @Composable (AppSettings, ((AppSettings) -> AppSettings) -> Unit) -> Unit)

/** The few settings most people change, asked once after the first sign-in. Every answer has a default, so Next is always fine. */
private val pages = listOf(
    Page("Languages and subtitles", "Used whenever a film or show has them.") { st, set ->
        SubtitlePreview(st)
        PickRow("Audio language", null, langs, st.preferredAudioLang, ::langLabel) { v -> set { it.copy(preferredAudioLang = v) } }
        PickRow("Subtitle language", null, langs, st.preferredSubtitleLang, ::langLabel) { v -> set { it.copy(preferredSubtitleLang = v) } }
        PickRow("Text size", null, listOf(0.75f, 0.9f, 1f, 1.15f, 1.3f, 1.5f), st.subtitleScale, { "${(it * 100).toInt()}%" }) { v -> set { it.copy(subtitleScale = v) } }
    },
    Page("Playback", "What finmax does by itself while you watch.") { st, set ->
        ToggleRow("Play the next episode automatically", null, st.autoplayNext) { set { it.copy(autoplayNext = !it.autoplayNext) } }
        ChoiceRow("Intros & recaps", null, segLabel(st.skipIntro)) { set { it.copy(skipIntro = SegmentAction.entries.after(it.skipIntro)) } }
        ChoiceRow("End credits", null, segLabel(st.skipCredits)) { set { it.copy(skipCredits = SegmentAction.entries.after(it.skipCredits)) } }
        if (!Device.touch) ToggleRow("Match the film's frame rate", "Smoother motion. The screen blanks for a moment when a film starts.", st.matchFrameRate) { set { it.copy(matchFrameRate = !it.matchFrameRate) } }
    },
    Page("Profiles and looks", "You can change all of this later in Settings.") { st, set ->
        ToggleRow("Choose a profile when finmax opens", "Off: straight to the last profile", st.askProfile) { set { it.copy(askProfile = !it.askProfile) } }
        ToggleRow("Video sound", "When a film starts playing on its page", st.detailVideoSound) { set { it.copy(detailVideoSound = !it.detailVideoSound) } }
        ChoiceRow("Play button", st.playStyle.about, st.playStyle.label) { set { it.copy(playStyle = PlayStyle.entries.after(it.playStyle)) } }
        ChoiceRow("Tab bar", tabBarHere(st).about, tabBarHere(st).label) { set { it.copy(tabBar = com.finmax.data.tabBars.after(it.tabBar)) } }
        if (!Device.touch) ChoiceRow("Featured title text", "Where the big title sits at the top of Home", if (st.heroRight) "Right" else "Left") { set { it.copy(heroRight = !it.heroRight) } }
    },
)

@Composable
fun SetupScreen() {
    val store = FinmaxApp.instance.settings
    val st by store.state.collectAsState()
    var at by remember { mutableIntStateOf(0) }
    fun done() = store.update { it.copy(setupDone = true) }
    BackHandler(enabled = at > 0) { at-- }

    val turn: @Composable (Modifier, @Composable (Int) -> Unit) -> Unit = { m, content ->
        AnimatedContent(
            at, m, label = "setup",
            transitionSpec = {
                val side = if (targetState > initialState) 1 else -1
                (slideInHorizontally(glideSpring<IntOffset>()) { side * it / 6 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(180)) { -side * it / 10 } + fadeOut(tween(140)))
            },
        ) { content(it) }
    }
    val words: @Composable () -> Unit = {
        turn(Modifier) { i ->
            Column {
                Text(pages[i].title, style = if (Device.narrow) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayMedium)
                Text(pages[i].text, style = MaterialTheme.typography.bodyLarge, color = Fm.TextDim, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
    val rows: @Composable (Modifier) -> Unit = { m ->
        turn(m) { i ->
            Box(Modifier.fillMaxSize(), contentAlignment = if (Device.narrow) Alignment.TopStart else Alignment.CenterStart) {
                val scroll = rememberScrollState()
                Column(Modifier.fadeEdges(scroll).verticalScroll(scroll).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    pages[i].rows(st) { store.update(it) }
                }
            }
        }
    }
    val steps: @Composable () -> Unit = {
        Row(Modifier.padding(bottom = 18.dp), Arrangement.spacedBy(8.dp)) {
            pages.indices.forEach { i ->
                val w by animateDpAsState(if (i == at) 28.dp else 8.dp, glideSpring(), label = "step")
                Box(Modifier.width(w).height(8.dp).background(if (i == at) Fm.Accent else Color.White.copy(alpha = 0.22f), CircleShape))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val last = at == pages.lastIndex
            PillButton(if (last) "Start watching" else "Next", { if (last) done() else at++ }, Modifier.focusMemory("next", initial = true), primary = true)
            if (at > 0) GhostButton("Back", { at-- }) else GhostButton("Skip", ::done)
        }
    }

    WithPicker {
        BrandBackdrop()
        if (Device.narrow) Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 8.dp).padding(top = Fm.SafeV, bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                Wordmark(20.dp)
                Spacer(Modifier.height(36.dp))
                words()
            }
            rows(Modifier.weight(1f).padding(top = 12.dp))
            Column(Modifier.padding(horizontal = 18.dp).padding(top = 14.dp)) { steps() }
        } else Row(Modifier.fillMaxSize().padding(horizontal = Fm.SafeH, vertical = Fm.SafeV), Arrangement.spacedBy(48.dp)) {
            Column(Modifier.weight(0.8f).fillMaxHeight()) {
                Wordmark(20.dp)
                Spacer(Modifier.weight(1f))
                words()
                Spacer(Modifier.height(32.dp))
                steps()
                Spacer(Modifier.weight(1f))
            }
            rows(Modifier.weight(1f).fillMaxHeight())
        }
    }
}
