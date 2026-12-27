package com.finmax.holyarrs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** core is shared with phone, desktop and iOS builds later: nothing tied to the JVM or Android may get in. */
class PortableCodeTest {
    @Test fun onlyPortableApis() {
        val files = File("src/main").walk().filter { it.extension == "kt" }.toList()
        assertTrue(files.isNotEmpty())
        val banned = Regex("""\b(java|javax|android|androidx|okhttp3|org\.json)\.[a-z]|String\.format|\.format\(|synchronized\(|@Volatile|System\.""")
        assertEquals(emptyList<String>(), files.flatMap { f -> f.readLines().filter { banned.containsMatchIn(it) }.map { "${f.name}: ${it.trim()}" } })
    }
}
