package com.finmax.ui.settings

import com.finmax.ui.components.readByRemote
import com.finmax.data.tabBarHere
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.finmax.ui.components.Surface
import androidx.tv.material3.Text
import com.finmax.BuildConfig
import com.finmax.FinmaxApp
import com.finmax.data.AppSettings
import com.finmax.data.HomeRows
import com.finmax.data.SegmentAction
import com.finmax.playback.DeviceCapabilities
import com.finmax.ui.LocalNav
import com.finmax.ui.Route
import com.finmax.ui.components.BrandBackdrop
import com.finmax.ui.components.Ic
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.ScreensaverState
import com.finmax.ui.components.BarPage
import com.finmax.ui.components.holdUpStaysInside
import com.finmax.ui.components.friendlyError
import com.finmax.holyarrs.SignInResult
import com.finmax.holyarrs.SignInWay
import com.finmax.ui.login.FmTextField
import com.finmax.ui.theme.Fm
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.popoverBlur
import com.finmax.ui.components.scrolled
import com.finmax.update.Updater
import com.finmax.ui.player.shadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun <T> List<T>.after(v: T) = this[(indexOf(v) + 1).mod(size)]

/** Opens Settings on a given section (e.g. Discover's "Set up" link). */
object SettingsLink {
    var section: Section? = null
}

enum class Section(val title: String, val blurb: String) {
    ACCOUNT("Account", "Who's watching, profile PINs and servers."),
    PLAYBACK("Playback", "Quality, frame rate, skipping and what plays next."),
    SUBTITLES("Subtitles", "Language and how subtitles look."),
    HOME("Home", "The tab bar, and which rows Home shows, in what order."),
    DETAILS("Details pages", "The video on a title's page, and how scores and Play buttons look everywhere."),
    SCREENSAVER("Screensaver", "Your library's artwork when the TV sits idle."),
    DISCOVER("Discover", "Seerr, for trending titles and requests."),
    BAZARR("Bazarr", "More subtitles and audio-based sync."),
    HOLYARRS("HolyArrs", "One app in place of Seerr, Bazarr, Sonarr and Radarr."),
    ABOUT("About & updates", "Version, device and app updates."),
}

/** Phones and tablets switch their own screen off. */
private fun sections() = Section.entries.filter { !com.finmax.ui.Device.touch || it != Section.SCREENSAVER }

@Composable
private fun Section.icon(): ImageVector = when (this) {
    Section.ACCOUNT -> Ic.Person
    Section.PLAYBACK -> Ic.Play
    Section.SUBTITLES -> Ic.Subtitles
    Section.HOME -> Ic.Home
    Section.DETAILS -> Ic.Monitor
    Section.SCREENSAVER -> Ic.Tv
    Section.DISCOVER -> Ic.Sparkles
    Section.BAZARR -> Ic.Download
    Section.HOLYARRS -> Ic.Layers
    Section.ABOUT -> Ic.Info
}

@Composable
fun SettingsScreen() {
    var section by remember { mutableStateOf(SettingsLink.section ?: Section.ACCOUNT) }
    // Arriving through a link: focus goes straight to that section's settings.
    val linked = remember { SettingsLink.section != null }
    LaunchedEffect(Unit) { SettingsLink.section = null }

    WithPicker {
        // The bar's background is the same on every page: no grey glow behind it, and on touch plain black.
        val touch = com.finmax.ui.Device.touch
        if (!touch) BrandBackdrop(top = false)
        var scrolled by remember { mutableStateOf<() -> Int>({ 0 }) }
        val side = rememberScrollState()
        BarPage(Route.Settings, { maxOf(side.value, scrolled()) }) { top ->
            // A phone has room for one side at a time: the list of sections, then the one you open.
            if (com.finmax.ui.Device.narrow) PhoneSettings(section, linked, top, { scrolled = it }) { section = it }
            else Row(Modifier.fillMaxSize().padding(start = Fm.SafeH, end = Fm.SafeH, top = if (touch) 0.dp else 14.dp, bottom = if (touch) 0.dp else Fm.SafeV).holdUpStaysInside()) {
                // Section list: focus picks the section, so the pane on the right follows the D-pad.
                // Coming back from the pane (Left) lands on the open section, not the one level with the row.
                val reqs = remember { Section.entries.associateWith { FocusRequester() } }
                Column(
                    Modifier.width(232.dp).focusProperties { onEnter = { reqs.getValue(section).requestFocus() } }.focusGroup()
                        .then(if (com.finmax.ui.Device.touch) Modifier.fillMaxHeight().verticalScroll(side).padding(top = top + 8.dp, bottom = 16.dp + com.finmax.ui.Device.bottom) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    sections().forEach { s ->
                        NavItem(s, s == section, reqs.getValue(s), initial = s == section && !linked) { section = s }
                    }
                }
                Spacer(Modifier.width(24.dp))
                // A long thin pill between the sections and their settings.
                Box(Modifier.fillMaxHeight().padding(top = top + 4.dp, bottom = 4.dp).width(4.dp).background(Color.White.copy(alpha = 0.1f), CircleShape))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(section, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "pane") { s ->
                        Pane(s, focusFirst = linked && s == section, top, shown = s == section, { scrolled = it })
                    }
                }
            }
        }
    }
}

