package com.finmax.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FramePacingTest {
    private fun refreshNs(hz: Float) = (1_000_000_000.0 / hz).toLong()

    /** Collecting at 0, the TV takes every frame timed before the end of the next refresh. */
    @Test fun `only one frame is due each time the TV collects`() {
        for (hz in listOf(23.976f, 24f, 25f, 29.97f, 30f)) {
            val r = refreshNs(hz)
            val due = 2 * r
            val right = r - r * 8 / 10 + FramePacing.delayNs(hz, r)
            assertTrue("$hz: the right frame is due", right < due - r / 5)
            assertTrue("$hz: the one after it is not", right + r > due + r / 5)
        }
    }

    @Test fun `inside the range measured on the TV`() {
        assertTrue(FramePacing.delayNs(23.976f, 41_708_332) in 40_000_000..65_000_000)
    }

    @Test fun `other screens stay as they were`() {
        for (hz in listOf(0f, 50f, 59.94f, 60f, 120f)) assertEquals(0L, FramePacing.delayNs(hz, 41_708_332))
        assertEquals("collects late enough by itself", 0L, FramePacing.delayNs(24f, 11_500_000))
    }
}
