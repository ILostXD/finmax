package com.finmax.data

import org.junit.Test
import org.junit.Assert.assertEquals

class WatchRulesTest {
    private val film = 105 * 60_000L

    @Test fun `stopping half way leaves a place to resume`() =
        assertEquals(StoppedAt(false, film / 2, 50.0), WatchRules.stoppedAt(film / 2, film, wasWatched = false))

    @Test fun `watching a finished film again puts it back in progress`() =
        assertEquals(false, WatchRules.stoppedAt(film / 2, film, wasWatched = true).watched)

    @Test fun `the first minutes change nothing`() {
        assertEquals(StoppedAt(false, 0, null), WatchRules.stoppedAt(60_000, film, wasWatched = false))
        assertEquals(StoppedAt(true, 0, null), WatchRules.stoppedAt(60_000, film, wasWatched = true))
    }

    @Test fun `the credits count as watched`() =
        assertEquals(StoppedAt(true, 0, null), WatchRules.stoppedAt(film * 95 / 100, film, wasWatched = false))

    @Test fun `an unknown length is left to the server`() =
        assertEquals(StoppedAt(false, 5_000, null), WatchRules.stoppedAt(5_000, 0, wasWatched = false))

    @Test fun `focus goes to what took the place of a card that left`() {
        val row = listOf("a", "b", "c", "d")
        assertEquals("c", WatchRules.neighbour("b", row, listOf("a", "c", "d")))
        assertEquals("d", WatchRules.neighbour("b", row, listOf("d", "a")))
        assertEquals("c", WatchRules.neighbour("d", row, listOf("a", "b", "c")))
        assertEquals("x", WatchRules.neighbour("a", row, listOf("x")))
        assertEquals(null, WatchRules.neighbour("a", row, emptyList()))
        assertEquals(null, WatchRules.neighbour("elsewhere", row, row))
    }
}
