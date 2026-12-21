package lo.cafe.winston

import android.app.Application
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import lo.cafe.winston.data.api.RedditApi
import lo.cafe.winston.data.auth.CredentialsRepository
import lo.cafe.winston.data.auth.SecureFileStore
import lo.cafe.winston.data.db.WinstonDatabase
import lo.cafe.winston.data.net.AuthManager
import lo.cafe.winston.data.net.RedditHttp
import lo.cafe.winston.data.repo.AvatarRepository
import lo.cafe.winston.data.repo.DraftRepository
import lo.cafe.winston.data.repo.FlairRepository
import lo.cafe.winston.data.repo.LinkPreviewRepository
import lo.cafe.winston.data.repo.PostStore
import lo.cafe.winston.data.repo.SessionRepository
import lo.cafe.winston.data.repo.ShareLinkResolver
import lo.cafe.winston.data.repo.StreamableResolver
import lo.cafe.winston.data.settings.SettingsRepository
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Manual dependency container (no DI framework needed at this size). */
class AppContainer(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .cache(Cache(File(app.cacheDir, "http_cache"), 50L * 1024 * 1024))
        .build()

    val settings = SettingsRepository(app, scope)
    val credentials = CredentialsRepository(SecureFileStore(app, "credentials.bin", "winston_credentials_key"), json)
    private val userAgent: () -> String = { settings.current.general.redditAPIUserAgent }
    val auth = AuthManager(okHttp, json, credentials, userAgent)
    val http = RedditHttp(okHttp, json, auth, credentials, userAgent)
    val api = RedditApi(http)
    val db: WinstonDatabase by lazy { WinstonDatabase.create(app) }

    val session by lazy { SessionRepository(api, credentials, db, settings, scope) }
    val posts by lazy { PostStore(api, db, settings, scope) }
    val avatars by lazy { AvatarRepository(api, scope) }
    val flairs by lazy { FlairRepository(db, scope) }
    val drafts by lazy { DraftRepository(db) }
    val previews by lazy { LinkPreviewRepository(okHttp) }
    val streamable by lazy { StreamableResolver(okHttp, json) }
    val shareLinks by lazy { ShareLinkResolver(okHttp) }

    fun imageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { okHttp }))
            if (Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
        }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
        .crossfade(true)
        .build()

    /** Port of General → Clear cache: HTTP + image caches and the local database. */
    suspend fun clearCaches(context: Context) {
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching { okHttp.cache?.evictAll() }
            SingletonImageLoader.get(context).memoryCache?.clear()
            SingletonImageLoader.get(context).diskCache?.clear()
            db.seen().clear()
            db.collapsed().clear()
            db.filters().clear()
            db.drafts().clear()
        }
        posts.clearMemory()
    }

    fun cacheSizeBytes(context: Context): Long {
        fun File.sizeRecursive(): Long = if (isDirectory) (listFiles()?.sumOf { it.sizeRecursive() } ?: 0L) else length()
        return context.cacheDir.sizeRecursive()
    }
}

class WinstonApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) restoreMockServer(this)
        container = AppContainer(this)
        instance = this
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = container.imageLoader(context)

    companion object {
        lateinit var instance: WinstonApplication
            private set
    }
}

/** Global accessor used by ViewModels and composables. */
val appContainer: AppContainer get() = WinstonApplication.instance.container