/** A page with [PickRow]s on it: shows the open one's options over [content]. */
@Composable
internal fun WithPicker(content: @Composable () -> Unit) {
    val pick = SettingsPicker.open
    // Closing the picker hands focus back to the row that opened it (it would otherwise land on the top bar).
    var returnTo by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(pick) {
        if (pick != null) returnTo = pick.back
        else returnTo?.let { r ->
            returnTo = null
            repeat(10) { delay(40); if (runCatching { r.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().popoverBlur(pick != null)) { content() }
        pick?.let { p ->
            androidx.activity.compose.BackHandler { SettingsPicker.open = null }
            com.finmax.ui.library.SidePanel(p.title) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(p.options.size) { i ->
                        com.finmax.ui.components.PopoverItem(
                            p.options[i], { p.onPick(i); SettingsPicker.open = null }, primary = i == p.selected,
                            modifier = Modifier.fillMaxWidth().focusMemory("pick/${p.title}/$i", initial = i == p.selected),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneSettings(section: Section, linked: Boolean, top: androidx.compose.ui.unit.Dp, onScroll: (() -> Int) -> Unit, onPick: (Section) -> Unit) {
    var open by remember { mutableStateOf(linked) }
    val scroll = rememberScrollState()
    androidx.activity.compose.BackHandler(enabled = open) { open = false }
    AnimatedContent(open, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "phoneSettings") { showPane ->
        if (showPane) Pane(section, focusFirst = false, top, shown = open, onScroll) { open = false }
        else Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 8.dp, end = 8.dp, top = top + 8.dp, bottom = 16.dp + com.finmax.ui.Device.bottom),
        ) {
            LaunchedEffect(open) { if (!open) onScroll { scroll.value } }
            Text("Settings", style = MaterialTheme.typography.displayMedium, modifier = Modifier.padding(start = 14.dp, bottom = 14.dp))
            sections().forEach { s ->
                NavItem(s, selected = false, req = remember { FocusRequester() }, initial = false, focusOpens = false) { onPick(s); open = true }
            }
        }
    }
}

/** A setting's whole option list in a side panel, for lists too long to cycle through. */
private class Pick(val title: String, val options: List<String>, val selected: Int, val back: FocusRequester, val onPick: (Int) -> Unit)

private object SettingsPicker {
    var open by mutableStateOf<Pick?>(null)
}

@Composable
internal fun <T> PickRow(title: String, desc: String?, options: List<T>, current: T, label: (T) -> String, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    val back = remember { FocusRequester() }
    ChoiceRow(title, desc, label(current), modifier.focusRequester(back)) {
        SettingsPicker.open = Pick(title, options.map(label), options.indexOf(current), back) { onPick(options[it]) }
    }
}

@Composable
private fun NavItem(s: Section, selected: Boolean, req: FocusRequester, initial: Boolean, focusOpens: Boolean = true, onFocus: () -> Unit) {
    if (initial) LaunchedEffect(Unit) { delay(60); runCatching { req.requestFocus() } }
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onFocus,
        modifier = Modifier.fillMaxWidth().focusRequester(req).onFocusChanged {
            focused = it.isFocused
            if (it.isFocused && focusOpens) onFocus()
        },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.07f) else Color.Transparent,
            contentColor = if (selected) Fm.Text else Fm.TextDim,
            focusedContainerColor = Fm.Focus, focusedContentColor = Fm.OnFocus,
            pressedContainerColor = Fm.Focus,
            pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.03f,
    ) {
        val touch = com.finmax.ui.Device.touch
        Row(Modifier.heightIn(min = if (!touch) 0.dp else if (com.finmax.ui.Device.narrow) 62.dp else 54.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(s.icon(), null, Modifier.size(if (touch) 24.dp else 18.dp), tint = if (focused) Fm.OnFocus else if (selected) Fm.Accent else Fm.TextFaint)
            Spacer(Modifier.width(if (touch) 18.dp else 12.dp))
            Text(s.title, style = if (com.finmax.ui.Device.narrow) MaterialTheme.typography.titleLarge else if (touch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
            // Where to go for the dot on the Settings icon.
            if (s == Section.ABOUT && Updater.available != null) UpdateDot(Modifier.padding(start = 10.dp), onFocused = focused)
            // On a phone it opens a page of its own.
            if (com.finmax.ui.Device.narrow) { Spacer(Modifier.weight(1f)); Icon(Ic.Chevron, null, Modifier.size(20.dp), tint = Fm.TextFaint) }
        }
    }
}

@Composable
private fun Pane(s: Section, focusFirst: Boolean, top: androidx.compose.ui.unit.Dp, shown: Boolean, onScroll: (() -> Int) -> Unit, onBack: (() -> Unit)? = null) {
    val app = FinmaxApp.instance
    val st by app.settings.state.collectAsState()
    fun set(block: (AppSettings) -> AppSettings) = app.settings.update(block)
    val nav = LocalNav.current
    val first = remember { FocusRequester() }
    if (focusFirst) LaunchedEffect(Unit) { delay(120); runCatching { first.requestFocus() } }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // Not once: going back and forth quickly returns to a side that never left, and the black over the top followed the other one.
    LaunchedEffect(shown) { if (shown) onScroll { list.scrolled() } }
    val scope = rememberCoroutineScope()
    var cleared by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // The first setting brings the page back to its top, so the title (and the subtitle preview,
    // which can't take focus) come back into view when you go up.
    val f = Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) scope.launch { list.animateScrollToItem(0) } }

    LazyColumn(state = list, contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = top, bottom = 28.dp + com.finmax.ui.Device.bottom), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
        if (onBack != null) item {
            Box(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 12.dp)) { com.finmax.ui.components.GhostButton("Settings", onBack, icon = Ic.Back) }
        }
        item {
            Column(Modifier.padding(start = 18.dp, top = 2.dp, bottom = 14.dp)) {
                Text(s.title, style = MaterialTheme.typography.headlineSmall)
                Text(s.blurb, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, modifier = Modifier.padding(top = 4.dp))
            }
        }
        when (s) {
            Section.ACCOUNT -> {
                val session = app.sessions.session.value
                item {
                    ActionRow(
                        "Profiles, PINs & servers", "Signed in as ${session?.user?.name} on ${session?.server?.name}", Ic.Person, f,
                    ) { nav.push(Route.Profiles) }
                }
                item {
                    ToggleRow("Choose a profile when finmax opens", "Off: straight to the last profile", st.askProfile) { set { it.copy(askProfile = !it.askProfile) } }
                }
                item {
                    ToggleRow(
                        "Phone and TV together",
                        if (com.finmax.ui.Device.touch) "Drive finmax on your TV from here, and move films between the two" else "Your phone can drive finmax here, and move films between the two. Same profile only",
                        st.together,
                    ) { set { it.copy(together = !it.together) } }
                }
                val user = session?.user?.userId
                if (user != null) {
                    item {
                        val soFar by androidx.compose.runtime.produceState<String?>(null, user, cleared) { value = app.viewing.summary(user) }
                        ToggleRow("Count what you watch", "For a look back at your year. Stays on this device" + (soFar?.let { ". So far: $it" } ?: ""), st.viewingCount) {
                            set { it.copy(viewingCount = !it.viewingCount) }
                        }
                    }
                    item {
                        var sure by remember { mutableStateOf(false) }
                        ActionRow(if (sure) "Press again to clear" else "Clear the count", if (sure) "It can't be brought back" else "Your profile's list on this device", Ic.Delete, Modifier.onFocusChanged { if (!it.hasFocus && !com.finmax.ui.Device.touch) sure = false }) {
                            if (sure) { app.viewing.clear(user); cleared++ }
                            sure = !sure
                        }
                    }
                }
                item { ActionRow("Go through the setup again", "The questions from the first start", Ic.Sliders) { set { it.copy(setupDone = false) } } }
            }
            Section.PLAYBACK -> {
                item {
                    PickRow("Streaming quality", "Lower it if playback stalls on Wi-Fi", listOf(0, 120, 80, 40, 20, 10, 4), st.maxBitrateMbps, { if (it == 0) "Automatic" else "$it Mbps" }, f) { v ->
                        set { it.copy(maxBitrateMbps = v) }
                    }
                }
                if (!com.finmax.ui.Device.touch) item {
                    ToggleRow("Match the film's frame rate", "The TV switches to 24 Hz for films, so motion is smooth. The screen blanks a moment when it switches.", st.matchFrameRate) {
                        set { it.copy(matchFrameRate = !it.matchFrameRate) }
                    }
                }
                item {
                    ChoiceRow(
                        "Player",
                        when (st.playerEngine) {
                            com.finmax.data.PlayerEngine.AUTO -> "mpv for styled (ASS) subtitles, ExoPlayer for everything else"
                            com.finmax.data.PlayerEngine.EXO -> "Always ExoPlayer: smoothest, styled subtitles show as plain text"
                            com.finmax.data.PlayerEngine.MPV -> "Always mpv: draws every subtitle format itself"
                        },
                        st.playerEngine.label,
                    ) { set { it.copy(playerEngine = com.finmax.data.PlayerEngine.entries.after(it.playerEngine)) } }
                }
                if (com.finmax.ui.player.FloatingPlayer.supported(app)) item {
                    ToggleRow("Small window", "Leave finmax while a film plays and it carries on over your other apps", st.floatingPlayer) { set { it.copy(floatingPlayer = !it.floatingPlayer) } }
                }
                item { ToggleRow("Play the next episode automatically", null, st.autoplayNext) { set { it.copy(autoplayNext = !it.autoplayNext) } } }
                if (st.autoplayNext) item {
                    PickRow("Next episode countdown", null, listOf(5, 10, 15, 20, 30), st.autoplayCountdownSec, { "$it s" }) { v ->
                        set { it.copy(autoplayCountdownSec = v) }
                    }
                }
                item { ChoiceRow("Intros & recaps", null, segLabel(st.skipIntro)) { set { it.copy(skipIntro = SegmentAction.entries.after(it.skipIntro)) } } }
                item { ChoiceRow("End credits", null, segLabel(st.skipCredits)) { set { it.copy(skipCredits = SegmentAction.entries.after(it.skipCredits)) } } }
                item {
                    PickRow("Rewind when resuming", "Starts a little before where you stopped", listOf(0, 5, 10, 15, 30), st.resumeRewindSec, { if (it == 0) "Off" else "$it s" }) { v ->
                        set { it.copy(resumeRewindSec = v) }
                    }
                }
                item {
                    PickRow("Preferred audio language", null, langs, st.preferredAudioLang, ::langLabel) { v ->
                        set { it.copy(preferredAudioLang = v) }
                    }
                }
            }
            Section.SUBTITLES -> {
                item { SubtitlePreview(st) }
                item {
                    PickRow("Preferred language", null, langs, st.preferredSubtitleLang, ::langLabel, f) { v ->
                        set { it.copy(preferredSubtitleLang = v) }
                    }
                }
                item {
                    PickRow("Text size", null, listOf(0.75f, 0.9f, 1f, 1.15f, 1.3f, 1.5f), st.subtitleScale, { "${(it * 100).toInt()}%" }) { v ->
                        set { it.copy(subtitleScale = v) }
                    }
                }
                item { ToggleRow("Background box", null, st.subtitleBackground) { set { it.copy(subtitleBackground = !it.subtitleBackground) } } }
                if (!st.subtitleBackground) item {
                    ChoiceRow("Shadow", "Drop shadow is Netflix's look: it keeps text readable on bright scenes", st.subtitleShadow.label) {
                        set { it.copy(subtitleShadow = com.finmax.data.SubShadow.entries.after(it.subtitleShadow)) }
                    }
                }
                item {
                    PickRow("Distance from bottom", null, listOf(4, 8, 12, 16, 20), st.subtitleBottomPct, { "$it%" }) { v ->
                        set { it.copy(subtitleBottomPct = v) }
                    }
                }
                item {
                    PickRow("Timing step", "How far each press moves subtitles when you fix their sync", listOf(50, 100, 250, 500, 1000), st.subtitleDelayStepMs, { "$it ms" }) { v ->
                        set { it.copy(subtitleDelayStepMs = v) }
                    }
                }
            }
            Section.HOME -> {
                item {
                    ChoiceRow("Tab bar", tabBarHere(st).about, tabBarHere(st).label, f) { set { it.copy(tabBar = com.finmax.data.tabBars.after(it.tabBar)) } }
                }
                if (!com.finmax.ui.Device.touch) item { ChoiceRow("Featured title text", "Where the big title sits at the top of Home", if (st.heroRight) "Right" else "Left") { set { it.copy(heroRight = !it.heroRight) } } }
                item {
                    ToggleRow("Next Up inside Continue Watching", "One row: what you're halfway through, then the next episode of your shows", st.homeMerge) {
                        set { it.copy(homeMerge = !it.homeMerge) }
                    }
                }
                item { HomeRowsEditor(st) }
            }
            Section.DETAILS -> {
                item {
                    ChoiceRow("Background video", "Movies play the film itself behind their page, then carry on full screen", st.detailVideo.label, f) {
                        set { it.copy(detailVideo = com.finmax.data.DetailVideo.entries.after(it.detailVideo)) }
                    }
                }
                item {
                    ChoiceRow("Play button", st.playStyle.about, st.playStyle.label) { set { it.copy(playStyle = com.finmax.data.PlayStyle.entries.after(it.playStyle)) } }
                }
                item {
                    ChoiceRow("Ratings", st.ratings.about, st.ratings.label) { set { it.copy(ratings = com.finmax.data.Ratings.entries.after(it.ratings)) } }
                }
                if (com.finmax.ui.Device.touch) item {
                    ToggleRow("Play on mobile data", "Trailers and films start on their pages away from Wi-Fi too", st.videoOnMobileData) { set { it.copy(videoOnMobileData = !it.videoOnMobileData) } }
                }
                item { ToggleRow("Video sound", null, st.detailVideoSound) { set { it.copy(detailVideoSound = !it.detailVideoSound) } } }
            }
            Section.SCREENSAVER -> {
                item {
                    PickRow("Start after", "Backdrops from your library, slowly drifting, with a clock", listOf(0, 2, 5, 10, 15, 30), st.screensaverMin, { if (it == 0) "Off" else "$it min" }, f) { v ->
                        set { it.copy(screensaverMin = v) }
                    }
                }
                item { ActionRow("Show it now", "Any button brings you back", Ic.Play) { ScreensaverState.active = true } }
                item {
                    Note(
                        "finmax can also be the TV's own screensaver. Choose it in the TV's settings under System → Ambient mode / Screen saver, where your TV offers that.",
                    )
                }
            }
            Section.DISCOVER -> item { SeerrSettings(f) }
            Section.BAZARR -> item { BazarrSettings(f) }
            Section.HOLYARRS -> item { HolyArrsSettings(f) }
            Section.ABOUT -> {
                item { UpdateRows(f) }
                item {
                    Note(
                        "finmax ${BuildConfig.VERSION_NAME}  ·  ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}  ·  Android ${android.os.Build.VERSION.RELEASE}\n" +
                            "Plays: " + DeviceCapabilities.get(app).summary(),
                    )
                }
            }
        }
    }
}

// ---- Rows ---------------------------------------------------------------------------------------

private val RowShape = RoundedCornerShape(14.dp)

/** Where a row's text starts, after its icon. */
private val RowTextStart get() = if (com.finmax.ui.Device.touch) 58.dp else 50.dp

@Composable
private fun SettingRow(
    title: String,
    desc: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    trailing: @Composable (focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RowShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Fm.Text,
            focusedContainerColor = Fm.Focus, focusedContentColor = Fm.OnFocus,
            pressedContainerColor = Fm.Focus,
            pressedContentColor = Fm.OnFocus,
        ),
        focusedScale = 1.015f,
    ) {
        val touch = com.finmax.ui.Device.touch
        Row(Modifier.heightIn(min = if (touch) 64.dp else 0.dp).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(RowTextStart - 18.dp)) {
                iconFor(title)?.let { Icon(it, null, Modifier.size(if (touch) 22.dp else 18.dp), tint = if (focused) Fm.OnFocus else Fm.TextDim) }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = if (touch) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
                if (desc != null) {
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = if (focused) Fm.OnFocus.copy(alpha = 0.65f) else Fm.TextFaint, modifier = Modifier.padding(top = 2.dp))
                }
            }
            Spacer(Modifier.width(16.dp))
            trailing(focused)
        }
    }
}

