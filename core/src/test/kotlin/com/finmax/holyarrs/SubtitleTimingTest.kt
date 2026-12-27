package com.finmax.holyarrs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SubtitleTimingTest {
    private val server = FakeServer()
    private val client = HolyArrsClient(server, Vault()) { "http://tv.test" }
    private val subs = HolyArrsSubtitles(client)
    private val path = "/movies-local/Film (2020)/Film.en.srt"

    private fun rows(vararg rows: String) = server.on("GET titles/50/subtitles", """{"wishes":[],"files":[{"file_id":1,"subtitles":[${rows.joinToString(",")}]}]}""")
    private fun row(id: Int, origin: String = "fetched", name: String = "Film.en.srt", state: String = "present") =
        """{"ID":$id,"origin":"$origin","place":"beside","state":"$state","relative_path":"Film (2020)/$name"}"""

    @Before fun ready() = runBlocking {
        server.on("POST auth/login", """{"name":"Ana","csrf":"c1"}""", cookies = listOf("holyarrs_session=s1"))
        server.on("GET auth/me", """{"name":"Ana","role":"admin","perms":["manage_library"]}""")
        client.signIn(SignInWay.HOLYARRS, "ana", "pw", "finmax")
        server.on("GET metadata/movie/5", """{"title_id":50}""")
        rows(row(7), row(8, name = "Film.ro.srt"), row(6, state = "replaced"))
    }

    private fun find() = runBlocking { subs.find(true, 5, path) }

    @Test fun findsTheFileByNameAndSaysWhoseItIs() {
        assertEquals(7, find()!!.id)
        assertTrue(find()!!.ours)
        rows(row(7, origin = "found")); assertFalse(find()!!.ours)
        rows(row(7, origin = "by_hand")); assertTrue(find()!!.ours)
        rows(row(7), row(9)); assertNull(find()) // two with one name
        rows(); assertNull(find())
    }

    @Test fun savesDelayAndDriftAndUndoesTheNewFile() = runBlocking {
        server.on("POST subtitles/7/sync", """{"ID":12,"origin":"fetched"}""")
        val saved = subs.save(find()!!, -1500, 1.0)
        assertEquals("""{"offset_ms":-1500}""", server.sent("POST subtitles/7/sync").single().body)
        assertEquals(12, saved.id)
        server.on("POST subtitles/12/sync/undo", """{"ID":13,"origin":"fetched"}""")
        assertEquals(13, subs.undo(saved).id)
        subs.save(find()!!, 200, 1.25)
        assertEquals("""{"offset_ms":200,"from_fps":125.0,"to_fps":100}""", server.sent("POST subtitles/7/sync").last().body)
    }

    /** HolyArrs' arithmetic (subtext/timing.go, Fix.scale): int64(t * from / to + 0.5) + offset. */
    @Test fun bothSidesPutALineAtTheSameTime() {
        for (scale in listOf(1.0, 25 / 23.976, 23.976 / 25, 24 / 23.976, 1.0371)) for (offset in listOf(-42_300L, 0L, 1_250L))
            for (t in listOf(0L, 61_234L, 3_599_999L, 9_876_543L)) {
                val holyArrs = (t.toDouble() * (scale * 100) / 100 + 0.5).toLong() + offset
                val finmax = Math.round(t * scale) + offset
                assertTrue("$t × $scale + $offset", kotlin.math.abs(holyArrs - finmax) <= 1)
            }
    }

    @Test fun aLostAnswerIsCheckedSoAFixIsNeverAppliedTwice() = runBlocking {
        val file = find()!!
        server.routes["POST subtitles/7/sync"] = { rows(row(12)); throw RuntimeException("timeout") }
        assertEquals(12, subs.save(file, 500, 1.0).id)
        server.routes["POST subtitles/7/sync"] = { rows(row(7)); throw RuntimeException("timeout") }
        try { subs.save(file, 500, 1.0); fail() } catch (e: RuntimeException) { assertEquals("timeout", e.message) }
    }

    @Test fun aRefusalIsShownAsHolyArrsPutsIt() = runBlocking {
        server.on("POST subtitles/7/sync", """{"error":"it is left alone"}""", 409)
        try { subs.save(find()!!, 500, 1.0); fail() } catch (e: HolyArrsError) { assertEquals(409, e.status) }
    }
}
