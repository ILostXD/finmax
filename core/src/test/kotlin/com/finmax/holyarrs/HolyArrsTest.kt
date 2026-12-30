package com.finmax.holyarrs

import com.finmax.data.SeerrItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

internal class Vault : SecretPort {
    val map = mutableMapOf<String, String>()
    override fun get(name: String) = map[name]
    override fun put(name: String, value: String?) { if (value == null) map.remove(name) else map[name] = value }
}

/** Answers from a table of "METHOD path" to reply, and keeps what was sent. */
internal class FakeServer(val routes: MutableMap<String, (HttpCall) -> HttpReply> = mutableMapOf()) : HttpPort {
    val calls = mutableListOf<HttpCall>()
    fun on(route: String, body: String, status: Int = 200, cookies: List<String> = emptyList()) { routes[route] = { HttpReply(status, body, cookies) } }
    fun sent(route: String) = calls.filter { key(it) == route }
    private fun key(c: HttpCall) = c.method + " " + c.url.substringAfter("/api/v1/").substringBefore('?')
    override suspend fun send(call: HttpCall): HttpReply {
        calls += call
        return routes[key(call)]?.invoke(call) ?: HttpReply(404, """{"error":"no route ${key(call)}"}""")
    }
}

class HolyArrsTest {
    private val vault = Vault()
    private val server = FakeServer()
    private var address = "http://tv.test:6262/"
    private val client = HolyArrsClient(server, vault) { address }

    private fun signInAs(role: String = "owner", tokenStatus: Int = 201) = runBlocking {
        server.on("POST auth/login", """{"name":"Ana","csrf":"c1"}""", cookies = listOf("holyarrs_session_6262=s1; Path=/; HttpOnly"))
        server.on("GET auth/me", """{"name":"Ana","role":"$role","perms":["ask"]}""")
        server.on("POST auth/app-tokens", if (tokenStatus == 201) """{"id":7,"token":"tok"}""" else """{"error":"confirm","code":"reauth"}""", tokenStatus)
        client.signIn(SignInWay.HOLYARRS, "ana", "pw", "finmax") as SignInResult.Done
    }

    // ---- Signing in ----

    @Test fun signInKeepsTokenAndSessionButNeverThePassword() {
        val done = signInAs()
        assertTrue(done.lasting)
        assertTrue(done.account.canManageLibrary)
        assertEquals("tok", vault.map["holyarrs_token"])
        assertEquals("holyarrs_session_6262=s1", vault.map["holyarrs_session"])
        assertFalse(vault.map.values.any { "pw" in it })
        assertEquals("c1", server.sent("POST auth/app-tokens").single().headers["X-CSRF-Token"])
    }

    @Test fun signInWithoutATokenStillWorks() {
        val done = signInAs("member", tokenStatus = 403)
        assertFalse(done.lasting)
        assertFalse(done.account.canManageLibrary)
        assertTrue(client.isSignedIn)
    }

