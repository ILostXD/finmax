package com.finmax.playback

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Set in the player's gear. Kept outside the player: every episode and a switch to mpv start a new one. */
object SleepTimer {
    /** When to stop, in [SystemClock.elapsedRealtime] time. */
    var at by mutableStateOf<Long?>(null); private set
    /** Stop when what is playing ends. */
    var atEnd by mutableStateOf(false); private set
    /** The minutes picked, to mark the choice in the menu. */
    var picked by mutableStateOf<Int?>(null); private set

    val leftMs get() = at?.let { it - SystemClock.elapsedRealtime() }

    fun after(minutes: Int) { off(); picked = minutes; at = SystemClock.elapsedRealtime() + minutes * 60_000L }
    fun untilEnd() { off(); atEnd = true }
    fun off() { at = null; atEnd = false; picked = null }
}
