package com.finmax.ui.remote

import com.finmax.ui.components.fadeEdges
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.finmax.FinmaxApp
import com.finmax.data.NearbyTv
import com.finmax.data.PairedTv
import com.finmax.data.Tv
import com.finmax.data.TvPower
import com.finmax.ui.Device
import com.finmax.ui.LocalNav
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.components.BackButton
import com.finmax.ui.components.Ic
import com.finmax.ui.components.IconButton
import com.finmax.ui.components.PillButton
import com.finmax.ui.components.Popover
import com.finmax.ui.components.PopoverItem
import com.finmax.ui.components.SearchField
import com.finmax.ui.components.Segments
import com.finmax.ui.components.Surface
import com.finmax.ui.components.episodeLabel
import com.finmax.ui.login.FmTextField
import com.finmax.ui.player.Timeline
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.GeneralCommandType
import org.jellyfin.sdk.model.api.MediaStreamType
import java.util.UUID

private val link get() = FinmaxApp.instance.link

/** A title on its way to a TV; [startMs] is asked when a TV is picked, since the film may still be running. */
class SendTo(
    val item: UUID, val startMs: () -> Long?, val sourceId: String?, val audio: Int?, val subtitle: Int?,
    /** The TV has started. */
    val onStarted: () -> Unit,
)

private val Tv.title get() = (if (item?.type == BaseItemKind.EPISODE) item.seriesName else null) ?: item?.name.orEmpty()
private val Tv.line get() = item?.takeIf { it.type == BaseItemKind.EPISODE }?.let { listOfNotNull(it.episodeLabel(), it.name).joinToString("  ") }

/** The film's place on the TV, ticking along between the server's answers. */
@Composable
private fun position(tv: Tv): Long {
    var at by remember(tv.device) { mutableLongStateOf(tv.positionMs()) }
    LaunchedEffect(tv) { while (true) { at = tv.positionMs(); delay(250) } }
    return at
}

val RemoteBarHeight = 64.dp

/** Above the tabs while a TV plays: what it is, and pause. The rest is one tap away. */
@Composable
fun RemoteBar(nav: Navigator, modifier: Modifier = Modifier) {
    // Stays drawn while it fades away.
    var last by remember { mutableStateOf<Tv?>(null) }
    link.tvs.firstOrNull { it.item != null }?.let { last = it }
    val tv = last ?: return
    val at = position(tv)
    Surface(
        onClick = { link.chosen = tv.device; nav.push(Route.Remote) },
        modifier = modifier.widthIn(max = 520.dp).fillMaxWidth().height(RemoteBarHeight),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Fm.SurfaceHigh, contentColor = Fm.Text, focusedContainerColor = Fm.SurfaceHigh, focusedContentColor = Fm.Text, pressedContainerColor = Fm.Outline, pressedContentColor = Fm.Text),
        focusedScale = 1f,
    ) {
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Art(tv, Modifier.height(46.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)), 400)
                Column(Modifier.weight(1f)) {
                    Text(tv.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("On ${tv.name}", style = MaterialTheme.typography.labelMedium, color = Fm.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(if (tv.paused) Ic.Play else Ic.Pause, if (tv.paused) "Play on the TV" else "Pause the TV", { link.setPaused(tv, !tv.paused) }, size = 48.dp)
            }
            if (tv.durationMs > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth((at.toFloat() / tv.durationMs).coerceIn(0f, 1f)).height(2.dp).background(Fm.Accent))
        }
    }
}

@Composable
private fun Art(tv: Tv, modifier: Modifier, width: Int) = AsyncImage(
    tv.item?.let { FinmaxApp.instance.repo.backdrop(it, width) }, null, contentScale = ContentScale.Crop, modifier = modifier.background(Fm.Surface),
)

private enum class Mode(val label: String) { FILM("Playing"), BUTTONS("Buttons") }

