package com.finmax.screenshots

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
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
        app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.CLEAR) }
        go(Route.Movies); settle(1_000); scroll(); shot("28c-clear-tabs")
        app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.PILL) }
        shot("28d-pill-tabs")
        if (Device.bottomTabs) { tapText("Shows", last = true); assertEquals(Route.Shows, nav.top.route); shot("28e-pill-moved") }
        app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.SOLID) }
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
            fun top() = button("Audio & Subtitles").fetchSemanticsNode().boundsInRoot
            val rest = top()
            // The finger starts on a button and still scrolls the page.
            button("Audio & Subtitles").performTouchInput { down(center) }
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
            button("Audio & Subtitles").performTouchInput { click() }; settle(1_500)
            assertEquals(Route.Detail(lib.lastLaugh.id), nav.top.route); shot("dock-$tag-menu")
            compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.1f, height * 0.04f)) }; settle(1_000)
            repeat(3) { compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.85f, durationMillis = 250) }; settle(1_000) }
            shot("dock-$tag-again")
            assertEquals("back in its place", rest.top, top().top, 2f)
        } finally { app.settings.update { it.copy(playStyle = com.finmax.data.PlayStyle.ROUND) } }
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
}
