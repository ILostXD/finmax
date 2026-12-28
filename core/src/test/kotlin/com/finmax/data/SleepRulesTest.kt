package com.finmax.data

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class SleepRulesTest {
    @Test fun soundFadesOnlyAtTheEnd() {
        assertEquals(1f, SleepRules.volume(60_000), 0.001f)
        assertEquals(0.5f, SleepRules.volume(5_000), 0.001f)
        assertEquals(0f, SleepRules.volume(0), 0.001f)
        assertEquals(0f, SleepRules.volume(-500), 0.001f)
    }

    @Test fun warnsInTheLastMinute() {
        assertFalse(SleepRules.warns(60_001))
        assertTrue(SleepRules.warns(60_000))
        assertFalse(SleepRules.warns(0))
    }

    @Test fun saysHowLong() {
        assertEquals("30 min", SleepRules.left(30 * 60_000L))
        assertEquals("2 min", SleepRules.left(60_001))
        assertEquals("60 s", SleepRules.left(60_000))
        assertEquals("1 s", SleepRules.left(200))
    }
}