/** The TV's remote: the film while one plays, otherwise (or on request) a D-pad and the phone's keyboard. */
@Composable
fun RemoteScreen() {
    val nav = LocalNav.current
    var mode by remember { mutableStateOf<Mode?>(null) }
    var picking by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { link.watching = true; onDispose { link.watching = false } }
    LaunchedEffect(Unit) { link.refresh() }
    var adding by remember { mutableStateOf(false) }
    val tv = link.tv
    val film = tv?.item != null && mode != Mode.BUTTONS
    // A phone held sideways: two halves side by side, and the switch goes up into the bar.
    val low = Device.height < 480.dp
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = Fm.SafeH, end = Fm.SafeH, top = Device.top + 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                BackButton()
                Text(tv?.name ?: "TV remote", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (low && tv?.item != null) Switch(film) { mode = it }
                if (link.tvs.size + sleeping.size > 1) PillButton("Change TV", { picking = true })
            }
            if (tv == null) NoTvYet { adding = true } else {
                if (low) Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Fm.SafeH), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
                    if (film) Film(tv, nav) { tracks = true } else Buttons(tv)
                } else Column(
                    Modifier.weight(1f).fillMaxWidth().then(rememberScrollState().let { Modifier.fadeEdges(it).verticalScroll(it) }).padding(horizontal = Fm.SafeH, vertical = 16.dp),
                    Arrangement.spacedBy(if (Device.height < 720.dp) 14.dp else 24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    if (film) Film(tv, nav) { tracks = true } else Buttons(tv)
                }
                if (tv.item != null && !low) Switch(film, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 20.dp)) { mode = it }
            }
        }
        if (picking) {
            androidx.activity.compose.BackHandler { picking = false }
            Popover("Choose a TV") {
                Column {
                    link.tvs.forEach { t -> PopoverItem(t.name, { link.chosen = t.device; picking = false }, Modifier.fillMaxWidth(), icon = Ic.Tv, primary = t.device == tv?.device) }
                    val scope = rememberCoroutineScope()
                    sleeping.forEach { p -> PopoverItem("Turn on ${p.name}", { scope.launch { link.wake(p)?.let { link.chosen = it.device }; picking = false } }, Modifier.fillMaxWidth(), icon = Ic.Power) }
                }
            }
        }
        if (adding) {
            androidx.activity.compose.BackHandler { adding = false }
            AddTv { adding = false }
        }
        if (tracks && tv?.item != null) {
            androidx.activity.compose.BackHandler { tracks = false }
            Tracks(tv)
        }
    }
}

@Composable
private fun Film(tv: Tv, nav: Navigator, onTracks: () -> Unit) {
    val item = tv.item ?: return
    val more = details(item)
    // Asked for once per episode: the button only shows when there is one.
    val hasNext by produceState(false, item.id) {
        value = item.seriesId?.let { s -> runCatching { FinmaxApp.instance.repo.episodes(s).let { all -> all.indexOfFirst { it.id == item.id } in 0 until all.lastIndex } }.getOrDefault(false) } == true
    }
    val low = Device.height < 480.dp
    Half({
        // Short windows keep every button on screen by showing less picture.
        Art(tv, Modifier.widthIn(max = minOf(560.dp, if (low) 560.dp else Device.height * 0.42f)).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)), 1280)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tv.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            tv.line?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }) {
        Box(Modifier.widthIn(max = 560.dp)) { Timeline(position(tv), tv.durationMs, 0, {}, { }) { link.seek(tv, it) } }
        Row(horizontalArrangement = Arrangement.spacedBy(if (Device.narrow) 20.dp else 36.dp), verticalAlignment = Alignment.CenterVertically) {
            SkipButton("−10", "Back 10 seconds") { link.skip(tv, false) }
            IconButton(if (tv.paused) Ic.Play else Ic.Pause, if (tv.paused) "Play" else "Pause", { link.setPaused(tv, !tv.paused) }, size = 76.dp, primary = true)
            SkipButton("+10", "Forward 10 seconds") { link.skip(tv, true) }
        }
        com.finmax.ui.components.WrapRow(gap = 10.dp, center = true) {
            if (hasNext) PillButton("Next episode", { link.next(tv) }, icon = Ic.SkipNext)
            if (more != null) IconButton(Ic.Subtitles, "Audio & Subtitles", onTracks)
            Volume(tv)
            PillButton("Stop", { link.stop(tv) })
        }
        PillButton(if (minOf(Device.width, Device.height) < 600.dp) "Continue on this phone" else "Continue on this tablet", {
            // The TV saves its place as it stops, so nothing is lost if the phone can't play it.
            val route = Route.Player(item.id, mediaSourceId = tv.sourceId, audioIndex = tv.audio, subtitleIndex = tv.subtitle ?: -1, startMs = tv.positionMs())
            link.stop(tv)
            nav.replace(route)
        }, icon = Ic.Phone)
    }
}

