package lo.cafe.winston.data.media

import androidx.compose.runtime.Immutable
import lo.cafe.winston.data.model.ImageSource
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.model.PreviewImage
import lo.cafe.winston.data.model.cleanImageUrl
import lo.cafe.winston.util.RedditRoute
import lo.cafe.winston.util.isImageUrl
import lo.cafe.winston.util.isVideoUrl
import lo.cafe.winston.util.parseRedditUrl
import lo.cafe.winston.util.youtubeId

@Immutable
data class MediaImage(
    /** Full-resolution URL, used by the lightbox. */
    val url: String,
    val width: Int,
    val height: Int,
    /** Smaller rendition for feed cards (from Reddit's preview resolutions), when available. */
    val previewUrl: String? = null,
    val caption: String? = null,
    val outboundUrl: String? = null,
    val isAnimated: Boolean = false,
    /** MP4 rendition of an animated image (Reddit transcodes GIFs), played as a muted looping video. */
    val mp4Url: String? = null,
) {
    val aspectRatio: Float? get() = if (width > 0 && height > 0) width.toFloat() / height else null
    fun feedUrl(): String = previewUrl ?: url
}

/** Port of `MediaExtractedType`. */
@Immutable
sealed interface ExtractedMedia {
    data class Images(val images: List<MediaImage>) : ExtractedMedia
    data class Video(
        val url: String,
        val width: Int,
        val height: Int,
        val isGif: Boolean = false,
        val fallbackUrl: String? = null,
        val thumbnailUrl: String? = null,
    ) : ExtractedMedia {
        val aspectRatio: Float? get() = if (width > 0 && height > 0) width.toFloat() / height else null
    }

    data class YouTube(val videoId: String, val width: Int, val height: Int, val thumbnailUrl: String, val author: String?) : ExtractedMedia {
        val aspectRatio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 16f / 9f
        val watchUrl: String get() = "https://www.youtube.com/watch?v=$videoId"
    }

    data class Streamable(val shortCode: String, val url: String) : ExtractedMedia
    data class Repost(val post: PostData) : ExtractedMedia
    data class Link(val url: String, val previewImage: String? = null) : ExtractedMedia
    data class RedditLink(val route: RedditRoute, val url: String) : ExtractedMedia
}

/**
 * Port of `mediaExtractor(compact:contentWidth:_:theme:)`. Classification order follows iOS; the intent is kept
 * where the Swift code was broken (gallery captions, animated gallery items, imgur gifv, reddit links).
 */
