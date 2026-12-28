package com.finmax.data

/** The phone's picture of a TV: which ones it may drive, and where the film is between two answers from the server. */
object RemoteRules {
    const val APP = "finmax"
    /** How long a command's result is believed before the server's word counts again. */
    const val TRUST_MS = 3_000L
    /** Smaller differences are only the answers' uneven timing; following them would make the clock jump. */
    private const val JITTER_MS = 1_500L

    /** Only the same person's finmax on another device, open and willing. */
    fun canDrive(client: String?, user: String?, device: String?, obeys: Boolean, me: String, myDevice: String?): Boolean =
        obeys && client.equals(APP, ignoreCase = true) && device != myDevice && user.sameId(me)

    /** A command from [sender] is only obeyed for the person signed in here. */
    fun mayCommand(sender: String?, me: String): Boolean = sender == null || sender.sameId(me)

    fun positionNow(knownMs: Long, ageMs: Long, paused: Boolean, durationMs: Long): Long {
        val at = knownMs + if (paused) 0 else ageMs.coerceAtLeast(0)
        return at.coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
    }

    /** What to show when the server says [reportedMs] and the phone's own clock says [expectedMs]. */
    fun position(expectedMs: Long, reportedMs: Long, sinceCommandMs: Long): Long = when {
        kotlin.math.abs(expectedMs - reportedMs) < JITTER_MS -> expectedMs
        sinceCommandMs < TRUST_MS -> expectedMs
        else -> reportedMs
    }

    private fun String?.sameId(other: String) = this != null && replace("-", "").equals(other.replace("-", ""), ignoreCase = true)
}
