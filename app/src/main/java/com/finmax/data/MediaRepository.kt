package com.finmax.data

import com.finmax.holyarrs.HolyArrsCleanup
import com.finmax.holyarrs.OtherViewer
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import org.jellyfin.sdk.api.client.extensions.playlistsApi
import org.jellyfin.sdk.api.client.extensions.genresApi
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.moviesApi
import org.jellyfin.sdk.api.client.extensions.playStateApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.api.client.extensions.userViewsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.RecommendationDto
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.UpdateUserItemDataDto
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetLatestMediaRequest
import org.jellyfin.sdk.model.api.request.GetNextUpRequest
import org.jellyfin.sdk.model.api.request.GetResumeItemsRequest
import java.util.UUID

/** Library types FINMAX can browse and play today. Music, live TV and books are not supported yet. */
val SupportedViews = setOf(CollectionType.MOVIES, CollectionType.TVSHOWS, CollectionType.BOXSETS, CollectionType.HOMEVIDEOS)

enum class SortChoice(val label: String, val by: ItemSortBy, val order: SortOrder) {
    NAME("A–Z", ItemSortBy.SORT_NAME, SortOrder.ASCENDING),
    ADDED("Recently added", ItemSortBy.DATE_CREATED, SortOrder.DESCENDING),
    RELEASED("Release date", ItemSortBy.PREMIERE_DATE, SortOrder.DESCENDING),
    RATING("Rating", ItemSortBy.COMMUNITY_RATING, SortOrder.DESCENDING),
    PLAYED("Last watched", ItemSortBy.DATE_PLAYED, SortOrder.DESCENDING),
    RUNTIME("Runtime", ItemSortBy.RUNTIME, SortOrder.ASCENDING),
    RANDOM("Shuffle", ItemSortBy.RANDOM, SortOrder.ASCENDING),
}

enum class FilterChoice(val label: String, val filter: ItemFilter?) {
    ALL("All", null),
    UNWATCHED("Unwatched", ItemFilter.IS_UNPLAYED),
    WATCHED("Watched", ItemFilter.IS_PLAYED),
    FAVORITES("My List", ItemFilter.IS_FAVORITE),
    IN_PROGRESS("In progress", ItemFilter.IS_RESUMABLE),
}

/** All Jellyfin library reads/writes go through here; screens never talk to the SDK directly. */
class MediaRepository(private val session: Session) {
    private val api = session.api
    private val userId = session.userId
    private val settings get() = com.finmax.FinmaxApp.instance.settings

    private val cardFields = listOf(
        ItemFields.OVERVIEW, ItemFields.GENRES, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO,
        ItemFields.CHILD_COUNT, ItemFields.MEDIA_SOURCE_COUNT,
    )
    private val detailFields = cardFields + listOf(
        ItemFields.PEOPLE, ItemFields.STUDIOS, ItemFields.TAGLINES, ItemFields.MEDIA_SOURCES,
        ItemFields.MEDIA_STREAMS, ItemFields.PROVIDER_IDS, ItemFields.PATH, ItemFields.EXTERNAL_URLS,
        ItemFields.REMOTE_TRAILERS, ItemFields.TRICKPLAY, ItemFields.PRODUCTION_LOCATIONS,
    )

    /** Titles from the server also bring what is known about them up to date. */
    private suspend fun live(load: suspend () -> List<BaseItemDto>): List<BaseItemDto> {
        val asked = LiveItems.now()
        return load().also { if (current) LiveItems.loaded(it, asked) }
    }

    /** False for a profile that is only being looked at ("Who's watching?"). */
    private val current get() = com.finmax.FinmaxApp.instance.sessions.session.value === session

    suspend fun views(): List<BaseItemDto> =
        api.userViewsApi.getUserViews(userId = userId).content.items.filter { it.collectionType in SupportedViews }

    suspend fun resume(limit: Int = 24): List<BaseItemDto> = live {
        api.itemsApi.getResumeItems(
            GetResumeItemsRequest(userId = userId, limit = limit, fields = cardFields, mediaTypes = listOf(MediaType.VIDEO), enableUserData = true),
        ).content.items
    }

