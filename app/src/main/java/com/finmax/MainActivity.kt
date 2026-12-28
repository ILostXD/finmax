package com.finmax

import com.finmax.ui.components.ArrivalNews
import com.finmax.ui.detail.personState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.finmax.ui.Entry
import com.finmax.ui.Move
import androidx.compose.ui.draw.drawBehind
import com.finmax.ui.detail.detailState
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.finmax.ui.components.LocalPageShift
import com.finmax.ui.components.pageLook
import com.finmax.ui.components.pageProgress
import com.finmax.ui.components.pageShift
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.finmax.ui.components.popoverBlur
import com.finmax.ui.Device
import com.finmax.ui.LocalEntry
import com.finmax.ui.components.TouchFrame
import com.finmax.ui.LocalNav
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.detail.DetailScreen
import com.finmax.ui.home.HomeScreen
import com.finmax.ui.library.BrowseScreen
import com.finmax.ui.discover.DiscoverScreen
import com.finmax.ui.login.LoginFlow
import com.finmax.ui.login.ProfilesScreen
import com.finmax.ui.player.PlayerScreen
import com.finmax.ui.search.SearchScreen
import com.finmax.ui.settings.SettingsScreen
import com.finmax.ui.theme.Fm
import com.finmax.ui.theme.FinmaxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // First in, last asked: only a Back that nothing else on screen wanted gets here.
        val keepOpen = object : androidx.activity.OnBackPressedCallback(false) { override fun handleOnBackPressed() = Unit }
        onBackPressedDispatcher.addCallback(keepOpen)
        this.keepOpen = keepOpen
        if (savedInstanceState == null) opened(intent)
        Device.update(this)
        if (Device.touch) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            val clear = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            enableEdgeToEdge(clear, clear)
        }
        setContent {
            FinmaxTheme {
                CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides Fm.Text) {
                    Box(Modifier.fillMaxSize().background(Fm.Bg)) { Root() }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        opened(intent)
    }

    /** From a notification: straight to the title it is about. */
    private fun opened(intent: android.content.Intent?) {
        intent?.getStringExtra(com.finmax.data.Arrivals.OPEN)?.let { FinmaxApp.instance.arrivals.toOpen = it }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // The pages under the floating player keep the layout they come back to.
        if (!isInPictureInPictureMode) Device.update(this)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.finmax.ui.player.FloatingPlayer.active = isInPictureInPictureMode
        if (!isInPictureInPictureMode) Device.update(this)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        com.finmax.ui.player.FloatingPlayer.onLeaving(this)
    }

    private var keepOpen: androidx.activity.OnBackPressedCallback? = null

    /** Last remote or touch input, for the in-app screensaver. */
    val lastInput = androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis())

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        lastInput.longValue = System.currentTimeMillis()
        if (event.action == android.view.KeyEvent.ACTION_DOWN) FinmaxApp.instance.link.run { keepOpen?.isEnabled = backFromPhone; backFromPhone = false }
        // The key that wakes the screensaver only wakes it.
        if (com.finmax.ui.components.ScreensaverState.active) {
            if (event.action == android.view.KeyEvent.ACTION_UP) com.finmax.ui.components.ScreensaverState.active = false
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        lastInput.longValue = System.currentTimeMillis()
        if (com.finmax.ui.components.ScreensaverState.active) {
            if (event.actionMasked == android.view.MotionEvent.ACTION_UP) com.finmax.ui.components.ScreensaverState.active = false
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onStop() {
        super.onStop()
        if (--started > 0) return
        FinmaxApp.instance.link.open.value = false
        leftAt = if (isFinishing) 1 else android.os.SystemClock.elapsedRealtime()
    }

    /** Coming back after a while counts as opening finmax; a quick look at another app doesn't. */
    override fun onStart() {
        super.onStart()
        val app = FinmaxApp.instance
        started++
        app.link.open.value = true
        val away = leftAt > 0 && (leftAt == 1L || android.os.SystemClock.elapsedRealtime() - leftAt > 5 * 60_000)
        // Something may have been watched on another device meanwhile.
        if (leftAt > 1 && android.os.SystemClock.elapsedRealtime() - leftAt > 30_000) com.finmax.data.LiveItems.changed()
        leftAt = 0
        if (away && app.settings.current.askProfile && app.sessions.session.value != null) app.sessions.choose()
    }

    private companion object {
        /** When finmax was last left; 1 if it was closed. Outlives the activity: Android keeps the process around. */
        var leftAt = 0L
        /** Activities on screen. Right after an update Android opens a second one and stops the first one later. */
        var started = 0
    }

    fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Composable
internal fun Root() {
    val sessions = FinmaxApp.instance.sessions
    val session by sessions.session.collectAsState()
    val choosing by sessions.choosing.collectAsState()
    val settings by FinmaxApp.instance.settings.state.collectAsState()
    // A new session (user/server switch) gets a fresh navigator and fresh screen state.
    val stage: Any = session?.let { if (settings.setupDone) it else "setup" } ?: if (choosing) "choose" else "login"
    Device.stage = stage
    AnimatedContent(
        stage, Modifier.fillMaxSize(), label = "stage",
        transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(260)) },
    ) { at ->
        when (at) {
            "choose" -> TouchFrame { Standalone { ProfilesScreen(starting = true) } }
            "login" -> TouchFrame { LoginFlow() }
            "setup" -> TouchFrame { Standalone { com.finmax.ui.settings.SetupScreen() } }
            else -> MainNavigation()
        }
    }
}

