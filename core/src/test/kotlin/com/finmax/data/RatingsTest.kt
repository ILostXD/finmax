package com.finmax.data

import org.junit.Test
import org.junit.Assert.assertEquals

class RatingsTest {
    @Test fun eachChoiceShowsItsScores() {
        assertEquals(7.8 to null, Ratings.STARS.of(7.8, 93))
        assertEquals(null to 93, Ratings.TOMATOES.of(7.8, 93))
        assertEquals(7.8 to 93, Ratings.BOTH.of(7.8, 93))
    }

    @Test fun aTitleWithoutCriticsKeepsItsStars() {
        assertEquals(7.8 to null, Ratings.TOMATOES.of(7.8, null))
        assertEquals(7.8 to null, Ratings.BOTH.of(7.8, null))
        assertEquals(null to null, Ratings.TOMATOES.of(null, null))
    }
}
