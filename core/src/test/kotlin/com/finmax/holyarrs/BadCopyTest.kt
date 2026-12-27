package com.finmax.holyarrs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class BadCopyTest {
    private val server = FakeServer()
    private val client = HolyArrsClient(server, Vault()) { "http://tv.test" }
    private val copies = HolyArrsBadCopy(client)
    private val path = "/movies/Film (2020)/Film.2020.1080p.WEB-GRP.mkv"
    private val tooGood = """{"code":"better.good_enough_already","effect":"fail","text":"the current file is already good enough"}"""

    private fun file(protected: Boolean = false) =
        """{"ID":4,"RelativePath":"Film (2020)/Film.2020.1080p.WEB-GRP.mkv","ReleaseName":"Film.2020.1080p.WEB-GRP","Size":4000000000,"Protected":$protected}"""
    private fun movie(state: String = "in_library", file: String = file()) =
        server.on("GET titles/50", """{"id":50,"slots":[{"id":8,"version_id":3,"state":"better_wanted"},{"id":9,"version_id":2,"state":"$state","file":$file}]}""")
    private fun release(id: Int, name: String, reasons: String = tooGood, extra: String = "", size: Long = 5_000_000_000) =
        """{"id":$id,"name":"$name","size":$size,"seeders":12,"slot_id":9,"state":"refused","needs_force":true,"source_name":"Site","reasons":[$reasons]$extra}"""
    private fun found(vararg r: String) = server.on("GET titles/50/releases", """{"releases":[${r.joinToString(",")}]}""")

    @Before fun ready() = runBlocking {
        server.on("POST auth/login", """{"name":"Ana","csrf":"c1"}""", cookies = listOf("holyarrs_session=s1"))
        server.on("GET auth/me", """{"name":"Ana","role":"admin","perms":["manage_library"]}""")
        client.signIn(SignInWay.HOLYARRS, "ana", "pw", "finmax")
        server.on("GET metadata/movie/5", """{"title_id":50}""")
        server.on("GET metadata/show/6", """{"title_id":60}""")
        movie()
        server.on("POST titles/50/search", """{"job_ids":[77]}""", 202)
        server.on("GET jobs/77", """{"ID":77,"State":"done","Error":null}""")
        server.on("POST releases/2/choose", """{"release_id":2,"slot_id":9}""")
        server.on("POST releases/1/turn-down", """{"id":1}""")
    }

    private fun find() = runBlocking { copies.find(true, 5, null, null, path)!! }
    private fun search() = runBlocking { copies.search(find()) }

    @Test fun reportsTheRightCopy() = runBlocking {
        server.on("POST reports", """{"report":{"id":1}}""", 201)
        copies.report(find(), ProblemKind.WONT_PLAY, " at 0:10:00 ")
        assertEquals("""{"title_id":50,"kind":"wont_play","version_id":2,"note":"at 0:10:00"}""", server.sent("POST reports").single().body)
        copies.report(find(), ProblemKind.OTHER, "x".repeat(900))
        assertTrue(server.sent("POST reports").last().body!!.contains("\"" + "x".repeat(500) + "\""))
        server.on("GET metadata/movie/5", "{}")
        assertNull(copies.find(true, 5, null, null, path))
    }

    @Test fun findsAnEpisodeByFileThenByNumber() = runBlocking {
        server.on("GET titles/60/episodes", """{"episodes":[
            {"id":21,"episode":1,"slots":[{"id":31,"version_id":2,"state":"in_library","file":{"ID":5,"RelativePath":"Show/a.mkv"}}]},
            {"id":22,"episode":2,"slots":[{"id":32,"version_id":2,"state":"in_library","file":{"ID":6,"RelativePath":"Show/b.mkv"}}]}]}""")
        assertEquals(21, copies.find(false, 6, 1, 2, "/tv/Show/a.mkv")!!.itemId)
        val byNumber = copies.find(false, 6, 1, 2, "/tv/Show/c.mkv")!!
        assertEquals(22, byNumber.itemId)
        assertNotNull(byNumber.stuck) // not a file HolyArrs manages: report only
        assertNull(copies.find(false, 6, null, null, null)!!.itemId)
    }

    @Test fun offersOnlyWhatIsSafeToForce() {
        val fail = { code: String -> """{"code":"$code","effect":"fail","text":"no"}""" }
        found(
            release(1, "Film 2020 1080p WEB GRP"), release(10, "Renamed", size = 4_000_100_000),
            release(2, "Film.2020.1080p.BluRay-NEW"), release(3, "Lower", fail("better.lower_step")), release(4, "Virus", "$tooGood,${fail("hard.safety")}"),
            release(5, "Pack", extra = ""","slot_ids":[9,10]"""), release(6, "No reason", ""), release(7, "Better").replace("better.good_enough_already", "better.not_better"),
        )
        val r = search()
        assertEquals(listOf(2, 7), r.options.map { it.id })
        assertEquals(listOf(1, 10), r.current)
        assertEquals("""{"choose":false,"slot_id":9}""", server.sent("POST titles/50/search").single().body)
    }

    @Test fun listsTheBestSeededFirstAndEachReleaseOnce() {
        fun seeded(id: Int, name: String, n: Int) = release(id, name).replace("\"seeders\":12", "\"seeders\":$n")
        found(seeded(2, "One", 1), seeded(3, "Two.A", 20), seeded(4, "Two A", 50), seeded(5, "Dead", 0))
        assertEquals(listOf(4, 2), search().options.map { it.id })
    }

    @Test fun replacesFirstAndTurnsTheOldOneDownAfter() = runBlocking {
        found(release(1, "Film.2020.1080p.WEB-GRP"), release(2, "New"))
        val r = search()
        server.routes["POST releases/2/choose"] = {
            if ("force" in it.body!!) HttpReply(200, """{"release_id":2}""") else HttpReply(409, """{"error":"x","needs_force":true,"reasons":["the current file is already good enough"]}""")
        }
        copies.replace(find(), r, r.options.single())
        assertEquals(listOf("""{"slot_id":9}""", """{"slot_id":9,"force":true}"""), server.sent("POST releases/2/choose").map { it.body })
        assertTrue(server.calls.last().url.endsWith("releases/1/turn-down"))
    }

    @Test fun neverForcesPastAnotherReasonAndThenChangesNothing() = runBlocking {
        found(release(1, "Film.2020.1080p.WEB-GRP"), release(2, "New"))
        val r = search()
        server.on("POST releases/2/choose", """{"error":"refused","needs_force":true,"reasons":["the current file is already good enough","its files were a program when it was downloaded before"]}""", 409)
        try { copies.replace(find(), r, r.options.single()); fail() } catch (e: HolyArrsError) { assertEquals(409, e.status) }
        assertEquals(1, server.sent("POST releases/2/choose").size)
        assertTrue(server.sent("POST releases/1/turn-down").isEmpty())
    }

    @Test fun saysWhyItCantBeReplaced() {
        assertNull(find().stuck)
        movie("downloading"); assertTrue("already" in find().stuck!!)
        movie(file = file(protected = true)); assertTrue("protected" in find().stuck!!)
        try { search(); fail() } catch (e: ReplaceFailed) { assertTrue(server.sent("POST titles/50/search").isEmpty()) }
        movie(); server.on("GET jobs/77", """{"State":"failed","Error":{"code":"x","message":"no source answered"}}""")
        try { search(); fail() } catch (e: ReplaceFailed) { assertEquals("no source answered", e.message) }
    }

    @Test fun stopsAReplacementThatIsStillDownloading() = runBlocking {
        assertNull(find().coming)
        fun slot(active: Boolean) = server.on("GET titles/50", """{"id":50,"slots":[{"id":9,"version_id":2,"state":"downloading","file":${file()},
            "active_download_id":7,"download":{"id":7,"state":"downloading","progress":0.018,"seeds":2,"active":$active}}]}""")
        slot(active = false); assertNull(find().coming) // importing: too late to stop
        slot(active = true)
        val coming = find().coming!!
        assertEquals(2, coming.seeders); assertEquals(0.018, coming.progress, 0.0)
        server.on("POST downloads/7/remove", """{"id":7}""")
        copies.stop(coming)
        assertEquals("""{"delete_files":true,"turn_down":true,"search_again":false}""", server.sent("POST downloads/7/remove").single().body)
    }

    @Test fun theNoteSaysWhere() {
        assertEquals("S01E02, 1:02:03, a.mkv", HolyArrsBadCopy.note(3_723_900, 1, 2, "/tv/a.mkv"))
        assertEquals("a.mkv", HolyArrsBadCopy.note(0, null, null, "/tv/a.mkv"))
        assertEquals("", HolyArrsBadCopy.note(null, null, null, null))
    }
}