/** One under the other, or beside each other on a phone held sideways (the parent is a Row then). */
@Composable
private fun Half(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (Device.height >= 480.dp) { first(); second(); return }
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
        listOf(first, second).forEach { half ->
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { half() }
        }
    }
}

@Composable
private fun Switch(film: Boolean, modifier: Modifier = Modifier, onChange: (Mode) -> Unit) =
    Segments(Mode.entries, if (film) Mode.FILM else Mode.BUTTONS, { it.label }, modifier, onPick = onChange)

/** No TV has finmax open: turn one on, or add one. */
@Composable
private fun NoTvYet(onAdd: () -> Unit) {
    val all = power.paired
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(if (all.isEmpty()) "No TV found" else "finmax isn't open on a TV", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        if (all.isEmpty()) Text(NoTv, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim, textAlign = TextAlign.Center)
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf<String?>(null) }
        var failed by remember { mutableStateOf<String?>(null) }
        (busy ?: failed)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (busy == null) Fm.Error else Fm.TextDim, textAlign = TextAlign.Center) }
        all.forEach { p ->
            PillButton("Turn on ${p.name}", {
                failed = null
                busy = "Turning on ${p.name}…"
                scope.launch { if (link.wake(p) == null) failed = noAnswer(p); busy = null }
            }, icon = Ic.Power, primary = true, enabled = busy == null)
        }
        PillButton("Add a TV", onAdd, icon = Ic.Add, enabled = busy == null)
    }
}

/** The whole title, for its audio and subtitle tracks: the server's session answer leaves them out. */
@Composable
private fun details(item: BaseItemDto): BaseItemDto? =
    produceState<BaseItemDto?>(null, item.id) { value = runCatching { FinmaxApp.instance.repo.item(item.id) }.getOrNull() }.value

@Composable
private fun Volume(tv: Tv) {
    if (!tv.volume) return
    // One piece, so a narrow phone wraps the two together.
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconButton(Ic.VolumeDown, "Volume down", { link.press(tv, GeneralCommandType.VOLUME_DOWN) })
        IconButton(Ic.Volume, "Volume up", { link.press(tv, GeneralCommandType.VOLUME_UP) })
    }
}

@Composable
private fun SkipButton(text: String, label: String, onClick: () -> Unit) = PillButton(text, onClick, Modifier.semantics { contentDescription = label })

@Composable
private fun Tracks(tv: Tv) {
    val item = tv.item ?: return
    val streams = details(item)?.mediaSources?.let { all -> all.firstOrNull { it.id == tv.sourceId } ?: all.firstOrNull() }?.mediaStreams.orEmpty()
    val wide = Modifier.fillMaxWidth()
    Popover("Audio & Subtitles", 390.dp) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Heading("Audio")
            streams.filter { it.type == MediaStreamType.AUDIO }.forEach { a ->
                PopoverItem(a.displayTitle ?: a.language ?: "Track ${a.index}", { link.setAudio(tv, a.index) }, wide, primary = a.index == tv.audio)
            }
            Heading("Subtitles")
            PopoverItem("Off", { link.setSubtitle(tv, -1) }, wide, primary = tv.subtitle == null)
            streams.filter { it.type == MediaStreamType.SUBTITLE }.forEach { s ->
                PopoverItem(s.displayTitle ?: s.language ?: "Track ${s.index}", { link.setSubtitle(tv, s.index) }, wide, primary = s.index == tv.subtitle)
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = Fm.Accent, modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 4.dp))

