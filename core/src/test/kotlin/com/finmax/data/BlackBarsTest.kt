package com.finmax.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BlackBarsTest {
    private fun picture(top: Int, bottom: Int, light: Int = 160) = List(90) { if (it < top || it >= 90 - bottom) 4 else light }
    private fun BlackBars.all(vararg p: List<Int>) = p.map { look(it) }.last()

    @Test fun theSameBarsThreeTimesAreBars() {
        val b = BlackBars()
        assertNull(b.all(picture(11, 11), picture(11, 11)))
        assertEquals(90f / 68f, b.look(picture(11, 11))!!, 0.001f)
    }
    @Test fun aFullPictureHasNone() = assertNull(BlackBars().all(picture(0, 0), picture(0, 0), picture(0, 0), picture(0, 0)))
    @Test fun aDarkSceneIsNotTakenForBars() {
        assertNull("uneven", BlackBars().all(picture(5, 14), picture(5, 14), picture(5, 14)))
        assertNull("far too much", BlackBars().all(picture(30, 30), picture(30, 30), picture(30, 30)))
        assertNull("black", BlackBars().all(picture(11, 11, 10), picture(11, 11, 10), picture(11, 11, 10)))
    }
    @Test fun aFullPictureInBetweenStartsOver() = assertNull(BlackBars().all(picture(11, 11), picture(11, 11), picture(0, 0), picture(11, 11), picture(11, 11)))
    @Test fun aBlackMomentInBetweenDoesNot() = assertEquals(90f / 68f, BlackBars().all(picture(11, 11), picture(11, 11), picture(45, 45), picture(11, 11))!!, 0.001f)
}
