package lo.cafe.winston.util

import android.net.Uri
import java.util.Locale

/** Where a Reddit-ish URL should go inside the app. Port of `redditURLParser.swift` (with its bugs fixed). */
sealed interface RedditRoute {
    data class Post(val postId: String, val subreddit: String?, val commentId: String? = null) : RedditRoute
    data class Subreddit(val name: String) : RedditRoute
    data class User(val name: String) : RedditRoute
    data class Multi(val path: String, val name: String) : RedditRoute
    /** `reddit.com/r/x/s/abc` share links; resolved by following the redirect. */
    data class ShareLink(val url: String) : RedditRoute
    data class YouTube(val videoId: String) : RedditRoute
    data class External(val url: String) : RedditRoute
}

private val REDDIT_HOSTS = setOf(
    "reddit.com", "www.reddit.com", "old.reddit.com", "new.reddit.com", "np.reddit.com", "m.reddit.com",
    "i.reddit.com", "amp.reddit.com", "sh.reddit.com", "app.winston.cafe", "app.winston.lo.cafe",
)

private val IMAGE_EXTENSIONS = listOf(".png", ".jpg", ".jpeg", ".webp", ".bmp", ".tiff", ".svg", ".ico", ".heic", ".heif", ".gif")
private val VIDEO_EXTENSIONS = listOf(".mov", ".mp4", ".avi", ".mkv", ".flv", ".wmv", ".mpg", ".mpeg", ".webm", ".gifv")

fun String.urlPathLower(): String = runCatching { Uri.parse(this).path.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")

fun isImageUrl(url: String): Boolean = IMAGE_EXTENSIONS.any { url.urlPathLower().endsWith(it) }
fun isVideoUrl(url: String): Boolean = VIDEO_EXTENSIONS.any { url.urlPathLower().endsWith(it) }

fun isRedditHost(host: String?): Boolean {
    if (host == null) return false
    val h = host.lowercase(Locale.ROOT)
    return h in REDDIT_HOSTS || h.endsWith(".reddit.com") || h == "redd.it"
}

/** Normalises app-internal and relative links to an absolute https URL. */
fun normalizeRedditUrl(raw: String): String {
    var s = raw.trim()
    when {
        s.startsWith("winstonapp://", ignoreCase = true) -> {
            val rest = s.substring("winstonapp://".length)
            s = if (rest.startsWith("http")) rest
            else if (rest.contains("reddit.com") || rest.startsWith("redd.it")) "https://$rest"
            else "https://www.reddit.com/${rest.trimStart('/')}"
        }
        s.startsWith("/r/") || s.startsWith("/u/") || s.startsWith("/user/") -> s = "https://www.reddit.com$s"
        s.startsWith("r/") || s.startsWith("u/") -> s = "https://www.reddit.com/$s"
        s.startsWith("//") -> s = "https:$s"
        s.startsWith("www.") -> s = "https://$s"
        s.startsWith("http://") -> s = "https://" + s.removePrefix("http://")
    }
    return s
}

fun parseRedditUrl(raw: String): RedditRoute {
    val url = normalizeRedditUrl(raw)
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return RedditRoute.External(url)
    val host = uri.host?.lowercase(Locale.ROOT)
    val segments = uri.pathSegments.orEmpty().filter { it.isNotBlank() }

    if (host != null && (host.contains("youtube.com") || host == "youtu.be")) {
        youtubeId(url)?.let { return RedditRoute.YouTube(it) }
        return RedditRoute.External(url)
    }
    if (host == "redd.it" && segments.isNotEmpty()) {
        return RedditRoute.Post(segments[0], null)
    }
    if (!isRedditHost(host)) return RedditRoute.External(url)
    if (segments.isEmpty()) return RedditRoute.External(url)

    val first = segments[0].lowercase(Locale.ROOT)
    return when {
        first == "r" && segments.size >= 2 -> {
            val sub = segments[1]
            val third = segments.getOrNull(2)?.lowercase(Locale.ROOT)
            when {
                third == "comments" && segments.size >= 4 -> RedditRoute.Post(segments[3], sub, segments.getOrNull(5))
                third == "s" && segments.size >= 4 -> RedditRoute.ShareLink(url)
                third == "wiki" -> RedditRoute.External(url)
                else -> RedditRoute.Subreddit(sub)
            }
        }
        (first == "u" || first == "user") && segments.size >= 2 -> {
            val name = segments[1]
            val third = segments.getOrNull(2)?.lowercase(Locale.ROOT)
            when {
                third == "m" && segments.size >= 4 -> RedditRoute.Multi("/user/$name/m/${segments[3]}", segments[3])
                third == "comments" && segments.size >= 4 -> RedditRoute.Post(segments[3], "u_$name", segments.getOrNull(5))
                third == "s" && segments.size >= 4 -> RedditRoute.ShareLink(url)
                else -> RedditRoute.User(name)
            }
        }
        first == "comments" && segments.size >= 2 -> RedditRoute.Post(segments[1], null, segments.getOrNull(3))
        first == "gallery" && segments.size >= 2 -> RedditRoute.Post(segments[1], null)
        first == "video" && segments.size >= 2 -> RedditRoute.Post(segments[1], null)
        else -> RedditRoute.External(url)
    }
}

private val YT_EMBED = Regex("youtube\\.com/(?:embed|shorts|live|v)/([A-Za-z0-9_-]{6,})")

fun youtubeId(url: String): String? {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    if (host == "youtu.be") return uri.pathSegments.firstOrNull()
    if (host.contains("youtube.com")) {
        uri.getQueryParameter("v")?.let { return it }
        YT_EMBED.find(url)?.let { return it.groupValues[1] }
    }
    return null
}

/** Port of `cleanURL`: host without "www." plus the path. */
fun cleanUrl(url: String, showPath: Boolean = true): String {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
    val host = uri.host?.replace("www.", "") ?: return url.ifBlank { "Invalid URL" }
    val path = uri.path.orEmpty().trimEnd('/')
    return if (showPath && path.isNotEmpty()) host + path else host
}

fun hostOf(url: String): String = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: url
