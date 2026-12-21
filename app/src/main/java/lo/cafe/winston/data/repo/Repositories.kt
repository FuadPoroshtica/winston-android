package lo.cafe.winston.data.repo

import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import lo.cafe.winston.data.api.RedditApi
import lo.cafe.winston.data.db.CachedFilter
import lo.cafe.winston.data.db.ReplyDraft
import lo.cafe.winston.data.db.WinstonDatabase
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.model.cleanImageUrl
import lo.cafe.winston.data.model.rootUrl
import lo.cafe.winston.data.net.await
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.nodes.Entities

/** Batched author-avatar lookup (`/api/user_data_by_account_ids`). Port of `updateAvatarURL`. */
class AvatarRepository(private val api: RedditApi, private val scope: CoroutineScope) {
    private val _avatars = MutableStateFlow<Map<String, String?>>(emptyMap())
    val avatars: StateFlow<Map<String, String?>> = _avatars.asStateFlow()

    private val pending = LinkedHashSet<String>()
    private var job: Job? = null

    fun request(fullnames: Collection<String?>) {
        val wanted = fullnames.filterNotNull().filter { it.startsWith("t2_") && !_avatars.value.containsKey(it) }
        if (wanted.isEmpty()) return
        synchronized(pending) { pending.addAll(wanted) }
        if (job?.isActive == true) return
        job = scope.launch {
            delay(120)
            while (true) {
                val batch = synchronized(pending) {
                    val b = pending.take(100)
                    pending.removeAll(b.toSet())
                    b
                }
                if (batch.isEmpty()) break
                val result = runCatching { api.fetchUsersByFullnames(batch) }.getOrNull()
                if (result == null) {
                    // Remember the miss so we don't hammer the endpoint; a later screen may retry.
                    _avatars.update { it + batch.associateWith { null } }
                    continue
                }
                _avatars.update { current ->
                    current + batch.associateWith { id -> result[id]?.profileImg?.let { rootUrl(cleanImageUrl(it)) } }
                }
            }
        }
    }
}

/** Flair statistics and custom keyword filters per subreddit. Port of `CachedFilter` + `saveFlairsFromPosts`. */
class FlairRepository(private val db: WinstonDatabase, private val scope: CoroutineScope) {
    fun observe(subredditKey: String): Flow<List<CachedFilter>> = db.filters().observe(subredditKey.lowercase())

    fun recordFlairs(subredditKey: String, posts: List<PostData>) {
        val key = subredditKey.lowercase()
        scope.launch {
            val existing = db.filters().all(key).associateBy { it.type to it.text }.toMutableMap()
            posts.forEach { post ->
                val flair = flairData(post) ?: return@forEach
                val k = "flair" to flair.text
                val prev = existing[k]
                existing[k] = if (prev == null) {
                    CachedFilter(key, "flair", flair.text, flair.textColor, flair.backgroundColor, 1)
                } else {
                    val keepColor = flair.backgroundColor == DEFAULT_FLAIR_BG
                    prev.copy(
                        occurrences = prev.occurrences + 1,
                        backgroundColor = if (keepColor) prev.backgroundColor else flair.backgroundColor,
                        textColor = if (keepColor) prev.textColor else flair.textColor,
                    )
                }
            }
            runCatching { db.filters().upsert(existing.values.toList()) }
        }
    }

    fun resetFlairs(subredditKey: String) = scope.launch { db.filters().resetFlairs(subredditKey.lowercase()) }

    fun saveCustomFilter(subredditKey: String, original: CachedFilter?, text: String, backgroundColor: String) = scope.launch {
        val key = subredditKey.lowercase()
        if (original != null) db.filters().delete(key, original.type, original.text)
        db.filters().upsert(listOf(CachedFilter(key, "filter", text.trim(), "000000", backgroundColor, original?.occurrences ?: 0)))
    }

    fun deleteFilter(filter: CachedFilter) = scope.launch { db.filters().delete(filter.subredditKey, filter.type, filter.text) }

    data class FlairInfo(val text: String, val textColor: String, val backgroundColor: String)

    companion object {
        const val DEFAULT_FLAIR_BG = "D5D7D9"
        private val EMOJI_CODE = Regex(":[^:\\s]+:")

        /** Port of `flairWithoutEmojis`: strips `:emoji:` codes and splits into segments. */
        fun flairSegments(raw: String?): List<String> =
            raw?.let { EMOJI_CODE.replace(it, "\u0000") }?.split('\u0000')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

        /** Port of `Post.extractFlairData`. */
        fun flairData(post: PostData): FlairInfo? {
            val segments = flairSegments(post.linkFlairText?.let { Entities.unescape(it) })
            if (segments.isEmpty()) return null
            val bg = post.linkFlairBackgroundColor?.removePrefix("#")?.takeIf { it.isNotBlank() }
            val text = if (bg != null && post.linkFlairTextColor == "light") "FFFFFF" else "000000"
            return FlairInfo(segments.joinToString(" "), text, bg ?: DEFAULT_FLAIR_BG)
        }

        fun matchesFlair(post: PostData, flairText: String): Boolean =
            flairSegments(post.linkFlairText).joinToString(" ") == flairText ||
                flairSegments(post.linkFlairText).firstOrNull() == flairText
    }
}

