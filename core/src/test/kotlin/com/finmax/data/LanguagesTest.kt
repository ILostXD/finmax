package com.finmax.data

import org.junit.Test
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class LanguagesTest {
    @Test fun `both codes of a language are the same language`() {
        assertTrue(Languages.same("rum", "ron"))
        assertTrue(Languages.same("ron", "rum"))
        assertTrue(Languages.same("GER", "deu"))
        assertTrue(Languages.same("eng", "eng"))
    }

    @Test fun `different or missing ones are not`() {
        assertFalse(Languages.same("ron", "rus"))
        assertFalse(Languages.same("ron", null))
        assertFalse(Languages.same(null, "ron"))
        assertTrue(Languages.same(null, null))
    }
}
