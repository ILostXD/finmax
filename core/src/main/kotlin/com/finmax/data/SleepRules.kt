package com.finmax.data

/** The sleep timer's last minute: a word on screen, then the sound fades and the film pauses. */
object SleepRules {
    val minutes = listOf(15, 30, 45, 60, 90)
    const val WARN_MS = 60_000L
    const val FADE_MS = 10_000L

    fun warns(leftMs: Long) = leftMs in 1..WARN_MS

    fun volume(leftMs: Long): Float = (leftMs.toFloat() / FADE_MS).coerceIn(0f, 1f)

    /** "2 min" while there is time, seconds in the last minute. */
    fun left(leftMs: Long): String = if (leftMs > WARN_MS) "${(leftMs + 59_999) / 60_000} min" else "${(leftMs.coerceAtLeast(0) + 999) / 1000} s"
}