/** D-pad, Back, Home and typing. */
@Composable
private fun Buttons(tv: Tv) {
    var text by remember(tv.device) { mutableStateOf("") }
    // Only once typing pauses, and never the empty text the page opens with.
    var typed by remember(tv.device) { mutableStateOf(false) }
    LaunchedEffect(text) { if (typed) { delay(250); link.type(tv, text) } }
    val pad = @Composable {
        BoxWithConstraints(Modifier.widthIn(max = 300.dp).fillMaxWidth(0.82f).aspectRatio(1f)) {
            val arrow = maxWidth / 3
            Box(Modifier.fillMaxSize().background(Fm.Surface, CircleShape))
            fun press(k: GeneralCommandType) = link.press(tv, k)
            PadKey(Ic.Up, "Up", Modifier.align(Alignment.TopCenter).size(arrow)) { press(GeneralCommandType.MOVE_UP) }
            PadKey(Ic.Down, "Down", Modifier.align(Alignment.BottomCenter).size(arrow)) { press(GeneralCommandType.MOVE_DOWN) }
            PadKey(Ic.Left, "Left", Modifier.align(Alignment.CenterStart).size(arrow)) { press(GeneralCommandType.MOVE_LEFT) }
            PadKey(Ic.Right, "Right", Modifier.align(Alignment.CenterEnd).size(arrow)) { press(GeneralCommandType.MOVE_RIGHT) }
            PadKey(null, "OK", Modifier.align(Alignment.Center).size(arrow * 1.05f), onHold = { press(GeneralCommandType.TOGGLE_CONTEXT_MENU) }) { press(GeneralCommandType.SELECT) }
        }
    }
    val field = @Composable {
        Box(Modifier.widthIn(max = 420.dp)) { SearchField(text, { typed = true; text = it }, "Type on the TV") }
    }
    val rest = @Composable {
        com.finmax.ui.components.WrapRow(gap = 10.dp, center = true) {
            PillButton("Back", { link.press(tv, GeneralCommandType.BACK) }, icon = Ic.Back)
            PillButton("Home", { link.press(tv, GeneralCommandType.GO_HOME) }, icon = Ic.Home)
            Volume(tv)
        }
    }
    if (Device.height < 480.dp) Half(pad) { field(); rest() } else { field(); pad(); rest() }
}

/** Acts as the finger lands, like a real button. Held: arrows repeat, OK opens the card's menu ([onHold]). */
@Composable
private fun PadKey(icon: ImageVector?, label: String, modifier: Modifier, onHold: (() -> Unit)? = null, onPress: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val press by rememberUpdatedState(onPress)
    val hold by rememberUpdatedState(onHold)
    var down by remember { mutableStateOf(false) }
    Box(
        modifier.graphicsLayer { val s = if (down) 0.94f else 1f; scaleX = s; scaleY = s }.clip(CircleShape)
            .background(if (down) Color.White.copy(alpha = 0.22f) else if (icon == null) Fm.Outline else Color.Transparent)
            .semantics { role = Role.Button; contentDescription = label; onClick { press(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    down = true
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    var held = false
                    // OK waits for the finger to lift, to tell a press from a hold.
                    if (hold == null) press()
                    val job = scope.launch {
                        delay(450)
                        held = true
                        val menu = hold
                        if (menu == null) while (true) { press(); delay(160) }
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menu()
                    }
                    val up = waitForUpOrCancellation()
                    job.cancel()
                    down = false
                    if (up != null) { up.consume(); if (hold != null && !held) press() }
                }
            },
        Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(34.dp), tint = Fm.Text) else Text("OK", style = MaterialTheme.typography.titleLarge)
    }
}

private val power get() = FinmaxApp.instance.tvPower

/** Paired TVs where finmax isn't open now. */
private val sleeping get() = power.paired.filter { p -> link.tvs.none { it.name == p.name } }

private const val NoTv = "Open finmax on your TV with the same profile, or add the TV here once and your phone can turn it on."

private fun noShow(tv: String) = "$tv is on, but finmax didn't connect. Check that it's open there with the same profile."