@Composable
internal fun ChoiceRow(title: String, desc: String?, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    SettingRow(title, desc, modifier, onClick) { focused ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            // On a phone a long value takes two lines, or it squeezes the setting's own words into a strip.
            val room = if (com.finmax.ui.Device.narrow) Modifier.widthIn(max = 116.dp) else Modifier
            Text(value, room, style = MaterialTheme.typography.titleSmall, color = if (focused) Fm.OnFocus else Fm.Accent, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Icon(Ic.Chevron, null, Modifier.padding(start = 6.dp).size(16.dp), tint = if (focused) Fm.OnFocus.copy(alpha = 0.6f) else Fm.TextFaint)
        }
    }

@Composable
internal fun ToggleRow(title: String, desc: String?, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    SettingRow(title, desc, modifier, onClick) { focused -> Switch(on, focused) }

@Composable
private fun ActionRow(title: String, desc: String?, @Suppress("UNUSED_PARAMETER") icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) =
    SettingRow(title, desc, modifier, onClick) { focused ->
        Icon(Ic.Chevron, null, Modifier.size(16.dp), tint = if (focused) Fm.OnFocus.copy(alpha = 0.6f) else Fm.TextFaint)
    }

/** Each setting's icon, by its title (Home rows and other untitled rows get none, but keep the indent). */
@Composable
private fun iconFor(title: String): ImageVector? = when {
    title.startsWith("Profiles") -> Ic.Users
    title.startsWith("Choose a profile") -> Ic.Person
    title.startsWith("Go through") -> Ic.Sliders
    title == "Play button" -> Ic.Play
    title == "Ratings" -> Ic.Star
    title == "Streaming quality" -> Ic.Gauge
    title.startsWith("Match the film") -> Ic.Monitor
    title == "Player" -> Ic.Clapperboard
    title == "Small window" -> Ic.Float
    title.startsWith("Count what") -> Ic.Chart
    title.startsWith("Clear the count") || title.startsWith("Press again") -> Ic.Delete
    title.startsWith("Play the next") -> Ic.SkipNext
    title.endsWith("countdown") -> Ic.Timer
    title.startsWith("Intros") -> Ic.FastForward
    title == "End credits" -> Ic.ListEnd
    title.startsWith("Rewind") -> Ic.Replay
    title.contains("language") -> Ic.Languages
    title == "Text size" -> Ic.TextSize
    title == "Background box" -> Ic.Square
    title == "Shadow" -> Ic.Layers
    title.startsWith("Distance") -> Ic.Move
    title == "Timing step" -> Ic.TimerReset
    title.startsWith("Featured") -> Ic.PanelRight
    title.startsWith("Next Up inside") -> Ic.Merge
    title == "Phone and TV together" -> Ic.Remote
    title == "Tab bar" -> if (com.finmax.ui.Device.bottomTabs) Ic.PanelBottom else Ic.PanelTop
    title == "Background video" -> Ic.Video
    title == "Video sound" -> Ic.Volume
    title == "Play on mobile data" -> Ic.Signal
    title == "Start after" -> Ic.Clock
    title == "Show it now" -> Ic.Play
    title.startsWith("Check for updates") -> Ic.Refresh
    title.startsWith("Install") || title.startsWith("Downloading") -> Ic.Download
    else -> null
}

@Composable
private fun Switch(on: Boolean, focused: Boolean) {
    val track by animateColorAsState(
        when {
            on -> Fm.Amethyst
            focused -> Fm.OnFocus.copy(alpha = 0.25f)
            else -> Color.White.copy(alpha = 0.18f)
        }, label = "track",
    )
    val x by animateDpAsState(if (on) 18.dp else 0.dp, com.finmax.ui.components.popSpring(), label = "knob")
    Box(Modifier.size(width = 42.dp, height = 24.dp).background(track, CircleShape).padding(3.dp)) {
        Box(Modifier.offset(x = x).size(18.dp).background(Color.White, CircleShape))
    }
}

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = Fm.TextFaint, modifier = Modifier.padding(start = RowTextStart, end = 18.dp, top = 10.dp, bottom = 10.dp))

internal fun segLabel(a: SegmentAction) = when (a) {
    SegmentAction.ASK -> "Show a skip button"
    SegmentAction.AUTO -> "Skip automatically"
    SegmentAction.OFF -> "Don't offer"
}

internal val langs = listOf("", "eng", "spa", "fre", "ger", "ita", "por", "dut", "swe", "nor", "dan", "fin", "pol", "rus", "jpn", "kor", "chi", "ara", "hun", "ukr",
    "ron", "bul", "ces", "slk", "slv", "hrv", "srp", "ell", "tur", "heb", "hin", "ind", "vie", "tha")

@Suppress("DEPRECATION")
internal fun langLabel(code: String) =
    if (code.isEmpty()) "Server default" else java.util.Locale(code).getDisplayLanguage(java.util.Locale.ENGLISH).ifEmpty { code }

// ---- Subtitle preview ---------------------------------------------------------------------------

/** A small frame of "video" with a line styled the way the player will draw it. */
@Composable
internal fun SubtitlePreview(st: AppSettings) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2B2140), Color(0xFF0F1A24), Color(0xFF3A2A1E)))),
    ) {
        // A scaled-down screen: text size, shadow and position are the player's, times the frame's share of 960 dp.
        val k = maxWidth.value / 960f
        Text(
            "Where were you last night?",
            fontSize = (26 * st.subtitleScale * k).sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            color = Color.White, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge.copy(shadow = if (st.subtitleBackground) null else st.subtitleShadow.shadow(st.subtitleScale * k)),
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = (540f * k * st.subtitleBottomPct / 100f).dp)
                .then(if (st.subtitleBackground) Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(3.dp)) else Modifier)
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

