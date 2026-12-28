package com.finmax.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewingCountTest {
    private fun w(id: String, min: Double, show: String? = null) = Watching(id, "Title \"$id\"\n", show, listOf("Drama"), 1_000, (min * 60_000).toLong(), false)

    @Test fun clockCountsOnlyWhileRunning() {
        var t = 0L
        val c = RunClock { t }
        t = 100; c.run(true); t = 400; c.run(true); t = 500; c.run(false); t = 9_000
        assertEquals(400, c.take())
        c.run(true); t = 9_050
        assertEquals("taking doesn't stop it", 50, c.take())
        t = 9_080
        assertEquals(30, c.take())
    }

    @Test fun linesSurviveTheRoundTripAndBadOnesAreSkipped() {
        val a = w("a", 5.0); val b = w("b", 3.0, "Show").copy(finished = true)
        assertEquals(listOf(a, b), ViewingCount.parse(sequenceOf(ViewingCount.line(a), "{\"id\":\"x\",\"ti", "", "[]", ViewingCount.line(b))))
        assertEquals("one entry is one line", 1, ViewingCount.line(a).lines().size)
    }

    @Test fun summaryAddsUpSittings() {
        assertNull(ViewingCount.summary(emptyList()))
        assertNull(ViewingCount.summary(listOf(w("a", 0.5))))
        assertEquals("1 h 31 min, 1 film and 2 episodes", ViewingCount.summary(listOf(w("a", 40.0), w("a", 30.0), w("e1", 20.0, "S"), w("e2", 1.0, "S"), w("c", 0.9))))
        assertEquals("5 min, 2 films", ViewingCount.summary(listOf(w("a", 2.5), w("b", 2.5))))
    }
}
