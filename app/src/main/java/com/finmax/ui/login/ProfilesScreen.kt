package com.finmax.ui.login

import com.finmax.ui.components.fadeEdges
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.finmax.data.MediaRepository
import com.finmax.ui.components.SlowSwap
import com.finmax.ui.components.glideSpring
import com.finmax.ui.components.popSpring
import kotlinx.coroutines.delay
import org.jellyfin.sdk.model.api.BaseItemDto
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.finmax.ui.components.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.finmax.FinmaxApp
import com.finmax.data.SavedUser
import com.finmax.ui.components.Ic
import com.finmax.ui.components.PopoverItem
import com.finmax.ui.components.focusMemory
import com.finmax.ui.components.popoverBlur
import com.finmax.ui.components.arrive
import com.finmax.ui.library.SidePanel
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.launch

/**
 * "Who's watching?": every signed-in profile (across servers) over art from the library of the one in
 * focus. Picking one switches to it, after its PIN if it has one. The pencil opens a profile's PIN,
 * sign-out and the saved servers. [starting] when it comes before any session (see SessionManager.choose).
 */
@Composable
fun ProfilesScreen(starting: Boolean = false) {
    val app = FinmaxApp.instance
    val sessions = app.sessions
    val current = sessions.session.value
    val scope = rememberCoroutineScope()
    val nav = com.finmax.ui.LocalNav.current
    val entry = com.finmax.ui.LocalEntry.current
    var version by remember { mutableIntStateOf(0) } // bump to re-read saved lists after changes
    var pad by remember { mutableStateOf<PinAsk?>(null) }
    var managing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavedUser?>(null) }
    var serversOpen by remember { mutableStateOf(false) }
    val users = remember(version) { sessions.servers.flatMap { sessions.usersOf(it.id) } }
    val manyServers = sessions.servers.size > 1
    val first = remember { current?.user ?: sessions.lastUser ?: users.firstOrNull() }
    var focused by remember { mutableStateOf(first) }

    fun pick(u: SavedUser) = when {
        u.key == current?.user?.key -> { nav.pop(); Unit }
        sessions.hasPin(u) -> pad = PinAsk.Unlock(u)
        else -> sessions.activate(u)
    }
    /** The focus goes back to where it was when a panel closes. */
    fun closePanel() { editing = null; serversOpen = false; entry.refocus() }
    fun caption(u: SavedUser) = listOfNotNull(
        sessions.servers.firstOrNull { it.id == u.serverId }?.name?.takeIf { manyServers },
        "Watching now".takeIf { u.key == current?.user?.key },
    ).joinToString("  ·  ")

    // A locked profile's library stays private: no art from it.
    val art = rememberArt((if (com.finmax.ui.Device.touch) first else focused)?.takeIf { u -> remember(version, u) { !sessions.hasPin(u) } })
    val touch = com.finmax.ui.Device.touch
    // Upright, the art sits on top and the profiles below it; otherwise side by side, as on the TV.
    val stacked = touch && com.finmax.ui.Device.height > com.finmax.ui.Device.width

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().popoverBlur(editing != null || serversOpen, 380.dp)) {
            ArtBehind(art, stacked)
            if (touch) {
                val scroll = rememberScrollState()
                Column(
                    Modifier.align(if (stacked) Alignment.BottomCenter else Alignment.CenterStart).fadeEdges(scroll, top = com.finmax.ui.Device.top + 92.dp).verticalScroll(scroll)
                        .padding(top = com.finmax.ui.Device.top + 64.dp).navigationBarsPadding().padding(horizontal = Fm.SafeH).padding(bottom = if (stacked) 36.dp else 16.dp),
                    horizontalAlignment = if (stacked) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    if (stacked) SlowSwap(art, Modifier.padding(bottom = 40.dp).fillMaxWidth(), key = { it?.item?.id }) { ArtTitle(it, Alignment.CenterHorizontally) }
                    Text("Who's watching?", style = MaterialTheme.typography.titleMedium, color = Fm.TextDim, modifier = Modifier.padding(bottom = 18.dp))
                    FlowRow(
                        Modifier.widthIn(max = 340.dp), maxItemsInEachRow = 3,
                        horizontalArrangement = Arrangement.spacedBy(24.dp, if (stacked) Alignment.CenterHorizontally else Alignment.Start), verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        users.forEach { u ->
                            TouchTile(u.name, caption(u), onClick = { if (managing) editing = u else pick(u) }) {
                                Avatar(u.name, avatarUrl(sessions, u), remember(version) { sessions.hasPin(u) }, TouchTile, managing)
                            }
                        }
                        if (!managing) TouchTile("Add", "", onClick = { sessions.deactivate() }) { Icon(Ic.Add, null, Modifier.size(30.dp), tint = Fm.Text) }
                        TouchTile(if (managing) "Done" else "Edit", "", onClick = { managing = !managing }) {
                            com.finmax.ui.components.MorphIcon(if (managing) Ic.Check else Ic.Edit, null, Modifier.size(26.dp))
                        }
                    }
                }
                // On the same line as Home's: centred on the round button beside it, below the status bar.
                Box(Modifier.padding(start = Fm.SafeH, top = com.finmax.ui.Device.top + 8.dp).height(com.finmax.ui.components.TabHeight), contentAlignment = Alignment.CenterStart) {
                    com.finmax.ui.components.Wordmark(20.dp)
                }
                if (!starting) com.finmax.ui.components.BackButton(Modifier.align(Alignment.TopEnd).padding(end = Fm.SafeH, top = com.finmax.ui.Device.top + 8.dp))
            } else {
                Column(Modifier.fillMaxHeight().padding(start = Fm.SafeH, top = com.finmax.ui.components.TopBarTop + 10.dp)) {
                    com.finmax.ui.components.Wordmark(20.dp)
                    Text("Who's watching?", style = MaterialTheme.typography.titleMedium, color = Fm.TextDim, modifier = Modifier.padding(top = 18.dp))
                    Box(Modifier.weight(1f).width(520.dp), contentAlignment = Alignment.CenterStart) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                            users.forEach { u ->
                                key(u.key) {
                                    TvProfile(
                                        u.name, caption(u), "u/${u.key}", initial = u.key == first?.key, onFocus = { focused = u },
                                        onClick = { pick(u) }, 
                                        // The pencil leaves with the focus, so coming back lands on the profile.
                                        onEdit = { entry.focusKey = "u/${u.key}"; editing = u },
                                    ) { Avatar(u.name, avatarUrl(sessions, u), remember(version) { sessions.hasPin(u) }, TvTile, false) }
                                }
                            }
                            TvProfile("Add profile", "", "add", initial = users.isEmpty(), onFocus = {}, onClick = { sessions.deactivate() }) {
                                Icon(Ic.Add, null, Modifier.size(24.dp), tint = Fm.Text)
                            }
                        }
                    }
                }
            }
            // Keeps the title readable on bright art.
            if (!stacked && art != null) Box(Modifier.align(Alignment.BottomEnd).size(620.dp, 300.dp).drawBehind {
                drawRect(Brush.radialGradient(listOf(Fm.Bg.copy(alpha = 0.7f), Color.Transparent), center = Offset(size.width * 0.8f, size.height), radius = size.height))
            })
            if (!stacked) SlowSwap(art, Modifier.align(Alignment.BottomEnd).padding(end = Fm.SafeH, bottom = 34.dp).width(400.dp), key = { it?.item?.id }) { ArtTitle(it, Alignment.End) }
        }

        editing?.let { u ->
            androidx.activity.compose.BackHandler { closePanel() }
            val locked = remember(version) { sessions.hasPin(u) }
            SidePanel(u.name, width = 370.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val first = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
                    PopoverItem(
                        if (locked) "Change PIN" else "Lock with a PIN",
                        { editing = null; pad = if (locked) PinAsk.Verify(u, then = PinAsk.New(u)) else PinAsk.New(u) },
                        icon = Ic.Lock, modifier = Modifier.fillMaxWidth().focusRequester(first),
                    )
                    if (locked) PopoverItem("Remove PIN", { editing = null; pad = PinAsk.Verify(u, then = null) }, modifier = Modifier.fillMaxWidth())
                    PopoverItem(
                        "Sign out",
                        {
                            editing = null
                            // A locked profile needs its PIN before it can be removed from this TV.
                            if (locked) pad = PinAsk.SignOut(u) else scope.launch { sessions.signOut(u); version++ }
                        },
                        icon = Ic.Logout, modifier = Modifier.fillMaxWidth(),
                    )
                    PopoverItem("Servers", { editing = null; serversOpen = true }, icon = Ic.Server, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        if (serversOpen) {
            androidx.activity.compose.BackHandler { closePanel() }
            SidePanel("Servers", width = 390.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sessions.servers.forEach { s ->
                        key(s.id + version) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                            Text(s.url, style = MaterialTheme.typography.bodySmall, color = Fm.TextFaint)
                            PopoverItem("Forget this server", { sessions.removeServer(s); version++ }, icon = Ic.Delete, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val add = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(Unit) { delay(60); runCatching { add.requestFocus() } }
                    PopoverItem("Add a server", { sessions.deactivate() }, icon = Ic.Add, modifier = Modifier.fillMaxWidth().focusRequester(add))
                }
            }
        }
    }

    LaunchedEffect(pad == null) { if (pad == null && entry.focusKey != null) entry.refocus() }
    pad?.let { ask ->
        androidx.activity.compose.BackHandler { pad = null }
        PinPad(ask.title, ask.subtitle) { pin ->
            when (ask) {
                is PinAsk.Unlock -> if (sessions.checkPin(ask.user, pin)) { pad = null; sessions.activate(ask.user); true } else false
                is PinAsk.SignOut -> if (sessions.checkPin(ask.user, pin)) { pad = null; scope.launch { sessions.signOut(ask.user); version++ }; true } else false
                is PinAsk.Verify -> if (sessions.checkPin(ask.user, pin)) {
                    if (ask.then == null) { sessions.setPin(ask.user, null); version++ }
                    pad = ask.then
                    true
                } else false
                is PinAsk.New -> { pad = PinAsk.Confirm(ask.user, pin); true }
                is PinAsk.Confirm -> if (pin == ask.pin) { sessions.setPin(ask.user, pin); version++; pad = null; true } else {
                    pad = PinAsk.New(ask.user, mismatch = true); true
                }
            }
        }
    }
}

private fun avatarUrl(sessions: com.finmax.data.SessionManager, u: SavedUser): String? {
    val server = sessions.servers.firstOrNull { it.id == u.serverId } ?: return null
    return u.imageTag?.let { "${server.url.trimEnd('/')}/Users/${u.userId}/Images/Primary?tag=$it&maxWidth=300" }
}

private val SavedUser.key get() = "$serverId/$userId"

/** A title from someone's library, with the connection its pictures come through. */
private class Art(val repo: MediaRepository, val item: BaseItemDto)

/** Titles from [user]'s library, one after another; null while there are none to show. */
@Composable
private fun rememberArt(user: SavedUser?): Art? {
    val sessions = FinmaxApp.instance.sessions
    val context = androidx.compose.ui.platform.LocalContext.current
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    /** Loaded at the size it is shown before it is shown: the fade would pass through black, or stutter while the picture arrives. */
    suspend fun load(a: Art) {
        val url = a.repo.backdrop(a.item) ?: return
        val images = coil3.SingletonImageLoader.get(context)
        images.execute(coil3.request.ImageRequest.Builder(context).data(url).size(window.width, window.height).scale(coil3.size.Scale.FILL).build())
        images.execute(com.finmax.ui.components.blurRequest(context, a.repo.backdrop(a.item, 320) ?: return, ArtBlur).size(window.width, window.height).scale(coil3.size.Scale.FILL).build())
        a.repo.logo(a.item, 600)?.let { images.execute(coil3.request.ImageRequest.Builder(context).data(it).build()) }
    }
    val seen = remember { HashMap<String, List<Art>>() }
    var art by remember { mutableStateOf<Art?>(null) }
    LaunchedEffect(user?.key) {
        if (user == null) { art = null; return@LaunchedEffect }
        if (art != null) delay(400) // only once the focus rests on a profile
        val all = seen[user.key] ?: runCatching {
            val repo = MediaRepository(sessions.peek(user) ?: return@LaunchedEffect)
            repo.featured(8).map { Art(repo, it) }
        }.getOrDefault(emptyList()).also { if (it.isNotEmpty()) seen[user.key] = it }
        all.firstOrNull()?.let { load(it) }
        art = all.firstOrNull()
        var i = 0
        while (all.size > 1) {
            val next = all[++i % all.size]
            load(next)
            delay(7_000)
            art = next
        }
    }
    return art
}

/** Each picture fades in over the last. Side by side it is the glass of the other pages; [stacked], a picture on top over a glow. */
@Composable
private fun ArtBehind(art: Art?, stacked: Boolean) {
    AnimatedContent(
        art, contentKey = { it?.item?.id }, label = "art",
        transitionSpec = { fadeIn(tween(1100)) togetherWith ExitTransition.KeepUntilTransitionsFinished },
    ) { a ->
        val url = a?.repo?.backdrop(a.item)
        // Each picture comes slowly closer and drifts a little, a different way each time.
        val go = remember { Animatable(0f) }
        if (a != null) LaunchedEffect(Unit) { go.animateTo(1f, tween(ArtDrift, easing = LinearEasing)) }
        val way = remember { if (a?.item?.id.hashCode() % 2 == 0) 1 else -1 }
        val drift = Modifier.graphicsLayer {
            val s = 1.04f + 0.15f * go.value
            scaleX = s; scaleY = s
            translationX = way * size.width * 0.03f * (go.value - 0.5f)
        }
        when {
            url == null -> com.finmax.ui.components.BrandBackdrop()
            !stacked -> com.finmax.ui.components.GlassBackdrop(url, soft = a.repo.backdrop(a.item, 320), blur = ArtBlur, reach = -0.12f, modifier = drift)
            else -> Box(Modifier.fillMaxSize().background(Fm.Bg)) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.64f).clipToBounds()) { AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = drift.fillMaxSize()) }
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.64f).background(Brush.verticalGradient(0f to Fm.Bg.copy(alpha = 0.5f), 0.25f to Color.Transparent, 0.45f to Color.Transparent, 1f to Fm.Bg)))
                Box(Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.radialGradient(listOf(Fm.Amethyst.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width / 2, size.height * 1.12f), radius = size.height * 0.46f))
                })
            }
        }
    }
}