// ---- Home rows ----------------------------------------------------------------------------------

/**
 * Row order and visibility. OK shows or hides a row; Right picks it up, Up/Down moves it,
 * OK (or Left/Back) puts it down.
 */
@Composable
private fun HomeRowsEditor(st: AppSettings) {
    val app = FinmaxApp.instance
    var moving by remember { mutableStateOf<String?>(null) }
    val order = HomeRows.normalized(st.homeOrder)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (com.finmax.ui.Device.touch) "Rows  ·  tap to show or hide" else "Rows  ·  OK shows or hides  ·  → then ↑ ↓ moves",
            style = MaterialTheme.typography.labelMedium, color = Fm.TextFaint, modifier = Modifier.padding(start = 50.dp, top = 14.dp, bottom = 4.dp),
        )
        order.forEach { k ->
            androidx.compose.runtime.key(k) {
                val merged = k == "nextup" && st.homeMerge
                val lifted = moving == k
                val on = st.rowOn(k)
                SettingRow(
                    HomeRows.labels.getValue(k),
                    when {
                        lifted -> "Moving: ↑ ↓, then OK"
                        merged -> "Shown inside Continue Watching"
                        else -> null
                    },
                    Modifier
                        .then(if (lifted) Modifier.border(BorderStroke(2.dp, Fm.Accent), RowShape) else Modifier)
                        .onPreviewKeyEvent { e ->
                            val code = e.key.nativeKeyCode
                            if (moving == k) {
                                val i = order.indexOf(k)
                                val to = when (code) {
                                    KeyEvent.KEYCODE_DPAD_UP -> i - 1
                                    KeyEvent.KEYCODE_DPAD_DOWN -> i + 1
                                    else -> null
                                }
                                if (to != null) {
                                    if (e.type == KeyEventType.KeyDown && to in order.indices) {
                                        val o = order.toMutableList().apply { add(to, removeAt(i)) }
                                        app.settings.update { it.copy(homeOrder = o) }
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                // OK, Left or Back puts it down; Right (whose release follows the pick-up) does nothing.
                                if (code in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BACK)) {
                                    if (e.type == KeyEventType.KeyUp) moving = null
                                    return@onPreviewKeyEvent true
                                }
                                code == KeyEvent.KEYCODE_DPAD_RIGHT
                            } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                                if (e.type == KeyEventType.KeyDown) moving = k
                                true
                            } else false
                        },
                    onClick = { if (!merged) app.settings.update { it.toggleRow(k) } },
                ) { focused ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (com.finmax.ui.Device.touch) {
                            val i = order.indexOf(k)
                            fun moveTo(to: Int) { if (to in order.indices) app.settings.update { it.copy(homeOrder = order.toMutableList().apply { add(to, removeAt(i)) }) } }
                            com.finmax.ui.components.IconButton(Ic.Up, "Move up", { moveTo(i - 1) }, size = 44.dp)
                            com.finmax.ui.components.IconButton(Ic.Down, "Move down", { moveTo(i + 1) }, Modifier.padding(start = 6.dp, end = 12.dp), size = 44.dp)
                        } else if (focused || lifted) Icon(Ic.Move, null, Modifier.padding(end = 14.dp).size(16.dp), tint = if (focused) Fm.OnFocus.copy(alpha = 0.6f) else Fm.Accent)
                        Switch(on || merged, focused)
                    }
                }
            }
        }
    }
}

