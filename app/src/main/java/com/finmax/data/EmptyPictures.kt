package com.finmax.data

import java.io.File
import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Now and then Jellyfin answers a picture request with "OK" and nothing in it. Kept in the cache, that left a
 * title without its artwork for good. So an empty answer is asked for again, and never kept.
 */
object EmptyPictures : Interceptor {
    private const val TRIES = 3

    override fun intercept(chain: Interceptor.Chain): Response {
        repeat(TRIES) { n ->
            if (n > 0) Thread.sleep(400L * n)
            val answer = chain.proceed(chain.request())
            if (answer.code != 200 || answer.body?.source()?.request(1) == true) return answer
            answer.close()
        }
        throw IOException("The server sent an empty picture")
    }

    /** Clears empty pictures out of Coil's cache folder; it loads a picture again when its file is gone. */
    fun sweep(cache: File) {
        cache.listFiles { f -> f.name.endsWith(".1") && f.length() == 0L }?.forEach { it.delete() }
    }
}
