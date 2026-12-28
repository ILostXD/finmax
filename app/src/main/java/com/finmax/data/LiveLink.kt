package com.finmax.data

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.finmax.FinmaxApp
import com.finmax.playback.PlayerController
import com.finmax.ui.Device
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.components.ScreensaverState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.sockets.SocketApiState
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ClientCapabilitiesDto
import org.jellyfin.sdk.model.api.GeneralCommand
import org.jellyfin.sdk.model.api.GeneralCommandMessage
import org.jellyfin.sdk.model.api.GeneralCommandType
import org.jellyfin.sdk.model.api.LibraryChangedMessage
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.OutboundWebSocketMessage
import org.jellyfin.sdk.model.api.PlayCommand
import org.jellyfin.sdk.model.api.PlayMessage
import org.jellyfin.sdk.model.api.PlaystateCommand
import org.jellyfin.sdk.model.api.PlaystateMessage
import org.jellyfin.sdk.model.api.SessionInfoDto
import org.jellyfin.sdk.model.api.UserDataChangedMessage
import java.util.UUID

private const val TICKS = 10_000L

/** A TV running finmax for the same person, as the phone last heard of it. */
data class Tv(
    val session: String, val device: String, val name: String,
    val item: BaseItemDto?, val sourceId: String?, val audio: Int?, val subtitle: Int?,
    val paused: Boolean, val knownMs: Long, val heardAt: Long, val volume: Boolean,
) {
    val durationMs get() = (item?.runTimeTicks ?: 0) / TICKS
    fun positionMs(now: Long = SystemClock.elapsedRealtime()) = RemoteRules.positionNow(knownMs, now - heardAt, paused, durationMs)
}

/**
 * The lasting connection to the server while finmax is open. It brings changes made on other devices, lets a
 * TV obey the phone ([obey]) and shows the phone which TVs are there ([tvs]). Commands travel through the
 * server, as one person's session to another of their own; finmax has to be open on the TV.
 */
