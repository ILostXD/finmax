package com.finmax.holyarrs

import com.finmax.data.TrailerStream
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** HolyArrs answered with an error; the message is its own plain words. */
class HolyArrsError(
    val status: Int,
    message: String,
    val code: String? = null,
    /** Set when it would do it if forced: every rule it would break. */
    val overridable: List<String>? = null,
) : Exception(message)

/** Nothing left to sign in with. */
class HolyArrsSignedOut : Exception("Your HolyArrs sign-in has ended. Sign in again in Settings → HolyArrs.")

/** The two accounts HolyArrs takes: its own, or the Jellyfin one when the owner turned that on. */
enum class SignInWay { HOLYARRS, JELLYFIN }

sealed interface SignInResult {
    /** [lasting]: there is an app token, so everyday features outlive the 30-day session. */
    class Done(val account: HolyArrsAccount, val lasting: Boolean) : SignInResult
    class NeedsCode(internal val ticket: String) : SignInResult
}

data class HolyArrsAccount(val name: String, val role: String, val perms: Set<String>) {
    val canManageLibrary get() = role == "owner" || "manage_library" in perms
}

/**
 * HolyArrs' API (checked against its 1.4.15 source). One sign-in gives two credentials:
 * a session cookie, which carries all of the person's permissions but ends after 30 days, and an
 * app token, which lasts while it is used but only reaches everyday routes (browse, ask, report).
 * Calls use the token; library work passes `manager = true` and uses the session.
 */
