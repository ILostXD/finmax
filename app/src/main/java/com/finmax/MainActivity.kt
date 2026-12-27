package com.finmax

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.ui.graphics.graphicsLayer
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

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        Device.update(this)
    }

    /** Last remote or touch input, for the in-app screensaver. */
    val lastInput = androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis())

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        lastInput.longValue = System.currentTimeMillis()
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
        leftAt = if (isFinishing) 1 else android.os.SystemClock.elapsedRealtime()
    }

    /** Coming back after a while counts as opening finmax; a quick look at another app doesn't. */
    override fun onStart() {
        super.onStart()
        val app = FinmaxApp.instance
        val away = leftAt > 0 && (leftAt == 1L || android.os.SystemClock.elapsedRealtime() - leftAt > 5 * 60_000)
        leftAt = 0
        if (away && app.settings.current.askProfile && app.sessions.session.value != null) app.sessions.choose()
    }

    private companion object {
        /** When finmax was last left; 1 if it was closed. Outlives the activity: Android keeps the process around. */
        var leftAt = 0L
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
    if (session == null) {
        TouchFrame { if (choosing) Standalone { ProfilesScreen(starting = true) } else LoginFlow() }
    } else if (!settings.setupDone) {
        TouchFrame { Standalone { com.finmax.ui.settings.SetupScreen() } }
    } else {
        // A new session (user/server switch) gets a fresh navigator and fresh screen state.
        key(session) { MainNavigation() }
    }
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
    CompositionLocalProvider(LocalNav provides nav) {
      // Never over the player: it waits until you leave it, however many episodes that takes.
      val offer = FinmaxApp.instance.holyArrs.offers.firstOrNull().takeIf { nav.top.route !is Route.Player }
      Box(Modifier.fillMaxSize()) {
       Box(Modifier.fillMaxSize().popoverBlur(offer != null, com.finmax.ui.components.CleanupWidth)) {
       TouchFrame(nav) {
        AnimatedContent(
            targetState = nav.top,
            modifier = Modifier.onGloballyPositioned { nav.origin = it.positionInRoot() },
            // The pages move themselves (pageLook); a page further up the stack lies on top.
            transitionSpec = { ContentTransform(EnterTransition.None, ExitTransition.None, nav.stack.size.toFloat(), null) },
            label = "nav",
        ) { entry ->
            val here = pageProgress(nav)
            val reach = with(LocalDensity.current) { (if (Device.touch) Device.width * 0.24f else 40.dp).toPx() }
            CompositionLocalProvider(LocalEntry provides entry, LocalPageShift provides { pageShift(nav, here.value, reach) }) {
              Box(Modifier.fillMaxSize().graphicsLayer {
                  pageLook(nav, entry, transition.targetState == EnterExitState.Visible, here.value, pageShift(nav, here.value, reach))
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
                    is Route.Detail -> DetailScreen(r.id)
                    is Route.Person -> com.finmax.ui.detail.PersonScreen(r.id)
                    is Route.SeerrTitle -> com.finmax.ui.discover.SeerrTitleScreen(r.item, r.requestNow)
                    is Route.SeerrPerson -> com.finmax.ui.discover.SeerrPersonScreen(r.person)
                    is Route.SeerrGenre -> com.finmax.ui.discover.SeerrGenreScreen(r.genre)
                    is Route.Player -> PlayerScreen(r)
                }
              }
            }
        }
       }
       }
        if (offer != null) key(offer) { com.finmax.ui.components.CleanupPanel(offer) { nav.top.refocus() } }
        if (activity != null) ScreensaverHost(activity, nav)
      }
    }
}