/** Reply/edit drafts keyed by the fullname of the thing being replied to. Port of `ReplyDraft`. */
class DraftRepository(private val db: WinstonDatabase) {
    suspend fun load(thingId: String): String? = db.drafts().find(thingId)?.text
    suspend fun save(thingId: String, text: String) {
        if (text.isBlank()) db.drafts().delete(thingId) else db.drafts().upsert(ReplyDraft(thingId, text))
    }

    suspend fun delete(thingId: String) = db.drafts().delete(thingId)
}

@Serializable
data class LinkPreview(
    val url: String,
    val title: String? = null,
    val description: String? = null,
    val image: String? = null,
    val siteName: String? = null,
)

/** OpenGraph metadata for link cards. Port of `PreviewModel` (same `facebookexternalhit` user agent). */
class LinkPreviewRepository(http: OkHttpClient) {
    private val client = http.newBuilder().followRedirects(true).build()
    private val cache = LruCache<String, LinkPreview>(300)
    private val inFlight = HashMap<String, kotlinx.coroutines.Deferred<LinkPreview?>>()

    fun cached(url: String): LinkPreview? = cache.get(url)

    suspend fun load(url: String): LinkPreview? {
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(url)
                    .header("User-Agent", "facebookexternalhit/1.1")
                    .header("Accept", "text/html,application/xhtml+xml")
                    .build()
                client.newCall(request).await().use { response ->
                    val body = response.body ?: return@use null
                    val contentType = body.contentType()?.toString().orEmpty()
                    if (!contentType.contains("html")) return@use LinkPreview(url).also { cache.put(url, it) }
                    val source = body.source()
                    source.request(256 * 1024)
                    val html = source.buffer.snapshot().utf8()
                    val doc = org.jsoup.Jsoup.parse(html, url)
                    fun meta(vararg names: String): String? = names.firstNotNullOfOrNull { n ->
                        doc.selectFirst("meta[property=$n], meta[name=$n]")?.attr("content")?.takeIf { it.isNotBlank() }
                    }
                    val preview = LinkPreview(
                        url = meta("og:url") ?: url,
                        title = meta("og:title", "twitter:title") ?: doc.title().takeIf { it.isNotBlank() },
                        description = meta("og:description", "twitter:description", "description"),
                        image = meta("og:image", "og:image:url", "twitter:image")?.let { img ->
                            if (img.startsWith("//")) "https:$img" else if (img.startsWith("/")) doc.selectFirst("base")?.absUrl("href")?.trimEnd('/') ?: (android.net.Uri.parse(url).let { "${it.scheme}://${it.host}" } + img) else img
                        },
                        siteName = meta("og:site_name"),
                    )
                    cache.put(url, preview)
                    preview
                }
            } catch (e: Exception) {
                Log.d("LinkPreview", "Failed for $url: ${e.message}")
                null
            }
        }
    }
}

/** Resolves Streamable short codes to MP4 URLs (`api.streamable.com`). Port of `loadStreamableMedia`. */
class StreamableResolver(private val http: OkHttpClient, private val json: Json) {
    @Serializable
    private data class StreamableFile(val url: String? = null, val width: Int? = null, val height: Int? = null)

    @Serializable
    private data class StreamableResponse(val files: Map<String, StreamableFile> = emptyMap())

    data class Resolved(val url: String, val width: Int, val height: Int)

    private val cache = LruCache<String, Resolved>(100)

    suspend fun resolve(shortCode: String): Resolved? {
        cache.get(shortCode)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(Request.Builder().url("https://api.streamable.com/videos/$shortCode").build()).await().use { response ->
                    if (!response.isSuccessful) return@use null
                    val parsed = json.decodeFromString(StreamableResponse.serializer(), response.body?.string().orEmpty())
                    val file = parsed.files["mp4-mobile"]?.takeIf { it.url != null } ?: parsed.files["mp4"] ?: return@use null
                    val url = file.url?.let { if (it.startsWith("//")) "https:$it" else it } ?: return@use null
                    Resolved(url, file.width ?: 0, file.height ?: 0).also { cache.put(shortCode, it) }
                }
            }.getOrNull()
        }
    }
}

/** Resolves `reddit.com/r/x/s/abc` share links to their canonical permalink by reading the redirect. */
class ShareLinkResolver(http: OkHttpClient) {
    private val client = http.newBuilder().followRedirects(false).followSslRedirects(false).build()

    suspend fun resolve(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Winston").build()).await().use { response ->
                response.header("Location")?.let { loc -> if (loc.startsWith("/")) "https://www.reddit.com$loc" else loc }
            }
        }.getOrNull()
    }
}
