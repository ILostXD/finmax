package com.finmax.holyarrs

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A file as the media server knows it: HolyArrs' delete preview has no sizes. */
class MediaFile(val path: String?, val size: Long)

class WatchedEpisode(val season: Int, val number: Int, val watched: Boolean)

enum class Progress { FINISHED, STARTED, NOT_STARTED }

/** Someone else on the media server, and how far they got. */
class OtherViewer(val name: String, val progress: Progress)

/** What to offer to delete: a [season], or the whole movie or show when null. */
data class CleanupScope(val season: Int?)

/** A delete HolyArrs has previewed. Nothing has happened yet. */
class CleanupOffer internal constructor(
    val titleId: Int,
    val name: String,
    val scope: CleanupScope,
    val bytes: Long,
    val fileCount: Int,
    val holdingDays: Int,
    /** The server removes files at once: there is no way back. */
    val permanent: Boolean,
    /** Files HolyArrs didn't add; it leaves them alone. */
    val staying: Int,
    /** Null when nobody can tell. */
    val others: List<OtherViewer>?,
    internal val paths: Set<String>,
) {
    val what get() = scope.season?.let { "$name, season $it" } ?: name
    val size get() = if (bytes > 0) readableSize(bytes) else null

    /** Who still has it to watch, the most important fact, or that we don't know. */
    val warning: String? get() {
        val people = others ?: return "finmax can't tell whether others have watched this."
        val started = people.filter { it.progress == Progress.STARTED }.map { it.name }
        val not = people.filter { it.progress == Progress.NOT_STARTED }.map { it.name }
        return listOfNotNull(
            started.takeIf { it.isNotEmpty() }?.let { "${names(it)} started this and ${if (it.size == 1) "hasn't" else "haven't"} finished." },
            not.takeIf { it.isNotEmpty() }?.let { "${names(it)} ${if (it.size == 1) "hasn't" else "haven't"} watched this." },
        ).joinToString(" ").ifEmpty { null }
    }

    val afterwards get() = if (permanent) "HolyArrs is set to delete files at once, so this can't be undone."
    else "The ${if (fileCount == 1) "file stays" else "files stay"} restorable in HolyArrs for $holdingDays days. The space is freed after that, or once the torrent stops seeding."
}

class CleanupChanged : Exception("The files changed since this was shown, so nothing was deleted.")

class RestoreFailed(message: String) : Exception(message)

/** "Watched and gone": offers to free the space of something just watched to the end. */
class HolyArrsCleanup(private val client: HolyArrsClient) {
    /**
     * The delete HolyArrs would do, or null when there is nothing to offer: a title it doesn't
     * have, one marked Keep or protected, a season still coming out, or no files of its own.
     */
    suspend fun offer(movie: Boolean, tmdbId: Int, scope: CleanupScope, files: List<MediaFile>, others: List<OtherViewer>?): CleanupOffer? {
        val titleId = client.get("metadata/${if (movie) "movie" else "show"}/$tmdbId").int("title_id") ?: return null
        if (client.get("titles/$titleId/keep").bool("keep")) return null
        if (!movie) {
            val seasons = client.get("titles/$titleId/seasons").list("seasons")
            if (seasons.any { (scope.season == null || it.int("number") == scope.season) && (it.int("not_out_yet") ?: 0) > 0 }) return null
        }
        val plan = plan(titleId, scope, apply = false)
        val held = plan.held()
        if (held.isEmpty() || plan.list("protected").isNotEmpty() || plan.bool("skipped")) return null
        val everyone = others ?: if (scope.season == null) everyoneFinished(titleId) else null
        val names = held.map { it.fileName() }.toSet()
        return CleanupOffer(
            titleId = titleId,
            name = plan.str("name").orEmpty(),
            scope = scope,
            bytes = files.filter { it.path?.fileName() in names }.sumOf { it.size },
            fileCount = held.size,
            holdingDays = plan.int("holding_days") ?: 7,
            permanent = plan.bool("delete_at_once"),
            staying = plan.list("kept").size,
            others = everyone,
            paths = held,
        )
    }

