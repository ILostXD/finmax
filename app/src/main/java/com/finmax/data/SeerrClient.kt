package com.finmax.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Seerr API client (the endpoints Wholphin and Jellyseerr's own web app use): discover lists,
 * genres, search, a title's details and requests. Auth: the `X-Api-Key` header.
 */
class SeerrClient(private val http: OkHttpClient, private val settings: SettingsStore) : DiscoverSource {
    override val label = "Seerr"
    override val isConfigured get() = settings.current.seerrUrl.isNotBlank() && !settings.seerrApiKey.isNullOrBlank()

    private fun url(path: String) = "${settings.current.seerrUrl.trim().trimEnd('/')}/api/v1/$path".toHttpUrl().newBuilder()

    private suspend fun call(req: Request.Builder): String = withContext(Dispatchers.IO) {
        val key = settings.seerrApiKey ?: error("Seerr API key is not set")
        http.newCall(req.header("X-Api-Key", key).header("Accept", "application/json").build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            when {
                r.code == 401 || r.code == 403 -> error("Seerr rejected the API key")
                !r.isSuccessful -> error("Seerr error ${r.code}: ${body.take(160)}")
                else -> body
            }
        }
    }

    private suspend fun get(path: String, vararg query: Pair<String, String>): String {
        val b = url(path)
        query.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return call(Request.Builder().url(b.build()))
    }

    override suspend fun version(): String = JSONObject(get("status")).optString("version", "?")

    private suspend fun page(path: String, page: Int, vararg query: Pair<String, String>): SeerrPage {
        val o = JSONObject(get(path, "page" to page.toString(), *query))
        val results = o.optJSONArray("results") ?: JSONArray()
        val items = (0 until results.length()).mapNotNull { parse(results.getJSONObject(it)) }
        return SeerrPage(items, page < o.optInt("totalPages", 1))
    }

    override suspend fun trending(p: Int) = page("discover/trending", p)
    override suspend fun popularMovies(p: Int) = page("discover/movies", p)
    override suspend fun popularShows(p: Int) = page("discover/tv", p)
    override suspend fun upcomingMovies(p: Int) = page("discover/movies/upcoming", p)
    override suspend fun upcomingShows(p: Int) = page("discover/tv/upcoming", p)
    override suspend fun genre(g: SeerrGenre, p: Int) =
        page(if (g.mediaType == "movie") "discover/movies/genre/${g.id}" else "discover/tv/genre/${g.id}", p)
    override suspend fun search(query: String, p: Int) = page("search", p, "query" to query)
    override suspend fun person(personId: Int): SeerrPersonInfo {
        val o = JSONObject(get("person/$personId"))
        fun str(k: String) = o.optString(k).takeIf { it.isNotBlank() && it != "null" }
        return SeerrPersonInfo(
            o.optString("name"), str("birthday"), str("deathday"), str("placeOfBirth"), str("biography"),
            str("profilePath")?.takeIf { it.startsWith("/") }?.let { "${TMDB_IMG}h632$it" }, str("knownForDepartment"),
        )
    }

    /** Everything [personId] acted in, most popular first (Seerr returns it all at once). */
    override suspend fun credits(personId: Int): List<SeerrItem> {
        val arr = JSONObject(get("person/$personId/combined_credits")).optJSONArray("cast") ?: JSONArray()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            // Real roles first: talk-show guest spots ("Self", "Herself") are popular but say little about an actor.
            .sortedWith(
                compareBy<JSONObject> { playsSelf(it.optString("character")) }
                    .thenByDescending { it.optDouble("popularity").takeIf { p -> !p.isNaN() } ?: 0.0 },
            )
            .mapNotNull { parse(it) }.distinctBy { it.key }
    }
    override suspend fun similar(item: SeerrItem) = page("${item.mediaType}/${item.tmdbId}/recommendations", 1).items

    override suspend fun genres(mediaType: String): List<SeerrGenre> {
        val arr = JSONArray(get("discover/genreslider/${if (mediaType == "movie") "movie" else "tv"}"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { g ->
            SeerrGenre(g.optInt("id"), g.optString("name"), g.optJSONArray("backdrops")?.optString(0)?.takeIf { it.startsWith("/") }?.let { "${TMDB_IMG}w780$it" }, mediaType)
        }
    }

    /** Recent requests (anyone's), newest first, with their titles' artwork. */
    override suspend fun requests(take: Int): List<SeerrItem> = coroutineScope {
        val arr = JSONObject(get("request", "take" to take.toString(), "skip" to "0", "sort" to "added", "filter" to "all"))
            .optJSONArray("results") ?: JSONArray()
        (0 until arr.length()).mapNotNull { arr.getJSONObject(it).optJSONObject("media") }
            .map { m -> m.optString("mediaType") to m.optInt("tmdbId") }
            .filter { (t, id) -> (t == "movie" || t == "tv") && id > 0 }
            .distinct()
            .map { (t, id) -> async { runCatching { parseDetail(JSONObject(get("$t/$id")), t) }.getOrNull() } }
            .awaitAll().filterNotNull()
    }

    override suspend fun details(item: SeerrItem): SeerrDetails {
        val o = JSONObject(get("${item.mediaType}/${item.tmdbId}"))
        fun list(arr: JSONArray?) = (0 until (arr?.length() ?: 0)).map { arr!!.getJSONObject(it) }
        val credits = o.optJSONObject("credits")
        val info = o.optJSONObject("mediaInfo")
        val seasonStatus = list(info?.optJSONArray("seasons")).associate { it.optInt("seasonNumber") to it.optInt("status", 1) }
        // US certification, e.g. "PG-13" / "TV-MA", where TMDB has one.
        val cert = if (item.isMovie) {
            list(o.optJSONObject("releases")?.optJSONArray("results")).firstOrNull { it.optString("iso_3166_1") == "US" }
                ?.optJSONArray("release_dates")?.let { d -> (0 until d.length()).map { d.getJSONObject(it).optString("certification") }.firstOrNull { it.isNotBlank() } }
        } else {
            list(o.optJSONObject("contentRatings")?.optJSONArray("results")).firstOrNull { it.optString("iso_3166_1") == "US" }?.optString("rating")
        }
        return SeerrDetails(
            tagline = o.optString("tagline").takeIf { it.isNotBlank() },
            runtimeMin = o.optInt("runtime").takeIf { it > 0 } ?: o.optJSONArray("episodeRunTime")?.optInt(0)?.takeIf { it > 0 },
            genres = list(o.optJSONArray("genres")).map { it.optString("name") }.filter { it.isNotBlank() }.take(3),
            cast = list(credits?.optJSONArray("cast")).take(16).map {
                SeerrPerson(it.optInt("id"), it.optString("name"), it.optString("character").takeIf { c -> c.isNotBlank() },
                    it.optString("profilePath").takeIf { p -> p.startsWith("/") }?.let { p -> "${TMDB_IMG}w185$p" })
            },
            director = list(credits?.optJSONArray("crew")).firstOrNull { it.optString("job") == "Director" }?.optString("name"),
            seasons = list(o.optJSONArray("seasons")).map {
                SeerrSeason(it.optInt("seasonNumber"), it.optString("name"), it.optInt("episodeCount"), seasonStatus[it.optInt("seasonNumber")] ?: 1)
            }.filter { it.number > 0 }, // season 0 is specials
            status = info?.optInt("status", 1) ?: 1,
            jellyfinId = info?.optString("jellyfinMediaId")?.takeIf { it.isNotBlank() && it != "null" },
            certification = cert?.takeIf { it.isNotBlank() },
            mediaId = info?.optInt("id")?.takeIf { it > 0 },
            requestId = list(info?.optJSONArray("requests")).maxByOrNull { it.optInt("id") }?.optInt("id")?.takeIf { it > 0 },
            overview = o.optString("overview").takeIf { it.isNotBlank() },
            rating = o.optDouble("voteAverage").takeIf { !it.isNaN() && it > 0 },
        )
    }

    override suspend fun critics(item: SeerrItem): Int? =
        JSONObject(get("${item.mediaType}/${item.tmdbId}/ratings")).optDouble("criticsScore").takeIf { !it.isNaN() }?.toInt()

    /** Requests a movie, or a show's [seasons] (null = all), and returns the request's id. Seerr decides whether approval is needed. */
    override suspend fun request(item: SeerrItem, seasons: List<Int>?): Int? {
        val body = JSONObject().put("mediaType", item.mediaType).put("mediaId", item.tmdbId)
        if (!item.isMovie) body.put("seasons", seasons?.let { JSONArray(it) } ?: "all")
        val r = call(Request.Builder().url(url("request").build()).post(body.toString().toRequestBody("application/json".toMediaType())))
        return runCatching { JSONObject(r).optInt("id") }.getOrNull()?.takeIf { it > 0 }
    }

    /**
     * Takes a request back completely, like Seerr's own "Remove from Radarr/Sonarr" and "Clear data":
     * the title (and anything downloaded) leaves Radarr/Sonarr, then Seerr forgets the title and its
     * requests. Without a media id only the request is withdrawn.
     */
    override suspend fun cancelRequest(requestId: Int, mediaId: Int?) {
        if (mediaId == null) {
            call(Request.Builder().url(url("request/$requestId").build()).delete())
            return
        }
        // Fails when Radarr/Sonarr never got the title (a request still waiting for approval): nothing to remove there.
        runCatching { call(Request.Builder().url(url("media/$mediaId/file").build()).delete()) }
        call(Request.Builder().url(url("media/$mediaId").build()).delete())
    }

    private fun parse(o: JSONObject): SeerrItem? {
        val type = o.optString("mediaType")
        if (type != "movie" && type != "tv") return null // people in search results
        return parseDetail(o, type)
    }

    private fun parseDetail(o: JSONObject, type: String): SeerrItem {
        val date = o.optString(if (type == "movie") "releaseDate" else "firstAirDate").takeIf { it.length >= 4 }
        val info = o.optJSONObject("mediaInfo")
        return SeerrItem(
            tmdbId = o.optInt("id"),
            mediaType = type,
            title = o.optString(if (type == "movie") "title" else "name"),
            overview = o.optString("overview"),
            year = date?.take(4),
            rating = o.optDouble("voteAverage").takeIf { !it.isNaN() && it > 0 },
            posterPath = o.optString("posterPath").takeIf { it.startsWith("/") },
            backdropPath = o.optString("backdropPath").takeIf { it.startsWith("/") },
            status = info?.optInt("status", 1) ?: 1,
            jellyfinId = info?.optString("jellyfinMediaId")?.takeIf { it.isNotBlank() && it != "null" },
            role = o.optString("character").takeIf { it.isNotBlank() && it != "null" },
        )
    }
}
