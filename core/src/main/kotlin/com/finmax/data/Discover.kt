package com.finmax.data

const val TMDB_IMG = "https://image.tmdb.org/t/p/"

/** A TMDB picture path at [size]; an address that isn't TMDB's is used as it is. */
fun tmdbImage(path: String, size: String) = if (path.startsWith("/")) "$TMDB_IMG$size$path" else path

/** One title from Seerr (Jellyseerr/Overseerr), backed by TMDB metadata. */
data class SeerrItem(
    val tmdbId: Int,
    val mediaType: String, // "movie" or "tv"
    val title: String,
    val overview: String,
    val year: String?,
    val rating: Double?,
    val posterPath: String?,
    val backdropPath: String?,
    val status: Int, // Seerr MediaStatus: 1 unknown, 2 pending, 3 processing, 4 partly available, 5 available
    /** The Jellyfin item, once it's in the library (Seerr's mediaInfo.jellyfinMediaId). */
    val jellyfinId: String? = null,
    /** Who they play in it, in a list of one person's titles. */
    val role: String? = null,
    /** The title as a picture, where it was asked for by itself. */
    val logoPath: String? = null,
    /** When it reaches cinemas, and when people at home (yyyy-mm-dd), also only there. */
    val inCinemas: String? = null, val atHome: String? = null,
    /** Its first genre, also only there. */
    val genre: String? = null,
) {
    val key get() = "$mediaType/$tmdbId"
    val poster get() = posterPath?.let { tmdbImage(it, "w342") }
    val logo get() = logoPath?.let { tmdbImage(it, "w500") }
    val backdrop get() = backdropPath?.let { tmdbImage(it, "w1280") }
    val backdropMedium get() = backdropPath?.let { tmdbImage(it, "w780") }
    val backdropSmall get() = backdropPath?.let { tmdbImage(it, "w300") }
    val statusLabel get() = seerrStatusLabel(status)
    val isMovie get() = mediaType == "movie"
}

/** Seerr's MediaStatus in the app's words ("Processing" means requested and downloading). */
fun seerrStatusLabel(status: Int) = when (status) {
    5 -> "In your library"
    4 -> "Partly in your library"
    3 -> "Requested  ·  downloading"
    2 -> "Requested"
    else -> null
}

/** One page of a Seerr list; [hasMore] says whether asking for the next page is worth it. */
class SeerrPage(val items: List<SeerrItem>, val hasMore: Boolean)

/** A genre tile from Seerr's genre slider: TMDB genre id, name and a backdrop to show on it. */
data class SeerrGenre(val id: Int, val name: String, val backdrop: String?, val mediaType: String)

data class SeerrPerson(val id: Int, val name: String, val role: String?, val photo: String?)

/** A person's page facts from TMDB, through Seerr. Dates are ISO (yyyy-mm-dd). */
data class SeerrPersonInfo(
    val name: String, val birthday: String?, val deathday: String?, val place: String?, val biography: String?, val photo: String?,
    /** TMDB's department ("Acting"). */
    val department: String? = null,
    /** Null when the service doesn't count; then it comes from the list of titles. */
    val career: Career? = null,
)

data class SeerrSeason(val number: Int, val name: String, val episodes: Int, val status: Int)

/** The extra facts for a title's page, and its current request status. */
data class SeerrDetails(
    val tagline: String?,
    val runtimeMin: Int?,
    val genres: List<String>,
    val cast: List<SeerrPerson>,
    val director: String?,
    val seasons: List<SeerrSeason>,
    val status: Int,
    val jellyfinId: String?,
    val certification: String?,
    /** The newest request for this title, which Cancel request withdraws. */
    val requestId: Int? = null,
    /** Seerr's own id for the title (mediaInfo.id), needed to remove it from Radarr/Sonarr. */
    val mediaId: Int? = null,
    /** For titles from a list that names them without: a person's films in HolyArrs come bare. */
    val overview: String? = null,
    val rating: Double? = null,
    val logoPath: String? = null,
) {
    val logo get() = logoPath?.let { tmdbImage(it, "w500") }
}

/** Where a trailer plays from. [headers] are for the server in [url] alone, never for one it points to. */
class TrailerStream(val url: String, val headers: Map<String, String> = emptyMap())

/**
 * What Discover needs from a request service. Seerr and HolyArrs both provide it; the models keep
 * Seerr's names and status numbers, which the screens were built on.
 */
interface DiscoverSource {
    /** The service's name in Discover's own sentences. */
    val label: String
    val isConfigured: Boolean

    /** Throws when the service doesn't answer or turns us away. */
    suspend fun version(): String
    suspend fun trending(p: Int = 1): SeerrPage
    suspend fun popularMovies(p: Int = 1): SeerrPage
    suspend fun popularShows(p: Int = 1): SeerrPage
    suspend fun upcomingMovies(p: Int = 1): SeerrPage
    suspend fun upcomingShows(p: Int = 1): SeerrPage
    suspend fun genres(mediaType: String): List<SeerrGenre>
    suspend fun genre(g: SeerrGenre, p: Int = 1): SeerrPage
    suspend fun search(query: String, p: Int = 1): SeerrPage
    suspend fun person(personId: Int): SeerrPersonInfo
    suspend fun credits(personId: Int): List<SeerrItem>
    suspend fun similar(item: SeerrItem): List<SeerrItem>
    suspend fun details(item: SeerrItem): SeerrDetails
    suspend fun requests(take: Int = 20): List<SeerrItem>

    /** Whether titles come with their logo; where they don't, nothing waits for one. */
    val hasLogos: Boolean get() = false

    /** The title's trailer as HLS, the best address first; empty when there is none to play. */
    suspend fun trailer(item: SeerrItem): List<TrailerStream> = emptyList()

    /** The critics' score on Rotten Tomatoes in percent; null when it has none. */
    suspend fun critics(item: SeerrItem): Int? = null

    /** Requests a movie, or a show's [seasons] (null = all); returns the request's id when known. */
    suspend fun request(item: SeerrItem, seasons: List<Int>? = null): Int?
    suspend fun cancelRequest(requestId: Int, mediaId: Int?)
}