    suspend fun nextUp(limit: Int = 24, seriesId: UUID? = null): List<BaseItemDto> = live {
        api.tvShowsApi.getNextUp(
            GetNextUpRequest(userId = userId, limit = limit, fields = cardFields, seriesId = seriesId, enableResumable = false, enableUserData = true),
        ).content.items.let { all ->
            val hidden = if (seriesId == null) settings.hiddenNext(session.user.userId) else emptySet()
            all.filter { it.id.toString() !in hidden }
        }
    }

    /** Half-watched first, then the next episode of shows not already in progress. */
    suspend fun continueWatching(limit: Int = 24, begun: Boolean = true, next: Boolean = true): List<BaseItemDto> = kotlinx.coroutines.coroutineScope {
        val resume = async { if (begun) resume(limit) else emptyList() }
        val after = async { if (next) nextUp(limit) else emptyList() }
        val r = resume.await()
        val busy = r.mapNotNull { it.seriesId }.toSet()
        (r + after.await().filter { it.seriesId !in busy }).distinctBy { it.id }
    }

    suspend fun latest(parentId: UUID, limit: Int = 24): List<BaseItemDto> = live {
        api.userLibraryApi.getLatestMedia(
            GetLatestMediaRequest(userId = userId, parentId = parentId, limit = limit, fields = cardFields, groupItems = true),
        ).content
    }

    suspend fun recommendations(): List<RecommendationDto> =
        api.moviesApi.getMovieRecommendations(userId = userId, fields = cardFields, categoryLimit = 3, itemLimit = 16).content

    /** Server genres with duplicates (Sci-Fi / Science Fiction, ...) merged under one name. */
    suspend fun genres(parentId: UUID?): List<BaseItemDto> =
        api.genresApi.getGenres(userId = userId, parentId = parentId, sortBy = listOf(ItemSortBy.SORT_NAME)).content.items
            .filter { it.name != null }
            .groupBy { genreName(it.name!!) }
            .map { (name, group) ->
                genreMembers[name] = group.mapNotNull { it.name }.toSet()
                group.first().copy(name = name)
            }
            .sortedBy { it.name }

    /** Every genre as the server spells it. */
    suspend fun genreNames(): List<String> = api.genresApi.getGenres(userId = userId).content.items.mapNotNull { it.name }

