package com.finmax.holyarrs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class ProblemKind(internal val wire: String, val label: String) {
    PICTURE("picture", "Picture"),
    SOUND("sound", "Sound"),
    SUBTITLES("subtitles", "Subtitles"),
    WONT_PLAY("wont_play", "Won't play"),
    OTHER("other", "Something else"),
}

/** A replacement HolyArrs is already downloading. [seeders] is how many it is connected to, not what a site claims. */
class Coming internal constructor(internal val id: Int, val progress: Double, val seeders: Int)

/** The file someone is watching, as HolyArrs knows it. */
class Copy internal constructor(
    internal val titleId: Int,
    internal val itemId: Int?,
    internal val versionId: Int?,
    /** Null when HolyArrs doesn't manage this file, so it can only be reported. */
    internal val slotId: Int?,
    internal val state: String?,
    internal val fileId: Int?,
    internal val release: String?,
    internal val size: Long,
    internal val protected: Boolean,
    /** Set while a replacement is downloading; it can be stopped for another one. */
    val coming: Coming? = null,
) {
    /** Why it can't be replaced now, or null when it can. */
    val stuck: String? get() = when {
        slotId == null || fileId == null -> "HolyArrs doesn't manage this file, so it can't replace it."
        protected -> "This copy is protected in HolyArrs."
        state != "in_library" && state != "better_wanted" -> "HolyArrs is already getting another copy."
        else -> null
    }
}

/** Another release that could take the copy's place. */
class Replacement internal constructor(
    internal val id: Int,
    val name: String,
    val size: Long,
    val seeders: Int?,
    val source: String?,
    /** The only rules it breaks: the copy in place counts as good enough. */
    internal val overrides: Set<String>,
)

/** What a search found: [options] most seeders first, and the copy in place where the sources list it. */
class Replacements internal constructor(val options: List<Replacement>, internal val current: List<Int>)

class ReplaceFailed(message: String) : Exception(message)

/** Reporting a bad copy, for everyone, and replacing it, for people who manage the library. */
class HolyArrsBadCopy(private val client: HolyArrsClient) {
    /** [season] and [episode] are null for a movie, or for a show as a whole. Null when HolyArrs doesn't have the title. */
    suspend fun find(movie: Boolean, tmdbId: Int, season: Int?, episode: Int?, path: String?): Copy? {
        val titleId = client.get("metadata/${if (movie) "movie" else "show"}/$tmdbId").int("title_id") ?: return null
        if (!movie && (season == null || episode == null)) return Copy(titleId, null, null, null, null, null, null, 0, false)
        val items = if (movie) listOf(client.get("titles/$titleId") as JsonObject)
        else client.get("titles/$titleId/episodes", "season" to "$season", "files" to "1").list("episodes")
        val name = path?.fileName()
        fun JsonObject.slot() = list("slots").firstOrNull { it.obj("file").str("RelativePath")?.fileName() == name && name != null }
        // The file decides: servers can number a show's episodes differently.
        val item = items.firstOrNull { it.slot() != null } ?: if (movie) items.first() else items.firstOrNull { it.int("episode") == episode }
        val slot = item?.slot()
        val file = slot.obj("file")
        return Copy(
            titleId, if (movie) null else item.int("id"), slot.int("version_id"), slot.int("id"), slot.str("state"),
            file.int("ID"), file.str("ReleaseName"), file.double("Size")?.toLong() ?: 0, file.bool("Protected"),
            slot.obj("download")?.takeIf { it.bool("active") }?.let { d -> d.int("id")?.let { Coming(it, d.double("progress") ?: 0.0, d.int("seeds") ?: 0) } },
        )
    }

    suspend fun report(copy: Copy, kind: ProblemKind, note: String) {
        client.post("reports", buildJsonObject {
            put("title_id", copy.titleId)
            put("kind", kind.wire)
            copy.itemId?.let { put("item_id", it) }
            copy.versionId?.let { put("version_id", it) }
            note.trim().take(NOTE_MAX).takeIf { it.isNotEmpty() }?.let { put("note", it) }
        })
    }