object MediaExtractor {
    private val cache = object : LinkedHashMap<String, ExtractedMedia?>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ExtractedMedia?>?) = size > 600
    }

    fun extract(post: PostData): ExtractedMedia? {
        val key = post.fullname + post.url.orEmpty()
        synchronized(cache) { if (cache.containsKey(key)) return cache[key] }
        val result = runCatching { compute(post) }.getOrNull()
        synchronized(cache) { cache[key] = result }
        return result
    }

    private fun compute(post: PostData): ExtractedMedia? {
        if (post.isSelf && post.crosspostParentList.isNullOrEmpty()) return null

        // 1. Galleries
        val gallery = post.galleryData?.items
        val metadata = post.mediaMetadata
        if (post.isGallery == true && gallery != null && metadata != null) {
            val images = gallery.mapNotNull { item ->
                val meta = metadata[item.mediaId] ?: return@mapNotNull null
                if (meta.status != null && meta.status != "valid") return@mapNotNull null
                val source = meta.s ?: return@mapNotNull null
                val ext = meta.m?.substringAfterLast('/')?.let { if (it == "jpeg") "jpg" else it } ?: "jpg"
                val animated = meta.e == "AnimatedImage"
                val full = source.u?.let(::cleanImageUrl)
                    ?: source.gif?.let(::cleanImageUrl)
                    ?: "https://i.redd.it/${item.mediaId}.$ext"
                val preview = meta.p.lastOrNull { (it.x ?: 0) <= 1080 }?.u?.let(::cleanImageUrl)
                MediaImage(
                    url = full,
                    width = source.x ?: 0,
                    height = source.y ?: 0,
                    previewUrl = if (animated) null else preview,
                    caption = item.caption,
                    outboundUrl = item.outboundUrl,
                    isAnimated = animated,
                    mp4Url = source.mp4?.let(::cleanImageUrl),
                )
            }
            if (images.isNotEmpty()) return ExtractedMedia.Images(images)
        }

        val media = post.effectiveMedia
        // 2-3. Reddit-hosted video (v.redd.it) and GIF/video previews.
        media?.redditVideo?.let { v ->
            val url = v.hlsUrl ?: v.dashUrl ?: v.fallbackUrl
            if (url != null) {
                return ExtractedMedia.Video(
                    url = cleanImageUrl(url),
                    width = v.width ?: 0,
                    height = v.height ?: 0,
                    isGif = v.isGif == true,
                    fallbackUrl = v.fallbackUrl?.let(::cleanImageUrl),
                    thumbnailUrl = bestPreview(post.preview?.images?.firstOrNull())?.url?.let(::cleanImageUrl),
                )
            }
        }
        post.preview?.redditVideoPreview?.let { v ->
            val url = v.hlsUrl ?: v.fallbackUrl
            if (url != null) {
                return ExtractedMedia.Video(
                    url = cleanImageUrl(url),
                    width = v.width ?: 0,
                    height = v.height ?: 0,
                    isGif = v.isGif == true,
                    fallbackUrl = v.fallbackUrl?.let(::cleanImageUrl),
                    thumbnailUrl = bestPreview(post.preview.images.firstOrNull())?.url?.let(::cleanImageUrl),
                )
            }
        }

        val url = post.destinationUrl?.let(::cleanImageUrl).orEmpty()

        // 4. YouTube
        val oembed = media?.oembed
        val ytFromUrl = if (url.isNotEmpty()) youtubeId(url) else null
        if ((media?.type?.contains("youtube") == true && oembed != null) || ytFromUrl != null) {
            val id = ytFromUrl ?: oembed?.html?.let { Regex("youtube\\.com/embed/([^?\"&]+)").find(it)?.groupValues?.get(1) }
            if (id != null) {
                return ExtractedMedia.YouTube(
                    videoId = id,
                    width = oembed?.width ?: 16,
                    height = oembed?.height ?: 9,
                    thumbnailUrl = oembed?.thumbnailUrl ?: "https://img.youtube.com/vi/$id/hqdefault.jpg",
                    author = oembed?.authorName,
                )
            }
        }

        // 5. Crossposts
        post.crosspostParentList?.firstOrNull()?.let { return ExtractedMedia.Repost(it) }
        if (post.isSelf) return null

        // 6. Direct image links
        val previewImage = post.preview?.images?.firstOrNull()
        if (url.isNotEmpty() && isImageUrl(url)) {
            val source = previewImage?.source
            val isGif = url.substringBefore('?').endsWith(".gif", ignoreCase = true)
            val mp4 = previewImage?.variants?.mp4?.source?.url?.let(::cleanImageUrl)
            return ExtractedMedia.Images(
                listOf(
                    MediaImage(
                        url = url,
                        width = source?.width ?: 0,
                        height = source?.height ?: 0,
                        previewUrl = if (isGif) null else bestPreview(previewImage)?.url?.let(::cleanImageUrl),
                        isAnimated = isGif,
                        mp4Url = mp4,
                    )
                )
            )
        }

        // imgur .gifv -> mp4
        if (url.contains("imgur.com") && url.substringBefore('?').endsWith(".gifv")) {
            val mp4 = url.substringBefore('?').removeSuffix(".gifv") + ".mp4"
            return ExtractedMedia.Video(mp4, previewImage?.source?.width ?: 0, previewImage?.source?.height ?: 0, isGif = true)
        }

        // 7. Reddit preview images (non-external)
        val previewSource = previewImage?.source
        if (previewSource != null && post.postHint == "image" && !previewSource.url.contains("external-preview")) {
            val full = cleanImageUrl(previewSource.url).replace("preview.redd.it", "i.redd.it").substringBefore('?')
            return ExtractedMedia.Images(
                listOf(MediaImage(full, previewSource.width, previewSource.height, previewUrl = bestPreview(previewImage)?.url?.let(::cleanImageUrl)))
            )
        }

        // 8. Direct video links
        if (url.isNotEmpty() && isVideoUrl(url)) {
            return ExtractedMedia.Video(url, previewSource?.width ?: 0, previewSource?.height ?: 0)
        }

        // 9. Streamable
        if (url.contains("streamable.com/")) {
            val code = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
            if (code.isNotBlank()) return ExtractedMedia.Streamable(code, url)
        }

        // 10. Links to Reddit entities
        if (url.isNotEmpty()) {
            when (val route = parseRedditUrl(url)) {
                is RedditRoute.Post, is RedditRoute.Subreddit, is RedditRoute.User, is RedditRoute.Multi ->
                    if (!(route is RedditRoute.Post && route.postId == post.id)) return ExtractedMedia.RedditLink(route, url)
                else -> Unit
            }
        }

        // 11. Generic links
        if (url.isNotEmpty() && (post.postHint == "link" || !post.domain.isNullOrEmpty())) {
            val thumb = bestPreview(previewImage)?.url?.let(::cleanImageUrl)
                ?: post.thumbnail?.takeIf { it.startsWith("http") }
            return ExtractedMedia.Link(url, thumb)
        }
        return null
    }

    /** Picks a preview resolution around 1080px wide, which is plenty for a feed card. */
    fun bestPreview(image: PreviewImage?): ImageSource? {
        if (image == null) return null
        val candidates = image.resolutions
        return candidates.lastOrNull { it.width in 1..1080 } ?: candidates.lastOrNull() ?: image.source
    }
}