/** Which TV a title goes to. Closes once the TV plays it. */
@Composable
fun SendToPanel(send: SendTo, nav: Navigator) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    fun close() { nav.send = null }
    androidx.activity.compose.BackHandler { if (adding) adding = false else close() }
    LaunchedEffect(Unit) { while (true) { if (busy == null) link.refresh(); delay(2_000) } }

    suspend fun playOn(tv: Tv) {
        busy = "Starting on ${tv.name}…"
        if (link.play(tv, send.item, send.startMs(), send.sourceId, send.audio, send.subtitle)) { close(); send.onStarted() }
        else failed = "${tv.name} didn't start it. Check that finmax is still open there, then try again."
        busy = null
    }
    fun wake(p: PairedTv) = scope.launch {
        failed = null
        busy = "Turning on ${p.name}…"
        val tv = link.wake(p)
        if (tv != null) playOn(tv) else failed = noAnswer(p)
        busy = null
    }
    if (adding) return AddTv { p -> adding = false; link.tvs.firstOrNull { it.name == p.name }?.let { scope.launch { playOn(it) } } ?: wake(p) }

    Popover("Play on TV") {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val note = busy ?: failed ?: NoTv.takeIf { link.tvs.isEmpty() && power.paired.isEmpty() }
            note?.let { Note(it, error = busy == null && failed != null) }
            link.tvs.forEach { tv ->
                PopoverItem(tv.name, { failed = null; scope.launch { playOn(tv) } }, Modifier.fillMaxWidth(), icon = Ic.Tv, enabled = busy == null)
            }
            sleeping.forEach { p -> PopoverItem("Turn on ${p.name}", { wake(p) }, Modifier.fillMaxWidth(), icon = Ic.Power, enabled = busy == null) }
            PopoverItem("Add a TV", { failed = null; adding = true }, Modifier.fillMaxWidth(), icon = Ic.Add, enabled = busy == null)
        }
    }
}

private fun noAnswer(p: PairedTv) = if (power.reached) noShow(p.name) else "${p.name} doesn't answer. Check that it has power and is on the same Wi-Fi."

@Composable
private fun Note(text: String, error: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (error) Fm.Error else Fm.TextDim, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp))

/** Pairs with a TV on this Wi-Fi: pick it, then type the code it shows. */
@Composable
private fun AddTv(onPaired: (PairedTv) -> Unit) {
    val scope = rememberCoroutineScope()
    var nearby by remember { mutableStateOf<List<NearbyTv>>(emptyList()) }
    var asking by remember { mutableStateOf<NearbyTv?>(null) }
    var pairing by remember { mutableStateOf<TvPower.Pairing?>(null) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { power.nearby().collect { nearby = it } }
    DisposableEffect(Unit) { onDispose { pairing?.close() } }

    fun ask(tv: NearbyTv) = scope.launch {
        asking = tv; code = ""; busy = true
        pairing?.close()
        pairing = power.pair(tv)
        busy = false
        if (pairing == null) { asking = null; failed = "${tv.name} doesn't answer. Turn it on and try again." }
    }
    fun enter() {
        val p = pairing ?: return
        val tv = asking ?: return
        if (busy) return
        busy = true
        failed = null
        scope.launch {
            val problem = p.enter(code)
            busy = false
            if (problem == null) { pairing = null; power.paired.firstOrNull { it.name == tv.name }?.let(onPaired) }
            // A spent code needs a new one from the TV.
            else { failed = problem; ask(tv) }
        }
    }
    val tv = asking
    Popover(if (tv == null) "Add a TV" else tv.name) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
            when {
                tv == null -> {
                    failed?.let { Note(it, error = true) }
                    Note(if (nearby.isEmpty()) "Looking for TVs on your Wi-Fi…" else "Your phone can then turn the TV on and open finmax there. Works with Google TV and Android TV.")
                    nearby.forEach { t -> PopoverItem(t.name, { failed = null; ask(t) }, Modifier.fillMaxWidth(), icon = Ic.Tv) }
                    if (power.paired.isNotEmpty()) {
                        Heading("Added")
                        power.paired.forEach { p -> PopoverItem("Remove ${p.name}", { power.forget(p) }, Modifier.fillMaxWidth(), icon = Ic.Delete) }
                    }
                }
                pairing == null -> Note("Asking the TV for a code…")
                else -> {
                    failed?.let { Note(it, error = true) }
                    Column(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(16.dp)) {
                        FmTextField(code, { v -> code = v.filter { it.isLetterOrDigit() }.take(6).uppercase() }, "Code on the TV", onDone = { if (code.length == 6) enter() }, requestFocus = true)
                        PillButton(if (busy) "Connecting…" else "Connect", { enter() }, enabled = code.length == 6 && !busy, primary = true)
                    }
                }
            }
        }
    }
}
