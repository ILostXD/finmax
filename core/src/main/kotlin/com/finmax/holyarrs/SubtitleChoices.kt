package com.finmax.holyarrs

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The file being watched, with what is beside it: [foreign] names HolyArrs won't overwrite, and the site files [here] now. */
class WatchedVideo internal constructor(internal val fileId: Int, internal val base: String, internal val foreign: Set<String>, internal val here: Set<Pair<String?, String?>>)

/** Another subtitle a site offers for the file being watched. */
class SubtitleChoice internal constructor(
    internal val site: String,
    internal val key: String,
    val name: String,
    /** HolyArrs' match with this copy, out of 100. */
    val score: Int,
    val hearingImpaired: Boolean,
    val machineMade: Boolean,
    val downloads: Int,
    /** A file from another app has the name this one would get, and HolyArrs leaves those alone. */
    val blocked: Boolean,
) {
    val source get() = site
}

/** "Subtitles are bad": lists other subtitles for the file being watched and saves the one picked. */
class HolyArrsSubtitleChoices(private val client: HolyArrsClient) {
    /** Null when HolyArrs doesn't have the file at [path]. */
    suspend fun find(movie: Boolean, tmdbId: Int, path: String): WatchedVideo? {
        val titleId = client.get("metadata/${if (movie) "movie" else "show"}/$tmdbId").int("title_id") ?: return null
        val file = client.get("titles/$titleId/subtitles", manager = true).list("files")
            .filter { it.str("relative_path")?.fileName() == path.fileName() }.singleOrNull() ?: return null
        val beside = file.list("subtitles").filter { it.str("place") == "beside" && it.str("state") == "present" }
        return WatchedVideo(
            file.int("file_id") ?: return null, path.fileName().substringBeforeLast('.'),
            beside.filter { it.str("origin") == "found" }.mapNotNull { it.str("relative_path")?.fileName()?.lowercase() }.toSet(),
            beside.map { it.str("site") to it.str("site_key") }.toSet(),
        )
    }

    /** Asks the subtitle sites now, best match first. Saves nothing. [language] is a two-letter code. */
    suspend fun list(video: WatchedVideo, language: String): List<SubtitleChoice> {
        val found = client.post("files/${video.fileId}/subtitles/choices", manager = true)
        if (found.strings("sites_asked").isEmpty()) throw HolyArrsError(200, "No subtitle site can be asked right now. Try again later, or check them in HolyArrs.")
        return found.list("outcomes").filter { !it.obj("want").bool("forced") }.flatMap { it.list("choices") }
            .mapNotNull { c ->
                val lang = c.str("language") ?: return@mapNotNull null
                if (lang.substringBefore('-') != language || c.bool("forced") || c.obj("score").str("refused") != null) return@mapNotNull null
                val site = c.str("site") ?: return@mapNotNull null
                val hi = c.bool("hearing_impaired")
                SubtitleChoice(
                    site, c.str("key") ?: return@mapNotNull null,
                    c.strings("release_names").firstOrNull() ?: c.str("title") ?: site,
                    c.obj("score").int("total") ?: 0, hi, c.str("machine_made") != null, c.int("downloads") ?: 0,
                    blocked = "${video.base}.$lang${if (hi) ".hi" else ""}.srt".lowercase() in video.foreign,
                )
            }
            .filter { (it.site to it.key) !in video.here }.distinctBy { it.site to it.key }
            // One that can't be saved is no use at the top.
            .sortedWith(compareBy({ it.blocked }, { it.machineMade }, { -it.score }, { -it.downloads })).take(OPTIONS)
    }

    /** Saves [choice] beside the video and returns its file name; null when a plugin is still making it. */
    suspend fun take(video: WatchedVideo, choice: SubtitleChoice): String? =
        client.post("files/${video.fileId}/subtitles/choose", buildJsonObject { put("site", choice.site); put("key", choice.key) }, manager = true)
            .str("path")?.fileName()

    companion object {
        private const val OPTIONS = 6
        private const val MIN_FILM_MS = 20 * 60_000L

        /**
         * Whether a subtitle has so few lines that it probably only covers foreign speech. Films have
         * 5 to 15 lines a minute; X-Men: First Class's foreign-lines-only file has one.
         */
        fun coversOnlySomeLines(lines: Int, durationMs: Long) =
            lines > 0 && durationMs >= MIN_FILM_MS && lines < durationMs / 60_000.0 * 2
    }
}
