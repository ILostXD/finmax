package com.finmax.holyarrs

import com.finmax.data.Arrived
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ArrivalsTest {
    private val vault = Vault()
    private val server = FakeServer()
    private var time = 0L
    private val client = HolyArrsClient(server, vault) { "http://tv.test:6262" }
    private fun arrivals() = HolyArrsArrivals(client, vault) { time }

    @Before fun signIn() = runBlocking<Unit> {
        server.on("POST auth/login", """{"name":"Ana","csrf":"c1"}""", cookies = listOf("holyarrs_session_6262=s1; Path=/"))
        server.on("GET auth/me", """{"name":"Ana","role":"owner","perms":["ask"]}""")
        server.on("POST auth/app-tokens", """{"id":7,"token":"tok"}""")
        client.signIn(SignInWay.HOLYARRS, "ana", "pw", "finmax")
    }

    private fun ask(state: String, more: String = "", id: Int = 4) =
        server.on("GET asks", """{"asks":[{"id":$id,"kind":"movie","tmdb_id":"51876","name":"Limitless","state":"$state","mine":true$more}]}""")

    @Test fun aRequestIsFollowedToItsArrivalAndToldOnce() = runBlocking {
        ask("asked")
        assertEquals("Waiting for approval", arrivals().look().onTheWay.single().words)
        ask("approved", ""","step":{"kind":"searching"}""")
        assertEquals("Looking for a copy", arrivals().look().onTheWay.single().words)
        ask("approved", ""","step":{"kind":"downloading"},"download":{"phase":"downloading","downloads":1,"progress":0.437,"eta":700}""")
        val way = arrivals().look().onTheWay.single()
        assertEquals("Downloading  ·  43%  ·  12 min left", way.words)
        assertEquals("movie/51876", way.key)
        assertTrue(way.moving); assertTrue(arrivals().waiting)
        ask("available")
        // Another start of the app: what was open is remembered.
        val look = arrivals().look()
        assertEquals(listOf(Arrived("movie/51876", "Limitless", Arrived.Kind.READY)), look.arrived)
        assertTrue(look.onTheWay.isEmpty())
        assertFalse(arrivals().waiting)
        assertTrue(arrivals().look().arrived.isEmpty())
    }

    @Test fun whatWasThereBeforeIsNoNews() = runBlocking {
        ask("available")
        assertTrue(arrivals().look().arrived.isEmpty())
    }

    @Test fun anotherServersRequestWithTheSameNumberIsNoNews() = runBlocking {
        server.on("GET asks", """{"asks":[{"id":4,"kind":"show","tmdb_id":"1","name":"Other","state":"approved"}]}""")
        arrivals().look()
        ask("available")
        assertTrue(arrivals().look().arrived.isEmpty())
    }

    @Test fun turnedDownIsToldAndMusicIsLeftOut() = runBlocking {
        ask("asked"); arrivals().look()
        ask("turned_down")
        assertEquals(Arrived.Kind.TURNED_DOWN, arrivals().look().arrived.single().kind)
        server.on("GET asks", """{"asks":[{"id":9,"kind":"artist","name":"Someone","state":"approved"}]}""")
        assertTrue(arrivals().look().onTheWay.isEmpty())
    }

    @Test fun everyStageHasItsWords() = runBlocking {
        suspend fun words(more: String): String { ask("approved", more); return arrivals().look().onTheWay.single().words }
        fun phase(p: String) = ""","download":{"phase":"$p","progress":0.5}"""
        assertEquals("Getting started", words(""))
        assertEquals("Waiting to download", words(phase("waiting")))
        assertEquals("Download is stuck  ·  50%", words(phase("stalled")))
        assertEquals("Download is paused  ·  50%", words(phase("paused")))
        assertEquals("Almost ready", words(phase("importing")))
        assertEquals("Almost ready", words(phase("waiting_to_import")))
        assertEquals("Needs a decision in HolyArrs", words(phase("import_refused")))
        assertEquals("Not out yet", words(""","step":{"kind":"not_out"}"""))
        assertEquals("No copy found yet. HolyArrs keeps looking", words(""","step":{"kind":"waiting"}"""))
        assertEquals("1 min left", HolyArrsArrivals.timeLeft(20))
        assertEquals("1 h 5 min left", HolyArrsArrivals.timeLeft(3_900))
        assertEquals("more than a day left", HolyArrsArrivals.timeLeft(200_000))
    }

    private fun slot(state: String, file: Int, download: String = "") =
        server.on("GET titles/8", """{"slots":[{"id":3,"state":"$state","file":{"ID":$file}$download}]}""")
    private val old = Copy(8, null, 1, 3, "in_library", 20, "Old", 1, false)

    @Test fun aNewCopyIsFollowedUntilTheFileChanges() = runBlocking {
        server.on("GET asks", """{"asks":[]}""")
        arrivals().expect(old, "movie/51876", "Limitless", null)
        slot("in_library", 20)
        assertEquals("Getting started", arrivals().look().onTheWay.single().words)
        slot("downloading", 20, ""","download":{"id":5,"active":true,"state":"downloading","progress":0.1,"eta":60}""")
        val way = arrivals().look().onTheWay.single()
        assertEquals("Downloading  ·  10%  ·  1 min left", way.words); assertTrue(way.copy)
        slot("importing", 20, ""","download":{"id":5,"active":true,"state":"finished","progress":1}""")
        assertEquals("Almost ready", arrivals().look().onTheWay.single().words)
        slot("in_library", 21)
        assertEquals(Arrived.Kind.COPY_READY, arrivals().look().arrived.single().kind)
        assertFalse(arrivals().waiting)
    }

    @Test fun aCopyThatNeverComesIsToldToo() = runBlocking {
        server.on("GET asks", """{"asks":[]}""")
        arrivals().expect(old, "movie/51876", "Limitless", null)
        slot("in_library", 20)
        time = 11 * 60_000
        assertEquals(Arrived.Kind.COPY_FAILED, arrivals().look().arrived.single().kind)
        assertFalse(arrivals().waiting)
    }

    @Test fun anEpisodesCopyIsFoundInItsSeason() = runBlocking {
        server.on("GET asks", """{"asks":[]}""")
        arrivals().expect(old, "tv/7", "Show  S1 E2", 1)
        server.on("GET titles/8/episodes", """{"episodes":[{"slots":[{"id":2,"file":{"ID":20}}]},{"slots":[{"id":3,"state":"in_library","file":{"ID":44}}]}]}""")
        assertEquals("tv/7", arrivals().look().arrived.single().key)
        assertTrue("season=1" in server.sent("GET titles/8/episodes").single().url)
    }

    @Test fun whatEndedLatelyIsKeptForTwoWeeks() = runBlocking {
        time = 1_798_500_000_000 // 2026-12-28
        ask("available", ""","available_at":"2026-12-27T19:57:59.252076871Z"""" )
        assertEquals(Arrived.Kind.READY, arrivals().look().recent.single().what.kind)
        ask("available", ""","available_at":"2026-12-01T10:00:00Z"""")
        assertTrue(arrivals().look().recent.isEmpty())
        server.on("GET asks", """{"asks":[]}""")
        arrivals().refused("movie/51876", "Limitless", "No downloader is set up")
        assertEquals("The new copy wasn't requested: No downloader is set up", arrivals().look().recent.single().what.text)
        assertFalse("nothing to wait for", arrivals().waiting)
        // Chosen again, and this time it comes.
        arrivals().expect(old, "movie/51876", "Limitless", null)
        slot("in_library", 21)
        assertEquals(listOf(Arrived.Kind.COPY_READY), arrivals().look().recent.map { it.what.kind })
        assertEquals("and stays", 1, arrivals().look().recent.size)
        time += 15 * 24 * 60 * 60_000L
        assertTrue(arrivals().look().recent.isEmpty())
    }

    @Test fun everyRunningDownloadIsListedWithItsTitle() = runBlocking {
        server.on("GET titles/8", """{"id":8,"ids":{"tmdb":"51876"}}""")
        server.on("GET titles/9", """{"id":9,"ids":{"tmdb":"7"}}""")
        server.on("GET downloads/view", """{"downloads":[
            {"id":1,"kind":"movie","title_id":8,"title":"Limitless","phase":"downloading","progress":0.25,"eta":60},
            {"id":2,"kind":"show","title_id":9,"title":"Show","covers":"S01E02","phase":"waiting"},
            {"id":5,"kind":"movie","title_id":8,"title":"Limitless 2","phase":"downloading","progress":0,"speed":0,"seeds":0,"peers":0},
            {"id":3,"kind":"movie","title_id":8,"title":"Limitless","phase":"done"},
            {"id":4,"kind":"artist","title_id":5,"title":"Someone","phase":"downloading"},
            {"id":0,"kind":"movie","title":"From outside","phase":"downloading"}]}""")
        val a = arrivals()
        val all = a.downloads(false)
        assertEquals(listOf("movie/51876", "tv/7", "movie/51876"), all.map { it.key })
        assertEquals(listOf("Limitless", "Show  S01E02", "Limitless 2"), all.map { it.name })
        assertEquals("Downloading  ·  25%  ·  1 min left", all.first().words)
        assertEquals("Nobody to get it from right now  ·  0%", all.last().words)
        a.downloads(false)
        assertEquals("a title is looked up once", 1, server.sent("GET titles/8").size)
    }

    @Test fun aServerThatDoesNotAnswerForgetsNothing() = runBlocking {
        ask("approved"); arrivals().look()
        server.on("GET asks", """{"error":"busy"}""", 503)
        assertTrue(runCatching { arrivals().look() }.isFailure)
        assertTrue(arrivals().waiting)
    }
}
