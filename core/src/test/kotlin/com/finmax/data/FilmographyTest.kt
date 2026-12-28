package com.finmax.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmographyTest {
    private fun title(id: Int, type: String = "movie", year: String? = "2010", status: Int = 1, role: String? = "Clark") =
        SeerrItem(id, type, "T$id", "", year, null, null, null, status, role = role)

    @Test fun guestSpotsDontCount() {
        val c = careerOf(listOf(title(1), title(2, year = "1996"), title(3, "tv", null), title(4, "tv", "1980", role = "Self - Guest")))
        assertEquals(Career(2, 1, 1996), c)
        assertEquals("2 movies  ·  1 show  ·  since 1996", c.line)
        assertEquals("", Career().line)
        assertEquals("", careerOf(emptyList()).line)
    }

    @Test fun selfIsOnlyAWholeWord() {
        assertTrue(playsSelf("Himself")); assertTrue(playsSelf("self (archive footage)"))
        assertFalse(playsSelf("Selfridge")); assertFalse(playsSelf(null))
    }

    @Test fun onlyWhatIsMissingIsOffered() {
        val got = listOf(title(1), title(2, status = 5), title(3, status = 2), title(3, status = 2), title(1, "tv")).notIn(setOf("movie/1"))
        assertEquals(listOf("movie/3", "tv/1"), got.map { it.key }) // a show may share a movie's number; asked for is not here yet
    }

    @Test fun jobs() {
        assertEquals("Actor", jobOf("Acting")); assertEquals("Sound", jobOf("Sound")); assertNull(jobOf(""))
    }
}