/**
 * The page to show. A title's or person's page starts loading while the one before stays, so the two cross-fade;
 * shown at once it would flash its skeleton for a moment. What takes longer shows the skeleton; a finger expects
 * an answer sooner than a remote.
 */
@Composable
private fun readyTop(nav: Navigator): Entry {
    val top = nav.top
    var shown by remember { mutableStateOf(top) }
    val load = remember(top) {
        when (val r = top.route) {
            is Route.Detail -> top.detailState(r.id).item
            is Route.Person -> top.personState(r.id).whole
            is Route.SeerrPerson -> top.personState(null, r.person).whole
            else -> null
        }
    }
    val ready = load?.value !is com.finmax.ui.components.Load.Loading
    androidx.compose.runtime.LaunchedEffect(top, ready) {
        if (!ready) kotlinx.coroutines.delay(if (Device.touch) 250 else 400)
        shown = top
    }
    return if (ready) top else shown.takeIf { it in nav.stack } ?: top
}

/** A page shown before there is anything to navigate: it gets a back stack of its own, holding only itself. */
@Composable
internal fun Standalone(content: @Composable () -> Unit) {
    val nav = remember { Navigator() }
    CompositionLocalProvider(LocalNav provides nav, LocalEntry provides nav.top) { content() }
}

/** After a while without input (not in the player), the library screensaver covers the app. */
@Composable
internal fun ScreensaverHost(activity: MainActivity, nav: Navigator) {
    val minutes = FinmaxApp.instance.settings.state.collectAsState().value.screensaverMin
    val last = activity.lastInput.longValue
    androidx.compose.runtime.LaunchedEffect(last, minutes, nav.top) {
        // Only a key press ends it (MainActivity.dispatchKeyEvent), so "Show it now" can start it.
        // Phones and tablets switch their own screen off.
        if (Device.touch || minutes <= 0 || nav.top.route is Route.Player) return@LaunchedEffect
        kotlinx.coroutines.delay(minutes * 60_000L)
        com.finmax.ui.components.ScreensaverState.active = true
    }
    androidx.compose.animation.AnimatedVisibility(
        com.finmax.ui.components.ScreensaverState.active, enter = fadeIn(tween(1200)), exit = fadeOut(tween(300)),
    ) { com.finmax.ui.components.Screensaver() }
}

