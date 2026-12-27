package com.finmax.holyarrs

/** One HTTP call. The platform sends it (OkHttp on Android) and must do so off the UI thread. */
class HttpCall(val method: String, val url: String, val headers: Map<String, String>, val body: String? = null)

/** [cookies] are the raw `Set-Cookie` values. */
class HttpReply(val status: Int, val body: String, val cookies: List<String> = emptyList())

fun interface HttpPort {
    suspend fun send(call: HttpCall): HttpReply
}

/** The platform's encrypted store. Writing null removes the value. */
interface SecretPort {
    fun get(name: String): String?
    fun put(name: String, value: String?)
}