// ---- Discover (Seerr) ---------------------------------------------------------------------------

@Composable
private fun SeerrSettings(first: Modifier) {
    val app = FinmaxApp.instance
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(app.settings.current.seerrUrl) }
    var key by remember { mutableStateOf(app.settings.seerrApiKey.orEmpty()) }
    var status by remember { mutableStateOf<String?>(if (app.seerr.isConfigured) "Connected" else null) }
    ServiceForm(
        intro = "Discover uses Jellyseerr or Overseerr to show what's trending and let you request titles that aren't in your library. " +
            "Find the API key in Seerr → Settings → General.",
        url = url, onUrl = { url = it }, urlLabel = "Seerr address", example = "http://192.168.1.20:5055",
        key = key, onKey = { key = it }, status = status, first = first,
        onSave = {
            app.settings.update { it.copy(seerrUrl = url.trim()) }
            app.settings.seerrApiKey = key.trim()
            status = "Testing…"
            scope.launch { status = runCatching { "Connected to Seerr ${app.seerr.version()}" }.getOrElse { "Failed: ${friendlyError(it)}" } }
        },
        onRemove = {
            url = ""; key = ""
            app.settings.update { it.copy(seerrUrl = "") }
            app.settings.seerrApiKey = null
            status = "Disconnected"
        },
    )
}

