package com.finmax.holyarrs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class CleanupTest {
    private val server = FakeServer()
    private val client = HolyArrsClient(server, Vault()) { "http://tv.test" }
    private val cleanup = HolyArrsCleanup(client)
    private val file = """{"file_id":1,"path":"/movies/Film (2020)/Film.mkv"}"""

    @Before fun ready() = runBlocking {
        server.on("POST auth/login", """{"name":"Ana","csrf":"c1"}""", cookies = listOf("holyarrs_session=s1"))
        server.on("GET auth/me", """{"name":"Ana","role":"admin","perms":["manage_library"]}""")
        client.signIn(SignInWay.HOLYARRS, "ana", "pw", "finmax")
        server.on("GET metadata/movie/5", """{"title_id":50}""")
        server.on("GET metadata/show/6", """{"title_id":60}""")
        server.on("GET titles/50/keep", """{"keep":false}""")
        server.on("GET titles/60/keep", """{"keep":false}""")
        server.on("GET titles/60/seasons", """{"seasons":[{"number":1,"not_out_yet":0},{"number":2,"not_out_yet":3}]}""")
        plan(file)
    }

    private fun plan(held: String, more: String = "") {
        for (id in listOf(50, 60)) server.on("POST titles/$id/delete", """{"name":"Film","held":[$held],"holding_days":7$more}""")
    }
    private fun movie(others: List<OtherViewer>? = emptyList(), files: List<MediaFile> = listOf(MediaFile("/movies-local/Film (2020)/Film.mkv", 14_200_000_000), MediaFile("/cloud/Other.mkv", 9))) =
        runBlocking { cleanup.offer(true, 5, CleanupScope(null), files, others) }
    private fun applied() = server.sent("POST titles/50/delete").filter { """"apply":true""" in it.body!! }

    // ---- What to offer ----

    @Test fun anOfferOnlyPreviews() {
        val o = movie()!!
        assertEquals("14.2 GB", o.size) // only the copy HolyArrs would take
        assertNull(o.warning)
        assertTrue("7 days" in o.afterwards)
        assertTrue(applied().isEmpty())
        assertTrue(""""apply":false""" in server.sent("POST titles/50/delete").single().body!!)
    }

    @Test fun nothingIsOfferedForKeptProtectedOrForeignFiles() {
        server.on("GET titles/50/keep", """{"keep":true}"""); assertNull(movie())
        server.on("GET titles/50/keep", """{"keep":false}""")
        plan(""); assertNull(movie())
        plan(file, ""","protected":[$file],"skipped":true"""); assertNull(movie())
        server.on("GET metadata/movie/5", """{"name":"not in HolyArrs"}"""); assertNull(movie())
    }

    @Test fun aSeasonStillComingOutIsLeftAlone() = runBlocking {
        assertNull(cleanup.offer(false, 6, CleanupScope(2), emptyList(), emptyList()))
        assertNull(cleanup.offer(false, 6, CleanupScope(null), emptyList(), emptyList()))
        assertEquals("Film, season 1", cleanup.offer(false, 6, CleanupScope(1), emptyList(), emptyList())!!.what)
        assertTrue(""""season":1""" in server.sent("POST titles/60/delete").single().body!!)
    }

    @Test fun aPermanentDeleteSaysSo() {
        plan(file, ""","delete_at_once":true""")
        assertTrue("can't be undone" in movie()!!.afterwards)
    }

    // ---- Deleting ----

    @Test fun deleteDoesWhatWasShown() = runBlocking {
        cleanup.delete(movie()!!)
        assertEquals("""{"delete_files":true,"apply":true}""", applied().single().body)
    }

    @Test fun deleteStopsWhenTheFilesChanged() = runBlocking {
        val o = movie()!!
        plan("""$file,{"path":"/movies/Film (2020)/Film 4K.mkv"}""")
        try { cleanup.delete(o); fail() } catch (_: CleanupChanged) {}
        assertTrue(applied().isEmpty())
    }

    @Test fun undoRestoresExactlyWhatWasDeleted() = runBlocking {
        plan("""$file,{"file_id":2,"path":"/movies/Film (2020)/b.mkv","deleted":true}""")
        val ids = cleanup.delete(movie()!!)
        assertEquals(listOf(1), ids) // one that is gone for good can't come back
        server.on("POST holding/restore", """{"results":[{"id":1,"result":"restored"}]}""")
        cleanup.restore(ids)
        assertEquals("""{"ids":[1]}""", server.sent("POST holding/restore").single().body)
        server.on("POST holding/restore", """{"results":[{"id":1,"result":"a file is already at x"}]}""")
        try { cleanup.restore(ids); fail() } catch (e: RestoreFailed) { assertTrue("already at x" in e.message!!) }
    }

    // ---- Other people ----

    @Test fun namesWhoStillHasItToWatch() {
        val o = movie(listOf(OtherViewer("Mum", Progress.STARTED), OtherViewer("Dad", Progress.NOT_STARTED), OtherViewer("Sam", Progress.NOT_STARTED), OtherViewer("Al", Progress.FINISHED)))!!
        assertEquals("Mum started this and hasn't finished. Dad and Sam haven't watched this.", o.warning)
    }

    @Test fun unknownIsNeverShownAsNobody() {
        assertTrue("can't tell" in movie(null)!!.warning!!)
        server.on("GET library/watched-cleanup", """{"enabled":false,"found":[]}""")
        assertTrue("can't tell" in movie(null)!!.warning!!)
        server.on("GET library/watched-cleanup", """{"enabled":true,"found":[{"id":50}]}""")
        assertNull(movie(null)!!.warning)
    }

    // ---- When a season or show is done ----

    private fun eps(vararg e: Triple<Int, Int, Boolean>) = e.map { WatchedEpisode(it.first, it.second, it.third) }

    @Test fun theLastEpisodeCompletesASeasonOrTheShow() {
        val s1 = arrayOf(Triple(1, 1, true), Triple(1, 2, true))
        assertEquals(CleanupScope(1), HolyArrsCleanup.completed(eps(*s1, Triple(2, 1, false)), 1, 2, true))
        assertEquals(CleanupScope(1), HolyArrsCleanup.completed(eps(*s1), 1, 2, showEnded = false))
        assertEquals(CleanupScope(null), HolyArrsCleanup.completed(eps(*s1, Triple(0, 1, false)), 1, 2, true)) // an unwatched special
        assertNull(HolyArrsCleanup.completed(eps(*s1), 1, 1, true)) // not the last one
        assertNull(HolyArrsCleanup.completed(eps(Triple(1, 1, false), Triple(1, 2, true)), 1, 2, true)) // skipped one
        assertNull(HolyArrsCleanup.completed(eps(Triple(0, 1, true)), 0, 1, true))
    }

    @Test fun progressAndSizes() {
        assertEquals(Progress.FINISHED, HolyArrsCleanup.progress(listOf(true, true), false))
        assertEquals(Progress.STARTED, HolyArrsCleanup.progress(listOf(true, false), false))
        assertEquals(Progress.STARTED, HolyArrsCleanup.progress(listOf(false), true))
        assertEquals(Progress.NOT_STARTED, HolyArrsCleanup.progress(emptyList(), false))
        assertEquals(listOf("700 MB", "2 GB", "14.3 GB", "120 GB"), listOf(700_000_000L, 2_000_000_000, 14_260_000_000, 120_400_000_000).map(::readableSize))
        assertFalse(readableSize(1).startsWith("0"))
    }
}