    /** Asks every source for other releases of the same movie or episode. Downloads nothing. */
    suspend fun search(copy: Copy): Replacements {
        copy.stuck?.let { throw ReplaceFailed(it) }
        val slot = copy.slotId!!
        val jobs = client.post("titles/${copy.titleId}/search", buildJsonObject { put("choose", false); put("slot_id", slot) }, manager = true)
            .strings("job_ids")
        for (id in jobs) wait(id)
        val found = client.get("titles/${copy.titleId}/releases", "slot_id" to "$slot", "limit" to "500", manager = true).list("releases")
        val (same, others) = found.partition { it.isSameAs(copy) }
        // They are all good enough, so what counts is that the download arrives. No seeder count: not a torrent.
        val options = others.mapNotNull { it.replacement(slot) }.sortedByDescending { it.seeders ?: Int.MAX_VALUE }.distinctBy { plain(it.name) }
        return Replacements(options.take(OPTIONS), same.filter { it.str("state") != "turned_down" }.mapNotNull { it.int("id") })
    }

    /** Drops a replacement that is still downloading, with its partial file, and doesn't pick it again. The copy in place stays. */
    suspend fun stop(coming: Coming) {
        client.post("downloads/${coming.id}/remove", buildJsonObject {
            put("delete_files", true); put("turn_down", true); put("search_again", false)
        }, manager = true)
    }

    private suspend fun wait(job: String) {
        repeat(SEARCH_POLLS) {
            val j = client.get("jobs/$job", manager = true)
            when (j.str("State") ?: j.str("state")) { // 1.4.15 sends "State", its spec says "state"
                "done" -> return
                "failed", "cancelled" -> throw ReplaceFailed((j.obj("Error") ?: j.obj("error")).str("message") ?: "The search didn't finish.")
            }
            delay(POLL_MS)
        }
        throw ReplaceFailed("The search is taking too long. Try again in a few minutes.")
    }

    /**
     * Sends [with] to be downloaded; the copy in place stays until the new one is imported. Then
     * turns the old release down, so it isn't picked again. In this order, so that a refusal
     * changes nothing.
     */
    suspend fun replace(copy: Copy, found: Replacements, with: Replacement) {
        fun body(force: Boolean) = buildJsonObject { put("slot_id", copy.slotId); if (force) put("force", true) }
        val path = "releases/${with.id}/choose"
        val sent = try {
            client.post(path, body(false), manager = true)
        } catch (e: HolyArrsError) {
            // Force would skip every rule, also "its files were a program": only for the ones known here.
            val why = e.overridable ?: throw e
            if (why.isEmpty() || !with.overrides.containsAll(why)) throw e
            client.post(path, body(true), manager = true)
        }
        sent.str("not_sent")?.let { throw ReplaceFailed("HolyArrs chose it but couldn't start the download: $it") }
        for (id in found.current) try {
            client.post("releases/$id/turn-down", buildJsonObject { put("reason", "Bad copy, replaced from finmax"); put("slot_id", copy.slotId) }, manager = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The replacement is on its way, which is what was asked for.
        }
    }

    companion object {
        const val NOTE_MAX = 500
        private const val OPTIONS = 5
        private const val POLL_MS = 2_000L
        private const val SEARCH_POLLS = 90

        /** What a report starts with, so whoever reads it can find the spot. */
        fun note(positionMs: Long?, season: Int?, episode: Int?, path: String?): String = listOfNotNull(
            if (season != null && episode != null) "S${two(season)}E${two(episode)}" else null,
            positionMs?.takeIf { it >= 1_000 }?.let { val s = it / 1000; "${s / 3600}:${two((s / 60 % 60).toInt())}:${two((s % 60).toInt())}" },
            path?.fileName(),
        ).joinToString(", ").take(NOTE_MAX)

        private fun two(n: Int) = n.toString().padStart(2, '0')
    }
}

private val GOOD_ENOUGH = setOf("better.good_enough_already", "better.not_better")

private fun plain(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

private fun JsonObject.isSameAs(copy: Copy): Boolean {
    if (copy.release != null && plain(str("name").orEmpty()) == plain(copy.release)) return true
    val size = double("size")?.toLong() ?: return false
    return copy.size > 0 && kotlin.math.abs(size - copy.size) < copy.size / 1000 // the same file under another name
}

private fun JsonObject.replacement(slot: Int): Replacement? {
    val fails = list("reasons").filter { it.str("effect") == "fail" }
    val packed = strings("slot_ids").size > 1 // a season pack would replace the other episodes too
    if (packed || int("slot_id") != slot || str("state") == "turned_down" || int("seeders") == 0) return null
    if (fails.any { it.str("code") !in GOOD_ENOUGH } || (fails.isEmpty() && bool("needs_force"))) return null
    return Replacement(
        int("id") ?: return null, str("name") ?: return null, double("size")?.toLong() ?: 0, int("seeders"),
        str("source_name"), fails.mapNotNull { it.str("text") }.toSet(),
    )
}