@Composable
private fun BazarrSettings(first: Modifier) {
    val app = FinmaxApp.instance
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(app.settings.current.bazarrUrl) }
    var key by remember { mutableStateOf(app.settings.bazarrApiKey.orEmpty()) }
    var status by remember { mutableStateOf<String?>(null) }
    ServiceForm(
        intro = "Lets the subtitle assistant search Bazarr's providers, download alternatives and run Bazarr's audio-based sync. " +
            "Find the API key in Bazarr → Settings → General.",
        url = url, onUrl = { url = it }, urlLabel = "Bazarr address", example = "http://192.168.1.20:6767",
        key = key, onKey = { key = it }, status = status, first = first,
        onSave = {
            app.settings.update { it.copy(bazarrUrl = url.trim()) }
            app.settings.bazarrApiKey = key.trim()
            status = "Testing…"
            scope.launch { status = runCatching { "Connected to Bazarr ${app.bazarr.version()}" }.getOrElse { "Failed: ${friendlyError(it)}" } }
        },
        onRemove = {
            url = ""; key = ""
            app.settings.update { it.copy(bazarrUrl = "") }
            app.settings.bazarrApiKey = null
            status = "Disconnected"
        },
    )
}

/** Address first, then the account HolyArrs offers to sign in with; the password is sent once and never kept. */
@Composable
private fun HolyArrsSettings(first: Modifier) {
    val app = FinmaxApp.instance
    val client = app.holyArrs.client
    val st by app.settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    val profile = app.sessions.session.value
    // Usually on the same machine as Jellyfin, at its standard port.
    var url by remember {
        mutableStateOf(st.holyArrsUrl.ifBlank { runCatching { java.net.URI(profile!!.server.url).host }.getOrNull()?.let { "http://$it:6262" }.orEmpty() })
    }
    var ways by remember { mutableStateOf<Set<SignInWay>>(emptySet()) }
    // The profile in use comes first: HolyArrs still wants its password, but nothing else.
    val accounts = buildList {
        if (SignInWay.JELLYFIN in ways) {
            profile?.let { add(it.user.name to SignInWay.JELLYFIN) }
            add("" to SignInWay.JELLYFIN)
        }
        if (SignInWay.HOLYARRS in ways) add("" to SignInWay.HOLYARRS)
    }
    var picked by remember { mutableStateOf(0) }
    val account = accounts.getOrNull(picked)
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var step by remember { mutableStateOf<SignInResult.NeedsCode?>(null) }
    var code by remember { mutableStateOf("") }
    var signedIn by remember { mutableStateOf(client.isSignedIn) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val device = "finmax on ${android.os.Build.MODEL}"
    // Each step replaces the buttons of the last one: focus goes to the new step's first control.
    var moves by remember { mutableStateOf(0) }
    val next = remember { FocusRequester() }
    LaunchedEffect(moves) { if (moves > 0) { delay(80); runCatching { next.requestFocus() } } }

    fun run(doing: String, block: suspend () -> String) {
        if (busy) return
        busy = true
        status = doing
        scope.launch {
            status = runCatching { block() }.getOrElse { "Failed: ${friendlyError(it)}" }
            busy = false
        }
    }
    LaunchedEffect(Unit) { if (!signedIn && st.holyArrsUrl.isNotBlank()) runCatching { ways = client.ways() } }
    fun finished(r: SignInResult): String = when (r) {
        is SignInResult.NeedsCode -> { step = r; moves++; "Enter the code from your authenticator app" }
        is SignInResult.Done -> {
            step = null; password = ""; code = ""; signedIn = true; moves++
            app.arrivals.refresh()
            com.finmax.ui.discover.SeerrRequests.status.clear()
            if (r.lasting) "Signed in" else "Signed in for up to 30 days. Use your HolyArrs password to stay signed in for longer."
        }
    }

    fun signIn() = account?.let { (known, way) ->
        run("Signing in…") {
            finished(runCatching { client.signIn(way, known.ifEmpty { name.trim() }, password, device) }.getOrElse { moves++; throw it })
        }
    }

    // Setting rows keep their usual place; text, fields and buttons line up with the page title.
    val form = Modifier.padding(horizontal = 18.dp)
    Column(verticalArrangement = Arrangement.spacedBy(if (signedIn) 10.dp else 18.dp)) {
        val note: @Composable () -> Unit = {
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (it.startsWith("Failed")) Fm.Error else Fm.Success) }
        }
        if (signedIn) {
            val me = client.account
            Text(
                "Signed in as ${me?.name.orEmpty()}" + if (me?.canManageLibrary == true) ", who can manage the library." else ".",
                style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, modifier = form.padding(bottom = 6.dp),
            )
            Box {
                ToggleRow("Use HolyArrs for Discover", "Browse and request through HolyArrs instead of Seerr", st.discoverHolyArrs, first.focusRequester(next)) {
                    app.settings.update { it.copy(discoverHolyArrs = !it.discoverHolyArrs) }
                    com.finmax.ui.discover.SeerrRequests.status.clear() // the two services count differently
                }
            }
            Box {
                ToggleRow(
                    "Tell me when requests arrive", if (com.finmax.ui.Device.touch) "A message here, and a notification when finmax is closed" else "A message on screen, never over a film", st.tellArrivals,
                ) {
                    app.settings.update { it.copy(tellArrivals = !it.tellArrivals) }
                    app.arrivals.asked()
                }
            }
            if (me?.canManageLibrary == true) Box {
                ToggleRow("Offer to delete what you've finished", "After a movie, a season or a show ends. It always asks first", st.offerCleanup) {
                    app.settings.update { it.copy(offerCleanup = !it.offerCleanup) }
                }
            }
            com.finmax.ui.components.WrapRow(form.padding(top = 12.dp), gap = 12.dp) {
                PillButton("Test", { run("Testing…") { "Connected as ${app.holyArrs.discover.version()}" } })
                PillButton("Sign out", {
                    run("Signing out…") {
                        client.signOut()
                        app.settings.update { it.copy(discoverHolyArrs = false) }
                        com.finmax.ui.discover.SeerrRequests.status.clear()
                        signedIn = false; ways = emptySet(); moves++
                        app.arrivals.refresh()
                        "Signed out"
                    }
                })
                note()
            }
            return@Column
        }
        Text(
            "HolyArrs replaces Sonarr, Radarr, Bazarr and Seerr. It checks your password itself, so finmax asks for it once and doesn't keep it.",
            style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, modifier = form.widthIn(max = FormWidth).padding(bottom = 12.dp),
        )
        FmTextField(url, { url = it; ways = emptySet(); step = null }, "HolyArrs address", form.then(if (ways.isEmpty()) first.focusRequester(next) else first).width(FormWidth), hint = "http://192.168.1.20:6262", keyboardType = KeyboardType.Uri)
        if (ways.isEmpty()) com.finmax.ui.components.WrapRow(form.padding(top = 6.dp), gap = 12.dp) {
            PillButton("Continue", {
                app.settings.update { it.copy(holyArrsUrl = url.trim()) }
                run("Connecting…") {
                    ways = client.ways()
                    picked = 0
                    moves++
                    "Found HolyArrs"
                }
            }, primary = true)
            note()
        } else if (step == null) {
            val (known, way) = account ?: return@Column
            if (accounts.size > 1) Box {
                ChoiceRow(
                    "Account", "Who signs in to HolyArrs",
                    when {
                        known.isNotEmpty() -> "$known (this profile)"
                        way == SignInWay.JELLYFIN -> "Another Jellyfin account"
                        else -> "HolyArrs account"
                    },
                ) { picked = (picked + 1) % accounts.size }
            }
            if (known.isEmpty()) FmTextField(name, { name = it }, "Name", form.focusRequester(next).width(FormWidth))
            FmTextField(
                password, { password = it }, if (known.isEmpty()) "Password" else "Jellyfin password for $known",
                (if (known.isEmpty()) form else form.focusRequester(next)).width(FormWidth), password = true, onDone = { signIn() },
            )
            com.finmax.ui.components.WrapRow(form.padding(top = 12.dp), gap = 12.dp) {
                PillButton("Sign in", { signIn() }, primary = true)
                note()
            }
        } else {
            FmTextField(code, { code = it }, "Two-factor code", form.focusRequester(next).width(FormWidth), hint = "123456", keyboardType = KeyboardType.Number)
            com.finmax.ui.components.WrapRow(form.padding(top = 12.dp), gap = 12.dp) {
                PillButton("Continue", { run("Checking…") { finished(client.enterCode(step!!, code.trim(), device)) } }, primary = true)
                PillButton("Start again", { step = null; code = ""; status = null; moves++ })
                note()
            }
        }
    }
}