/** What the picture is from: its logo and genres. */
@Composable
private fun ArtTitle(art: Art?, side: Alignment.Horizontal) {
    // Always the same size, so one title fades into the next in place.
    Column(Modifier.fillMaxWidth().height(126.dp), horizontalAlignment = side, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
        if (art == null) return@Column
        val logo = art.repo.logo(art.item, 600)
        if (logo != null) com.finmax.ui.components.TitleLogo(logo, art.item.name, 260.dp, 84.dp)
        else com.finmax.ui.home.BigTitle(art.item.name ?: "", Modifier.widthIn(max = 380.dp), maxLines = 2, scale = 0.7f, textAlign = if (side == Alignment.End) TextAlign.End else TextAlign.Center)
        Text(art.item.genres.orEmpty().take(3).joinToString("  ·  "), style = MaterialTheme.typography.titleSmall, color = Fm.TextDim)
    }
}

private val ArtBlur = 64.dp
/** Longer than a picture stays, so it never stands still. */
private const val ArtDrift = 11_000
private val TouchTile = 88.dp
private val TvTile = 60.dp

/** A profile's picture, or its initial on amethyst. */
@Composable
private fun BoxScope.Avatar(name: String, image: String?, locked: Boolean, size: Dp, managing: Boolean) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Fm.Amethyst, Color(0xFF3B2160), Fm.Noir))), contentAlignment = Alignment.Center) {
        if (!managing) Text(name.take(1).uppercase(), style = MaterialTheme.typography.displayMedium, fontSize = (size.value * 0.42f).sp, color = Color.White.copy(alpha = 0.92f))
        if (image != null) AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
    if (managing) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
        Icon(Ic.Edit, "Edit", Modifier.size(size * 0.28f), tint = Color.White)
    }
    if (locked && !managing) Box(
        Modifier.align(Alignment.BottomCenter).padding(bottom = size * 0.05f).size(size * 0.28f).background(Fm.Noir.copy(alpha = 0.85f), CircleShape), contentAlignment = Alignment.Center,
    ) { Icon(Ic.Lock, "Locked", Modifier.size(size * 0.15f), tint = Fm.Accent) }
}