@Composable
internal fun MainNavigation(nav: Navigator = remember { Navigator() }) {
    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }
    val activity = androidx.compose.ui.platform.LocalContext.current as? MainActivity
    androidx.compose.runtime.DisposableEffect(nav, activity) {
        val link = FinmaxApp.instance.link
        link.nav = nav
        link.activity = activity
        onDispose { if (link.nav === nav) { link.nav = null; link.activity = null } }
    }
    CompositionLocalProvider(LocalNav provides nav) {
      // Never over the player: it waits until you leave it, however many episodes that takes.
      val offer = FinmaxApp.instance.holyArrs.offers.firstOrNull().takeIf { nav.top.route !is Route.Player }
      val shown = readyTop(nav)
      Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
          // The next page is about to replace this one: a second OK would open it twice. Back still takes it back.
          if (shown !== nav.top && e.nativeKeyEvent.keyCode != android.view.KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent true
          val menu = nav.menu?.takeIf { it.held } ?: return@onPreviewKeyEvent false
          val ok = e.nativeKeyEvent.keyCode in setOf(android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)
          // The card that was held gets the release; any other press means it went missing.
          if (ok == (e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP)) menu.held = false
          !ok
      }) {
       Box(Modifier.fillMaxSize().popoverBlur(offer != null || nav.menu != null || nav.send != null && nav.top.route !is Route.Player, com.finmax.ui.components.CleanupWidth)) {
       TouchFrame(nav) {
        AnimatedContent(
            targetState = shown,
            modifier = Modifier.onGloballyPositioned { nav.origin = it.positionInRoot() },
            // The pages move themselves (pageLook); a page further up the stack lies on top. The player lies below
            // all of them: its picture is a hole in the window, which can't fade, so the other page fades over it.
            transitionSpec = { ContentTransform(EnterTransition.None, ExitTransition.None, if (targetState.route is Route.Player) 0f else nav.stack.size.toFloat(), null) },
            label = "nav",
        ) { entry ->
            val here = pageProgress(nav)
            val reach = with(LocalDensity.current) { (if (Device.touch) Device.width * 0.24f else 40.dp).toPx() }
            CompositionLocalProvider(LocalEntry provides entry, LocalPageShift provides { pageShift(nav, here.value, reach) }) {
              Box(Modifier.fillMaxSize().graphicsLayer {
                  pageLook(nav, entry, transition.targetState == EnterExitState.Visible, here.value, pageShift(nav, here.value, reach))
              }.drawBehind {
                  // Lying over the page before, one without a background would show it, and then not from one frame to the next.
                  if (nav.move == Move.FADE || Device.touch && (nav.move == Move.PUSH || nav.move == Move.POP)) drawRect(Fm.Bg)
              }) {
                when (val r = entry.route) {
                    Route.Home -> HomeScreen()
                    Route.Movies -> BrowseScreen.Movies()
                    Route.Shows -> BrowseScreen.Shows()
                    Route.MyList -> BrowseScreen.MyList()
                    Route.Discover -> DiscoverScreen()
                    Route.Search -> SearchScreen()
                    Route.Settings -> SettingsScreen()
                    Route.Profiles -> ProfilesScreen()
                    is Route.Library -> BrowseScreen.Library(r)
                    is Route.Genre -> BrowseScreen.Genre(r)
                    is Route.Titles -> com.finmax.ui.library.TitlesScreen(r)
                    is Route.Genres -> com.finmax.ui.library.GenresScreen(r)
                    is Route.Cast -> com.finmax.ui.detail.CastScreen(r.people)
                    Route.Pick -> com.finmax.ui.library.PickScreen()
                    Route.History -> com.finmax.ui.library.HistoryScreen()
                    Route.Requests -> com.finmax.ui.discover.RequestsScreen()
                    is Route.Detail -> DetailScreen(r.id)
                    is Route.Person -> com.finmax.ui.detail.PersonScreen(r.id)
                    is Route.SeerrTitle -> com.finmax.ui.discover.SeerrTitleScreen(r.item, r.requestNow)
                    is Route.SeerrPerson -> com.finmax.ui.detail.PersonScreen(null, r.person)
                    is Route.SeerrGenre -> com.finmax.ui.discover.SeerrGenreScreen(r.genre)
                    is Route.SeerrRow -> com.finmax.ui.discover.SeerrRowScreen(r)
                    is Route.SeerrGenres -> com.finmax.ui.discover.SeerrGenresScreen(r)
                    is Route.SeerrCast -> com.finmax.ui.discover.SeerrCastScreen(r.people)
                    Route.Remote -> com.finmax.ui.remote.RemoteScreen()
                    is Route.Player -> {
                        // Building the player stalls the screen: the page before fades out first, unless its video carries on here.
                        val go = remember { mutableStateOf(r.startMs != null) }
                        if (transition.currentState == EnterExitState.Visible) go.value = true
                        if (go.value) PlayerScreen(r)
                    }
                }
              }
            }
        }
       }
       }
        nav.menu?.let { m -> key(m) { com.finmax.ui.components.CardMenuPanel(m, nav) } }
        nav.send?.let { s -> key(s) { com.finmax.ui.remote.SendToPanel(s, nav) } }
        if (offer != null) key(offer) { com.finmax.ui.components.CleanupPanel(offer) { nav.top.refocus() } }
        ArrivalNews(nav)
        if (activity != null) ScreensaverHost(activity, nav)
      }
    }
}