@Composable
private fun ServiceForm(
    intro: String,
    url: String, onUrl: (String) -> Unit, urlLabel: String, example: String,
    key: String, onKey: (String) -> Unit,
    status: String?, first: Modifier,
    onSave: () -> Unit, onRemove: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 18.dp)) {
        Text(intro, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, modifier = Modifier.widthIn(max = FormWidth))
        Spacer(Modifier.height(22.dp))
        FmTextField(url, onUrl, urlLabel, first.width(FormWidth), hint = example, keyboardType = KeyboardType.Uri)
        Spacer(Modifier.height(18.dp))
        FmTextField(key, onKey, "API key", Modifier.width(FormWidth), hint = "Paste or type the key", password = true)
        Spacer(Modifier.height(24.dp))
        com.finmax.ui.components.WrapRow(gap = 12.dp) {
            PillButton("Save & test", onSave, primary = true)
            if (url.isNotEmpty()) PillButton("Remove", onRemove)
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (it.startsWith("Failed")) Fm.Error else Fm.Success) }
        }
    }
}

/** Fields and the text above them share this width, and the page title's left edge. */
private val FormWidth = 480.dp

// ---- Updates ------------------------------------------------------------------------------------

/** A new version is waiting: the same dot as on the Settings icon. */
@Composable
private fun UpdateDot(modifier: Modifier = Modifier, onFocused: Boolean = false) =
    Box(modifier.size(9.dp).background(if (onFocused) Fm.Amethyst else Fm.Accent, androidx.compose.foundation.shape.CircleShape))