    /**
     * Does exactly what was shown: previews again first and stops if the files are no longer the
     * same. Returns the ids [restore] takes; empty when there is no way back.
     */
    suspend fun delete(offer: CleanupOffer): List<Int> {
        if (plan(offer.titleId, offer.scope, apply = false).held() != offer.paths) throw CleanupChanged()
        return plan(offer.titleId, offer.scope, apply = true).list("held").filter { !it.bool("deleted") }.mapNotNull { it.int("file_id") }
    }

    /** Puts deleted files (and their subtitles) back where they were. */
    suspend fun restore(ids: List<Int>) {
        val done = client.post("holding/restore", buildJsonObject { put("ids", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }) }, manager = true) as JsonObject
        val back = done.list("results").filter { it.str("result") == "restored" }.mapNotNull { it.int("id") }.toSet()
        val failed = ids.filter { it !in back }
        if (failed.isNotEmpty()) throw RestoreFailed(
            "${if (ids.size == 1) "The file wasn't" else "${failed.size} of ${ids.size} files weren't"} restored" +
                (done.list("results").firstOrNull { it.int("id") in failed }?.str("result")?.let { ": $it" } ?: "") + ". Try Recently deleted in HolyArrs.",
        )
    }

    private suspend fun plan(titleId: Int, scope: CleanupScope, apply: Boolean): JsonObject =
        client.post(
            "titles/$titleId/delete",
            buildJsonObject {
                put("delete_files", true)
                put("apply", apply)
                scope.season?.let { put("season", it) }
            },
            manager = true,
        ) as JsonObject

    /** An empty list when HolyArrs knows everyone finished it, null when it can't say. */
    private suspend fun everyoneFinished(titleId: Int): List<OtherViewer>? = runCatching {
        val o = client.get("library/watched-cleanup", "days" to "0", manager = true)
        if (o.bool("enabled") && o.list("found").any { it.int("id") == titleId }) emptyList<OtherViewer>() else null
    }.getOrNull()

    companion object {
        /**
         * What an episode just finished completes: the whole show when it has ended and nothing is
         * left to watch, else its season when it was the last one of it, else nothing. Specials
         * don't count either way.
         */
        fun completed(episodes: List<WatchedEpisode>, season: Int, number: Int, showEnded: Boolean): CleanupScope? {
            val regular = episodes.filter { it.season > 0 }
            val mine = regular.filter { it.season == season }
            if (mine.isEmpty() || number < mine.maxOf { it.number } || mine.any { !it.watched }) return null
            return CleanupScope(if (showEnded && regular.all { it.watched }) null else season)
        }

        fun progress(watched: List<Boolean>, touched: Boolean) = when {
            watched.isNotEmpty() && watched.all { it } -> Progress.FINISHED
            touched || watched.any { it } -> Progress.STARTED
            else -> Progress.NOT_STARTED
        }
    }
}

private fun JsonObject.held() = list("held").mapNotNull { it.str("path") }.toSet()

// The same file has different folders in HolyArrs' container and Jellyfin's; its name is the same.
internal fun String.fileName() = substringAfterLast('/').substringAfterLast('\\')

private fun names(n: List<String>) = if (n.size == 1) n[0] else n.dropLast(1).joinToString(", ") + " and " + n.last()

fun readableSize(bytes: Long): String {
    val gb = bytes / 1_000_000_000.0
    if (gb < 1) return "${(bytes / 1_000_000).coerceAtLeast(1)} MB"
    val tenths = (gb * 10 + 0.5).toLong()
    return if (tenths >= 1000 || tenths % 10 == 0L) "${tenths / 10} GB" else "${tenths / 10}.${tenths % 10} GB"
}