    /** Unwatched movies and shows in any order, of any of [genres] (server spelling) when given. */
    suspend fun unwatched(genres: List<String>?): List<BaseItemDto> = live {
        api.itemsApi.getItems(
            GetItemsRequest(
                userId = userId, recursive = true, includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), genres = genres,
                filters = listOf(ItemFilter.IS_UNPLAYED), sortBy = listOf(ItemSortBy.RANDOM), limit = 300, fields = cardFields, enableUserData = true,
            ),
        ).content.items
    }

    /** Real server names behind each merged genre, so browsing one finds all of them. */
    private val genreMembers = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    suspend fun items(
        parentId: UUID? = null,
        types: List<BaseItemKind>? = null,
        sort: SortChoice = SortChoice.NAME,
        filter: FilterChoice = FilterChoice.ALL,
        genre: String? = null,
        search: String? = null,
        start: Int = 0,
        limit: Int = 60,
        recursive: Boolean = true,
        personIds: List<UUID>? = null,
        ids: List<UUID>? = null,
    ): BaseItemDtoQueryResult {
        val asked = LiveItems.now()
        return load(parentId, types, sort, filter, genre, search, start, limit, recursive, personIds, ids).also { if (current) LiveItems.loaded(it.items, asked) }
    }

    private suspend fun load(
        parentId: UUID?, types: List<BaseItemKind>?, sort: SortChoice, filter: FilterChoice, genre: String?,
        search: String?, start: Int, limit: Int, recursive: Boolean, personIds: List<UUID>?, ids: List<UUID>?,
    ): BaseItemDtoQueryResult = api.itemsApi.getItems(
        GetItemsRequest(
            userId = userId,
            parentId = parentId,
            includeItemTypes = types,
            recursive = recursive,
            sortBy = listOf(sort.by, ItemSortBy.SORT_NAME),
            sortOrder = listOf(sort.order, SortOrder.ASCENDING),
            filters = listOfNotNull(filter.filter),
            genres = genre?.let { (genreMembers[it] ?: setOf(it)).toList() },
            searchTerm = search,
            personIds = personIds,
            ids = ids,
            startIndex = start,
            limit = limit,
            fields = cardFields,
            enableTotalRecordCount = true,
            enableUserData = true,
        ),
    ).content

    suspend fun recentlyWatched(limit: Int = 24) = items(
        types = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE), sort = SortChoice.PLAYED, filter = FilterChoice.WATCHED, limit = limit,
    ).items

    suspend fun item(id: UUID): BaseItemDto = live {
        api.itemsApi.getItems(GetItemsRequest(userId = userId, ids = listOf(id), fields = detailFields, enableUserData = true)).content.items
    }.firstOrNull() ?: error("Item not found")

    private val tmdbLock = kotlinx.coroutines.sync.Mutex()
    private var tmdbKnown: Pair<Long, Map<String, String>>? = null

    /** "movie/603" / "tv/1399" (TMDB ids) → item id, for everything this profile can see. Kept for five minutes. */
    suspend fun tmdbIds(): Map<String, String> = tmdbLock.withLock {
        val now = System.currentTimeMillis()
        tmdbKnown?.let { (at, map) -> if (now - at < 5 * 60_000) return@withLock map }
        askTmdbIds().also { tmdbKnown = now to it }
    }

    fun forgetTmdbIds() { tmdbKnown = null }

    private suspend fun askTmdbIds(): Map<String, String> = api.itemsApi.getItems(
        GetItemsRequest(
            userId = userId, recursive = true, includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
            fields = listOf(ItemFields.PROVIDER_IDS), enableUserData = false, enableImages = false,
        ),
    ).content.items.mapNotNull { i ->
        i.providerIds?.entries?.firstOrNull { it.key.equals("Tmdb", true) }?.value?.let { "${mediaTypeOf(i.type)}/$it" to i.id.toString() }
    }.toMap()

    /**
     * How far everyone else who can see these [items] got (one movie, or episodes of [seriesId]).
     * Only a Jellyfin administrator may ask that; null for anyone else.
     */
    suspend fun otherViewers(items: Set<UUID>, seriesId: UUID?): List<OtherViewer>? = runCatching {
        api.userApi.getUsers(isDisabled = false).content.filter { it.id != userId }.mapNotNull { u ->
            val theirs = api.itemsApi.getItems(
                GetItemsRequest(
                    userId = u.id, ids = items.takeIf { seriesId == null }, parentId = seriesId, recursive = seriesId != null,
                    includeItemTypes = listOf(BaseItemKind.EPISODE).takeIf { seriesId != null }, enableUserData = true, enableImages = false,
                ),
            ).content.items.filter { it.id in items }
            if (theirs.isEmpty()) return@mapNotNull null // can't see it at all
            OtherViewer(u.name.orEmpty(), HolyArrsCleanup.progress(theirs.map { it.userData?.played == true }, theirs.any { (it.userData?.playbackPositionTicks ?: 0) > 0 }))
        }
    }.getOrNull()

    suspend fun seasons(seriesId: UUID): List<BaseItemDto> =
        live { api.tvShowsApi.getSeasons(seriesId = seriesId, userId = userId, fields = cardFields, enableUserData = true).content.items }

    /** Episodes of one season, or of the whole series in airing order when [seasonId] is null. */
    suspend fun episodes(seriesId: UUID, seasonId: UUID? = null): List<BaseItemDto> = live {
        api.tvShowsApi.getEpisodes(
            seriesId = seriesId, userId = userId, seasonId = seasonId,
            fields = cardFields + ItemFields.MEDIA_SOURCES, enableUserData = true,
        ).content.items
    }

    suspend fun similar(id: UUID, limit: Int = 16): List<BaseItemDto> =
        live { api.libraryApi.getSimilarItems(itemId = id, userId = userId, limit = limit, fields = cardFields).content.items }

    suspend fun collectionItems(id: UUID): List<BaseItemDto> =
        items(parentId = id, sort = SortChoice.RELEASED, recursive = false, limit = 100).items.sortedBy { it.premiereDate }

    // ---- Playlists ---------------------------------------------------------------------------

    /** The user's video playlists (music ones are left out: finmax doesn't play music). */
    suspend fun playlists(): List<BaseItemDto> =
        items(types = listOf(BaseItemKind.PLAYLIST), sort = SortChoice.NAME, limit = 100).items
            .filter { it.mediaType != org.jellyfin.sdk.model.api.MediaType.AUDIO }

    suspend fun playlistItems(id: UUID): List<BaseItemDto> = live {
        api.playlistsApi.getPlaylistItems(playlistId = id, userId = userId, fields = cardFields + ItemFields.MEDIA_SOURCES, enableUserData = true)
            .content.items
    }

    suspend fun addToPlaylist(playlistId: UUID, itemId: UUID) {
        api.playlistsApi.addItemToPlaylist(playlistId = playlistId, ids = listOf(itemId), userId = userId)
    }

    suspend fun createPlaylist(name: String, itemId: UUID): UUID? =
        api.playlistsApi.createPlaylist(
            org.jellyfin.sdk.model.api.CreatePlaylistDto(
                name = name, ids = listOf(itemId), userId = userId, mediaType = org.jellyfin.sdk.model.api.MediaType.VIDEO,
                users = emptyList(), isPublic = false,
            ),
        ).content.id?.let { runCatching { UUID.fromString(it.replace(Regex("(.{8})(.{4})(.{4})(.{4})(.{12})"), "$1-$2-$3-$4-$5")) }.getOrNull() }

    /** [entryId] is the item's playlistItemId (the same title can be in a playlist twice). */
    suspend fun removeFromPlaylist(playlistId: UUID, entryId: String) {
        api.playlistsApi.removeItemFromPlaylist(playlistId = playlistId.toString(), entryIds = listOf(entryId))
    }

    suspend fun setFavorite(id: UUID, favorite: Boolean) {
        val data = if (favorite) api.userLibraryApi.markFavoriteItem(itemId = id, userId = userId) else api.userLibraryApi.unmarkFavoriteItem(itemId = id, userId = userId)
        LiveItems.put(id, data.content)
        LiveItems.changed()
    }

    /** Thumbs up, thumbs down, or neither. */
    suspend fun setLikes(id: UUID, likes: Boolean?) {
        val data = if (likes == null) api.userLibraryApi.deleteUserItemRating(itemId = id, userId = userId) else api.userLibraryApi.updateUserItemRating(itemId = id, userId = userId, likes = likes)
        LiveItems.put(id, data.content)
    }

    private suspend fun setPosition(id: UUID, ticks: Long) {
        val data = api.itemsApi.updateItemUserData(itemId = id, userId = userId, data = UpdateUserItemDataDto(playbackPositionTicks = ticks))
        LiveItems.put(id, data.content)
    }

    /**
     * Takes a title off Continue Watching and Next Up: its position goes, its watched state stays. Without a
     * position an episode would return as the show's next one, so it is hidden there too. Gives back the undo.
     * The caller says [LiveItems.changed] when the lists may move.
     */
    suspend fun stopWatching(item: BaseItemDto): suspend () -> Unit {
        val at = LiveItems.of(item)?.playbackPositionTicks ?: 0
        if (at > 0) setPosition(item.id, 0)
        if (item.type == BaseItemKind.EPISODE) settings.hideNext(session.user.userId, item.id.toString(), true)
        return {
            settings.hideNext(session.user.userId, item.id.toString(), false)
            if (at > 0) setPosition(item.id, at)
        }
    }

    suspend fun setPlayed(id: UUID, played: Boolean) {
        val data = if (played) api.playStateApi.markPlayedItem(itemId = id, userId = userId) else api.playStateApi.markUnplayedItem(itemId = id, userId = userId)
        LiveItems.put(id, data.content)
        // Not on the page's own scope: Back right after pressing the button must not cut it off.
        com.finmax.FinmaxApp.instance.appScope.launch { refresh(id) }
    }

    /** [id]'s watched state changed on the server: fetch it, and the show and season that count it. */
    suspend fun refresh(id: UUID) {
        runCatching {
            val it = item(id)
            val also = listOfNotNull(it.seriesId, it.seasonId).filter { p -> p != id }.map { p -> item(p) }
            if (current) (also + it).forEach { i -> i.userData?.let { d -> LiveItems.put(i.id, d) } }
        }
        if (current) LiveItems.changed()
    }

    suspend fun currentUser() = api.userApi.getCurrentUser().content

    /** Random movies and shows that have widescreen art, for the Home carousel. */
    suspend fun featured(limit: Int = 8): List<BaseItemDto> = items(
        // Unwatched only: the carousel suggests something new (a series counts until every episode is played).
        types = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), sort = SortChoice.RANDOM, filter = FilterChoice.UNWATCHED, limit = limit * 3,
    ).items.filter { !it.backdropImageTags.isNullOrEmpty() }.take(limit)

    /** Trailers stored next to the media on the server (remote YouTube trailers can't be played here). */
    suspend fun localTrailers(id: UUID): List<BaseItemDto> =
        api.userLibraryApi.getLocalTrailers(itemId = id, userId = userId).content

    // ---- Raw streams (background video) -----------------------------------------------------

    val authHeader: String get() = session.authHeader

    /** The original file, untouched. Only for direct-playable sources. */
    fun staticStreamUrl(id: UUID, mediaSourceId: String? = null): String =
        "${session.server.url.trimEnd('/')}/Videos/$id/stream?static=true" + (mediaSourceId?.let { "&mediaSourceId=$it" } ?: "")

    // ---- Images ----------------------------------------------------------------------------

    private fun image(id: UUID, type: ImageType, tag: String?, width: Int, index: Int? = null, quality: Int = 90): String? =
        tag?.let { api.imageApi.getItemImageUrl(itemId = id, imageType = type, tag = it, maxWidth = width, quality = quality, imageIndex = index) }

    fun backdrop(item: BaseItemDto, width: Int = 1920): String? =
        image(item.id, ImageType.BACKDROP, item.backdropImageTags?.firstOrNull(), width, 0)
            ?: item.parentBackdropItemId?.let { image(it, ImageType.BACKDROP, item.parentBackdropImageTags?.firstOrNull(), width, 0) }
            ?: image(item.id, ImageType.THUMB, item.imageTags?.get(ImageType.THUMB), width)

    /** Landscape art for cards: episode stills, then thumbs, then backdrops. */
    fun landscape(item: BaseItemDto, width: Int = 640): String? = when (item.type) {
        BaseItemKind.EPISODE -> image(item.id, ImageType.PRIMARY, item.imageTags?.get(ImageType.PRIMARY), width)
            ?: item.parentThumbItemId?.let { image(it, ImageType.THUMB, item.parentThumbImageTag, width) }
            ?: backdrop(item, width)
        else -> image(item.id, ImageType.THUMB, item.imageTags?.get(ImageType.THUMB), width)
            ?: backdrop(item, width)
            ?: image(item.id, ImageType.PRIMARY, item.imageTags?.get(ImageType.PRIMARY), width)
    }

    fun poster(item: BaseItemDto, width: Int = 400): String? =
        if (item.type == BaseItemKind.EPISODE && item.seriesId != null) {
            image(item.seriesId!!, ImageType.PRIMARY, item.seriesPrimaryImageTag, width)
        } else {
            image(item.id, ImageType.PRIMARY, item.imageTags?.get(ImageType.PRIMARY), width)
        }

    // Quality means nothing for a logo; 91 only sets it apart from the blurry copies older versions stored on the device.
    fun logo(item: BaseItemDto, width: Int = 800): String? =
        image(item.id, ImageType.LOGO, item.imageTags?.get(ImageType.LOGO), width, quality = 91)
            ?: item.parentLogoItemId?.let { image(it, ImageType.LOGO, item.parentLogoImageTag, width, quality = 91) }

    fun personImage(id: UUID, tag: String?, width: Int = 300) = image(id, ImageType.PRIMARY, tag, width)

    fun userImage(): String? = session.user.imageTag?.let {
        "${session.server.url.trimEnd('/')}/Users/${session.user.userId}/Images/Primary?tag=$it&maxWidth=120"
    }
}

private val genreAliases = mapOf(
    "science fiction" to "Sci-Fi", "sci-fi" to "Sci-Fi", "scifi" to "Sci-Fi", "sci fi" to "Sci-Fi", "science-fiction" to "Sci-Fi",
    "documentaries" to "Documentary",
)

/** The one name shown for a genre that servers spell several ways. */
internal fun genreName(name: String): String = genreAliases[name.trim().lowercase()] ?: name