/** What's new, as written on GitHub, with its headings, bullets and bold shown as such. */
@Composable
private fun ReleaseNotes(notes: String) {
    val blocks = remember(notes) { com.finmax.data.Markdown.parse(notes) }
    if (blocks.isEmpty()) return
    // With a remote the notes take the focus themselves, and Up and Down read through them until their end.
    val box = if (com.finmax.ui.Device.touch) Modifier else Modifier.heightIn(max = 300.dp).then(Modifier.readByRemote(rememberScrollState()))
    Column(box.padding(start = RowTextStart, end = 24.dp, top = 4.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        blocks.forEach { b ->
            val text = androidx.compose.ui.text.buildAnnotatedString {
                b.spans.forEach { s ->
                    if (s.bold) pushStyle(androidx.compose.ui.text.SpanStyle(color = Fm.Text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
                    append(s.text)
                    if (s.bold) pop()
                }
            }
            when (b.kind) {
                com.finmax.data.NoteBlock.Kind.HEADING -> Text(text, style = MaterialTheme.typography.titleSmall, color = Fm.Text, modifier = Modifier.padding(top = 10.dp))
                com.finmax.data.NoteBlock.Kind.BULLET -> Row {
                    Text("•", style = MaterialTheme.typography.bodyMedium, color = Fm.Accent, modifier = Modifier.width(16.dp))
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim)
                }
                com.finmax.data.NoteBlock.Kind.TEXT -> Text(text, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim)
                com.finmax.data.NoteBlock.Kind.CODE -> Text(text, style = MaterialTheme.typography.bodySmall, color = Fm.Text)
            }
        }
    }
}

@Composable
private fun UpdateRows(first: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    val rel = Updater.available
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!Updater.configured) {
            Note("Update checks aren't set up for this build.")
            return@Column
        }
        if (rel != null) {
            SettingRow(
                if (progress != null) "Downloading… ${((progress ?: 0f) * 100).toInt()}%" else "Install finmax ${rel.versionName}",
                "A new version is ready. You have ${BuildConfig.VERSION_NAME}.", first,
                trailing = { focused -> UpdateDot(onFocused = focused) },
                onClick = {
                if (progress != null) return@SettingRow
                progress = 0f
                scope.launch {
                    runCatching { Updater.install(context, rel) { p -> progress = p } }
                        .onFailure { status = "Failed: ${friendlyError(it)}" }
                    progress = null
                }
                },
            )
        }
        ActionRow("Check for updates", status ?: "You have ${BuildConfig.VERSION_NAME}", Ic.Refresh, if (rel == null) first else Modifier) {
            status = "Checking…"
            scope.launch {
                status = runCatching { Updater.check() }.fold(
                    { r -> if (r == null) "finmax is up to date" else "finmax ${r.versionName} is available" },
                    { "Failed: ${friendlyError(it)}" },
                )
            }
        }
        rel?.let { ReleaseNotes(it.notes) }
    }
}