class LiveLink(private val app: FinmaxApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** finmax is on screen. */
    val open = MutableStateFlow(false)

    fun start() {
        scope.launch {
            combine(app.sessions.session, open, app.settings.state.map { it.together }.distinctUntilChanged()) { s, o, t -> Triple(s, o, t) }
                .collectLatest { (session, isOpen, together) ->
                    if (session == null || !isOpen) { tvs = emptyList(); return@collectLatest }
                    coroutineScope { connect(session, together) }
                }
        }
        scope.launch { for (send in outbox) runCatching { send() } }
    }

    private fun CoroutineScope.connect(session: Session, together: Boolean) {
        val socket = session.api.webSocket
        // The server forgets what a session can do when the connection drops.
        launch {
            socket.state.collect { if (it is SocketApiState.Connected) runCatching { session.api.sessionApi.postFullCapabilities(data = capabilities(together && !Device.touch)) } }
        }
        // Not subscribeAll(): it also asks for the admin's activity log, an error in the server's log at every start.
        val news = listOf(UserDataChangedMessage::class, LibraryChangedMessage::class)
        val orders = listOf(PlayMessage::class, PlaystateMessage::class, GeneralCommandMessage::class)
        val wanted = if (together && !Device.touch) news + orders else news
        launch { wanted.map { socket.subscribe(it) }.merge().collect { runCatching { hear(it, session, together) } } }
        if (together && Device.touch) launch {
            while (true) {
                refresh(session)
                delay(when { watching -> 2_000L; tvs.any { it.item != null } -> 5_000L; else -> 12_000L })
            }
        } else tvs = emptyList()
    }

    private fun capabilities(obeys: Boolean) = ClientCapabilitiesDto(
        playableMediaTypes = listOf(MediaType.VIDEO),
        supportedCommands = if (obeys) obeyed.toList() + (if (volumeStuck()) emptyList() else volumeKeys.keys.toList()) else emptyList(),
        supportsMediaControl = obeys, supportsPersistentIdentifier = true,
    )

    /**
     * A box that always plays at full volume over HDMI and doesn't pass the volume keys on: its own remote turns
     * the television up by infrared, so nothing finmax sends would be heard.
     */
    private fun volumeStuck(): Boolean {
        if (audio.isVolumeFixed) return true
        val passesOn = runCatching { android.provider.Settings.Global.getInt(app.contentResolver, "hdmi_control_volume_control_enabled", 1) }.getOrDefault(1) != 0
        return !passesOn && audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == android.media.AudioDeviceInfo.TYPE_HDMI } &&
            audio.getStreamVolume(AudioManager.STREAM_MUSIC) == audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    private fun hear(m: OutboundWebSocketMessage, session: Session, together: Boolean) {
        when (m) {
            is UserDataChangedMessage -> {
                val data = m.data?.takeIf { it.userId == session.userId } ?: return
                val news = data.userDataList.filter { d ->
                    val old = LiveItems.known(d.itemId)
                    old == null || old.played != d.played || old.isFavorite != d.isFavorite || old.likes != d.likes || old.playbackPositionTicks != d.playbackPositionTicks
                }
                news.forEach { LiveItems.put(it.itemId, it) }
                if (news.isNotEmpty()) changedSoon()
                if (together && Device.touch) scope.launch { refresh(session) } // often a film starting or stopping elsewhere
            }
            is LibraryChangedMessage -> if (m.data?.let { it.itemsAdded.isNotEmpty() || it.itemsRemoved.isNotEmpty() } == true) changedSoon()
            else -> if (together && !Device.touch) obey(m, session.userId.toString())
        }
    }

    private var soon: Job? = null
    /** One reload for a burst of changes. */
    private fun changedSoon() {
        soon?.cancel()
        soon = scope.launch { delay(1_000); LiveItems.changed() }
    }

    // ---- The TV's side ------------------------------------------------------------------------

    class NowPlaying(val pc: PlayerController, val next: () -> Unit)
    /** What the player is showing; set by its screen. */
    var playing: NowPlaying? = null
    var nav: Navigator? = null
        set(value) { field = value; if (value != null) playAhead?.let { playAhead = null; show(it) } }
    /** A film asked for before the first page was there: the phone has only just opened finmax. */
    private var playAhead: Route.Player? = null
    var activity: Activity? = null
    /** Text field a phone types into, and words that arrived before there was one. */
    internal var typing: ((String) -> Unit)? = null
    internal var typedAhead: String? = null

    private val audio get() = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val volumeKeys = mapOf(
        GeneralCommandType.VOLUME_UP to AudioManager.ADJUST_RAISE, GeneralCommandType.VOLUME_DOWN to AudioManager.ADJUST_LOWER,
        GeneralCommandType.TOGGLE_MUTE to AudioManager.ADJUST_TOGGLE_MUTE,
    )
    private val keys = mapOf(
        GeneralCommandType.MOVE_UP to KeyEvent.KEYCODE_DPAD_UP, GeneralCommandType.MOVE_DOWN to KeyEvent.KEYCODE_DPAD_DOWN,
        GeneralCommandType.MOVE_LEFT to KeyEvent.KEYCODE_DPAD_LEFT, GeneralCommandType.MOVE_RIGHT to KeyEvent.KEYCODE_DPAD_RIGHT,
        GeneralCommandType.SELECT to KeyEvent.KEYCODE_DPAD_CENTER, GeneralCommandType.TOGGLE_CONTEXT_MENU to KeyEvent.KEYCODE_DPAD_CENTER,
        GeneralCommandType.BACK to KeyEvent.KEYCODE_BACK,
    )
    private val obeyed = keys.keys + listOf(
        GeneralCommandType.GO_HOME, GeneralCommandType.GO_TO_SEARCH, GeneralCommandType.SEND_STRING,
        GeneralCommandType.SET_AUDIO_STREAM_INDEX, GeneralCommandType.SET_SUBTITLE_STREAM_INDEX,
    )

    /** Does what the message asks, if it comes from [me]. */
    internal fun obey(m: OutboundWebSocketMessage, me: String) {
        when (m) {
            is PlayMessage -> {
                val r = m.data ?: return
                if (r.playCommand != PlayCommand.PLAY_NOW || !RemoteRules.mayCommand(r.controllingUserId.toString(), me)) return
                val ids = r.itemIds.orEmpty()
                val id = ids.getOrNull(r.startIndex ?: 0) ?: ids.firstOrNull() ?: return
                wake()
                show(Route.Player(id, mediaSourceId = r.mediaSourceId, audioIndex = r.audioStreamIndex, subtitleIndex = r.subtitleStreamIndex, startMs = r.startPositionTicks?.div(TICKS)))
            }
            is PlaystateMessage -> {
                val r = m.data ?: return
                if (RemoteRules.mayCommand(r.controllingUserId, me)) playstate(r.command, r.seekPositionTicks?.div(TICKS))
            }
            is GeneralCommandMessage -> {
                val c = m.data ?: return
                if (RemoteRules.mayCommand(c.controllingUserId.toString(), me)) general(c)
            }
            else -> Unit
        }
    }

    private fun wake() {
        ScreensaverState.active = false
        (activity as? com.finmax.MainActivity)?.lastInput?.longValue = System.currentTimeMillis()
    }

    private fun show(player: Route.Player) {
        val nav = nav ?: run { playAhead = player; return }
        nav.menu = null
        if (nav.top.route is Route.Player) nav.replace(player) else nav.push(player)
    }

    private fun playstate(command: PlaystateCommand, toMs: Long?) {
        val now = playing ?: return
        val pc = now.pc
        val end = pc.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        fun seek(ms: Long) = pc.player.seekTo(ms.coerceIn(0, end))
        wake()
        when (command) {
            PlaystateCommand.PAUSE -> pc.player.pause()
            PlaystateCommand.UNPAUSE -> pc.player.play()
            PlaystateCommand.PLAY_PAUSE -> if (pc.player.isPlaying) pc.player.pause() else pc.player.play()
            PlaystateCommand.SEEK -> seek(toMs ?: return)
            PlaystateCommand.REWIND -> seek(pc.positionMs - 10_000)
            PlaystateCommand.FAST_FORWARD -> seek(pc.positionMs + 10_000)
            PlaystateCommand.NEXT_TRACK -> return now.next()
            PlaystateCommand.PREVIOUS_TRACK -> seek(0)
            PlaystateCommand.STOP -> { if (nav?.top?.route is Route.Player) nav?.pop(); return }
        }
        pc.reportProgress()
    }

    private fun general(c: GeneralCommand) {
        keys[c.name]?.let { return press(it, long = c.name == GeneralCommandType.TOGGLE_CONTEXT_MENU) }
        wake()
        val nav = nav ?: return
        val index = c.arguments["Index"]?.toIntOrNull()
        when (c.name) {
            GeneralCommandType.GO_HOME -> { nav.menu = null; nav.tab(Route.Home) }
            GeneralCommandType.GO_TO_SEARCH -> { nav.menu = null; nav.tab(Route.Search) }
            GeneralCommandType.SEND_STRING -> {
                val text = c.arguments["String"] ?: return
                typing?.let { return it(text) }
                if (nav.top.route is Route.Player) return
                typedAhead = text
                nav.menu = null
                nav.tab(Route.Search)
            }
            GeneralCommandType.SET_AUDIO_STREAM_INDEX -> playing?.pc?.selectAudio(index ?: return)
            GeneralCommandType.SET_SUBTITLE_STREAM_INDEX -> playing?.pc?.selectSubtitle(index ?: return)
            in volumeKeys -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, volumeKeys.getValue(c.name), AudioManager.FLAG_SHOW_UI)
            else -> Unit
        }
    }

    /** True while a Back from the phone is on its way: at the first page it would close finmax, and the phone couldn't open it again. */
    var backFromPhone = false

    /** The same path a key of the TV's own remote takes. */
    private fun press(code: Int, long: Boolean) {
        val view = activity?.window?.decorView ?: return
        val to = BaseInputConnection(view, false)
        backFromPhone = code == KeyEvent.KEYCODE_BACK
        val t = SystemClock.uptimeMillis()
        to.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        if (long) to.sendKeyEvent(KeyEvent.changeFlags(KeyEvent(t, t + 500, KeyEvent.ACTION_DOWN, code, 1), KeyEvent.FLAG_LONG_PRESS))
        to.sendKeyEvent(KeyEvent(t, if (long) t + 500 else t, KeyEvent.ACTION_UP, code, 0))
    }

    // ---- The phone's side ---------------------------------------------------------------------

    /** TVs with finmax open, the playing one first. */
    var tvs by mutableStateOf<List<Tv>>(emptyList())
        internal set
    /** The one chosen on the remote page, by device. */
    var chosen by mutableStateOf<String?>(null)
    val tv get() = tvs.firstOrNull { it.device == chosen } ?: tvs.firstOrNull()
    /** The remote page is open: ask more often. */
    var watching = false
    private var commandAt = 0L
    /** In order, one at a time: a second press must not overtake the first. */
    private val outbox = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    suspend fun refresh(session: Session? = app.sessions.session.value) {
        session ?: return
        val mine = app.sessions.jellyfin.deviceInfo?.id
        // A missed answer keeps the last one: the Wi-Fi hiccup is on the phone's side.
        val all = runCatching { session.api.sessionApi.getSessions().content }.getOrNull() ?: return
        val now = SystemClock.elapsedRealtime()
        tvs = all.filter { RemoteRules.canDrive(it.client, it.userId.toString(), it.deviceId, it.supportsMediaControl && it.supportsRemoteControl, session.userId.toString(), mine) }
            .map { heard(it, now) }.sortedWith(compareBy({ it.item == null }, { it.name }))
    }

    private fun heard(s: SessionInfoDto, now: Long): Tv {
        val state = s.playState
        val old = tvs.firstOrNull { it.device == s.deviceId && it.item != null && it.item.id == s.nowPlayingItem?.id }
        val since = now - commandAt
        val reported = (state?.positionTicks ?: 0) / TICKS
        return Tv(
            session = s.id.orEmpty(), device = s.deviceId.orEmpty(), name = s.deviceName ?: "TV",
            item = s.nowPlayingItem, sourceId = state?.mediaSourceId, audio = state?.audioStreamIndex, subtitle = state?.subtitleStreamIndex?.takeIf { it >= 0 },
            paused = if (old != null && since < RemoteRules.TRUST_MS) old.paused else state?.isPaused == true,
            knownMs = if (old == null) reported else RemoteRules.position(old.positionMs(now), reported, since),
            heardAt = now, volume = GeneralCommandType.VOLUME_UP in s.supportedCommands,
        )
    }

    private fun send(block: suspend (Session) -> Unit) {
        val session = app.sessions.session.value ?: return
        outbox.trySend { block(session) }
    }

    /** Shows the expected result at once; the server's word follows. */
    private fun expect(tv: Tv, change: (Tv) -> Tv) {
        commandAt = SystemClock.elapsedRealtime()
        tvs = tvs.map { if (it.device == tv.device) change(it.copy(knownMs = it.positionMs(), heardAt = commandAt)) else it }
    }

    fun setPaused(tv: Tv, paused: Boolean) {
        expect(tv) { it.copy(paused = paused) }
        playstate(tv, if (paused) PlaystateCommand.PAUSE else PlaystateCommand.UNPAUSE)
    }

    fun seek(tv: Tv, toMs: Long) {
        val to = toMs.coerceIn(0, tv.durationMs.coerceAtLeast(0))
        expect(tv) { it.copy(knownMs = to) }
        playstate(tv, PlaystateCommand.SEEK, to)
    }

    fun skip(tv: Tv, forward: Boolean) {
        expect(tv) { it.copy(knownMs = RemoteRules.positionNow(it.knownMs + if (forward) 10_000 else -10_000, 0, true, it.durationMs)) }
        playstate(tv, if (forward) PlaystateCommand.FAST_FORWARD else PlaystateCommand.REWIND)
    }

    fun next(tv: Tv) = playstate(tv, PlaystateCommand.NEXT_TRACK)

    fun stop(tv: Tv) {
        playstate(tv, PlaystateCommand.STOP)
        tvs = tvs.map { if (it.device == tv.device) it.copy(item = null) else it }
    }

    private fun playstate(tv: Tv, command: PlaystateCommand, toMs: Long? = null) = send { s ->
        s.api.sessionApi.sendPlaystateCommand(tv.session, command, seekPositionTicks = toMs?.times(TICKS))
    }

    fun press(tv: Tv, key: GeneralCommandType) = send { it.api.sessionApi.sendGeneralCommand(tv.session, key) }

    fun type(tv: Tv, text: String) = tell(tv, GeneralCommandType.SEND_STRING, "String", text)
    fun setAudio(tv: Tv, index: Int) { expect(tv) { it.copy(audio = index) }; tell(tv, GeneralCommandType.SET_AUDIO_STREAM_INDEX, "Index", "$index") }
    /** -1 turns them off. */
    fun setSubtitle(tv: Tv, index: Int) { expect(tv) { it.copy(subtitle = index.takeIf { i -> i >= 0 }) }; tell(tv, GeneralCommandType.SET_SUBTITLE_STREAM_INDEX, "Index", "$index") }

    private fun tell(tv: Tv, name: GeneralCommandType, key: String, value: String) = send { s ->
        s.api.sessionApi.sendFullGeneralCommand(tv.session, GeneralCommand(name, s.userId, mapOf(key to value)))
    }

    /** Wakes a TV and opens finmax on it; null when finmax doesn't show up there within half a minute. */
    suspend fun wake(paired: PairedTv): Tv? {
        val session = app.sessions.session.value ?: return null
        val before = tvs.map { it.device }
        fun there() = tvs.firstOrNull { it.name == paired.name } ?: tvs.firstOrNull { it.device !in before }
        // A second try: a TV still starting up can drop the first one.
        repeat(2) {
            if (!app.tvPower.wake(paired)) return null
            repeat(15) { delay(1_000); refresh(session); there()?.let { return it } }
        }
        return null
    }

    /** Starts a title on [tv] and waits until it says it is playing; false when it doesn't. */
    suspend fun play(tv: Tv, item: UUID, startMs: Long?, sourceId: String?, audio: Int?, subtitle: Int?): Boolean {
        val session = app.sessions.session.value ?: return false
        runCatching {
            session.api.sessionApi.play(
                sessionId = tv.session, playCommand = PlayCommand.PLAY_NOW, itemIds = listOf(item), startPositionTicks = startMs?.times(TICKS),
                mediaSourceId = sourceId, audioStreamIndex = audio, subtitleStreamIndex = subtitle,
            )
        }.onFailure { return false }
        repeat(25) {
            delay(800)
            refresh(session)
            if (tvs.any { it.device == tv.device && it.item?.id == item }) { chosen = tv.device; return true }
        }
        return false
    }
}

/** While [active], what is typed on the phone goes to this field on the TV. */
@Composable
fun TypedFromPhone(active: Boolean, onText: (String) -> Unit) {
    val text by rememberUpdatedState(onText)
    if (active && !Device.touch) DisposableEffect(Unit) {
        val link = FinmaxApp.instance.link
        val mine: (String) -> Unit = { text(it) }
        link.typing = mine
        link.typedAhead?.let { link.typedAhead = null; mine(it) }
        onDispose { if (link.typing === mine) link.typing = null }
    }
}
