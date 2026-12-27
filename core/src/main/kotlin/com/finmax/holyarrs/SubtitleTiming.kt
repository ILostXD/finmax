package com.finmax.holyarrs

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A subtitle file beside the video, as HolyArrs tracks it. Every change to it gives it a new [id]. */
class SubtitleFile internal constructor(
    val id: Int,
    /** HolyArrs saved it. It leaves files from anywhere else alone. */
    val ours: Boolean,
    internal val titleId: Int,
    internal val name: String,
)

/** Subtitle fixes that stick: writes a timing correction into the subtitle file, for every device. */
class HolyArrsSubtitles(private val client: HolyArrsClient) {
    /** The subtitle file at [path] of a movie or show, or null when HolyArrs doesn't track it. */
    suspend fun find(movie: Boolean, tmdbId: Int, path: String): SubtitleFile? =
        client.get("metadata/${if (movie) "movie" else "show"}/$tmdbId").int("title_id")?.let { find(it, path.fileName()) }

    private suspend fun find(titleId: Int, name: String): SubtitleFile? =
        client.get("titles/$titleId/subtitles", manager = true).list("files").flatMap { it.list("subtitles") }
            .filter { it.str("place") == "beside" && it.str("state") == "present" && it.str("relative_path")?.fileName() == name }
            .singleOrNull() // two copies with one name: never guess which
            ?.let { row -> row.int("ID")?.let { SubtitleFile(it, row.str("origin") in OURS, titleId, name) } }

    /**
     * Rewrites the file so a line at `t` moves to `t * scale + offsetMs`: the same rule and sign as
     * finmax's own correction (positive is later). Returns the file as it is now.
     */
    suspend fun save(file: SubtitleFile, offsetMs: Long, scale: Double): SubtitleFile = change(file, "sync") {
        client.post(
            "subtitles/${file.id}/sync",
            buildJsonObject {
                put("offset_ms", offsetMs)
                if (scale != 1.0) { put("from_fps", scale * 100); put("to_fps", 100) }
            },
            manager = true,
        )
    }

    /** Puts back the text from before [save]. */
    suspend fun undo(file: SubtitleFile): SubtitleFile = change(file, "undo") { client.post("subtitles/${file.id}/sync/undo", manager = true) }

    private suspend fun change(file: SubtitleFile, what: String, send: suspend () -> JsonElement): SubtitleFile {
        val id = try {
            send().int("ID") ?: error("HolyArrs didn't confirm the $what.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: HolyArrsError) {
            throw e
        } catch (e: Exception) {
            // No answer: it may still have happened, and then a second correction would double it.
            runCatching { find(file.titleId, file.name) }.getOrNull()?.id?.takeIf { it != file.id } ?: throw e
        }
        return SubtitleFile(id, true, file.titleId, file.name)
    }

    private companion object { val OURS = setOf("fetched", "by_hand") }
}