/** Round, like the profile picture in the top bar. */
@Composable
private fun RoundTile(size: Dp, modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) = Surface(
    onClick = onClick, modifier = modifier.size(size),
    shape = ClickableSurfaceDefaults.shape(CircleShape),
    colors = ClickableSurfaceDefaults.colors(
        containerColor = Color.White.copy(alpha = 0.12f), contentColor = Fm.Text, focusedContainerColor = Color.White.copy(alpha = 0.2f),
        focusedContentColor = Fm.Text, pressedContainerColor = Color.White.copy(alpha = 0.2f), pressedContentColor = Fm.Text,
    ),
    border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(BorderStroke(2.dp, Fm.Focus), shape = CircleShape)),
    focusedScale = 1f,
) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content) }

@Composable
private fun TouchTile(name: String, caption: String, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Column(Modifier.arrive(name).width(TouchTile).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        RoundTile(TouchTile, Modifier, onClick, content)
        Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        if (caption.isNotEmpty()) Text(caption, style = MaterialTheme.typography.labelMedium, color = Fm.Accent, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.requiredWidthIn(max = TouchTile + 22.dp)) // may use the gap beside the tile
    }
}

/** One of the column on the TV. The one in focus grows and says who it is, with the pencil a step to the right. */
@Composable
private fun TvProfile(
    name: String, caption: String, focusKey: String, initial: Boolean, onFocus: () -> Unit, onClick: () -> Unit, onEdit: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    var active by remember { mutableStateOf(false) }
    val lift = animateFloatAsState(if (active) 1.45f else 1f, if (active) popSpring() else spring(dampingRatio = 1f, stiffness = 700f), label = "lift")
    Row(
        Modifier.arrive(focusKey).height(TvTile).onFocusChanged { active = it.hasFocus; if (it.hasFocus) onFocus() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundTile(TvTile, Modifier.graphicsLayer { scaleX = lift.value; scaleY = lift.value }.focusMemory(focusKey, initial).semantics { contentDescription = name }, onClick, content)
        androidx.compose.animation.AnimatedVisibility(
            active, enter = fadeIn(tween(200)) + slideInHorizontally(glideSpring()) { -it / 8 }, exit = fadeOut(tween(90)),
        ) {
            Row(Modifier.padding(start = 34.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                Column {
                    Text(name, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 280.dp))
                    if (caption.isNotEmpty()) Text(caption, style = MaterialTheme.typography.labelMedium, color = Fm.Accent)
                }
                if (onEdit != null) com.finmax.ui.components.IconButton(Ic.Edit, "Edit $name", onEdit, Modifier.focusMemory("edit/$focusKey"), size = 40.dp)
            }
        }
    }
}

/** One step of the PIN flows on this screen. */
private sealed class PinAsk(val title: String, val subtitle: String) {
    class Unlock(val user: SavedUser) : PinAsk("Enter ${user.name}'s PIN", "This profile is locked")
    class SignOut(val user: SavedUser) : PinAsk("Enter ${user.name}'s PIN", "to sign this profile out")
    class Verify(val user: SavedUser, val then: PinAsk?) : PinAsk("Enter the current PIN", "")
    class New(val user: SavedUser, mismatch: Boolean = false) :
        PinAsk("Choose a 4-digit PIN", if (mismatch) "The PINs didn't match. Try again." else "Asked when someone switches to ${user.name}")
    class Confirm(val user: SavedUser, val pin: String) : PinAsk("Enter it again", "")
}
