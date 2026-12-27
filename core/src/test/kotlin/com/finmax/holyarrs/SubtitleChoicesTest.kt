package com.finmax.holyarrs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SubtitleChoicesTest {
    private val server = FakeServer()
    private val client = HolyArrsClient(server, Vault()) { "http://tv.test" }
    private val choices = HolyArrsSubtitleChoices(client)

    private fun files(origin: String) = server.on("GET titles/50/subtitles", """{"files":[
        {"file_id":3,"relative_path":"Film (2020)/Other.mkv","subtitles":[]},
        {"file_id":4,"relative_path":"Film (2020)/Film.mkv","subtitles":[{"ID":7,"origin":"$origin","place":"beside","state":"present","relative_path":"Film (2020)/Film.en.srt","site":"subs","site_key":"used"}]}]}""")
    private fun choice(key: String, score: Int, more: String = "", scoreMore: String = "") =
        """{"site":"subs","key":"$key","language":"en","release_names":["Film.$key"],"score":{"total":$score$scoreMore}$more}"""
    private fun offer(vararg c: String, asked: String = "\"subs\"") =
        server.on("POST files/4/subtitles/choices", """{"file_id":4,"sites_asked":[$asked],"outcomes":[{"want":{"language":"en","forced":false},"choices":[${c.joinToString(",")}]}]}""")

    @Before fun ready() = runBlocking {
        server.on("POST auth/login", """{"name":"Ana","csrf":"c1"}""", cookies = listOf("holyarrs_session=s1"))
        server.on("GET auth/me", """{"name":"Ana","role":"admin","perms":["manage_library"]}""")
        client.signIn(SignInWay.HOLYARRS, "ana", "pw", "finmax")
        server.on("GET metadata/movie/5", """{"title_id":50}""")
        files("fetched")
    }

    private fun video() = runBlocking { choices.find(true, 5, "/movies/Film (2020)/Film.mkv") }
    private fun list(language: String = "en") = runBlocking { choices.list(video()!!, language) }

    @Test fun listsWhatCanBeUsedBestFirst() {
        offer(
            choice("used", 95), choice("low", 40), choice("best", 90), choice("best", 90), choice("robot", 95, ""","machine_made":"ai_translated""""),
            choice("no", 99, scoreMore = ""","refused":"wrong film""""), choice("part", 99, ""","forced":true"""),
        )
        assertEquals(listOf("Film.best", "Film.low", "Film.robot"), list().map { it.name })
        assertTrue(list("de").isEmpty())
        assertNull(runBlocking { choices.find(true, 5, "/movies/Elsewhere.mkv") })
    }

    @Test fun aFileFromAnotherAppBlocksOnlyItsOwnName() {
        files("found")
        offer(choice("plain", 90), choice("hi", 50, ""","hearing_impaired":true"""))
        val (first, second) = list()
        assertEquals("Film.hi", first.name); assertFalse(first.blocked)
        assertEquals("Film.plain", second.name); assertTrue(second.blocked)
        files("fetched")
        assertTrue(list().none { it.blocked })
    }

    @Test fun savesThePickedOneAndNothingBefore() = runBlocking {
        offer(choice("best", 90))
        val pick = list().single()
        assertTrue(server.sent("POST files/4/subtitles/choose").isEmpty())
        server.on("POST files/4/subtitles/choose", """{"path":"Film (2020)/Film.en.srt"}""")
        assertEquals("Film.en.srt", choices.take(video()!!, pick))
        assertEquals("""{"site":"subs","key":"best"}""", server.sent("POST files/4/subtitles/choose").single().body)
        server.on("POST files/4/subtitles/choose", """{"path":"","making":true}""", 202)
        assertNull(choices.take(video()!!, pick))
    }

    @Test fun saysSoWhenNoSiteCouldBeAsked() {
        offer(asked = "")
        try { list(); fail() } catch (e: HolyArrsError) { assertTrue(e.message!!.contains("subtitle site")) }
    }

    @Test fun spotsForeignLinesOnlyFiles() {
        val hours2 = 132 * 60_000L
        assertTrue(HolyArrsSubtitleChoices.coversOnlySomeLines(143, hours2)) // X-Men: First Class, English
        assertFalse(HolyArrsSubtitleChoices.coversOnlySomeLines(1272, hours2)) // its Romanian file
        assertFalse(HolyArrsSubtitleChoices.coversOnlySomeLines(350, 100 * 60_000L))
        assertFalse(HolyArrsSubtitleChoices.coversOnlySomeLines(5, 3 * 60_000L)) // a short clip
        assertFalse(HolyArrsSubtitleChoices.coversOnlySomeLines(0, hours2))
    }
}
