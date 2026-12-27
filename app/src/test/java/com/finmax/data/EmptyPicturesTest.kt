package com.finmax.data

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EmptyPicturesTest {
    private var asked = 0

    /** The server sends nothing the first [empty] times, then a picture. */
    private fun load(empty: Int, code: Int = 200): Int {
        val http = OkHttpClient.Builder().addInterceptor(EmptyPictures).addInterceptor { c ->
            val body = if (asked++ < empty) ByteArray(0) else ByteArray(9)
            Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
        }.build()
        return http.newCall(Request.Builder().url("http://demo.local/a").build()).execute().use { it.body!!.bytes().size }
    }

    @Test fun `a picture arrives whole and is asked for once`() { assertEquals(9, load(0)); assertEquals(1, asked) }

    @Test fun `an empty answer is asked for again`() { assertEquals(9, load(1)); assertEquals(2, asked) }

    @Test fun `one that stays empty is an error, so it is not kept`() { assertThrows(IOException::class.java) { load(9) } }

    @Test fun `other empty answers pass`() { assertEquals(0, load(9, code = 404)); assertEquals(1, asked) }

    @Test fun `only empty pictures are swept`() {
        val dir = java.nio.file.Files.createTempDirectory("pics").toFile()
        listOf("a.0", "a.1", "b.1", "journal").forEach { dir.resolve(it).writeText(if (it == "a.1") "x" else "") }
        EmptyPictures.sweep(dir)
        assertEquals(listOf("a.0", "a.1", "journal"), dir.list()!!.sorted())
    }

    /** With Coil's own cache: a swept picture counts as missing, so it is loaded again. */
    @Test fun `a swept picture is loaded again`() {
        val dir = java.nio.file.Files.createTempDirectory("coil").toFile()
        fun cache() = coil3.disk.DiskCache.Builder().directory(dir.toOkioPath()).maxSizeBytes(1_000_000).build()
        cache().apply {
            openEditor("empty")!!.let { fileSystem.write(it.metadata) { writeUtf8("200") }; fileSystem.write(it.data) {}; it.commit() }
            openEditor("fine")!!.let { fileSystem.write(it.metadata) { writeUtf8("200") }; fileSystem.write(it.data) { writeUtf8("x") }; it.commit() }
            openSnapshot("empty")!!.close()
            shutdown()
        }
        EmptyPictures.sweep(dir)
        cache().apply {
            assertEquals(null, openSnapshot("empty"))
            openSnapshot("fine")!!.close()
            shutdown()
        }
    }
}
