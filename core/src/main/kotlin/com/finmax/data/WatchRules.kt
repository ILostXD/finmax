package com.finmax.data

/** What a title's saved state becomes when it is stopped somewhere. */
data class StoppedAt(val watched: Boolean, val positionMs: Long, /** 0 to 100; null when there is nothing to resume. */ val percent: Double?)

object WatchRules {
    /**
     * The same rules Jellyfin applies with its default settings: the first 5 % don't count, past 90 % is
     * watched, and anything under five minutes has no place to resume. Shown at once, until the server's
     * own answer arrives.
     */
    fun stoppedAt(positionMs: Long, runtimeMs: Long, wasWatched: Boolean): StoppedAt {
        if (runtimeMs <= 0) return StoppedAt(wasWatched, positionMs.coerceAtLeast(0), null)
        val percent = positionMs * 100.0 / runtimeMs
        return when {
            percent < 5 -> StoppedAt(wasWatched, 0, null)
            percent > 90 || runtimeMs < 300_000 -> StoppedAt(true, 0, null)
            else -> StoppedAt(false, positionMs, percent)
        }
    }

    /** The entry to go to when [gone] left a list that was [before] and is now [after]: the one that took its place. */
    fun <T> neighbour(gone: T, before: List<T>, after: List<T>): T? {
        val at = before.indexOf(gone)
        if (at < 0 || after.isEmpty()) return null
        val left = after.toSet()
        return before.drop(at + 1).firstOrNull { it in left } ?: before.take(at).lastOrNull { it in left } ?: after.first()
    }
}
