package com.finmax.data

import androidx.compose.runtime.mutableStateListOf
import com.finmax.holyarrs.CleanupOffer
import com.finmax.holyarrs.CleanupScope
import com.finmax.holyarrs.Copy
import com.finmax.holyarrs.HolyArrsBadCopy
import com.finmax.holyarrs.HolyArrsCleanup
import com.finmax.holyarrs.HolyArrsClient
import com.finmax.holyarrs.HolyArrsDiscover
import com.finmax.holyarrs.HolyArrsSubtitleChoices
import com.finmax.holyarrs.HolyArrsSubtitles
import com.finmax.holyarrs.HttpPort
import com.finmax.holyarrs.HttpReply
import com.finmax.holyarrs.MediaFile
import com.finmax.holyarrs.SecretPort
import com.finmax.holyarrs.SubtitleFile
import com.finmax.holyarrs.WatchedEpisode
import com.finmax.holyarrs.WatchedVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/** The Android side of HolyArrs: OkHttp, the encrypted store, and Jellyfin's list of what is here. */
class HolyArrs(http: OkHttpClient, private val settings: SettingsStore, secure: SecureStore, private val sessions: SessionManager, private val repo: () -> MediaRepository) {
    // A redirect to another address would carry the sign-in along.
    private val http = http.newBuilder().followRedirects(false).build()

    // One sign-in per finmax profile: nobody asks for or deletes titles as someone else.
    private val secrets = object : SecretPort {
        private fun key(name: String) = "$name/${(sessions.session.value?.user ?: sessions.lastUser)?.userId.orEmpty()}"
        override fun get(name: String) = secure.get(key(name))
        override fun put(name: String, value: String?) = secure.put(key(name), value)
    }

    val client = HolyArrsClient(
        HttpPort { call ->
            withContext(Dispatchers.IO) {
                val body = call.body?.toRequestBody("application/json".toMediaType())
                    ?: ByteArray(0).toRequestBody().takeIf { call.method == "POST" || call.method == "PUT" }
                val req = Request.Builder().url(call.url).method(call.method, body)
                call.headers.forEach { (k, v) -> req.header(k, v) }
                this@HolyArrs.http.newCall(req.build()).execute().use { HttpReply(it.code, it.body?.string().orEmpty(), it.headers("Set-Cookie")) }
            }
        },
        secrets,
    ) { settings.current.holyArrsUrl }

    val discover = HolyArrsDiscover(client, { settings.current.discoverHolyArrs }, { repo().tmdbIds() })

    private val cleanup = HolyArrsCleanup(client)

    /** What this person asked for and still waits for. */
    val arrivals = com.finmax.holyarrs.HolyArrsArrivals(client, secrets, System::currentTimeMillis)

    /** Something came or went: the library is asked again. */
    fun forgetLibrary() = repo().forgetTmdbIds()

    /** Offers waiting to be shown, once the player is closed. */
    val offers = mutableStateListOf<CleanupOffer>()

    /** [item] was just watched to its end: work out whether there is something to offer. */
    suspend fun finished(item: BaseItemDto) {
        if (!settings.current.offerCleanup || !canManage) return
        runCatching {
            val r = repo()
            val offer = if (item.type == BaseItemKind.MOVIE) {
                cleanup.offer(true, item.tmdb() ?: return, CleanupScope(null), item.files(), r.otherViewers(setOf(item.id), null))
            } else if (item.type == BaseItemKind.EPISODE) {
                val show = r.item(item.seriesId ?: return)
                val all = r.episodes(show.id)
                val scope = HolyArrsCleanup.completed(
                    all.map { WatchedEpisode(it.parentIndexNumber ?: 0, it.indexNumber ?: 0, it.id == item.id || it.userData?.played == true) },
                    item.parentIndexNumber ?: return, item.indexNumber ?: return, showEnded = show.status == "Ended",
                ) ?: return
                val gone = all.filter { scope.season == null || it.parentIndexNumber == scope.season }
                val regular = gone.filter { (it.parentIndexNumber ?: 0) > 0 }.map { it.id }.toSet()
                cleanup.offer(false, show.tmdb() ?: return, scope, gone.flatMap { it.files() }, r.otherViewers(regular, show.id))
            } else null
            if (offer != null) withContext(Dispatchers.Main) {
                if (offers.none { it.titleId == offer.titleId && it.scope == offer.scope }) offers += offer
            }
        }.onFailure { android.util.Log.w("FINMAX", "clean-up offer", it) } // never worth interrupting anyone for
    }

