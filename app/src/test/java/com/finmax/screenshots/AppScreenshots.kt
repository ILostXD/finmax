package com.finmax.screenshots

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasAnyDescendant
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.tv.material3.LocalContentColor
import com.finmax.FinmaxApp
import com.finmax.MainNavigation
import com.finmax.Root
import com.finmax.data.SecureStore
import com.finmax.ui.Navigator
import com.finmax.ui.Route
import com.finmax.ui.theme.FinmaxTheme
import com.finmax.ui.theme.Fm
import coil3.imageDecoderEnabled
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.jellyfin.sdk.model.DeviceInfo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The real app, wired to [FakeJellyfin] and an in-memory secret store (no Android Keystore here). */
class MemorySecureStore(context: Context) : SecureStore(context) {
    private val values = HashMap<String, String>()
    override fun put(name: String, value: String?) { if (value == null) values.remove(name) else values[name] = value }
    override fun get(name: String): String? = values[name]
}

class PreviewApp : FinmaxApp() {
    override fun createSecureStore(): SecureStore = MemorySecureStore(this)
    override fun configureHttp(builder: OkHttpClient.Builder): OkHttpClient.Builder = builder.addInterceptor(server)
    override fun deviceInfo() = DeviceInfo("preview", "Preview TV")

    // Decode on the main thread: Robolectric's native graphics can't decode on Coil's IO threads.
    override fun newImageLoader(context: coil3.PlatformContext): coil3.ImageLoader = coil3.ImageLoader.Builder(context)
        .components { add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .decoderCoroutineContext(kotlinx.coroutines.Dispatchers.Main.immediate)
        .imageDecoderEnabled(false) // Robolectric has no ImageDecoder; BitmapFactory works
        .diskCache(null as coil3.disk.DiskCache?) // fake art changes between runs
        .build()

    companion object { val server by lazy { FakeJellyfin() } }
}

/**
 * Every page of the app at TV size (960×540 dp, 1080p), driven like a user would: sign in, then
 * open each page. `./gradlew :app:testDebugUnitTest -Pscreenshots`, output in
 * `app/build/screenshots/app/`. Video, animation and the player can't be shown (no ExoPlayer here).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-xhdpi", application = PreviewApp::class)
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class AppScreenshots {
    @get:Rule val compose = createComposeRule()

    private val out = File("build/screenshots/app").apply { mkdirs() }
    private val app get() = FinmaxApp.instance
    private val lib get() = PreviewApp.server

    @Composable
    fun App(content: @Composable () -> Unit) {
        FinmaxTheme {
            CompositionLocalProvider(LocalContentColor provides Fm.Text) {
                Box(Modifier.fillMaxSize().background(Fm.Bg)) { content() }
            }
        }
    }

    /** Lets network (real threads), image decoding and animations finish. */
    private fun settle(ms: Long = 3_000) {
        compose.waitForIdle() // lets a key or page change reach the next frame, or the picture shows the page before
        repeat((ms / 250).toInt()) {
            compose.mainClock.advanceTimeBy(250)
            Thread.sleep(80)
            shadowOf(Looper.getMainLooper()).idle()
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        settle()
        compose.onRoot().captureRoboImage(File(out, "$name.png").path)
    }

    private fun key(k: Key, times: Int = 1) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(k) }
        settle(600)
    }

    private fun signIn() = runBlocking {
        val server = app.sessions.findServer("demo.local").getOrThrow()
        app.sessions.login(server, "Alex", "preview").getOrThrow()
    }


    @Test fun signInFlow() {
        compose.setContent { App { Root() } }
        shot("01-sign-in-add-server")
    }

    @Test fun signInReturning() {
        signIn()
        app.sessions.deactivate()
        compose.setContent { App { Root() } }
        shot("02-sign-in-servers")
        key(Key.DirectionCenter) // the remote's OK on the focused server
        shot("03-sign-in-users")
        key(Key.DirectionRight) // Quick Connect sits right after the saved profile
        key(Key.DirectionCenter)
        shot("04-sign-in-quick-connect")
    }

    private fun go(nav: Navigator, route: Route) {
        compose.runOnUiThread { if (route is Route.Tab) nav.tab(route) else nav.push(route) }
    }

    /** Before Android 12 the glass is blurred in software: the details page must not show blocks. */
    @Test fun detailsWithoutLiveBlur() {
        signIn()
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        com.finmax.ui.components.canBlurLive = false
        try {
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            settle(); go(nav, Route.Detail(lib.lastLaugh.id)); shot("36-details-old-android")
            key(Key.DirectionDown); shot("37-details-old-android-scrolled")
        } finally { com.finmax.ui.components.canBlurLive = true }
    }

    /** Marking a title anywhere shows on every page at once, without opening finmax again. */
    @Test fun liveMarks() {
        signIn()
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        try {
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            settle()
            fun press(button: String) { compose.onNodeWithContentDescription(button).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle() }
            fun home() = nav.stack.first().holders.values.filterIsInstance<com.finmax.ui.home.HomeState>().single()
            fun browse() = nav.top.holders.values.filterIsInstance<com.finmax.ui.library.BrowseState>().single()
            fun row(key: String) = home().sections.firstOrNull { it.key == key }?.items.orEmpty().map { it.name }
            assertTrue("Last Laugh" in row("resume"))

            go(nav, Route.Movies); settle()
            val marked = compose.onAllNodesWithContentDescription("Watched").fetchSemanticsNodes().size
            go(nav, Route.Detail(lib.lastLaugh.id)); settle()
            press("Mark watched")
            assertTrue(compose.onAllNodesWithContentDescription("Watched").fetchSemanticsNodes().isNotEmpty())
            compose.runOnUiThread { nav.pop() }; settle()
            assertEquals(marked + 1, compose.onAllNodesWithContentDescription("Watched").fetchSemanticsNodes().size)
            shot("38-movies-after-marking")

            // In a filtered list the title leaves, and the focus goes to the card that took its place.
            compose.runOnUiThread { browse().filter = com.finmax.data.FilterChoice.UNWATCHED; browse().reload() }; settle()
            val low = lib.movies.first { it.name == "Low Tide" }
            val after = browse().items.let { all -> all[all.indexOfFirst { it.id == low.id } + 1].id }
            compose.runOnUiThread { nav.top.focusKey = "g/${low.id}" }
            go(nav, Route.Detail(low.id)); settle()
            press("Mark watched")
            compose.runOnUiThread { nav.pop() }; settle()
            assertTrue(browse().items.none { it.id == low.id })
            assertEquals("g/$after", nav.top.focusKey)
            shot("39-unwatched-after-marking")

            go(nav, Route.Home); settle()
            assertTrue(row("resume").toString(), "Last Laugh" !in row("resume") && "Low Tide" !in row("resume"))
            assertTrue("Last Laugh" !in row("fav"))
            go(nav, Route.Detail(lib.lastLaugh.id)); settle()
            press("Add to My List")
            compose.runOnUiThread { nav.pop() }; settle()
            assertTrue("Last Laugh" in row("fav"))
        } finally { lib.reset(); com.finmax.data.LiveItems.clear() }
    }

    /** A film just begun (or gone on with) takes the front of Continue Watching, where it can be seen. */
    @Test fun startedComesIntoView() {
        signIn()
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        try {
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            settle()
            val home = nav.stack.first().holders.values.filterIsInstance<com.finmax.ui.home.HomeState>().single()
            fun row() = home.sections.first { it.key == "resume" }.items
            fun inView(): List<Int> = home.rowState("resume").layoutInfo.let { v -> v.visibleItemsInfo.filter { it.offset >= 0 && it.offset + it.size <= v.viewportEndOffset }.map { it.index } }
            fun watch(id: java.util.UUID) {
                go(nav, Route.Search); settle()
                com.finmax.data.LiveItems.put(id, lib.watchTo(id, 6_000_000_000))
                compose.runOnUiThread { com.finmax.data.LiveItems.changed() }; settle()
                compose.runOnUiThread { nav.pop() }; settle()
            }
            // Home has shown the row once, and the focus was on a card in it.
            val at = home.sections.indexOfFirst { it.key == "resume" }
            key(Key.DirectionDown); settle(600)
            repeat(at) { key(Key.DirectionDown); settle(600) }
            assertEquals("resume/${row()[0].id}", nav.top.focusKey)

            // The focused card's row gets a new film in front: the focus stays, on a card in view.
            val new = lib.movies.first { m -> row().none { it.id == m.id } }
            watch(new.id)
            assertEquals(new.id, row()[0].id)
            fun focusedAt() = row().indexOfFirst { "resume/${it.id}" == nav.top.focusKey }
            assertEquals(1, focusedAt())
            assertTrue("${inView()}", focusedAt() in inView())
            // Going on with the focused film brings it to the front, and the row goes along.
            watch(row()[1].id)
            assertEquals(0, focusedAt())
            assertTrue("${inView()}", 0 in inView())
            // The focus is in another row: the row starts at its first card again.
            key(Key.DirectionDown); settle(600)
            assertTrue(nav.top.focusKey!!, focusedAt() < 0)
            val next = lib.movies.first { m -> row().none { it.id == m.id } }
            watch(next.id)
            key(Key.DirectionUp); settle(600)
            assertEquals("resume/${next.id}", nav.top.focusKey)
            assertTrue("${inView()}", 0 in inView())
            shot("67-continue-watching-new-in-front")
        } finally { lib.reset(); com.finmax.data.LiveItems.clear() }
    }

    /** Holds OK the way a remote does: the key repeats until it is let go. */
    private fun holdOk() {
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(900); keyUp(Key.DirectionCenter) }
        settle(1_500)
    }
    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun choose(text: String) {
        compose.onAllNodesWithText(text).onFirst().assertExists()
        repeat(12) {
            if (compose.onAllNodes(androidx.compose.ui.test.isFocused() and (androidx.compose.ui.test.hasText(text) or androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText(text)))).fetchSemanticsNodes().isNotEmpty()) { key(Key.DirectionCenter); return }
            key(Key.DirectionDown)
        }
        error("The remote can't reach $text")
    }

    /** Hold OK on a card: the menu, taking a film off Continue Watching with undo, thumbs, and where the focus ends up. */
    @Test fun cardMenu() {
        signIn()
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        try {
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            settle()
            val home = nav.stack.first().holders.values.filterIsInstance<com.finmax.ui.home.HomeState>().single()
            fun row() = home.sections.firstOrNull { it.key == "resume" }?.items.orEmpty()
            key(Key.DirectionDown); repeat(home.sections.indexOfFirst { it.key == "resume" }) { key(Key.DirectionDown) }
            val first = row()[0]; val second = row()[1]
            assertEquals("resume/${first.id}", nav.top.focusKey)
            val at = com.finmax.data.LiveItems.of(first)!!.playbackPositionTicks

            holdOk()
            assertEquals("holding OK doesn't open the title", Route.Home, nav.top.route)
            assertTrue("letting go doesn't press the first row", nav.menu != null)
            shot("70-card-menu")
            key(Key.Back); settle(600)
            assertTrue(nav.menu == null); assertEquals("resume/${first.id}", nav.top.focusKey)

            holdOk(); choose("Remove from Continue Watching"); settle(800); shot("71-removed")
            assertEquals(0L, com.finmax.data.LiveItems.of(first)!!.playbackPositionTicks)
            choose("Undo"); settle()
            assertEquals(at, com.finmax.data.LiveItems.of(first)!!.playbackPositionTicks)
            assertEquals(first.id, row()[0].id); assertEquals("resume/${first.id}", nav.top.focusKey)

            holdOk(); choose("Remove from Continue Watching"); settle(800); choose("Close"); settle()
            assertTrue(row().none { it.id == first.id })
            assertEquals("resume/${second.id}", nav.top.focusKey)

            holdOk(); choose("I like this"); settle()
            assertEquals(true, com.finmax.data.LiveItems.of(second)!!.likes)
            // The card opens as usual afterwards.
            key(Key.DirectionCenter); settle()
            assertEquals(Route.Detail(second.id), nav.top.route)
        } finally { lib.reset(); com.finmax.data.LiveItems.clear() }
    }

    /** The sleep timer asks in its last minute, stays off once told to, and otherwise pauses and is done. */
    @Test fun sleepTimer() {
        signIn()
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val timer = com.finmax.playback.SleepTimer
        fun frames(n: Int = 8) = repeat(n) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); shadowOf(Looper.getMainLooper()).idle() }
        fun press(k: Key) { compose.onRoot().performKeyInput { pressKey(k) }; frames() }
        try {
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            settle()
            lib.holdPlayback = java.util.concurrent.CountDownLatch(1)
            compose.runOnUiThread { nav.push(Route.Player(lib.lastLaugh.id)) }
            frames(12)
            compose.runOnUiThread { timer.after(1) }
            frames()
            compose.onRoot().captureRoboImage(File(out, "79-sleep-soon.png").path)
            assertTrue("the last minute asks", shows("Keep watching"))
            press(Key.DirectionCenter)
            assertTrue("OK turns it off", timer.at == null)
            assertTrue(!shows("Keep watching"))
            compose.runOnUiThread { timer.after(1) }
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(61))
            frames()
            assertTrue("done when its time is up", timer.at == null)
            assertTrue(nav.top.route is Route.Player)
            compose.runOnUiThread { timer.after(30); nav.pop() }
            frames(12)
            assertTrue("leaving the player ends it", timer.at == null)
        } finally { timer.off(); lib.holdPlayback?.countDown(); lib.holdPlayback = null }
    }

    /** The TV does what its own person's phone says, and nothing for anyone else. */
    @Test fun obeysThePhone() {
        signIn()
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        val me = lib.userId
        val type = org.jellyfin.sdk.model.api.GeneralCommandType.SEND_STRING
        fun hear(m: org.jellyfin.sdk.model.api.OutboundWebSocketMessage) {
            compose.runOnUiThread { app.link.obey(m, me.toString()) }
            repeat(8) { compose.mainClock.advanceTimeBy(250); Thread.sleep(60); shadowOf(Looper.getMainLooper()).idle() }
        }
        fun play(id: java.util.UUID, by: java.util.UUID) = org.jellyfin.sdk.model.api.PlayMessage(
            org.jellyfin.sdk.model.api.PlayRequest(itemIds = listOf(id), startPositionTicks = 90_000 * 10_000L, playCommand = org.jellyfin.sdk.model.api.PlayCommand.PLAY_NOW, controllingUserId = by, subtitleStreamIndex = -1),
            java.util.UUID.randomUUID(),
        )
        fun words(t: String) = org.jellyfin.sdk.model.api.GeneralCommandMessage(org.jellyfin.sdk.model.api.GeneralCommand(type, me, mapOf("String" to t)), java.util.UUID.randomUUID())
        try {
            compose.setContent { App { MainNavigation(nav) } }
            settle()
            hear(words("last"))
            assertEquals("typing with no field open searches", Route.Search, nav.top.route)
            hear(words("last laugh")); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500)); settle()
            compose.onRoot().captureRoboImage(File(out, "95-typed-from-phone.png").path)
            assertEquals("the words replace the ones before", 1, compose.onAllNodesWithContentDescription("Last Laugh").fetchSemanticsNodes().size)
            lib.holdPlayback = java.util.concurrent.CountDownLatch(1)
            hear(play(lib.lastLaugh.id, java.util.UUID.randomUUID()))
            assertEquals("a stranger", Route.Search, nav.top.route)
            hear(play(lib.lastLaugh.id, me))
            assertEquals(Route.Player(lib.lastLaugh.id, subtitleIndex = -1, startMs = 90_000), nav.top.route)
            hear(play(lib.sandborne.id, me))
            assertEquals("one player at a time", 1, nav.stack.count { it.route is Route.Player })
            hear(org.jellyfin.sdk.model.api.PlaystateMessage(org.jellyfin.sdk.model.api.PlaystateRequest(org.jellyfin.sdk.model.api.PlaystateCommand.STOP, null, me.toString()), java.util.UUID.randomUUID()))
            assertEquals(Route.Search, nav.top.route)
        } finally { lib.holdPlayback?.countDown(); lib.holdPlayback = null; lib.reset() }
    }

    /** Every bar style on the TV: the pill's capsule follows the open tab, and without it the tabs stay where they are. */
    @Test fun barStyles() {
        signIn()
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        try {
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            settle()
            fun shows() = compose.onAllNodesWithText("Shows").onFirst().fetchSemanticsNode().boundsInRoot
            val at = shows()
            com.finmax.data.tabBars.also { assertTrue(com.finmax.data.TabBar.SOLID !in it) }.forEach { style ->
                val name = style.name.lowercase()
                app.settings.update { it.copy(tabBar = style) }
                go(nav, Route.Home); settle(); if (style != com.finmax.data.TabBar.PILL) assertEquals(at, shows()); shot("80-bar-$name-home")
                compose.runOnUiThread { nav.tab(Route.Shows) }; settle(); shot("81-bar-$name-shows")
                compose.runOnUiThread { nav.tab(Route.Home) }; settle()
            }
            key(Key.DirectionUp); shot("82-bar-pill-focus")
        } finally { app.settings.update { it.copy(tabBar = com.finmax.data.TabBar.FINMAX) } }
    }

    /** The mood's genres reach the server in a form it understands. */
    @Test fun pickAsksForGenres() {
        signIn()
        runBlocking {
            val names = app.repo.genreNames()
            assertTrue(names.size > 1)
            val got = app.repo.unwatched(names.take(2))
            assertTrue(got.isNotEmpty() && got.all { t -> t.genres.orEmpty().any { it in names.take(2) } })
        }
    }

    /** An episode taken off Next Up stays away, until it is played. */
    @Test fun nextUpHides() {
        signIn()
        val repo = app.repo
        runBlocking {
            val ep = repo.nextUp().first { (it.userData?.playbackPositionTicks ?: 0) == 0L }
            val undo = repo.stopWatching(ep)
            assertTrue(repo.nextUp().none { it.id == ep.id })
            assertTrue(repo.nextUp(seriesId = ep.seriesId).any { it.id == ep.id })
            undo()
            assertTrue(repo.nextUp().any { it.id == ep.id })
        }
    }

    /** A long row ends in "See all"; its page keeps the row's titles, and Back returns to the row. */
    @Test fun seeAll() {
        signIn()
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        try {
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            settle()
            val home = nav.stack.first().holders.values.filterIsInstance<com.finmax.ui.home.HomeState>().single()
            key(Key.DirectionDown)
            val at = home.sections.indexOfFirst { it.key.startsWith("latest/") }
            repeat(at) { key(Key.DirectionDown) }
            val row = home.sections[at]
            key(Key.DirectionRight, row.items.size + 1)
            assertEquals("${row.key}/all", nav.top.focusKey)
            shot("72-see-all-card")
            key(Key.DirectionCenter); settle()
            shot("73-see-all-latest")
            assertTrue(nav.top.route is Route.Library)
            compose.runOnUiThread { nav.pop() }; settle() // pressed keys don't reach the system's Back here
            assertEquals("${row.key}/all", nav.top.focusKey)
            compose.onNode(androidx.compose.ui.test.isFocused()).assert(androidx.compose.ui.test.hasText("See all") or hasAnyDescendant(androidx.compose.ui.test.hasText("See all")))
            key(Key.DirectionLeft); assertEquals("${row.key}/${row.items.last().id}", nav.top.focusKey)

            // The menu leads there too, so nobody has to scroll to the end.
            holdOk(); choose("See all"); settle(); assertTrue(nav.top.route is Route.Library)
            compose.runOnUiThread { nav.pop() }; settle()

            go(nav, Route.Titles("Continue Watching", "resume", true, home.sections.first { it.key == "resume" }.items)); shot("74-all-continue-watching")
            go(nav, Route.Genres(home.sections.first { it.key == "genres" }.items, home.genreArt)); shot("75-all-genres")
            go(nav, Route.History); shot("76-history")
            go(nav, Route.Pick); shot("77-pick")
            // Moving down among what is on screen anyway leaves the page where it is.
            val pick = compose.onAllNodesWithText("Pick for me").onFirst().fetchSemanticsNode().positionInRoot
            repeat(3) { i ->
                key(Key.DirectionDown); settle()
                assertEquals("after ${i + 1} times down at ${nav.top.focusKey}", pick, compose.onAllNodesWithText("Pick for me").onFirst().fetchSemanticsNode().positionInRoot)
            }
            shot("77b-pick-down")
            go(nav, Route.Cast(lib.lastLaugh.people!!)); shot("77-cast")
            val shown = lib.movies.take(6)
            go(nav, Route.Titles("Your Next Watch", "nextwatch", false, shown)); shot("78-next-watch")
            val s = nav.top.holders.values.filterIsInstance<com.finmax.ui.library.TitlesState>().single()
            assertEquals(shown.map { it.id }, s.items.take(6).map { it.id })
            assertTrue(s.items.size > 6); assertEquals(s.items.size, s.items.map { it.id }.toSet().size)
        } finally { lib.reset(); com.finmax.data.LiveItems.clear() }
    }

    /** Moving sideways in a grid must not move the page: it used to follow the focused card's spring. */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Test fun sidewaysStaysPut() {
        signIn()
        app.settings.update { it.copy(screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        // Robolectric isn't a TV, so the TV's own rule (the focused item sits 30% down the page) is given here.
        val pivot = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - 0.3f * containerSize
        }
        compose.setContent { CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) { App { MainNavigation(nav) } } }
        settle()
        go(nav, Route.Movies); settle()
        key(Key.DirectionDown, 3); settle()
        val grid = nav.top.holders.values.filterIsInstance<com.finmax.ui.library.BrowseState>().single().grid
        fun at() = grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset
        val rest = at()
        assertTrue("$rest", rest != 0 to 0)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        repeat(40) { compose.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle(); assertEquals(rest, at()) }
    }

    /** Discover's rows on the TV: the focused title's art settles in behind them. */
    @Test fun discoverRows() {
        lib.seerr = { path, n ->
            fun titles(from: Int) = (from + 1..from + 20).joinToString(",") { "{\"id\":$it,\"mediaType\":\"movie\",\"title\":\"Title $it\",\"releaseDate\":\"2020-01-01\",\"voteAverage\":7.0,\"overview\":\"What it is about.\",\"posterPath\":\"/poster$it.jpg\",\"backdropPath\":\"/back$it.jpg\"}" }
            when {
                "genreslider" in path -> "[" + listOf("Action", "Comedy", "Drama").mapIndexed { i, g -> "{\"id\":$i,\"name\":\"$g\",\"backdrops\":[\"/genre$i.jpg\"]}" }.joinToString(",") + "]"
                path.endsWith("/request") -> "{\"results\":[]}"
                path.endsWith("/status") -> "{\"version\":\"1\"}"
                else -> "{\"page\":$n,\"totalPages\":2,\"results\":[${titles(path.hashCode().mod(50) * 100 + n * 20)}]}"
            }
        }
        try {
            signIn()
            app.settings.update { it.copy(screensaverMin = 0, seerrUrl = "http://demo.local:5055") }
            app.settings.seerrApiKey = "test"
            compose.mainClock.autoAdvance = false
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            go(nav, Route.Discover); settle(); shot("23b-discover-carousel")
            key(Key.DirectionDown); key(Key.DirectionDown); shot("23c-discover-rows")
            key(Key.DirectionDown); shot("23d-discover-rows-down")
            key(Key.DirectionRight, 22); shot("23e-discover-see-all")
            assertTrue(nav.top.focusKey!!, nav.top.focusKey!!.endsWith("/all"))
            key(Key.DirectionCenter); settle(); shot("23f-discover-all")
            assertTrue(nav.top.route is Route.SeerrRow)
        } finally { lib.seerr = null; app.settings.seerrApiKey = ""; app.settings.update { it.copy(seerrUrl = "") } }
    }

    /** The finished pictures behind rows and carousels must look like the glass they stand in for. */
    @Test fun bakedGlassMatches() {
        signIn()
        compose.mainClock.autoAdvance = false
        val url = app.repo.backdrop(lib.lastLaugh)!!
        var look by androidx.compose.runtime.mutableIntStateOf(0)
        compose.setContent {
            App { com.finmax.Standalone {
                when (look) {
                    0 -> com.finmax.ui.components.GlassBackdrop(url, dim = 0.2f, blur = 64.dp, reach = 0.12f, bottomFade = 0.36f..0.56f)
                    1 -> com.finmax.ui.components.HeroArt(com.finmax.ui.components.rememberHeroPicture(url, emptyList(), com.finmax.ui.components.BakedGlass.Rows), mirrored = false, direction = 0)
                    2 -> com.finmax.ui.components.GlassBackdrop(url, blur = 64.dp, reach = 0.12f)
                    else -> com.finmax.ui.components.HeroArt(com.finmax.ui.components.rememberHeroPicture(url, emptyList()), mirrored = false, direction = 0)
                }
            } }
        }
        val shots = (0..3).map { compose.runOnUiThread { look = it }; settle(); shot("68-glass-$it"); android.graphics.BitmapFactory.decodeFile(File(out, "68-glass-$it.png").path) }
        fun apart(a: android.graphics.Bitmap, b: android.graphics.Bitmap): Double {
            var sum = 0L; var n = 0
            for (y in 0 until a.height step 8) for (x in 0 until a.width step 8) for (s in listOf(16, 8, 0)) { sum += kotlin.math.abs((a.getPixel(x, y) shr s and 255) - (b.getPixel(x, y) shr s and 255)); n++ }
            return sum.toDouble() / n
        }
        assertTrue("${apart(shots[0], shots[1])}", apart(shots[0], shots[1]) < 4)
        assertTrue("${apart(shots[2], shots[3])}", apart(shots[2], shots[3]) < 4)
        assertTrue("the pictures aren't empty", apart(shots[1], shots[3]) > 1)
    }

    /** The dot leads from the Settings icon to About & updates, and the notes aren't raw Markdown. */
    @Test fun updateWaiting() {
        signIn()
        app.settings.update { it.copy(screensaverMin = 0) }
        compose.mainClock.autoAdvance = false
        com.finmax.update.Updater.available = com.finmax.update.Release("0.9.0", "", NOTES)
        try {
            val nav = Navigator()
            compose.setContent { App { MainNavigation(nav) } }
            settle(); go(nav, Route.Settings); shot("64-settings-update-dot")
            key(Key.DirectionDown, com.finmax.ui.settings.Section.entries.size); shot("65-update-notes")
            key(Key.DirectionRight); key(Key.DirectionDown, 3); shot("66-update-notes-scrolled")
        } finally { com.finmax.update.Updater.available = null }
    }

    @Test fun pages() {
        signIn()
        // Background video needs ExoPlayer, which never settles here; the artwork is what shows first anyway.
        // The test clock skips straight through the idle timer, and the screensaver never settles.
        app.settings.update { it.copy(detailVideo = com.finmax.data.DetailVideo.OFF, screensaverMin = 0) }
        // Home's carousel timer restarts forever, so the clock only moves in settle().
        compose.mainClock.autoAdvance = false
        val nav = Navigator()
        compose.setContent { App { MainNavigation(nav) } }

        shot("10-home")
        key(Key.DirectionRight, 3)
        shot("11-home-next-slide")
        key(Key.DirectionDown)
        shot("12-home-rows")
        key(Key.DirectionDown, 2)
        shot("13-home-rows-scrolled")

        go(nav, Route.Movies); shot("20-movies")
        key(Key.DirectionRight, 2); key(Key.DirectionCenter); shot("20b-movies-genre-picker")
        key(Key.Back)
        go(nav, Route.Shows); shot("21-shows")
        go(nav, Route.MyList); shot("22-my-list")
        go(nav, Route.Discover); shot("23-discover")
        go(nav, Route.Genre("Drama", lib.moviesView.id)); shot("24-genre")
        go(nav, Route.Library(lib.collectionsView.id, "Collections", lib.collectionsView.collectionType)); shot("25-collections")
        go(nav, Route.Search); shot("26-search")
        go(nav, Route.Settings); shot("27-settings")
        com.finmax.ui.settings.SettingsLink.section = com.finmax.ui.settings.Section.BAZARR
        go(nav, Route.Home); settle(500); go(nav, Route.Settings); shot("27b-settings-form")
        go(nav, Route.Profiles); shot("28-profiles")

        go(nav, Route.Detail(lib.lastLaugh.id)); shot("30-details-movie")
        key(Key.DirectionDown); shot("31-details-movie-cast")
        key(Key.DirectionDown); shot("32-details-movie-more")
        lib.nextUpDelay = 500
        go(nav, Route.Detail(lib.nightShift.id)); shot("33-details-series")
        lib.nextUpDelay = 0
        compose.onNode(androidx.compose.ui.test.isFocused()).assert(androidx.compose.ui.test.hasContentDescription("Play", substring = true) or androidx.compose.ui.test.hasContentDescription("Resume", substring = true) or androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasContentDescription("S1:E", substring = true)))
        key(Key.DirectionDown, 2); shot("34-details-series-episodes")
        go(nav, Route.Detail(lib.saga.id)); shot("35-details-collection")

        if (lib.unknown.isNotEmpty()) println("FakeJellyfin unanswered: ${lib.unknown}")

        // Last: ExoPlayer polls forever here, so Compose never idles again. Drive the clock by hand.
        compose.mainClock.autoAdvance = false
        go(nav, Route.Player(lib.lastLaugh.id))
        repeat(12) { compose.mainClock.advanceTimeBy(250); Thread.sleep(80) }
        compose.onRoot().captureRoboImage(File(out, "40-player-controls.png").path)
    }
}

private val NOTES = """
Alpha release of finmax, a Jellyfin client for Android TV, phones and tablets.

### What's new
- **Quicker on TVs:** moving through rows no longer stutters, and descriptions show at once
- **Live everywhere:** mark something as watched and every page knows
- **Release notes you can read:** no more `###`
- **See all:** open any row as a full page

### Known issues
- Some HolyArrs actions have only been tried on a movie so far, not on shows or episodes
- Subtitle timing can only be saved for files HolyArrs added itself
- Cancelling a request may leave a download that has already started in the download client
- See the [readme](https://github.com/ILostXD/finmax) for the rest
"""
