package com.finmax.data

object FramePacing {
    /** Films get 23.976 to 30 Hz. Above that every picture lasts several refreshes and one more or less can't be seen. */
    private const val SLOW_HZ = 31f

    /**
     * How much later than ExoPlayer plans a frame is timed for. ExoPlayer hands each one over 50 ms before its
     * time, whatever the screen's rate. A TV that collects its pictures a whole refresh ahead ([leadNs]) does
     * that, at 24 Hz, in the very moment the next frame arrives. Now and then it got two at once: it dropped the
     * first and showed the second for two refreshes, several times in ten seconds.
     *
     * 1.3 refreshes later only the right frame is due whenever it collects. Measured on a Chromecast with Google
     * TV at 23.976 Hz: 0 and 30 ms lose frames, 40, 53 and 65 ms lose none; this gives 54.
     */
    fun delayNs(refreshHz: Float, leadNs: Long): Long {
        if (refreshHz < 10f || refreshHz > SLOW_HZ) return 0
        val refreshNs = 1_000_000_000.0 / refreshHz
        return if (leadNs < refreshNs * 0.9) 0 else (refreshNs * 1.3).toLong()
    }
}
