package com.finmax.holyarrs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// HolyArrs' API is in beta: read field by field, so a new or missing field never breaks a page.

internal fun parseObject(text: String): JsonObject =
    runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())

internal fun JsonElement?.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
internal fun JsonElement?.list(key: String): List<JsonObject> =
    ((this as? JsonObject)?.get(key) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
internal fun JsonElement?.strings(key: String): List<String> =
    ((this as? JsonObject)?.get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
internal fun JsonElement?.str(key: String): String? =
    ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
internal fun JsonElement?.int(key: String): Int? = str(key)?.toDoubleOrNull()?.toInt()
internal fun JsonElement?.double(key: String): Double? = str(key)?.toDoubleOrNull()
internal fun JsonElement?.bool(key: String): Boolean = str(key) == "true"

/** Percent-encodes a query value or path part. */
internal fun encode(s: String): String = buildString {
    for (b in s.encodeToByteArray()) {
        val c = b.toInt().toChar()
        if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.~") append(c)
        else append('%').append(HEX[(b.toInt() shr 4) and 15]).append(HEX[b.toInt() and 15])
    }
}

private const val HEX = "0123456789ABCDEF"
