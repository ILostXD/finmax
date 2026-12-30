package com.finmax.data

/** Which scores a title shows. */
enum class Ratings(val label: String, val about: String) {
    STARS("Stars", "The score from your server, usually TMDB's"),
    TOMATOES("Rotten Tomatoes", "The critics' score; the stars where a title has none"),
    BOTH("Both", "The stars, then the critics' score from Rotten Tomatoes"),
    ;

    /** What to show of a title's [stars] (out of 10) and [critics] (percent). */
    fun of(stars: Double?, critics: Int?): Pair<Double?, Int?> = when (this) {
        STARS -> stars to null
        TOMATOES -> stars.takeIf { critics == null } to critics
        BOTH -> stars to critics
    }
}