    @Test fun twoFactorAsksForACode() = runBlocking {
        server.on("POST auth/login", """{"two_factor":true,"ticket":"t9"}""")
        val step = client.signIn(SignInWay.HOLYARRS, "ana", "pw", "finmax") as SignInResult.NeedsCode
        assertFalse(client.isSignedIn)
        server.on("POST auth/login/two-factor", """{"name":"Ana","csrf":"c1"}""", cookies = listOf("holyarrs_session=s1; Path=/"))
        server.on("GET auth/me", """{"name":"Ana","role":"member","perms":[]}""")
        client.enterCode(step, "123456", "finmax")
        assertTrue(""""ticket":"t9"""" in server.sent("POST auth/login/two-factor").single().body!!)
        assertTrue(client.isSignedIn)
    }

    @Test fun wrongPasswordSaysSoInHolyArrsWords() = runBlocking {
        server.on("POST auth/login", """{"error":"wrong name or password"}""", 401)
        try { client.signIn(SignInWay.HOLYARRS, "ana", "no", "finmax"); fail() } catch (e: HolyArrsError) { assertEquals("Wrong name or password", e.message) }
    }

    @Test fun credentialsNeverGoToAnotherServer() = runBlocking {
        signInAs()
        address = "http://elsewhere.test"
        assertFalse(client.isSignedIn)
        val before = server.calls.size
        try { client.get("discover"); fail() } catch (_: HolyArrsSignedOut) {}
        assertEquals(before, server.calls.size)
    }

    // ---- Which credential goes where ----

    @Test fun everydayCallsUseTheTokenAndLibraryWorkTheSession() = runBlocking {
        signInAs()
        server.on("GET discover", "{}")
        server.on("POST titles/3/search", "{}", 202)
        client.get("discover")
        client.post("titles/3/search", manager = true)
        assertEquals("Bearer tok", server.sent("GET discover").single().headers["Authorization"])
        assertNull(server.sent("GET discover").single().headers["Cookie"])
        assertEquals("holyarrs_session_6262=s1", server.sent("POST titles/3/search").single().headers["Cookie"])
    }

    @Test fun aRemovedTokenFallsBackToTheSession() = runBlocking {
        signInAs()
        server.routes["GET discover"] = { if ("Authorization" in it.headers) HttpReply(401, "{}") else HttpReply(200, """{"title":"ok"}""") }
        assertEquals("ok", client.get("discover").str("title"))
        assertNull(vault.map["holyarrs_token"])
    }

    @Test fun anEndedSessionLeavesTheTokenWorking() = runBlocking {
        signInAs()
        server.on("POST titles/3/search", "{}", 401)
        server.on("GET discover", "{}")
        try { client.post("titles/3/search", manager = true); fail() } catch (_: HolyArrsSignedOut) {}
        assertFalse(client.hasSession)
        client.get("discover")
        assertTrue(client.isSignedIn)
    }

    @Test fun theRotatedSessionIsKept() = runBlocking {
        signInAs(tokenStatus = 403)
        // The old-name cookie is cleared in the same answer and must not win.
        server.on("GET discover", "{}", cookies = listOf("holyarrs_session=; Max-Age=0", "holyarrs_session_6262=s2; Path=/"))
        client.get("discover")
        assertEquals("holyarrs_session_6262=s2", vault.map["holyarrs_session"])
    }

    @Test fun aNewRoleCountsWithoutSigningInAgain() = runBlocking {
        signInAs("member")
        assertFalse(client.account!!.canManageLibrary)
        server.on("GET auth/me", """{"name":"Ana","role":"admin","perms":["ask","manage_library"]}""")
        client.refresh()
        assertTrue(client.account!!.canManageLibrary)
    }

    @Test fun signOutForgetsEverythingEvenIfTheServerIsGone() = runBlocking {
        signInAs()
        server.routes.clear()
        client.signOut()
        assertTrue(vault.map.isEmpty())
    }

    // ---- Discover ----

    private val lib = mapOf("movie/1" to "jf-1", "tv/9" to "jf-9")
    private val discover = HolyArrsDiscover(client, { true }) { lib }
    private fun show(id: Int) = SeerrItem(id, "tv", "Show", "", null, null, null, null, 1)

    @Test fun onlyJellyfinSaysATitleIsHere() = runBlocking {
        signInAs()
        server.on("GET discover", """{"items":[
            {"tmdb_id":"1","kind":"movie","name":"Here","poster":"https://image.tmdb.org/t/p/w500/a.jpg","in_library":true,"title_id":4,"ask":null},
            {"tmdb_id":"2","kind":"movie","name":"Tracked, no file","in_library":true,"title_id":5,"ask":null},
            {"tmdb_id":"3","kind":"show","name":"Waiting","in_library":false,"ask":{"id":8,"state":"asked","mine":true}},
            {"tmdb_id":"4","kind":"movie","name":"New","year":2026,"in_library":false,"ask":null}]}""")
        val got = discover.trending().items
        assertEquals(listOf(5, 3, 2, 1), got.map { it.status })
        assertEquals("jf-1", got[0].jellyfinId)
        assertEquals("https://image.tmdb.org/t/p/w342/a.jpg", got[0].poster)
        assertEquals("tv/3", got[2].key)
    }

    @Test fun pagingFollowsHolyArrsOwnNextPage() = runBlocking {
        signInAs()
        server.routes["GET explore/catalog"] = { HttpReply(200, if (it.url.endsWith("page=1")) """{"items":[],"next":4}""" else """{"items":[],"next":0}""") }
        assertTrue(discover.popularMovies(1).hasMore)
        assertFalse(discover.popularMovies(2).hasMore)
        assertTrue(server.sent("GET explore/catalog").last().url.endsWith("type=movies&page=4"))
    }

    @Test fun seasonsShowWhatIsHereAndWhatIsAskedFor() = runBlocking {
        signInAs()
        server.on("GET metadata/show/9", """{"tmdb_id":"9","kind":"show","name":"Show","title_id":6,"ask":{"id":2,"state":"asked","mine":true,"seasons":[3]},
            "seasons":[{"number":0,"episode_count":2},{"number":1,"episode_count":8},{"number":2,"episode_count":8},{"number":3,"episode_count":8},{"number":4,"episode_count":8}],
            "people":[{"name":"A","role":"actor","character":"B","id":"11"},{"name":"D","role":"director"}]}""")
        server.on("GET titles/6/seasons", """{"seasons":[{"number":1,"aired":8,"in_library":8},{"number":2,"aired":8,"in_library":3}]}""")
        val d = discover.details(show(9))
        assertEquals(listOf(1 to 5, 2 to 4, 3 to 2, 4 to 1), d.seasons.map { it.number to it.status })
        assertEquals(4, d.status) // here, but season 4 can still be asked for
        assertEquals(2, d.requestId)
        assertEquals("D", d.director)
        assertEquals(listOf("A"), d.cast.map { it.name })
    }

    @Test fun aTitlesPageBringsWhatAPersonsListLeavesOut() = runBlocking {
        signInAs()
        server.on("GET metadata/movie/3", """{"tmdb_id":"3","kind":"movie","name":"M","overview":"What it is about.","score":6.8}""")
        server.on("GET metadata/movie/4", """{"tmdb_id":"4","kind":"movie","name":"N"}""")
        fun bare(id: Int) = SeerrItem(id, "movie", "M", "", null, null, null, null, 1)
        assertEquals("What it is about." to 6.8, discover.details(bare(3)).let { it.overview to it.rating })
        assertEquals(null to null, discover.details(bare(4)).let { it.overview to it.rating })
    }

    @Test fun aTitleBringsItsLogoAndTrailer() = runBlocking {
        signInAs()
        fun film(id: Int) = SeerrItem(id, "movie", "M", "", null, null, null, null, 1)
        server.on("GET metadata/movie/3", """{"tmdb_id":"3","kind":"movie","name":"M","logo":"https://image.tmdb.org/t/p/w500/l.png"}""")
        server.on("GET metadata/movie/4", """{"tmdb_id":"4","kind":"movie","name":"N"}""")
        assertEquals("https://image.tmdb.org/t/p/w500/l.png", discover.details(film(3)).logo)
        assertNull(discover.details(film(4)).logo)
        server.on("GET trailer/movie/3", """{"type":"hls","url":"https://video.test/a.m3u8","proxy_url":"/api/v1/trailer/stream/x/manifest.m3u8"}""")
        val (direct, passedOn) = discover.trailer(film(3))
        // Whoever is behind the trailer's own address must not see the sign-in.
        assertEquals("https://video.test/a.m3u8" to emptyMap<String, String>(), direct.url to direct.headers)
        assertEquals("http://tv.test:6262/api/v1/trailer/stream/x/manifest.m3u8" to mapOf("Authorization" to "Bearer tok"), passedOn.url to passedOn.headers)
        server.on("GET trailer/movie/4", """{"type":"hls","url":"http://video.test/a.m3u8","proxy_url":"//elsewhere.test/x"}""")
        assertTrue("nothing unsafe, and the sign-in goes nowhere else", discover.trailer(film(4)).isEmpty())
    }

    @Test fun aTitleBringsItsRottenTomatoesScore() = runBlocking {
        signInAs()
        server.on("GET extras/movie/3", """{"scores":[{"source":"imdb","value":8.1,"max":10,"votes":5000},{"source":"rt_audience","value":60,"max":100,"votes":900},{"source":"rt_critics","value":93,"max":100,"votes":80}]}""")
        server.on("GET extras/show/5", """{"scores":[]}""")
        assertEquals(93, discover.critics(SeerrItem(3, "movie", "M", "", null, null, null, null, 1)))
        assertNull(discover.critics(show(5)))
    }

    @Test fun aForeignTitleBringsTheLogoOfItsOwnLanguage() = runBlocking {
        signInAs()
        fun foreign(id: Int, language: String, original: String) {
            server.routes["GET metadata/show/$id"] = { call ->
                val logo = if (call.headers["Accept-Language"] == language) ""","logo":"https://image.tmdb.org/t/p/w500/$language.png"""" else ""
                HttpReply(200, """{"tmdb_id":"$id","kind":"show","name":"S","original_language":"$language","original_title":"$original"$logo}""", emptyList())
            }
        }
        foreign(5, "tr", "Eşref Tek")
        foreign(6, "ja", "サザエさん")
        assertEquals("/tr.png", discover.details(show(5)).logoPath)
        assertNull("a name nobody here can read stays text", discover.details(show(6)).logoPath)
        assertEquals(1, server.sent("GET metadata/show/6").size)
    }

    @Test fun anApprovedAskCannotBeTakenBack() = runBlocking {
        signInAs()
        server.on("GET metadata/movie/3", """{"tmdb_id":"3","kind":"movie","name":"M","ask":{"id":2,"state":"approved","mine":true}}""")
        val d = discover.details(SeerrItem(3, "movie", "M", "", null, null, null, null, 1))
        assertEquals(3, d.status)
        assertNull(d.requestId)
    }

    @Test fun askingSendsTheTmdbIdAndSeasons() = runBlocking {
        signInAs()
        server.on("POST asks", """{"ask":{"id":12}}""", 201)
        assertEquals(12, discover.request(show(9), listOf(2, 3)))
        assertEquals("""{"id":"tmdb:9","kind":"show","seasons":[2,3]}""", server.sent("POST asks").single().body)
    }

    @Test fun searchMixesMoviesAndShowsAndSurvivesOneFailing() = runBlocking {
        signInAs()
        server.on("GET titles/lookup", """{"movies":[{"name":"M1","ids":{"tmdb":"21"},"score":7.5},{"name":"M2","ids":{"tmdb":"22"}}]}""")
        server.on("GET shows/lookup", """{"shows":[{"name":"S1","ids":{"tmdb":"31"}},{"name":"No id","ids":{}}]}""")
        assertEquals(listOf("M1", "S1", "M2"), discover.search("a & b").items.map { it.title })
        assertTrue(server.sent("GET titles/lookup").single().url.endsWith("term=a%20%26%20b"))
        server.on("GET shows/lookup", """{"error":"off"}""", 409)
        assertEquals(2, discover.search("x").items.size)
    }

    @Test fun aPersonsPageHasJobNumbersAndParts() = runBlocking {
        signInAs()
        server.on("GET people/77", """{"person":{"id":77,"name":"Teo","department":"Acting","birthday":"1986-07-10","biography":"Words."},
            "stats":{"films":42,"shows":12,"first_year":1996},"movies":[{"ids":{"tmdb":5},"title":"Low Tide","characters":["Elias"]}]}""")
        val who = discover.person(77)
        assertEquals("Acting", who.department)
        assertEquals("42 movies  ·  12 shows  ·  since 1996", who.career!!.line)
        assertEquals("Elias", discover.credits(77).single().role)
    }
}
