package com.finmax

import kotlinx.coroutines.launch
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.finmax.data.MediaRepository
import com.finmax.data.SecureStore
import com.finmax.data.SessionManager
import com.finmax.data.SettingsStore
import com.finmax.subtitles.BazarrClient
import com.finmax.subtitles.SubtitleSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import org.jellyfin.sdk.android.androidDevice
import org.jellyfin.sdk.createJellyfin
import org.jellyfin.sdk.model.ClientInfo
import java.util.concurrent.TimeUnit

/** Process-wide singletons. Plain constructor wiring; small enough not to need a DI framework. */
open class FinmaxApp : Application(), SingletonImageLoader.Factory {
    // Seams for the screenshot tests, which run the whole app against a fake server on the JVM.
    protected open fun createSecureStore(): SecureStore = SecureStore(this)
    protected open fun configureHttp(builder: OkHttpClient.Builder): OkHttpClient.Builder = builder
    protected open fun deviceInfo(): org.jellyfin.sdk.model.DeviceInfo = androidDevice(this)

    lateinit var secure: SecureStore private set
    lateinit var settings: SettingsStore private set
    lateinit var sessions: SessionManager private set
    lateinit var http: OkHttpClient private set
    lateinit var subtitles: SubtitleSources private set
    lateinit var bazarr: BazarrClient private set
    lateinit var seerr: com.finmax.data.SeerrClient private set
    lateinit var holyArrs: com.finmax.data.HolyArrs private set

    /** The service behind Discover and requests: Seerr unless the user chose HolyArrs. */
    val discover: com.finmax.data.DiscoverSource get() = if (settings.current.discoverHolyArrs) holyArrs.discover else seerr

    /** Survives screen disposal; used for final progress reports and other fire-and-forget calls. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var repoCache: Pair<Any, MediaRepository>? = null

    /** Repository for the active session; screens are only shown while a session exists. */
    val repo: MediaRepository
        get() {
            val s = sessions.session.value ?: error("No active session")
            repoCache?.let { (key, r) -> if (key === s) return r }
            return MediaRepository(s).also { repoCache = s to it }
        }

    override fun onCreate() {
        super.onCreate()
        instance = this
        secure = createSecureStore()
        settings = SettingsStore(this, secure)
        http = configureHttp(
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS),
        ).build()
        val okHttpFactory = org.jellyfin.sdk.api.okhttp.OkHttpFactory(http)
        val jellyfin = createJellyfin {
            context = this@FinmaxApp
            apiClientFactory = com.finmax.data.IoApiClientFactory(okHttpFactory)
            socketConnectionFactory = okHttpFactory
            clientInfo = ClientInfo(name = "finmax", version = BuildConfig.VERSION_NAME)
            deviceInfo = this@FinmaxApp.deviceInfo()
        }
        sessions = SessionManager(this, jellyfin, secure)
        if (sessions.users.isNotEmpty() && !settings.current.setupDone) settings.update { it.copy(setupDone = true) }
        if (settings.current.askProfile && sessions.users.isNotEmpty()) sessions.choose() else sessions.restore()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { runCatching { com.finmax.update.Updater.check() } }
        subtitles = SubtitleSources(this, http)
        bazarr = BazarrClient(http, settings)
        seerr = com.finmax.data.SeerrClient(http, settings)
        holyArrs = com.finmax.data.HolyArrs(http, settings, secure, sessions) { repo }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(coil3.svg.SvgDecoder.Factory()); add(OkHttpNetworkFetcherFactory(callFactory = { http.newBuilder().addInterceptor(com.finmax.data.EmptyPictures).addInterceptor(com.finmax.data.SharpLogos).build() })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.20).build() }
        .diskCache { com.finmax.data.EmptyPictures.sweep(cacheDir.resolve("images")); DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(256L * 1024 * 1024).build() }
        .crossfade(250)
        .build()

    companion object {
        lateinit var instance: FinmaxApp private set
    }
}
