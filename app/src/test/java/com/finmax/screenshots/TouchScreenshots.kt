package com.finmax.screenshots

import androidx.compose.ui.test.performClick
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.test.onNodeWithTag
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.tv.material3.LocalContentColor
import com.finmax.FinmaxApp
import com.finmax.MainNavigation
import com.finmax.Root
import com.finmax.ui.Device
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.theme.FinmaxTheme
import com.finmax.ui.theme.Fm
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The app by finger, at phone and tablet sizes. Pages are opened with real taps where a tap leads there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = PreviewApp::class)
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class TouchScreenshots {
    @get:Rule val compose = createComposeRule()
    private val app get() = FinmaxApp.instance
    private val lib get() = PreviewApp.server
    private var folder = ""

    @Before fun touch() = Device.update(ApplicationProvider.getApplicationContext<Context>(), isTouch = true)
    @After fun tv() { Device.touch = false }

    private var playing = false
    private fun settle(ms: Long = 3_000) {
        if (!playing) compose.waitForIdle() // lets a tap's effect reach the next frame
        repeat((ms / 250).toInt()) { compose.mainClock.advanceTimeBy(250); Thread.sleep(80); shadowOf(Looper.getMainLooper()).idle() }
        if (!playing) compose.waitForIdle() // ExoPlayer never lets it go idle
    }
    private fun shot(name: String) {
        settle()
        compose.onRoot().captureRoboImage(File("build/screenshots/$folder/$name.png").apply { parentFile!!.mkdirs() }.path)
    }
    private fun tapText(t: String, last: Boolean = false) {
        compose.onAllNodesWithText(t).let { if (last) it.onLast() else it.onFirst() }.performTouchInput { click() }
        settle(1_000)
    }
    private fun tapIcon(label: String) {
        compose.onAllNodesWithContentDescription(label).onFirst().performTouchInput { click() }
        settle(1_000)
    }
    /** A score out of ten is on the page. */
    private fun star() = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Rating"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun scroll() {
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.25f, durationMillis = 300) }
        settle(1_000)
    }

    private fun pages(into: String) {
        folder = into
        runBlocking { app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow() }
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent {
            FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } }
        }
        fun go(r: Route) { compose.runOnUiThread { if (r is Route.Tab) nav.tab(r) else nav.push(r) } }
        shot("10-home")
        scroll(); shot("11-home-rows")
        tapText("Movies", last = Device.bottomTabs); assertEquals(Route.Movies, nav.top.route); shot("20-movies")
        tapText("Genre: All"); shot("21-genre-picker")
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.1f, height * 0.04f)) }
        settle(1_000)
        assertTrue("a tap beside the menu closes it", runCatching { compose.onAllNodesWithText("All genres").onFirst().assertExists() }.isFailure)
        tapIcon("Search"); assertEquals(Route.Search, nav.top.route); shot("26-search")
        if (Device.bottomTabs) { tapText("Home", last = true) } // there the field takes the bar's place
        tapIcon("Settings"); assertEquals(Route.Settings, nav.top.route); shot("27-settings")
        tapText("Home", last = true); assertEquals(Route.Home, nav.top.route)
        go(Route.Settings); shot("27b-settings-again"); tapText("Subtitles"); shot("28-settings-subtitles")
        compose.runOnUiThread { com.finmax.ui.settings.SettingsLink.section = com.finmax.ui.settings.Section.BAZARR }
        go(Route.Home); go(Route.Settings); shot("28b-settings-form")
        compose.runOnUiThread { com.finmax.ui.settings.SettingsLink.section = com.finmax.ui.settings.Section.DETAILS }
        go(Route.Home); go(Route.Settings); shot("28e-settings-details")
        val network = app.getSystemService(android.net.ConnectivityManager::class.java)
        fun connect(type: Int) = org.robolectric.Shadows.shadowOf(network).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, type, 0, true, android.net.NetworkInfo.State.CONNECTED))
        connect(android.net.ConnectivityManager.TYPE_WIFI)
        assertTrue("videos play on Wi-Fi", com.finmax.ui.detail.mayPlayHere(app))
        connect(android.net.ConnectivityManager.TYPE_MOBILE)
        assertTrue("not on mobile data unasked", !com.finmax.ui.detail.mayPlayHere(app))
        tapText("Play on mobile data")
        assertTrue("the switch allows it", app.settings.current.videoOnMobileData && com.finmax.ui.detail.mayPlayHere(app))
        tapText("Play on mobile data")
        assertTrue("and takes it back", !com.finmax.ui.detail.mayPlayHere(app))
        app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.SOLID) }
        go(Route.Movies); settle(1_000); scroll(); shot("28c-solid-tabs")
        app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.PILL) }
        shot("28d-pill-tabs")
        if (Device.bottomTabs) { tapText("Shows", last = true); assertEquals(Route.Shows, nav.top.route); shot("28e-pill-moved") }
        app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.FINMAX) }
        go(Route.Profiles); shot("29-profiles")
        go(Route.Detail(lib.lastLaugh.id)); shot("30-movie")
        scroll(); shot("31-movie-more")
        go(Route.Detail(lib.nightShift.id)); shot("33-series")
        scroll(); shot("34-series-episodes")
        tapIcon("Back"); assertEquals(Route.Detail(lib.lastLaugh.id), nav.top.route)
        playing = true
        go(Route.Player(lib.lastLaugh.id)); settle(); shot("40-player")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun phone() = pages("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun smallPhone() = pages("phone-small")
    @Test @Config(qualifiers = "w891dp-h411dp-land-420dpi") fun phoneSideways() = pages("phone-land")
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun tablet() = pages("tablet")
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun tabletSideways() = pages("tablet-land")

    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun signIn() {
        folder = "phone"
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { Root() } } } }
        shot("01-sign-in")
    }

    /** The moments in between: a page growing out of its card and back, and a page pulled past its top. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun motion() {
        folder = "motion"
        runBlocking { app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow() }
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent {
            FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } }
        }
        fun frames(name: String) = repeat(6) {
            compose.mainClock.advanceTimeBy(48); shadowOf(Looper.getMainLooper()).idle()
            compose.onRoot().captureRoboImage(File("build/screenshots/motion/$name-$it.png").apply { parentFile!!.mkdirs() }.path)
        }
        settle()
        tapText("Movies", last = true); settle()
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.75f, height * 0.42f)) }
        frames("open")
        assertTrue(nav.top.route is Route.Detail); assertTrue("the page grows out of the card", nav.top.from != null)
        settle()
        compose.onRoot().performTouchInput { down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(0f, 60f)) } }
        shot("pulled")
        compose.onRoot().performTouchInput { up() }
        frames("let-go"); shot("rest")
        compose.onAllNodesWithContentDescription("Back").onFirst().performTouchInput { click() }
        frames("close")
        settle(); assertEquals(Route.Movies, nav.top.route); shot("back")
    }

    /** The phone finds the TV, shows what plays there, drives it and hands films over. */
    private fun remote(into: String) {
        folder = into
        runBlocking { app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow() }
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        val link = app.link
        fun look() { runBlocking { link.refresh() }; settle(1_000) }
        fun sent(what: String) = lib.sent.any { it.startsWith(what) }
        fun there(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
        try {
            compose.setContent {
                FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } }
            }
            settle()
            assertTrue("the way to add a TV is there before there is one", compose.onAllNodesWithContentDescription("TV remote").fetchSemanticsNodes().isNotEmpty())
            lib.tvs["Living Room TV"] = java.util.Optional.of(lib.lastLaugh.id)
            look(); shot("60-remote-bar")
            assertTrue(there("On Living Room TV"))
            app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.PILL) }; shot("60b-remote-bar-pill")
            app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.FINMAX) }
            tapIcon("Pause the TV")
            assertTrue("${lib.sent}", sent("Playing/Pause"))
            tapText("On Living Room TV"); assertEquals(Route.Remote, nav.top.route)
            shot("61-remote")
            tapIcon("Play"); assertTrue(sent("Playing/Unpause"))
            tapIcon("Forward 10 seconds"); assertTrue(sent("Playing/FastForward"))
            tapText("Buttons"); shot("62-remote-buttons")
            tapIcon("Down"); assertTrue("${lib.sent}", sent("Command/MoveDown"))
            tapIcon("OK"); assertTrue("${lib.sent}", sent("Command/Select"))
            assertTrue("a press isn't a hold", !sent("Command/ToggleContextMenu"))
            compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("dune"); settle(1_000)
            assertTrue("${lib.sent}", lib.sent.any { "SendString" in it && "dune" in it })
            tapText("Back", last = true); assertTrue(sent("Command/Back"))
            assertEquals("that Back is the TV's", Route.Remote, nav.top.route)
            // A title's page: nobody there, then a TV that doesn't react, then one that does.
            lib.tvs.clear(); look()
            shot("63-remote-none")
            app.tvPower.paired = listOf(com.finmax.data.PairedTv("Kitchen", "192.0.2.1", "k"))
            shot("63b-remote-asleep")
            tapIcon("Back"); assertEquals(Route.Home, nav.top.route)
            go(nav, Route.Detail(lib.sandborne.id)); settle()
            tapIcon("Play on TV"); shot("64-send-none")
            lib.tvs["Bedroom"] = java.util.Optional.empty(); lib.tvs["Living Room TV"] = java.util.Optional.empty()
            look(); shot("65-send")
            tapText("Add a TV"); shot("65b-add-tv")
            compose.runOnUiThread { nav.send = null }; settle()
            tapIcon("Play on TV"); settle()
            lib.sent.clear()
            tapText("Living Room TV"); settle(1_500)
            assertTrue("${lib.sent}", sent("Playing?"))
            repeat(4) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(900)); settle(1_000) }
            shot("66-remote-after-send")
            assertEquals("the phone turns into the remote; ${link.tvs.map { it.name to it.item?.name }} ${lib.sent}", Route.Remote, nav.top.route)
            assertTrue(there("Sandborne"))
        } finally { compose.runOnUiThread { app.tvPower.paired = emptyList(); link.tvs = emptyList(); link.chosen = null }; lib.reset(); com.finmax.data.LiveItems.clear() }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun remotePhone() = remote("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun remoteSmallPhone() = remote("phone-small")
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun remoteTablet() = remote("tablet")

    /** After a film watched sideways the remote opens sideways too: everything has to be on screen. */
    @Test @Config(qualifiers = "w891dp-h411dp-land-420dpi") fun remoteSideways() {
        folder = "phone-land"
        runBlocking { app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow() }
        app.settings.update { it.copy(screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        try {
            lib.tvs["Living Room TV"] = java.util.Optional.of(lib.lastLaugh.id)
            compose.setContent {
                FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } }
            }
            settle()
            runBlocking { app.link.refresh() }
            shot("60-remote-bar")
            compose.runOnUiThread { nav.push(Route.Remote) }
            shot("61-remote")
            compose.onNodeWithText("Continue on this phone").assertIsDisplayed()
            tapText("Buttons"); shot("62-remote-buttons")
            compose.onNodeWithText("Type on the TV").assertIsDisplayed()
        } finally { compose.runOnUiThread { app.link.tvs = emptyList(); app.link.chosen = null }; lib.reset(); com.finmax.data.LiveItems.clear() }
    }

    /** By finger: a long press opens the card's menu from the bottom, and a row's title opens the row as a page. */
    private fun rows(into: String) {
        folder = into
        runBlocking { app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow() }
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent {
            FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } }
        }
        settle()
        fun top() = compose.onAllNodesWithText("New in Movies").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top ?: Float.MAX_VALUE
        repeat(12) {
            if (top() > compose.onRoot().fetchSemanticsNode().size.height * 0.5f) {
                compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.5f, durationMillis = 600) }
                settle(1_000)
            }
        }
        shot("50-home-row")
        val line = compose.onAllNodesWithText("New in Movies").onFirst().fetchSemanticsNode()
        assertTrue("a finger can hit it: ${line.size}", line.size.height >= 47 * compose.density.density)
        val below = androidx.compose.ui.geometry.Offset(line.boundsInRoot.left + 90 * compose.density.density, line.boundsInRoot.bottom + 80 * compose.density.density)
        compose.onRoot().performTouchInput { down(below) }
        repeat(4) { compose.mainClock.advanceTimeBy(250); shadowOf(Looper.getMainLooper()).idle() }
        compose.onRoot().performTouchInput { up() }
        shot("51-card-menu")
        assertEquals("a long press doesn't open the title", Route.Home, nav.top.route)
        assertTrue(nav.menu != null)
        val listed = compose.onAllNodesWithText("Remove from My List").fetchSemanticsNodes().isNotEmpty()
        tapText(if (listed) "Remove from My List" else "Add to My List"); settle()
        assertTrue(nav.menu == null)
        tapText("New in Movies"); shot("52-row-page")
        assertTrue(nav.top.route is Route.Library)
        go(nav, Route.History); shot("53-history")
        go(nav, Route.Detail(lib.lastLaugh.id)); shot("54-details-rate")
        tapIcon("More"); shot("55-more")
        tapText("I like this"); settle()
        assertEquals(true, com.finmax.data.LiveItems.of(lib.lastLaugh)?.likes)
        go(nav, Route.Pick); shot("56-pick"); scroll(); shot("56b-pick-more")
        if (com.finmax.ui.Device.narrow) { go(nav, Route.Detail(lib.lastLaugh.id)); settle(); tapIcon("More"); settle(); tapText("Mark as watched"); settle(); assertEquals(true, com.finmax.data.LiveItems.of(lib.lastLaugh)?.played) }
        lib.reset(); com.finmax.data.LiveItems.clear()
    }
    private fun go(nav: Navigator, r: Route) = compose.runOnUiThread { nav.push(r) }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun rowsPhone() = rows("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun rowsSmallPhone() = rows("phone-small")

    /** An actor the library knows only by name: Discover fills the page in, and adds what the library lacks. */
    private fun person(into: String) {
        folder = into
        val id = lib.teo
        lib.seerr = { path, _ -> lib.seerrOnTeo(path) }
        try {
            signInAs("Alex")
            app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, seerrUrl = "http://demo.local:5055") }
            app.settings.seerrApiKey = "test"
            compose.mainClock.autoAdvance = false
            val nav = Navigator()
            compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
            fun shows(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
            go(nav, Route.Person(id)); shot("60-person")
            assertTrue(shows("Paul")) // the part played in the library's own film
            assertTrue(shows("9 movies  ·  5 shows  ·  since 2001") || shows("10 movies  ·  4 shows  ·  since 2001"))
            if (Device.touch) {
                tapText("Read more"); shot("61-person-biography"); assertTrue(shows("Read less")); tapText("Read less"); settle()
                assertTrue(shows("More on Discover"))
                scroll(); shot("62-person-more")
            } else {
                key(Key.DirectionLeft); assertEquals("bio", nav.top.focusKey)
                key(Key.DirectionCenter); shot("61-person-biography"); assertTrue(nav.top.route is Route.Person)
                key(Key.Back); settle(); assertTrue(nav.top.route is Route.Person); assertEquals("bio", nav.top.focusKey)
                key(Key.DirectionRight); key(Key.DirectionDown); shot("62-person-more")
                assertTrue(nav.top.focusKey!!, nav.top.focusKey!!.startsWith("sp/"))
            }
            assertTrue(shows("The Quiet Harbour"))
            assertEquals("the library's film isn't offered again", 0, compose.onAllNodesWithContentDescription("In your library").fetchSemanticsNodes().size)
            // The same person met in Discover gets the same page.
            go(nav, Route.SeerrPerson(com.finmax.data.SeerrPerson(77, "Teo Calvert", null, null))); shot("63-person-from-discover")
            assertTrue(shows("In your library")); assertTrue(shows("Actor".uppercase()))
            go(nav, Route.Detail(lib.sandborne.id)); settle()
            if (Device.touch) scroll() else key(Key.DirectionDown, 3)
            shot("64-details-discover")
            assertTrue(shows("More like this on Discover"))
        } finally {
            lib.seerr = null
            app.settings.update { it.copy(seerrUrl = "") }
            app.settings.seerrApiKey = null
        }
    }

    /** Pages whose answers are still on the way stand there as skeletons, and nothing of them is left afterwards. */
    private fun loading(into: String) {
        folder = into
        val id = lib.teo
        val bare = com.finmax.data.SeerrItem(2, "movie", "The Quiet Harbour", "", null, null, "2002", null, 1)
        lib.seerr = { path, _ ->
            if (path.endsWith("/movie/2")) """{"id":2,"title":"The Quiet Harbour","tagline":"Nothing stays moored.","overview":"A harbour town waits for a ship that left before anyone was born.","voteAverage":7.4,"runtime":101,"credits":{"cast":[{"id":77,"name":"Teo Calvert","character":"Elias"}],"crew":[]}}"""
            else lib.seerrOnTeo(path)
        }
        try {
            signInAs("Alex")
            app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, seerrUrl = "http://demo.local:5055") }
            app.settings.seerrApiKey = "test"
            compose.mainClock.autoAdvance = false
            val nav = Navigator()
            val all = { p: String -> "/Images/" !in p && !p.startsWith("/t/p/") }
            lib.hold = all
            compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
            fun shows(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
            fun bones() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("bone")).fetchSemanticsNodes().size
            fun page(name: String, r: Route) {
                lib.hold = all
                compose.runOnUiThread { if (r is Route.Tab) nav.tab(r) else nav.push(r) }
                shot("$name-loading"); assertTrue("$name is empty while it loads", bones() > 2)
                lib.hold = null; settle(); shot("$name-loaded"); assertEquals("$name still shows a skeleton", 0, bones())
            }
            page("70-home", Route.Home)
            page("71-discover", Route.Discover)
            page("72-title", Route.Detail(lib.nightShift.id))
            page("73-person", Route.Person(id))
            page("74-discover-person", Route.SeerrPerson(com.finmax.data.SeerrPerson(77, "Teo Calvert", null, null)))
            page("75-discover-title", Route.SeerrTitle(bare))
            // A person's titles come without words of their own; the title's page brings them.
            assertTrue(shows("A harbour town waits for a ship that left before anyone was born."))
            assertTrue(star() && compose.onAllNodes(androidx.compose.ui.test.hasText("7.4", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
            page("76-discover-grid", Route.SeerrGenre(com.finmax.data.SeerrGenre(18, "Drama", null, "movie")))
            page("77-search", Route.Search)
            // The title is here, what goes below it isn't yet.
            lib.hold = { p -> p.endsWith("/Similar") || p.endsWith("/Episodes") || p.endsWith("/Seasons") }
            go(nav, Route.Detail(lib.nightShift.id)); settle()
            if (Device.touch) scroll()
            shot("78-title-parts"); if (Device.touch) assertTrue(bones() > 2) // on the TV they stand below the screen
        } finally {
            lib.hold = null; settle(1_000)
            lib.seerr = null
            app.settings.update { it.copy(seerrUrl = "") }
            app.settings.seerrApiKey = null
        }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun loadingPhone() = loading("phone")
    @Test @Config(qualifiers = "w900dp-h1280dp-port-xhdpi") fun loadingTablet() = loading("tablet")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun loadingTv() { Device.touch = false; loading("app") }

    /** Swiping from episodes with a short description to ones with a long one moves nothing below them. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun episodesKeepTheirHeight() {
        folder = "phone"
        signInAs("Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        go(nav, Route.Detail(lib.nightShift.id)); settle(); scroll(); settle()
        fun below() = compose.onAllNodesWithText("More like this").onFirst().fetchSemanticsNode().boundsInRoot.top
        fun shows(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
        val at = below(); shot("79-episodes-short")
        val y = compose.onAllNodesWithText("An old friend turns up.").onLast().fetchSemanticsNode().boundsInRoot.top
        var tries = 0
        // Slow enough to be a drag along the row, on the pictures.
        while (!shows("Last Call") && tries++ < 12) {
            compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.85f, y - 200f), androidx.compose.ui.geometry.Offset(width * 0.15f, y - 200f), 300) }
            settle(1_000); assertEquals("what is below moved at swipe $tries", at, below(), 0.5f)
        }
        shot("79b-episodes-long"); assertTrue("the last episode came into view after $tries swipes", shows("Last Call"))
    }
    private fun key(k: Key, times: Int) = repeat(times) { key(k) }

    /** What HolyArrs is getting shows on the title's page and card, and its arrival is told in passing, but not over the player. */
    private fun arrivals(into: String) {
        folder = into
        signInAs("Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        lib.teo // gives Sandborne its number
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        fun shows(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
        fun way(key: String, copy: Boolean, words: String, p: Double?) = compose.runOnUiThread { app.arrivals.onTheWay = listOf(com.finmax.data.OnTheWay(key, "Sandborne", copy, words, p, true)) }
        try {
            settle()
            val film = com.finmax.data.SeerrItem(900, "movie", "The Quiet Harbour", "A keeper finds a boat with nobody in it.", "2024", 7.4, null, null, 3)
            way("movie/900", false, "Downloading  ·  43%  ·  12 min left", 0.43)
            go(nav, Route.SeerrTitle(film)); shot("66-request-progress")
            assertTrue(shows("Downloading  ·  43%  ·  12 min left"))
            way("movie/900", false, "Almost ready", 1.0); settle(500); assertTrue(shows("Almost ready"))
            way("movie/1", true, "Downloading  ·  7%  ·  1 h 5 min left", 0.07)
            go(nav, Route.Detail(lib.sandborne.id)); shot("67-new-copy-progress")
            assertTrue(shows("New copy  ·  Downloading  ·  7%  ·  1 h 5 min left"))
            compose.runOnUiThread { app.arrivals.news += com.finmax.data.Arrived("movie/1", "Sandborne", com.finmax.data.Arrived.Kind.COPY_READY) }
            settle(1_500); assertTrue(shows("The new copy is in place"))
            compose.onRoot().captureRoboImage(File("build/screenshots/$folder/68-arrived.png").path)
            settle(8_000); assertTrue("it leaves by itself", !shows("The new copy is in place")); assertTrue(app.arrivals.news.isEmpty())
            // A tapped notification opens the title, once.
            compose.runOnUiThread { nav.tab(Route.Home); app.arrivals.toOpen = "movie/1" }; settle()
            assertEquals(Route.Detail(lib.sandborne.id), nav.top.route); assertEquals(null, app.arrivals.toOpen)
        } finally { compose.runOnUiThread { app.arrivals.onTheWay = emptyList(); app.arrivals.news.clear() } }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun arrivalsPhone() = arrivals("phone")
    @Test @Config(qualifiers = "w900dp-h1280dp-port-xhdpi") fun arrivalsTablet() = arrivals("tablet")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun arrivalsTv() { Device.touch = false; arrivals("app") }

    /** Requests: every section with its lines, reached from the top bar, opening a title, and a plain word when there is nothing. */
    private fun requests(into: String) {
        folder = into
        signInAs("Alex")
        val me = app.sessions.session.value!!.user.userId
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, holyArrsUrl = "http://demo.local:6262", discoverHolyArrs = true) }
        app.secure.put("holyarrs_for/$me", "http://demo.local:6262"); app.secure.put("holyarrs_token/$me", "t")
        var empty = false
        lib.seerr = { path, _ -> when {
            path.endsWith("/asks") && empty -> """{"asks":[]}"""
            path.endsWith("/asks") -> """{"asks":[{"id":3,"kind":"movie","tmdb_id":"900","name":"The Quiet Harbour","state":"approved","step":{"kind":"downloading"},"download":{"phase":"downloading","progress":0.437,"eta":700}},
                {"id":4,"kind":"movie","tmdb_id":"901","name":"A Film With a Rather Long Name That Goes On","state":"approved","step":{"kind":"not_out","out_at":"${java.time.Instant.now().plusSeconds(12 * 86_400L)}"}},
                {"id":7,"kind":"movie","tmdb_id":"905","name":"Paper Moons","state":"approved","step":{"kind":"not_out"}},
                {"id":8,"kind":"movie","tmdb_id":"906","name":"Northern Line","state":"available","available_at":"${java.time.Instant.now().minusSeconds(200_000)}"},
                {"id":5,"kind":"show","tmdb_id":"902","name":"Saltmarsh","state":"approved","step":{"kind":"waiting"}},
                {"id":6,"kind":"movie","tmdb_id":"903","name":"Low Tide","state":"available","available_at":"${java.time.Instant.now().minusSeconds(86_400)}"}]}"""
            path.endsWith("/downloads/view") && !empty -> """{"downloads":[{"id":1,"kind":"show","title_id":9,"title":"Lanterns","covers":"S01E02","phase":"downloading","progress":0.2,"eta":4000}]}"""
            path.endsWith("/titles/9") -> """{"id":9,"ids":{"tmdb":"904"}}"""
            "/metadata/" in path -> """{"tmdb_id":${path.substringAfterLast('/')},"kind":"${path.substringBeforeLast('/').substringAfterLast('/')}","name":"The Quiet Harbour","overview":"A boat with nobody in it.","year":2024,"title_id":1,${if (path.endsWith("/905")) "\"dates\":{\"theaters\":\"${java.time.LocalDate.now().plusDays(20)}\"}," else ""}"poster":"https://image.tmdb.org/t/p/w342/poster${path.substringAfterLast('/')}.jpg","backdrop":"https://image.tmdb.org/t/p/w1280/back${path.substringAfterLast('/')}.jpg"}"""
            else -> "{}"
        } }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        fun shows(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
        fun look() { val work = app.appScope.launch { app.arrivals.look() }; repeat(200) { if (!work.isCompleted) { settle(50); Thread.sleep(50) } }; assertTrue(work.isCompleted); settle() }
        val was = app.link.open.value
        try {
            settle(); look(); shot("80-requests-in-bar")
            assertTrue("the bar leads there", compose.onAllNodesWithContentDescription("Requests").fetchSemanticsNodes().isNotEmpty())
            app.link.open.value = true
            go(nav, Route.Requests); settle(); shot("81-requests")
            listOf("Being looked for", "43%", "12 min left").forEach { assertTrue(it, shows(it)) }
            // Left and opened again: everything stays where it was.
            app.link.open.value = false; settle(500); app.link.open.value = true
            repeat(6) { settle(250); assertTrue("coming back keeps the rows", shows("Being looked for") && shows("43%")) }
            if (Device.touch) compose.onAllNodesWithText("43%").onFirst().performTouchInput { click() }
            else { assertEquals("w/movie/900/The Quiet Harbour/false", nav.top.focusKey); key(Key.DirectionCenter) }
            settle(); assertEquals("movie/900", (nav.top.route as Route.SeerrTitle).item.key)
            compose.runOnUiThread { nav.pop() }; settle()
            compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performTouchInput { swipeUp() }; settle(); shot("82-requests-lately")
            listOf("Lately", "Yesterday", "Still to come out", "In 12 days", "In 20 days").forEach { assertTrue(it, shows(it)) }
            empty = true; look(); compose.runOnUiThread { nav.pop() }; settle()
            assertTrue("nothing asked for, the button stays", compose.onAllNodesWithContentDescription("Requests").fetchSemanticsNodes().isNotEmpty())
            go(nav, Route.Requests); settle(); shot("83-requests-none")
            assertTrue(shows("Nothing on its way"))
        } finally {
            app.link.open.value = was; lib.seerr = null
            app.settings.update { it.copy(holyArrsUrl = "", discoverHolyArrs = false) }
            app.secure.put("holyarrs_for/$me", null); app.secure.put("holyarrs_token/$me", null)
            compose.runOnUiThread { app.arrivals.onTheWay = emptyList(); app.arrivals.recent = emptyList(); app.arrivals.looked = false }
        }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun requestsPhone() = requests("phone")
    @Test @Config(qualifiers = "w900dp-h1280dp-port-xhdpi") fun requestsTablet() = requests("tablet")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun requestsTv() { Device.touch = false; requests("app") }

    /** Facts stay on one line: too many, and the last ones make room for the tag instead of leaving it alone below. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun factsStayOnOneLine() {
        var parts by androidx.compose.runtime.mutableStateOf(listOf("2026"))
        compose.setContent { FinmaxTheme { Box(Modifier.fillMaxSize().background(Fm.Bg).padding(16.dp)) { com.finmax.ui.components.MetaLine(parts, badge = "TV-MA") } } }
        fun at(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().singleOrNull()?.takeIf { it.layoutInfo.isPlaced }?.boundsInRoot
        for (p in listOf(listOf("2026"), listOf("\u2605 6.6", "2026", "2h 32m", "Science Fiction", "Action & Adventure"), listOf("A single fact that is by itself much longer than any phone is wide, whatever it says"))) {
            parts = p; compose.waitForIdle()
            val tag = at("TV-MA")!!; val first = at(p[0].removePrefix("\u2605 "))!!
            assertTrue("$p", tag.left > first.right && tag.top < first.bottom && tag.right <= compose.onRoot().fetchSemanticsNode().boundsInRoot.right - 16)
        }
        parts = listOf("\u2605 6.6", "2026", "2h 32m", "Science Fiction", "Action & Adventure"); compose.waitForIdle()
        compose.onRoot().captureRoboImage(File("build/screenshots/phone/84-facts-line.png").path)
        assertTrue(at("2h 32m") != null && at("Action & Adventure") == null)
    }

    /** No line of a wrapping row holds a single thing, unless there is only one. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun wrappedRowsKeepCompany() {
        var n by androidx.compose.runtime.mutableStateOf(1)
        compose.setContent { FinmaxTheme { com.finmax.ui.components.WrapRow(Modifier.fillMaxSize()) { repeat(n) { Box(Modifier.testTag("t$it").size(90.dp, 20.dp)) } } } }
        for (count in 2..9) {
            n = count; compose.waitForIdle()
            val lines = (0 until count).groupBy { compose.onNodeWithTag("t$it").fetchSemanticsNode().boundsInRoot.top }
            assertTrue("$count: $lines", lines.values.all { it.size > 1 })
        }
    }

    /** "Free up space?" after a film: nothing lies on anything else, and Delete can be reached on every screen. */
    private fun cleanup(into: String) {
        folder = into
        val offer = com.finmax.holyarrs.CleanupOffer(1, "A Film With a Rather Long Name That Goes On", com.finmax.holyarrs.CleanupScope(null), 14_800_000_000, 3, 14, false, 2,
            listOf("Alex", "Sam", "Robin").map { com.finmax.holyarrs.OtherViewer(it, com.finmax.holyarrs.Progress.STARTED) }, emptySet())
        compose.mainClock.autoAdvance = false
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { com.finmax.ui.components.CleanupPanel(offer) {} } } } }
        shot("86-free-up-space")
        val texts = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
        val boxes = texts.map { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString() to androidx.compose.ui.geometry.Rect(it.positionInRoot, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
        assertTrue("$boxes", boxes.size >= 8)
        for (a in boxes.indices) for (b in a + 1 until boxes.size) assertTrue("${boxes[a]} on ${boxes[b]}", !boxes[a].second.deflate(1f).overlaps(boxes[b].second.deflate(1f)))
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        fun last() = compose.onNodeWithText("Don't ask again").fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
        if (last() > screen.bottom) compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.8f, height * 0.8f), androidx.compose.ui.geometry.Offset(width * 0.8f, height * 0.2f), 300) }
        settle(1_000); assertTrue("${last()} in $screen", last() <= screen.bottom)
        compose.onNodeWithText("Don't ask again").assertIsDisplayed()
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun cleanupPhone() = cleanup("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun cleanupSmallPhone() = cleanup("phone-small")
    @Test @Config(qualifiers = "w891dp-h411dp-land-420dpi") fun cleanupSideways() = cleanup("phone-land")
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun cleanupTablet() = cleanup("tablet")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun cleanupTv() { Device.touch = false; cleanup("app") }

    /** A Discover title from HolyArrs: its logo in place of the name, the name where it has none, and one line of facts. */
    private fun discoverTitle(into: String) {
        folder = into
        signInAs("Alex")
        val me = app.sessions.session.value!!.user.userId
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, holyArrsUrl = "http://demo.local:6262", discoverHolyArrs = true) }
        app.secure.put("holyarrs_for/$me", "http://demo.local:6262"); app.secure.put("holyarrs_token/$me", "t")
        lib.seerr = { path, _ -> if ("/metadata/" !in path) "{}" else """{"tmdb_id":${path.substringAfterLast('/')},"kind":"movie","name":"The Quiet Harbour","overview":"A keeper finds a boat with nobody in it, and a light that will not go out.","year":2026,"runtime_minutes":152,"score":6.6,"rating":"R","tagline":"Someone left it on.",
            "genres":["Science Fiction","Action","Horror"],"people":[{"name":"Marguerite Vandenberghe","role":"director"},{"name":"Teo Calvert","role":"actor","id":"77"},{"name":"Ines Montgomery","role":"actor","id":"78"},{"name":"Bartholomew Lindqvist","role":"actor","id":"79"}],
            ${if (path.endsWith("/900")) "\"logo\":\"https://image.tmdb.org/t/p/w500/logo900.png\"," else ""}"backdrop":"https://image.tmdb.org/t/p/w1280/back.jpg"}""" }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        fun film(id: Int) = com.finmax.data.SeerrItem(id, "movie", "The Quiet Harbour", "", "2026", 6.6, null, "/back.jpg", 1)
        try {
            settle()
            fun bones() = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("bone"), useUnmergedTree = true).fetchSemanticsNodes().size
            lib.hold = { "/metadata/" in it }
            go(nav, Route.SeerrTitle(film(900))); settle(); shot("86b-discover-waiting")
            assertTrue("the words wait for the logo", bones() > 0 && compose.onAllNodesWithText("2026").fetchSemanticsNodes().isEmpty() && compose.onAllNodesWithText("THE QUIET HARBOUR").fetchSemanticsNodes().isEmpty())
            lib.hold = null; settle(); shot("87-discover-logo"); assertEquals("no skeleton stays", 0, bones())
            assertTrue("the logo", compose.onAllNodesWithContentDescription("The Quiet Harbour").fetchSemanticsNodes().isNotEmpty())
            assertTrue("and no name", compose.onAllNodesWithText("THE QUIET HARBOUR").fetchSemanticsNodes().isEmpty())
            val year = compose.onAllNodesWithText("2026").onFirst().fetchSemanticsNode().boundsInRoot; val tag = compose.onAllNodesWithText("R").onFirst().fetchSemanticsNode().boundsInRoot
            assertTrue("the rating beside the facts", tag.top < year.bottom && tag.left > year.right)
            go(nav, Route.SeerrTitle(film(901))); settle(); shot("88-discover-name")
            assertTrue("the name", compose.onAllNodesWithText("THE QUIET HARBOUR").fetchSemanticsNodes().isNotEmpty())
        } finally {
            lib.seerr = null; lib.hold = null
            app.settings.update { it.copy(holyArrsUrl = "", discoverHolyArrs = false) }
            app.secure.put("holyarrs_for/$me", null); app.secure.put("holyarrs_token/$me", null)
        }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun discoverTitlePhone() = discoverTitle("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun discoverTitleSmallPhone() = discoverTitle("phone-small")
    @Test @Config(qualifiers = "w900dp-h1280dp-port-xhdpi") fun discoverTitleTablet() = discoverTitle("tablet")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun discoverTitleTv() { Device.touch = false; discoverTitle("app") }

    /** The bar's ends stay put whatever the time is: thin and wide digits, with and without hours. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun seekBarStaysPut() {
        var at by androidx.compose.runtime.mutableStateOf(0L)
        val seen = HashSet<Pair<Float, Float>>()
        compose.setContent { FinmaxTheme { androidx.compose.foundation.layout.Row {
            com.finmax.ui.player.TimeText(at, 8_300_000, androidx.compose.ui.Alignment.CenterStart)
            Box(Modifier.weight(1f).height(10.dp).onGloballyPositioned { val b = it.boundsInRoot(); seen += b.left to b.right })
            com.finmax.ui.player.TimeText(8_300_000 - at, 8_300_000, androidx.compose.ui.Alignment.CenterEnd)
        } } }
        for (t in listOf(0L, 671_000L, 1_208_000L, 3_599_000L, 4_271_000L, 6_001_000L, 8_299_000L)) { compose.runOnUiThread { at = t }; compose.waitForIdle() }
        assertEquals(seen.toString(), 1, seen.size)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun personPhone() = person("phone")
    @Test @Config(qualifiers = "w900dp-h1280dp-port-xhdpi") fun personTablet() = person("tablet")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun personTv() { Device.touch = false; person("app") }

    /** The buttons of a title's page follow it, move into the top bar when it scrolls past them, and work there. */
    private fun dock(style: com.finmax.data.PlayStyle) {
        folder = "motion"
        val tag = style.name.lowercase()
        runBlocking { app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow() }
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, playStyle = style) }
        try {
            compose.mainClock.autoAdvance = false
            val nav = Navigator()
            compose.setContent {
                FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } }
            }
            compose.runOnUiThread { nav.push(Route.Detail(lib.lastLaugh.id)) }
            shot("dock-$tag-page")
            fun button(label: String) = compose.onAllNodesWithContentDescription(label).onFirst()
            val last = if (style == com.finmax.data.PlayStyle.ROUND) "Audio & Subtitles" else "More" // on a phone the label takes the other one's place
            fun top() = button(last).fetchSemanticsNode().boundsInRoot
            val rest = top()
            // The finger starts on a button and still scrolls the page.
            button(last).performTouchInput { down(center) }
            compose.onRoot().performTouchInput { repeat(9) { moveBy(androidx.compose.ui.geometry.Offset(0f, -40f)); advanceEventTime(16) } }
            settle(250)
            assertTrue("a drag from a button scrolls: ${rest.top} -> ${top().top}", top().top < rest.top - 200)
            compose.onRoot().performTouchInput { up() }; settle(1_000)
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f, durationMillis = 250) }
            repeat(6) {
                compose.mainClock.advanceTimeBy(64); shadowOf(Looper.getMainLooper()).idle()
                compose.onRoot().captureRoboImage(File("build/screenshots/motion/dock-$tag-$it.png").path)
            }
            shot("dock-$tag-bar")
            assertTrue("in the bar: ${top()}", top().top < 60 * compose.density.density)
            // It opens its own menu, not whatever lies under it.
            button(last).performTouchInput { click() }; settle(1_500)
            assertEquals(Route.Detail(lib.lastLaugh.id), nav.top.route); shot("dock-$tag-menu")
            compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.1f, height * 0.04f)) }; settle(1_000)
            repeat(3) { compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.85f, durationMillis = 250) }; settle(1_000) }
            shot("dock-$tag-again")
            assertEquals("back in its place", rest.top, top().top, 2f)
        } finally { app.settings.update { it.copy(playStyle = com.finmax.data.PlayStyle.ROUND) } }
    }
    /** A menu from the bottom follows the finger from anywhere on it, and ends up open or gone, never in between. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun sheetDrag() {
        folder = "motion"
        runBlocking { app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow() }
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        var back: androidx.activity.OnBackPressedDispatcher? = null
        compose.setContent {
            back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } }
        }
        compose.runOnUiThread { nav.push(Route.Detail(lib.lastLaugh.id)) }; settle()
        fun top() = compose.onAllNodesWithText("More").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        val d = compose.density.density
        fun drag(from: Float, by: Float, steps: Int, stepMs: Long) {
            // A flick goes out in one piece: with frames between its steps they lie so far apart in time that the finger counts as resting.
            if (stepMs < 20) {
                compose.onRoot().performTouchInput {
                    down(androidx.compose.ui.geometry.Offset(width / 2f, from))
                    repeat(steps) { moveBy(androidx.compose.ui.geometry.Offset(0f, by / steps), stepMs) }
                    advanceEventTime(stepMs); up()
                }
                return settle(1_500)
            }
            compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(width / 2f, from)) }
            repeat(steps) {
                compose.onRoot().performTouchInput { advanceEventTime(stepMs); moveBy(androidx.compose.ui.geometry.Offset(0f, by / steps)) }
                compose.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle()
            }
            compose.onRoot().performTouchInput { advanceEventTime(stepMs); up() }
            settle(1_500)
        }
        tapIcon("More"); settle()
        val open = top()!!
        listOf(open + 10 * d, open + 160 * d).forEach { from ->
            drag(from, 60 * d, 12, 40)
            assertEquals("a short pull springs back", open, top()!!, 2f)
            listOf(40L to 260 * d, 16L to 150 * d, 8L to 90 * d).forEach { (ms, far) ->
                drag(from, far, 10, ms)
                assertTrue("from $from by $far at $ms ms: ${top()}", top() == null)
                assertEquals(Route.Detail(lib.lastLaugh.id), nav.top.route)
                tapIcon("More"); settle()
                assertEquals("opens in its place again", open, top()!!, 2f)
            }
        }
        // Back closes only the menu.
        compose.runOnUiThread { back!!.onBackPressed() }; settle()
        assertTrue(top() == null); assertEquals(Route.Detail(lib.lastLaugh.id), nav.top.route)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun dockRound() = dock(com.finmax.data.PlayStyle.ROUND)
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun dockText() = dock(com.finmax.data.PlayStyle.TEXT)

    /** Search over the library and Discover at once, with [FakeJellyfin] standing in for Seerr. */
    private fun search(into: String) {
        folder = into
        val here = lib.lastLaugh.id.toString().replace("-", "")
        fun title(id: Int, name: String, movie: Boolean, year: Int, rating: Double, jellyfin: String? = null) =
            """{"id":$id,"mediaType":"${if (movie) "movie" else "tv"}","${if (movie) "title" else "name"}":"$name","${if (movie) "releaseDate" else "firstAirDate"}":"$year-01-01","voteAverage":$rating""" +
                (jellyfin?.let { ""","mediaInfo":{"status":5,"jellyfinMediaId":"$it"}""" } ?: "") + "}"
        val body = """{"page":1,"totalPages":1,"results":[${listOf(
            title(1, "Last Laugh", true, 2019, 8.4, here), title(2, "Laughing Gas", true, 2004, 5.1),
            title(3, "A Laugh Track", false, 2024, 7.7), title(4, "Zero Laughs", true, 2021, 6.0),
        ).joinToString(",")}]}"""
        // Trending is a single page, as HolyArrs gives it; popular movies have three.
        lib.seerr = { path, n ->
            if (path.endsWith("/discover/movies")) """{"page":$n,"totalPages":3,"results":[${(1..20).joinToString(",") { title(n * 100 + it, "Popular $n-$it", true, 2020, 7.0) }}]}"""
            else if (path.endsWith("/discover/tv")) """{"page":$n,"totalPages":1,"results":[]}""" else body
        }
        try {
            runBlocking { app.sessions.login(app.sessions.findServer("demo.local").getOrThrow(), "Alex", "preview").getOrThrow() }
            app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, seerrUrl = "http://demo.local:5055") }
            app.settings.seerrApiKey = "test"
            compose.mainClock.autoAdvance = false
            val nav = Navigator()
            compose.setContent {
                FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } }
            }
            compose.runOnUiThread { nav.tab(Route.Search) }
            shot("50-search-everything")
            // The typing delay runs on the main thread's own clock.
            fun answer() { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500)); settle(1_500) }
            fun type(t: String) = if (Device.touch) compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput(t)
                else t.forEach { compose.onAllNodesWithText(it.toString()).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle(250) }
            // Of two with the same name, the page's own comes before the tabs at the bottom.
            fun press(t: String, last: Boolean = true) = compose.onAllNodesWithText(t).let { if (last) it.onLast() else it[it.fetchSemanticsNodes().size - if (Device.touch) 2 else 1] }.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick).also { answer() }
            fun shows(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
            // Going down keeps loading, past the one trending page to the last popular one.
            val grid = compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onLast()
            var at = 0
            while (!shows("Popular 3-20") && at < 120) { at += 6; runCatching { grid.performScrollToIndex(at) }; answer() }
            assertTrue(shows("Popular 3-20")); shot("50b-search-far-down")
            grid.performScrollToIndex(0); answer()
            type("laugh"); answer(); shot("51-search-typed")
            assertTrue(shows("In your library")); assertTrue(shows("On Discover"))
            // The library's own copy is listed once: only the library's card, not Discover's as well.
            assertEquals(0, compose.onAllNodesWithContentDescription("In your library").fetchSemanticsNodes().size)
            // The type picked in the menu shows behind it at once; Done closes it.
            fun filter(vararg picks: String) {
                compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Filter") or androidx.compose.ui.test.hasText("Filter")).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                settle(1_000)
                picks.forEach { press(it) }
                shot("5x-filter")
                press("Done")
            }
            press("Discover", last = false); shot("52-search-discover"); assertTrue(shows("Laughing Gas") && !shows("In your library"))
            filter("Movies"); assertTrue(!shows("A Laugh Track")); assertTrue(shows("Laughing Gas"))
            (if (Device.touch) compose.onAllNodesWithContentDescription("Filter") else compose.onAllNodesWithText("Movies")).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            settle(1_000); press("Reset"); press("Rating"); press("Done"); shot("53-search-rating")
            val (best, worst) = listOf("A Laugh Track", "Zero Laughs").map { compose.onAllNodesWithText(it).fetchSemanticsNodes().first().boundsInRoot }
            assertTrue("rated higher comes first", best.top < worst.top || best.top == worst.top && best.left < worst.left)
            press("Library"); shot("54-search-library"); assertTrue(shows("In your library")); assertTrue(!shows("Laughing Gas"))
        } finally {
            lib.seerr = null
            app.settings.update { it.copy(seerrUrl = "") }
            app.settings.seerrApiKey = null
        }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun searchPhone() = search("phone")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun searchTv() { Device.touch = false; search("app") }

    private fun start() {
        compose.mainClock.autoAdvance = false
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { Root() } } } }
    }
    private fun signInAs(vararg names: String) = runBlocking {
        val server = app.sessions.findServer("demo.local").getOrThrow()
        names.forEach { app.sessions.login(server, it, "preview").getOrThrow() }
    }
    private fun key(k: androidx.compose.ui.input.key.Key) {
        compose.onRoot().performKeyInput { pressKey(k) }; settle(1_000)
    }

    /** finmax opening at "Who's watching?": the last profile is ready, a locked one asks for its PIN, and picking one enters the app. */
    private fun picker(into: String) {
        folder = into
        signInAs("Sam", "Kim", "Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, setupDone = true, askProfile = true) }
        app.sessions.setPin(app.sessions.users.first { it.name == "Kim" }, "1234")
        app.sessions.choose()
        assertEquals("Alex", app.sessions.lastUser?.name)
        start()
        shot("60-picker")
        if (Device.touch) {
            tapText("Edit"); shot("61-picker-edit"); tapText("Sam"); shot("62-picker-panel")
            compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.1f, height * 0.02f)) }; settle(1_000)
            tapText("Done"); tapText("Kim"); shot("63-picker-pin"); assertEquals(null, app.sessions.session.value)
        } else {
            key(androidx.compose.ui.input.key.Key.DirectionUp); shot("61-picker-up"); assertEquals(null, app.sessions.session.value)
            key(androidx.compose.ui.input.key.Key.DirectionRight); key(androidx.compose.ui.input.key.Key.DirectionCenter); shot("62-picker-panel")
            key(androidx.compose.ui.input.key.Key.Back); shot("63-picker-back"); assertTrue("the focus is back on Kim", compose.onAllNodesWithContentDescription("Edit Kim").fetchSemanticsNodes().isNotEmpty())
            key(androidx.compose.ui.input.key.Key.DirectionLeft); key(androidx.compose.ui.input.key.Key.DirectionDown); shot("64-picker-down")
        }
        compose.runOnUiThread { app.sessions.activate(app.sessions.users.first { it.name == "Sam" }) }
        shot("65-picker-in"); assertEquals("Sam", app.sessions.session.value?.user?.name); assertEquals(false, app.sessions.choosing.value)
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun pickerPhone() = picker("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun pickerSmallPhone() = picker("phone-small")
    @Test @Config(qualifiers = "w891dp-h411dp-land-420dpi") fun pickerSideways() = picker("phone-land")
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun pickerTablet() = picker("tablet")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun pickerTv() { Device.touch = false; picker("app") }

    /** The first start: three pages of settings, then the app, and never again. */
    /** Pictures of Settings scrolled up behind its bar: the list, a section, and the list again after going back quickly. */
    private fun settingsFade(into: String) {
        folder = into
        signInAs("Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, setupDone = true) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        settle()
        go(nav, Route.Settings); settle()
        fun up() { compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.2f, height * 0.75f), androidx.compose.ui.geometry.Offset(width * 0.2f, height * 0.35f), 900) }; settle(1_000) }
        shot("29-settings-top"); up(); shot("29a-settings-scrolled")
        if (!Device.narrow) return
        tapText("Home", last = false); up(); shot("29b-section-scrolled")
        compose.runOnUiThread { nav.pop() }; settle(1_000)
    }
    @Test @Config(qualifiers = "w360dp-h560dp-port-xhdpi") fun settingsFadePhone() = settingsFade("phone-small")
    @Test @Config(qualifiers = "w1100dp-h560dp-land-xhdpi") fun settingsFadeTablet() = settingsFade("tablet-land")

    /** A long description is held to a few lines, opens in place by finger and beside the page on the TV; a short one has no button. */
    private fun longText(into: String) {
        folder = into
        signInAs("Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, setupDone = true) }
        val long = List(14) { "A keeper finds a boat with nobody in it, and a light that will not go out." }.joinToString(" ")
        fun film(id: Int, text: String) = com.finmax.data.SeerrItem(id, "movie", "The Quiet Harbour", text, "2026", 6.6, null, "/back.jpg", 1)
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        settle()
        fun has(t: String) = compose.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
        fun tall() = compose.onAllNodesWithText(long).onFirst().fetchSemanticsNode().size.height
        go(nav, Route.SeerrTitle(film(911, "Short."))); settle()
        assertTrue("nothing more to read", !has("Read more"))
        go(nav, Route.SeerrTitle(film(912, long))); settle(); shot("89-long-text")
        assertTrue("the button", has("Read more"))
        val short = tall()
        if (Device.touch) {
            tapText("Read more"); shot("89b-long-text-open")
            assertTrue("open", has("Read less") && tall() > short * 2)
            tapText("Read less"); assertEquals(short, tall())
        } else {
            fun lit() = compose.onAllNodes(androidx.compose.ui.test.isFocused() and (androidx.compose.ui.test.hasText("Read more") or androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Read more")))).fetchSemanticsNodes().isNotEmpty()
            repeat(4) { if (!lit()) key(androidx.compose.ui.input.key.Key.DirectionRight) }
            assertTrue("the remote reaches it", lit())
            key(androidx.compose.ui.input.key.Key.DirectionCenter); settle(); shot("89b-long-text-open")
            assertEquals("the page's and the panel's", 2, compose.onAllNodesWithText(long).fetchSemanticsNodes().size)
        }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun longTextPhone() = longText("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun longTextSmallPhone() = longText("phone-small")
    @Test @Config(qualifiers = "w900dp-h1280dp-port-xhdpi") fun longTextTablet() = longText("tablet")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun longTextTv() { Device.touch = false; longText("app") }

    /** Stars, Rotten Tomatoes or both, on a Discover page (asked of HolyArrs) and a library page (Jellyfin's own). */
    private fun ratings(into: String) {
        folder = into
        signInAs("Alex")
        val me = app.sessions.session.value!!.user.userId
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0, holyArrsUrl = "http://demo.local:6262", discoverHolyArrs = true) }
        app.secure.put("holyarrs_for/$me", "http://demo.local:6262"); app.secure.put("holyarrs_token/$me", "t")
        var asked = 0
        lib.seerr = { path, _ -> when {
            "/extras/movie/920" in path -> { asked++; """{"scores":[{"source":"rt_critics","value":93,"max":100,"votes":80}]}""" }
            "/extras/movie/922" in path -> """{"scores":[{"source":"rt_critics","value":39,"max":100,"votes":80}]}"""
            "/extras/" in path -> """{"scores":[]}"""
            "/metadata/" in path -> """{"tmdb_id":${path.substringAfterLast('/')},"kind":"movie","name":"The Quiet Harbour","year":2026,"runtime_minutes":152,"score":6.6,"rating":"R","genres":["Science Fiction","Action"]}"""
            else -> "{}"
        } }
        fun film(id: Int) = com.finmax.data.SeerrItem(id, "movie", "The Quiet Harbour", "A boat.", "2026", 6.6, null, "/back.jpg", 1)
        fun choose(r: com.finmax.data.Ratings) { app.settings.update { it.copy(ratings = r) }; settle() }
        fun has(t: String) = compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun icon(t: String) = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Rotten Tomatoes, $t"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        fun noIcon() = !icon("fresh") && !icon("rotten")
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        try {
            settle(); go(nav, Route.SeerrTitle(film(920))); settle()
            assertTrue("as before without a choice", star() && noIcon() && asked == 0)
            choose(com.finmax.data.Ratings.BOTH); shot("90-ratings-both"); assertTrue("both", star() && has("93%") && icon("fresh"))
            choose(com.finmax.data.Ratings.TOMATOES); assertTrue("the critics alone", !star() && has("93%") && icon("fresh"))
            assertEquals("asked once", 1, asked)
            go(nav, Route.SeerrTitle(film(921))); settle(); assertTrue("no critics: the stars", star() && noIcon())
            choose(com.finmax.data.Ratings.BOTH); go(nav, Route.SeerrTitle(film(922))); settle(); shot("90c-ratings-rotten"); assertTrue("a bad score: the splat", has("39%") && icon("rotten") && !icon("fresh"))
            val movie = lib.lastLaugh
            choose(com.finmax.data.Ratings.BOTH); go(nav, Route.Detail(movie.id)); settle(); shot("90b-ratings-library")
            assertTrue("the library's own score", has("${Math.round(movie.criticRating!!)}%") && icon("fresh"))
        } finally {
            lib.seerr = null
            app.settings.update { it.copy(holyArrsUrl = "", discoverHolyArrs = false, ratings = com.finmax.data.Ratings.STARS) }
            app.secure.put("holyarrs_for/$me", null); app.secure.put("holyarrs_token/$me", null)
        }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun ratingsPhone() = ratings("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun ratingsSmallPhone() = ratings("phone-small")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun ratingsTv() { Device.touch = false; ratings("app") }

    private fun setup(into: String) {
        folder = into
        signInAs("Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        start()
        fun next(label: String) = if (Device.touch) tapText(label) else key(androidx.compose.ui.input.key.Key.DirectionCenter)
        shot("70-setup")
        if (!Device.touch) { key(androidx.compose.ui.input.key.Key.DirectionRight); shot("70b-setup-row"); key(androidx.compose.ui.input.key.Key.DirectionLeft) }
        next("Next"); shot("71-setup"); next("Next"); shot("72-setup")
        assertEquals(false, app.settings.current.setupDone)
        next("Start watching"); shot("73-setup-done")
        assertTrue(app.settings.current.setupDone)
        assertTrue(compose.onAllNodesWithText("Start watching").fetchSemanticsNodes().isEmpty())
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun setupPhone() = setup("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun setupSmallPhone() = setup("phone-small")
    @Test @Config(qualifiers = "w891dp-h411dp-land-420dpi") fun setupSideways() = setup("phone-land")
    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") fun setupTv() { Device.touch = false; setup("app") }

    /** A flick keeps going after the finger lets go: from rest, further down, and right after pulling the page past its top. */
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun flick() {
        signInAs("Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        settle()
        val said = StringBuilder()
        fun at() = compose.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).fetchSemanticsNodes().first().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        fun flick(what: String, steps: Int, by: Float, x: Float = 0.5f, y: Float = 0.75f, goes: Boolean = true) {
            compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(width * x, height * y)) }
            // As on a phone: frames are drawn between the finger's moves.
            repeat(steps) { compose.onRoot().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, by), delayMillis = 16) }; compose.mainClock.advanceTimeBy(16); shadowOf(Looper.getMainLooper()).idle() }
            val left = at()
            compose.onRoot().performTouchInput { up() }
            repeat(40) { compose.mainClock.advanceTimeBy(16); shadowOf(Looper.getMainLooper()).idle() }
            said.append("$what: $left -> ${at()}\n")
            if (goes) assertTrue("$what stopped with the finger, at $left", at() != left)
            settle(1_000)
        }
        fun all(page: String) {
            flick("$page from rest", 8, -40f); flick("$page further", 8, -40f)
            repeat(4) { flick("$page back up", 8, 90f, y = 0.3f, goes = false) }
            flick("$page pulled", 10, 60f, y = 0.3f, goes = false)
            compose.onRoot().performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, 50f)) }; up() }
            repeat(14) { compose.mainClock.advanceTimeBy(16) }
            flick("$page while it springs back", 8, -40f)
            flick("$page after that", 8, -40f)
        }
        all("home")
        compose.runOnUiThread { nav.push(Route.Detail(lib.lastLaugh.id)) }; settle()
        all("movie")
        File("build/screenshots/motion/flick.txt").apply { parentFile!!.mkdirs() }.writeText(said.toString())
    }

    /** Pulled down far enough, a page loads again under a ring from above; a film added meanwhile is there, at the start of its row. */
    private fun pulled(into: String) {
        folder = into
        signInAs("Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(nav) } } } }
        fun frames(n: Int) = repeat(n) { compose.mainClock.advanceTimeBy(16); shadowOf(Looper.getMainLooper()).idle() }
        fun ring(t: String) = compose.onAllNodesWithContentDescription(t).fetchSemanticsNodes().isNotEmpty()
        fun picture(name: String) = compose.onRoot().captureRoboImage(File("build/screenshots/$folder/$name.png").apply { parentFile!!.mkdirs() }.path)
        fun pull(by: Float, name: String? = null) {
            val density = app.resources.displayMetrics.density
            compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.5f, height * 0.4f)) }
            repeat(20) { compose.onRoot().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, by * density / 20), delayMillis = 16) }; frames(1) }
            assertTrue("the ring comes with the finger", ring("Pull to refresh"))
            name?.let(::picture)
            compose.onRoot().performTouchInput { up() }
            frames(6)
        }
        try {
            settle()
            val home = nav.stack.first().holders.values.filterIsInstance<com.finmax.ui.home.HomeState>().single()
            val key = "latest/${lib.moviesView.id}"
            fun row() = home.sections.first { it.key == key }.items
            val rowAt = home.sections.indexOfFirst { it.key == key } + 1
            // The row has been on screen, so its list remembers the card at its start.
            compose.runOnUiThread { home.rows.requestScrollToItem(rowAt) }; settle(1_000)

            // By itself: the server says that something was added.
            val first = lib.addMovie("Fresh Paint")
            compose.runOnUiThread { com.finmax.data.LiveItems.changed() }; settle()
            assertEquals(first.id, row().first().id)
            assertEquals("the new film is in view", 0, home.rowState(key).firstVisibleItemIndex)
            shot("95-new-in-row")

            compose.runOnUiThread { home.rows.requestScrollToItem(0) }; settle(1_000)
            val second = lib.addMovie("Second Coat")
            pull(70f); assertTrue("not far enough", !ring("Refreshing")); settle(1_000)
            assertTrue(!ring("Pull to refresh") && row().first().id == first.id)
            val looking = home.slide?.id
            pull(300f, "96-pulled"); assertTrue("let go, it turns", ring("Refreshing"))
            frames(14); picture("97-refreshing")
            settle(); assertTrue("and goes away", !ring("Refreshing") && !ring("Pull to refresh"))
            assertEquals(second.id, row().first().id)
            assertEquals("the title being looked at stays", looking, home.slide?.id)
            assertEquals("no row twice", home.sections.map { it.key }.distinct(), home.sections.map { it.key })
            assertTrue(home.sections.count { it.key.startsWith("genre/") } <= 3)

            go(nav, Route.Movies); settle()
            fun browse() = nav.top.holders.values.filterIsInstance<com.finmax.ui.library.BrowseState>().single()
            val third = lib.addMovie("A Third One")
            assertTrue(browse().items.none { it.id == third.id })
            pull(300f, "98-movies-pulled"); assertTrue(ring("Refreshing")); settle()
            assertTrue(browse().items.any { it.id == third.id } && !ring("Refreshing"))
            for (r in listOf(Route.History, Route.Detail(lib.nightShift.id), Route.Detail(lib.lastLaugh.id), Route.Titles("Continue Watching", "resume", true, emptyList()))) {
                go(nav, r); settle()
                pull(300f, "99-${r::class.simpleName}"); assertTrue("$r", ring("Refreshing")); settle(); assertTrue("$r", !ring("Refreshing"))
            }
            go(nav, Route.Settings); settle()
            compose.onRoot().performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, 60f)) }; up() }; frames(4)
            assertTrue("nothing to load in Settings", !ring("Refreshing") && !ring("Pull to refresh"))
        } finally { lib.reset(); com.finmax.data.LiveItems.clear() }
    }
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun pulledPhone() = pulled("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun pulledSmallPhone() = pulled("phone-small")
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun pulledTablet() = pulled("tablet")

    /** The carousel moves on: the dot that opens starts empty (frames to look at). */
    @Test @Config(qualifiers = "w411dp-h891dp-port-420dpi") fun dots() {
        signInAs("Alex")
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        compose.setContent { FinmaxTheme { CompositionLocalProvider(LocalContentColor provides Fm.Text) { Box(Modifier.fillMaxSize().background(Fm.Bg)) { MainNavigation(Navigator()) } } } }
        settle(); compose.mainClock.advanceTimeBy(5_000)
        repeat(40) { i ->
            compose.mainClock.advanceTimeBy(112); shadowOf(Looper.getMainLooper()).idle()
            compose.onRoot().captureRoboImage(File("build/screenshots/motion/dots-%02d.png".format(i)).apply { parentFile!!.mkdirs() }.path)
        }
    }
}
