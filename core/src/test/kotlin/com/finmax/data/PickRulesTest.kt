package com.finmax.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PickRulesTest {
    private fun film(id: String, minutes: Int?, vararg genres: String) = Pickable(id, false, minutes, genres.toList())
    private fun show(id: String, minutes: Int?, vararg genres: String) = Pickable(id, true, minutes, genres.toList())
    private fun pick(pool: List<Pickable>, time: PickTime = PickTime.ANY, mood: PickMood = PickMood.ANY, seen: Set<String> = emptySet()) =
        PickRules.pick(pool, time, mood, seen, Random(1))

    @Test fun onlyWhatFitsTheTime() {
        assertTrue(PickRules.fits(film("a", 130), PickTime.TWO))
        assertFalse(PickRules.fits(film("a", 131), PickTime.TWO))
        assertFalse("a film of unknown length can't be promised", PickRules.fits(film("a", null), PickTime.TWO))
        assertTrue(PickRules.fits(film("a", null), PickTime.ANY))
        assertTrue("an episode always fits an evening", PickRules.fits(show("s", 45), PickTime.HOUR))
        assertTrue(PickRules.fits(show("s", null), PickTime.HOUR))
        assertFalse(PickRules.fits(show("s", 80), PickTime.HOUR))
    }

    @Test fun moodMatchesAnySpellingAndPrefersClearCases() {
        val pool = listOf(film("scream", 100, "Comedy", "Horror"), film("up", 96, "Animation"), film("paddington", 95, "Komödie"), film("heat", 170, "Crime"))
        assertEquals(setOf("up", "paddington"), pick(pool, mood = PickMood.LIGHT).take(2).toSet())
        assertEquals("the unclear one only fills up", "scream", pick(pool, mood = PickMood.LIGHT)[2])
        assertEquals(listOf("scream"), pick(pool, mood = PickMood.SCARY))
    }

    @Test fun othersNeverRepeatAndRunOut() {
        val pool = (1..7).map { film("$it", 90) }
        val a = pick(pool); val b = pick(pool, seen = a.toSet()); val c = pick(pool, seen = (a + b).toSet())
        assertEquals(listOf(3, 3, 1), listOf(a, b, c).map { it.size })
        assertEquals(7, (a + b + c).toSet().size)
    }

    @Test fun leavesOutBegunAndDisliked() =
        assertEquals(listOf("c"), pick(listOf(film("a", 90).copy(begun = true), film("b", 90).copy(disliked = true), film("c", 90))))

    @Test fun oneShowAmongFilmsUnlessThereIsNothingElse() {
        val shows = (1..5).map { show("s$it", 45) }
        val films = (1..5).map { film("f$it", 100) }
        repeat(20) { seed ->
            val ids = PickRules.pick(shows + films, PickTime.TWO, PickMood.ANY, emptySet(), Random(seed))
            assertEquals(3, ids.size)
            assertTrue("$ids", ids.count { it.startsWith("s") } <= 1)
        }
        assertEquals(3, pick(shows + films.take(1), PickTime.TWO).size)
    }

    @Test fun offersOnlyMoodsTheLibraryHas() {
        assertEquals(listOf(PickMood.ANY, PickMood.LIGHT), PickRules.moods(listOf("Comedy", "Documentary")))
        assertEquals(listOf("Sci-Fi", "Science Fiction"), PickRules.genresFor(PickMood.EXCITING, listOf("Sci-Fi", "Drama", "Science Fiction")))
    }
}
