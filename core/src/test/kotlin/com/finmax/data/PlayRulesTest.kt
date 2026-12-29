package com.finmax.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayRulesTest {
    @Test fun `a good file is played as it is`() = assertFalse(PlayRules.convert(hasPicture = true, foundPicture = true, canSkip = true))
    @Test fun `a black picture is not accepted`() = assertTrue(PlayRules.convert(hasPicture = true, foundPicture = false, canSkip = true))
    @Test fun `neither is a film that can't be skipped`() = assertTrue(PlayRules.convert(hasPicture = true, foundPicture = true, canSkip = false))
    @Test fun `sound without a picture is fine`() = assertFalse(PlayRules.convert(hasPicture = false, foundPicture = false, canSkip = true))
}
