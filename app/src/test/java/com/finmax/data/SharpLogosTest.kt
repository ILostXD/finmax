package com.finmax.data

import java.nio.ByteBuffer
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class SharpLogosTest {
    private val asked = mutableListOf<String?>()

    private fun png(width: Int) = ByteBuffer.allocate(64).put(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())).putInt(16, width).array()

    /** What the app gets for a logo when the server has [small] and, asked for the drawing, [original]. */
    private fun load(small: ByteArray, original: ByteArray, path: String = "Items/1/Images/Logo"): ByteArray {
        val http = OkHttpClient.Builder().addInterceptor(SharpLogos).addInterceptor { c ->
            val format = c.request().url.queryParameter("format").also { asked += it }
            Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body((if (format == "Svg") original else small).toResponseBody()).build()
        }.build()
        return http.newCall(Request.Builder().url("http://demo.local/$path?maxWidth=800").build()).execute().use { it.body!!.bytes() }
    }

    @Test fun `a tiny logo is swapped for its drawing`() = assertEquals("<svg/>", String(load(png(77), "<svg/>".toByteArray())))

    @Test fun `a normal logo is never asked for twice`() {
        assertEquals(64, load(png(800), "<svg/>".toByteArray()).size)
        assertEquals(listOf<String?>(null), asked)
    }

    @Test fun `a small picture that is no drawing stays`() = assertEquals(64, load(png(200), ByteArray(9)).size)

    @Test fun `other art is left alone`() {
        assertEquals(64, load(png(77), "<svg/>".toByteArray(), "Items/1/Images/Primary").size)
        assertEquals(1, asked.size)
    }
}
