package com.finmax.data

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Jellyfin turns an SVG logo into a picture at the drawing's own size, which can be 77 pixels wide.
 * When a logo comes back that small, this asks for the drawing itself, which is sharp at any size.
 * It isn't asked for up front: for a normal logo that returns the untouched original, up to 12 MB.
 */
object SharpLogos : Interceptor {
    private const val SMALL = 300

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val small = chain.proceed(request)
        if (!request.url.encodedPath.contains("/Images/Logo") || !small.isSuccessful || pngWidth(small.peekBody(24).bytes()) !in 1 until SMALL) return small
        val drawing = runCatching {
            chain.proceed(request.newBuilder().url(request.url.newBuilder().setQueryParameter("format", "Svg").build()).build())
        }.getOrNull() ?: return small
        // Some files named .svg hold an ordinary picture, so look at the content, not the type.
        if (drawing.isSuccessful && "<svg" in drawing.peekBody(4096).string()) { small.close(); return drawing }
        drawing.close()
        return small
    }

    /** From the file's header; 0 when it isn't a PNG. */
    private fun pngWidth(b: ByteArray): Int =
        if (b.size < 24 || b[1] != 'P'.code.toByte() || b[2] != 'N'.code.toByte()) 0
        else (16..19).fold(0) { w, i -> (w shl 8) or (b[i].toInt() and 0xff) }
}