    /** Returns what [restore] needs to undo it. */
    suspend fun delete(offer: CleanupOffer): List<Int> = cleanup.delete(offer).also { repo().forgetTmdbIds() }

    suspend fun restore(ids: List<Int>) { cleanup.restore(ids); repo().forgetTmdbIds() }

    val subtitles = HolyArrsSubtitles(client)

    /** The file behind [item]'s external subtitle at [path]; null when this person can't change it or HolyArrs doesn't know it. */
    suspend fun subtitleFile(item: BaseItemDto, path: String): SubtitleFile? {
        if (!canManage) return null
        val movie = item.type == BaseItemKind.MOVIE
        val title = if (movie) item else repo().item(item.seriesId ?: return null)
        return subtitles.find(movie, title.tmdb() ?: return null, path)
    }

    val subtitleChoices = HolyArrsSubtitleChoices(client)

    /** The file of [item] at [path], to pick other subtitles for; null when HolyArrs doesn't have it. */
    suspend fun videoOf(item: BaseItemDto, path: String): WatchedVideo? {
        val movie = item.type == BaseItemKind.MOVIE
        val title = if (movie) item else repo().item(item.seriesId ?: return null)
        return subtitleChoices.find(movie, title.tmdb() ?: return null, path)
    }

    val badCopy = HolyArrsBadCopy(client)

    /** [with] takes the place of [copy], the file of [item]; its way here is followed from now on. */
    suspend fun replace(item: BaseItemDto, copy: Copy, found: com.finmax.holyarrs.Replacements, with: com.finmax.holyarrs.Replacement) {
        val episode = item.type == BaseItemKind.EPISODE
        val title = if (episode) repo().item(item.seriesId ?: return) else item
        val name = title.name.orEmpty() + if (episode) "  S${item.parentIndexNumber} E${item.indexNumber}" else ""
        val key = title.tmdb()?.let { "${mediaTypeOf(title.type)}/$it" }
        // Closing the panel meanwhile must not leave it sent but not followed.
        withContext(kotlinx.coroutines.NonCancellable) {
            try {
                badCopy.replace(copy, found, with)
            } catch (e: Exception) {
                if (key != null) arrivals.refused(key, name, e.message)
                throw e
            }
            if (key != null) arrivals.expect(copy, key, name, item.parentIndexNumber.takeIf { episode })
        }
    }

    /** Library work: needs the role, and a sign-in that is still good for it. */
    val canManage get() = client.hasSession && client.account?.canManageLibrary == true

    /** What HolyArrs knows about the file of [item] at [path]; null when it doesn't have the title. */
    suspend fun copyOf(item: BaseItemDto, path: String?): Copy? {
        val movie = item.type == BaseItemKind.MOVIE
        val title = if (item.type == BaseItemKind.EPISODE) repo().item(item.seriesId ?: return null) else item
        return badCopy.find(movie, title.tmdb() ?: return null, item.parentIndexNumber.takeIf { !movie }, item.indexNumber.takeIf { item.type == BaseItemKind.EPISODE }, path)
    }

    private fun BaseItemDto.files() = mediaSources.orEmpty().map { MediaFile(it.path, it.size ?: 0) }

}

/** The title's or person's number at TMDB, which Discover knows them by. */
internal fun BaseItemDto.tmdb() = providerIds?.entries?.firstOrNull { it.key.equals("Tmdb", true) }?.value?.toIntOrNull()

internal fun mediaTypeOf(kind: BaseItemKind) = if (kind == BaseItemKind.SERIES) "tv" else "movie"
