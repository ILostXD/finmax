package com.finmax.data

/**
 * Trailers often carry black bars inside their picture. This finds them from small samples of it, each given as
 * the brightest value (0-255) of every line from top to bottom. A dark scene looks like bars too, so only equal
 * bars at both ends, seen [NEEDED] times in a row around a picture that isn't dark itself, count.
 */
class BlackBars {
    private var last = -1
    private var times = 0

    /** How far to enlarge the picture so that its bars fall outside, once that is certain. */
    fun look(lines: List<Int>): Float? {
        val top = lines.indexOfFirst { it > DARK }
        val bottom = lines.asReversed().indexOfFirst { it > DARK }
        if (top < 0 || lines.max() < LIT) return null // nothing to see: neither for nor against
        val bar = maxOf(top, bottom)
        val share = bar.toFloat() / lines.size
        if (top - bottom !in -1..1 || share !in 0.05f..0.17f) { last = -1; times = 0; return null }
        times = if (last >= 0 && bar - last in -1..1) times + 1 else 1
        last = bar
        return if (times >= NEEDED) 1f / (1f - 2f * share) else null
    }

    private companion object { const val DARK = 20; const val LIT = 70; const val NEEDED = 3 }
}