class HolyArrsClient(
    private val http: HttpPort,
    private val secrets: SecretPort,
    private val address: () -> String,
) {
    private val base get() = address().trim().trimEnd('/')

    /** Credentials belong to the address they came from: they are never sent to another server. */
    private fun secret(name: String) = if (secrets.get(FOR) == base) secrets.get(name) else null

    val isSignedIn get() = base.isNotEmpty() && (secret(TOKEN) != null || secret(COOKIE) != null)

    /** Whether library work can be done without signing in again. */
    val hasSession get() = secret(COOKIE) != null

    /** The person signed in, as HolyArrs last described them. */
    val account: HolyArrsAccount? get() = secret(ACCOUNT)?.let { readAccount(parseObject(it)) }

    /** The ways to sign in this server offers. Also the connection test: it needs no sign-in. */
    suspend fun ways(): Set<SignInWay> {
        val state = answer(http.send(HttpCall("GET", "$base/api/v1/auth/state", JSON)))
        val ways = state.strings("ways")
        if (ways.isEmpty()) throw HolyArrsError(200, "That address answers, but it isn't HolyArrs.")
        return buildSet {
            if ("password" in ways) add(SignInWay.HOLYARRS)
            if ("jellyfin" in ways) add(SignInWay.JELLYFIN)
        }
    }

    /** Reads the person again, so a role changed in HolyArrs counts here without a new sign-in. */
    suspend fun refresh(): HolyArrsAccount {
        val me = get("auth/me", manager = hasSession) as JsonObject
        secrets.put(ACCOUNT, me.toString())
        return readAccount(me)
    }

    suspend fun signIn(way: SignInWay, name: String, password: String, device: String): SignInResult {
        val path = if (way == SignInWay.JELLYFIN) "auth/media-server/jellyfin" else "auth/login"
        return finish(path, buildJsonObject { put("name", name); put("password", password) }, device)
    }

    suspend fun enterCode(step: SignInResult.NeedsCode, code: String, device: String): SignInResult =
        finish("auth/login/two-factor", buildJsonObject { put("ticket", step.ticket); put("code", code) }, device)

    private suspend fun finish(path: String, body: JsonObject, device: String): SignInResult {
        val reply = http.send(HttpCall("POST", "$base/api/v1/$path", JSON, body.toString()))
        val out = answer(reply)
        if (out.bool("two_factor")) return SignInResult.NeedsCode(out.str("ticket") ?: throw HolyArrsError(200, "HolyArrs gave no ticket for the code."))
        val cookie = reply.cookies.firstNotNullOfOrNull(::sessionCookie)
        val csrf = out.str("csrf")
        if (cookie == null || csrf == null) throw HolyArrsError(200, "HolyArrs accepted the sign-in but gave no session.")
        forget()
        secrets.put(FOR, base)
        secrets.put(COOKIE, cookie)
        secrets.put(CSRF, csrf)
        val account = refresh()
        // Refused for someone who has a HolyArrs password but signed in through Jellyfin: the
        // session still works, just not past its 30 days.
        val token = runCatching { post("auth/app-tokens", buildJsonObject { put("device", device) }, manager = true) }.getOrNull()
        token.str("token")?.let {
            secrets.put(TOKEN, it)
            secrets.put(TOKEN_ID, token.str("id"))
        }
        return SignInResult.Done(account, lasting = secret(TOKEN) != null)
    }

    /** Ends both sign-ins on the server where it can, and always forgets them here. */
    suspend fun signOut() {
        if (hasSession) {
            secret(TOKEN_ID)?.let { runCatching { delete("auth/app-tokens/$it", manager = true) } }
            runCatching { post("auth/logout", manager = true) }
        }
        forget()
    }

    private fun forget() = listOf(FOR, TOKEN, TOKEN_ID, COOKIE, CSRF, ACCOUNT).forEach { secrets.put(it, null) }

    suspend fun get(path: String, vararg query: Pair<String, String>, manager: Boolean = false, language: String? = null) =
        call("GET", path, query, null, manager, if (language == null) JSON else JSON + ("Accept-Language" to language))
    suspend fun post(path: String, body: JsonObject? = null, manager: Boolean = false) = call("POST", path, emptyArray(), body, manager)
    suspend fun delete(path: String, manager: Boolean = false) = call("DELETE", path, emptyArray(), null, manager)

    private suspend fun call(method: String, path: String, query: Array<out Pair<String, String>>, body: JsonObject?, manager: Boolean, plain: Map<String, String> = JSON): JsonElement {
        val url = "$base/api/v1/$path" + if (query.isEmpty()) "" else query.joinToString("&", "?") { (k, v) -> "$k=${encode(v)}" }
        if (!manager) secret(TOKEN)?.let { token ->
            val reply = http.send(HttpCall(method, url, plain + ("Authorization" to "Bearer $token"), body?.toString()))
            if (reply.status != 401) return answer(reply)
            secrets.put(TOKEN, null) // removed in HolyArrs, or unused for 90 days
        }
        val cookie = secret(COOKIE) ?: throw HolyArrsSignedOut()
        val headers = plain + ("Cookie" to cookie) + ("X-CSRF-Token" to secret(CSRF).orEmpty())
        val reply = http.send(HttpCall(method, url, headers, body?.toString()))
        if (reply.status == 401) {
            secrets.put(COOKIE, null)
            throw HolyArrsSignedOut()
        }
        // The session id changes about once an hour; the old one stops working a minute later.
        reply.cookies.firstNotNullOfOrNull(::sessionCookie)?.let { secrets.put(COOKIE, it) }
        return answer(reply)
    }

    /** A video on this server, given as a path, with the sign-in a player needs for it. */
    fun stream(path: String): TrailerStream? {
        val headers = secret(TOKEN)?.let { mapOf("Authorization" to "Bearer $it") } ?: secret(COOKIE)?.let { mapOf("Cookie" to it) }
        return if (path.startsWith("/") && !path.startsWith("//") && headers != null) TrailerStream(base + path, headers) else null
    }

    private fun answer(reply: HttpReply): JsonObject {
        val body = parseObject(reply.body)
        if (reply.status in 200..299) return body
        val words = body.str("error")?.replaceFirstChar { it.uppercase() }
        throw HolyArrsError(reply.status, words ?: "HolyArrs answered with error ${reply.status}.", body.str("code"), body.strings("reasons").takeIf { body.bool("needs_force") })
    }

    private fun readAccount(o: JsonObject) = HolyArrsAccount(o.str("name").orEmpty(), o.str("role").orEmpty(), o.strings("perms").toSet())

    private companion object {
        const val FOR = "holyarrs_for"
        const val TOKEN = "holyarrs_token"
        const val TOKEN_ID = "holyarrs_token_id"
        const val COOKIE = "holyarrs_session"
        const val CSRF = "holyarrs_csrf"
        const val ACCOUNT = "holyarrs_account"
        val JSON = mapOf("Accept" to "application/json", "Content-Type" to "application/json")

        /** `name=value` of a live session cookie (`holyarrs_session`, or with the port added). */
        fun sessionCookie(setCookie: String): String? =
            setCookie.substringBefore(';').trim().takeIf { it.startsWith("holyarrs_session") && it.substringAfter('=', "").isNotEmpty() }
    }
}
