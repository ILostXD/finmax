package com.finmax.holyarrs

import com.finmax.data.DiscoverSource
import com.finmax.data.SeerrDetails
import com.finmax.data.SeerrGenre
import com.finmax.data.SeerrItem
import com.finmax.data.SeerrPage
import com.finmax.data.SeerrPerson
import com.finmax.data.SeerrPersonInfo
import com.finmax.data.SeerrSeason
import com.finmax.data.TrailerStream
import com.finmax.data.Career
import com.finmax.data.tmdbImage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

/**
 * Discover through HolyArrs' Explore and asks. [library] maps "movie/603" or "tv/1399" (TMDB ids)
 * to Jellyfin item ids: HolyArrs' own `in_library` only says it tracks a title, file or not, so
 * what can be watched is read from Jellyfin.
 */
class HolyArrsDiscover(
    private val client: HolyArrsClient,
    private val on: () -> Boolean,
    private val library: suspend () -> Map<String, String>,
) : DiscoverSource {
    override val label = "HolyArrs"
    override val isConfigured get() = on() && client.isSignedIn

    /** Where page n of a list starts: HolyArrs answers with the next page to ask for, which may skip some. */
    private val cursors = mutableMapOf<String, Int>()

    override suspend fun version(): String = client.refresh().name

    override suspend fun trending(p: Int) = row("trending", null, p)
    override suspend fun popularMovies(p: Int) = catalog("movies", null, p)
    override suspend fun popularShows(p: Int) = catalog("shows", null, p)
    override suspend fun upcomingMovies(p: Int) = row("upcoming", "movie", p)
    override suspend fun upcomingShows(p: Int) = row("upcoming", "show", p)
    override suspend fun genre(g: SeerrGenre, p: Int) = catalog(tab(g.mediaType), g.id, p)

    /** One row of up to 20 titles; HolyArrs doesn't page these. */
    private suspend fun row(row: String, kind: String?, p: Int): SeerrPage {
        if (p > 1) return SeerrPage(emptyList(), false)
        val q = listOfNotNull("row" to row, kind?.let { "kind" to it })
        return SeerrPage(items(client.get("discover", *q.toTypedArray()).list("items")), false)
    }

    private suspend fun catalog(tab: String, genre: Int?, p: Int): SeerrPage {
        val list = "$tab/$genre"
        val page = if (p == 1) 1 else cursors["$list/$p"] ?: return SeerrPage(emptyList(), false)
        val q = listOfNotNull("type" to tab, genre?.let { "with" to it.toString() }, "page" to page.toString())
        val o = client.get("explore/catalog", *q.toTypedArray())
        val next = o.int("next") ?: 0
        if (next > 0) cursors["$list/${p + 1}"] = next
        return SeerrPage(items(o.list("items")), next > 0)
    }

    override suspend fun genres(mediaType: String): List<SeerrGenre> =
        client.get("explore/genre-row", "type" to tab(mediaType)).list("genres").mapNotNull { g ->
            SeerrGenre(g.int("id") ?: return@mapNotNull null, g.str("name").orEmpty(), picture(g.str("backdrop"))?.let { tmdbImage(it, "w780") }, mediaType)
        }

    override suspend fun search(query: String, p: Int): SeerrPage {
        if (p > 1) return SeerrPage(emptyList(), false)
        return coroutineScope {
            val lib = library()
            val both = listOf("titles" to "movie", "shows" to "tv").map { (route, type) ->
                async { runCatching { client.get("$route/lookup", "term" to query).list(if (type == "movie") "movies" else "shows").mapNotNull { looked(it, type, lib) } } }
            }.awaitAll()
            // One kind can be turned off in HolyArrs; only both failing is an error.
            if (both.all { it.isFailure }) throw both.first().exceptionOrNull()!!
            val (movies, shows) = both.map { it.getOrDefault(emptyList()) }
            SeerrPage((0 until maxOf(movies.size, shows.size)).flatMap { listOfNotNull(movies.getOrNull(it), shows.getOrNull(it)) }, false)
        }
    }

    override suspend fun person(personId: Int): SeerrPersonInfo {
        val page = client.get("people/$personId")
        val o = page.obj("person")
        val stats = page.obj("stats")
        return SeerrPersonInfo(
            o.str("name").orEmpty(), o.str("birthday"), o.str("deathday"), o.str("birthplace"), o.str("biography"),
            picture(o.str("profile"))?.let { tmdbImage(it, "h632") },
            o.str("department"), Career(stats.int("films"), stats.int("shows"), stats.int("first_year")),
        )
    }

    /** Movies only: HolyArrs lists no shows for a person. */
    override suspend fun credits(personId: Int): List<SeerrItem> {
        val lib = library()
        return client.get("people/$personId", "sort" to "popular", "role" to "all", "page_size" to "100")
            .list("movies").mapNotNull { looked(it, "movie", lib) }.distinctBy { it.key }
    }

    override suspend fun similar(item: SeerrItem): List<SeerrItem> = items(page(item).list("similar"))

    private suspend fun page(item: SeerrItem) = client.get("metadata/${kind(item.mediaType)}/${item.tmdbId}")

    override suspend fun details(item: SeerrItem): SeerrDetails {
        val o = page(item)
        val titleId = o.int("title_id")
        val ask = o.obj("ask")
        val jellyfinId = library()[item.key]
        val held = if (!item.isMovie && titleId != null) {
            runCatching { client.get("titles/$titleId/seasons").list("seasons") }.getOrDefault(emptyList()).associateBy { it.int("number") }
        } else emptyMap()
        val seasons = o.list("seasons").mapNotNull { s ->
            val n = s.int("number")?.takeIf { it > 0 } ?: return@mapNotNull null // 0 is specials
            SeerrSeason(n, "Season $n", s.int("episode_count") ?: 0, seasonStatus(held[n], ask, n))
        }
        val people = o.list("people")
        val status = status(jellyfinId != null, ask.str("state"), titleId != null)
        return SeerrDetails(
            tagline = o.str("tagline"),
            runtimeMin = o.int("runtime_minutes") ?: o.int("episode_runtime"),
            genres = o.strings("genres").take(3),
            cast = people.filter { it.str("role") == "actor" }.take(16).map {
                SeerrPerson(it.int("id") ?: 0, it.str("name").orEmpty(), it.str("character"), picture(it.str("profile"))?.let { p -> tmdbImage(p, "w185") })
            },
            director = people.firstOrNull { it.str("role") == "director" }.str("name"),
            seasons = seasons,
            // A show that's here with seasons still open to ask for is only partly here.
            status = if (status == 5 && seasons.any { it.status <= 1 }) 4 else status,
            jellyfinId = jellyfinId,
            certification = o.str("rating"),
            // HolyArrs lets people take back their own ask only while it waits for approval.
            requestId = ask.int("id")?.takeIf { ask.str("state") == "asked" && ask.bool("mine") },
            overview = o.str("overview"),
            rating = o.double("score")?.takeIf { it > 0 },
            logoPath = logo(o),
        )
    }

    override val hasLogos get() = true

    /**
     * HolyArrs answers in English and then knows only English logos, so a title with none is asked for once
     * more in its own language, if that is written in letters every reader knows (Eşref Tek).
     */
    private suspend fun logo(o: JsonElement): String? {
        fun png(e: JsonElement) = picture(e.str("logo"))?.takeIf { it.endsWith(".png") }
        png(o)?.let { return it }
        val language = o.str("original_language")?.takeIf { it != "en" } ?: return null
        val name = o.str("original_title")?.takeIf { t -> t.none { it.isLetter() && it > '\u024F' && it !in '\u1E00'..'\u1EFF' } } ?: return null
        if (name.none { it.isLetter() }) return null
        return runCatching { png(client.get("metadata/${o.str("kind")}/${o.str("tmdb_id")}", language = language)) }.getOrNull()
    }

    /** YouTube's own address first, then the same stream passed on by HolyArrs, for where YouTube turns this device away. */
    override suspend fun trailer(item: SeerrItem): List<TrailerStream> {
        val o = client.get("trailer/${kind(item.mediaType)}/${item.tmdbId}")
        if (o.str("type") != "hls") return emptyList()
        return listOfNotNull(o.str("url")?.takeIf { it.startsWith("https://") }?.let { TrailerStream(it) }, o.str("proxy_url")?.let(client::stream))
    }

    override suspend fun critics(item: SeerrItem): Int? =
        client.get("extras/${kind(item.mediaType)}/${item.tmdbId}").list("scores")
            .firstOrNull { it.str("source") == "rt_critics" }?.double("value")?.roundToInt()

    /** The title a key like "movie/603" stands for. */
    suspend fun title(key: String): SeerrItem? {
        val (type, id) = key.split("/")
        val o = client.get("metadata/${kind(type)}/$id") as JsonObject
        return listed(o, library())?.copy(
            logoPath = logo(o), inCinemas = o.obj("dates").str("theaters"),
            atHome = o.obj("dates").let { d -> listOfNotNull(d.str("digital"), d.str("physical"), d.str("first_air")).minOrNull() },
        )
    }

    override suspend fun requests(take: Int): List<SeerrItem> = coroutineScope {
        val lib = library()
        client.get("asks", "limit" to take.toString()).list("asks")
            .filter { it.str("state") != "turned_down" && it.str("kind") in setOf("movie", "show") }
            .mapNotNull { a -> (a.int("tmdb_id") ?: return@mapNotNull null) to a }
            .map { (id, a) ->
                // An ask has no backdrop or story; the title's page does.
                async {
                    runCatching {
                        val kind = a.str("kind")!!
                        listed(client.get("metadata/$kind/$id") as JsonObject, lib)
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
    }

    override suspend fun request(item: SeerrItem, seasons: List<Int>?): Int? {
        val body = buildJsonObject {
            put("id", "tmdb:${item.tmdbId}")
            put("kind", kind(item.mediaType))
            if (!item.isMovie && seasons != null) put("seasons", buildJsonArray { seasons.forEach { add(JsonPrimitive(it)) } })
        }
        return client.post("asks", body).obj("ask").int("id")
    }

    override suspend fun cancelRequest(requestId: Int, mediaId: Int?) {
        client.delete("asks/$requestId")
    }

    private suspend fun items(list: List<JsonObject>): List<SeerrItem> {
        val lib = library()
        return list.mapNotNull { listed(it, lib) }
    }

    /** A title as Explore lists it. */
    private fun listed(o: JsonObject, lib: Map<String, String>): SeerrItem? =
        item(o, o.int("tmdb_id"), if (o.str("kind") == "show") "tv" else "movie", lib)

    /** A title as a lookup or a person's page lists it: ids in a map, no kind. */
    private fun looked(o: JsonObject, type: String, lib: Map<String, String>): SeerrItem? = item(o, o.obj("ids").int("tmdb"), type, lib)

    private fun item(o: JsonObject, tmdb: Int?, type: String, lib: Map<String, String>): SeerrItem? {
        if (tmdb == null || o.bool("never_add")) return null
        val jellyfinId = lib["$type/$tmdb"]
        return SeerrItem(
            tmdbId = tmdb,
            mediaType = type,
            title = o.str("name").orEmpty(),
            overview = o.str("overview").orEmpty(),
            year = o.int("year")?.takeIf { it > 0 }?.toString(),
            rating = o.double("score")?.takeIf { it > 0 },
            posterPath = picture(o.str("poster")),
            backdropPath = picture(o.str("backdrop")),
            status = status(jellyfinId != null, o.obj("ask").str("state"), o.int("title_id") != null),
            jellyfinId = jellyfinId,
            role = o.strings("characters").firstOrNull(),
        )
    }

    private fun tab(mediaType: String) = if (mediaType == "movie") "movies" else "shows"
    private fun kind(mediaType: String) = if (mediaType == "movie") "movie" else "show"

    companion object {
        /** Seerr's numbers: 1 not asked for, 2 waiting, 3 on its way, 5 here. */
        fun status(inJellyfin: Boolean, ask: String?, tracked: Boolean): Int = when {
            inJellyfin -> 5
            ask == "asked" -> 2
            ask == "approved" || tracked -> 3
            else -> 1
        }

        fun seasonStatus(held: JsonObject?, ask: JsonObject?, number: Int): Int {
            val have = held.int("in_library") ?: 0
            val asked = ask.str("state").takeIf { ask != null && ((ask["seasons"] as? kotlinx.serialization.json.JsonArray).isNullOrEmpty() || number.toString() in ask.strings("seasons")) }
            return when {
                have > 0 && have >= (held.int("aired") ?: 0) -> 5
                have > 0 -> 4
                asked == "asked" -> 2
                asked == "approved" || held.bool("keep_up_to_date") -> 3
                else -> 1
            }
        }

        /**
         * A picture as [tmdbImage] takes it: the TMDB path, so each screen asks for its own size.
         * HolyArrs' own artwork needs a sign-in the image loader doesn't have, so it is left out.
         */
        fun picture(url: String?): String? = when {
            url == null -> null
            "image.tmdb.org/t/p/" in url || "/artwork/tmdb/" in url -> "/" + url.substringBefore('?').substringAfterLast('/')
            url.startsWith("http") -> url
            else -> null
        }
    }
}
