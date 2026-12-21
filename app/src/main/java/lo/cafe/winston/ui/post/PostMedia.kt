package lo.cafe.winston.ui.post

import android.content.ClipData
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.ClipEntry
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import lo.cafe.winston.R
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.media.ExtractedMedia
import lo.cafe.winston.data.media.MediaImage
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.repo.LinkPreview
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.MediaRequest
import lo.cafe.winston.ui.adaptive.LocalWindowState
import lo.cafe.winston.ui.components.RemoteImage
import lo.cafe.winston.ui.media.InlineVideo
import lo.cafe.winston.ui.media.StreamableMedia
import lo.cafe.winston.ui.media.YouTubeMedia
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.util.RedditRoute
import lo.cafe.winston.util.cleanUrl
import lo.cafe.winston.util.hostOf

private val GAP = 8.dp

/** Max media height from the "Max media height" setting (110 = original size, no cap). */
@Composable
fun maxMediaHeight(): Dp? {
    val percent = lo.cafe.winston.ui.theme.LocalAppSettings.current.postLink.maxMediaHeightScreenPercentage
    if (percent >= 110f) return null
    return LocalWindowState.current.height * (percent / 100f)
}

/**
 * Port of `MediaPresenter` (normal mode): the media block of a post card or post page.
 * [blur] wraps images/videos in the NSFW blur.
 */
@Composable
fun PostMediaNormal(
    post: PostData,
    media: ExtractedMedia,
    cornerRadius: Dp,
    blur: Boolean,
    modifier: Modifier = Modifier,
    tappable: Boolean = true,
    onOpenPost: () -> Unit = {},
) {
    val maxHeight = maxMediaHeight()
    when (media) {
        is ExtractedMedia.Images -> NsfwBlur(blur, modifier) {
            ImageGallery(media.images, post.id, cornerRadius, maxHeight, tappable)
        }
        is ExtractedMedia.Video -> NsfwBlur(blur, modifier) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val ratio = media.aspectRatio ?: (16f / 9f)
                var h = maxWidth / ratio
                if (maxHeight != null && h > maxHeight) h = maxHeight
                InlineVideo(
                    media,
                    modifier = Modifier.fillMaxWidth().height(h),
                    postId = post.id,
                    cornerRadius = cornerRadius,
                )
            }
        }
        is ExtractedMedia.YouTube -> YouTubeMedia(media, modifier.fillMaxWidth().aspectRatio(media.aspectRatio), cornerRadius = cornerRadius)
        is ExtractedMedia.Streamable -> StreamableMedia(media, modifier.fillMaxWidth(), postId = post.id, cornerRadius = cornerRadius)
        is ExtractedMedia.Link -> LinkPreviewCard(media.url, modifier, fallbackImage = media.previewImage)
        is ExtractedMedia.RedditLink -> RedditLinkCard(media.route, media.url, modifier)
        is ExtractedMedia.Repost -> PostCard(
            post = media.post,
            modifier = modifier,
            showSub = true,
            compact = false,
            secondary = true,
        )
    }
}

/** Port of `ImageMediaPost` + `GalleryThumb`: one image at its aspect ratio, or the 2/3/4/N+ gallery grids. */
@Composable
fun ImageGallery(images: List<MediaImage>, postId: String?, cornerRadius: Dp, maxHeight: Dp?, tappable: Boolean = true) {
    val appUi = LocalAppUi.current
    val shape = RoundedCornerShape(cornerRadius)
    fun open(index: Int) = appUi.openMedia(MediaRequest.Gallery(images, index, postId))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        val square = (width - GAP) / 2
        @Composable
        fun Thumb(index: Int, modifier: Modifier) {
            val img = images[index]
            Box(modifier.clip(shape).then(if (tappable) Modifier.clickable { open(index) } else Modifier)) {
                RemoteImage(img.feedUrl(), contentDescription = img.caption, modifier = Modifier.fillMaxSize())
            }
        }
        when {
            images.size == 1 -> {
                val img = images[0]
                val ratio = img.aspectRatio ?: 1f
                var h = width / ratio
                if (maxHeight != null && h > maxHeight) h = maxHeight
                if (img.isAnimated && img.mp4Url != null) {
                    InlineVideo(
                        ExtractedMedia.Video(img.mp4Url, img.width, img.height, isGif = true, thumbnailUrl = img.previewUrl),
                        modifier = Modifier.fillMaxWidth().height(h),
                        postId = postId,
                        cornerRadius = cornerRadius,
                    )
                } else {
                    Thumb(0, Modifier.fillMaxWidth().height(h))
                }
            }
            images.size == 2 -> Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                Thumb(0, Modifier.size(square))
                Thumb(1, Modifier.size(square))
            }
            images.size == 3 -> Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    Thumb(0, Modifier.size(square))
                    Thumb(1, Modifier.size(square))
                }
                Thumb(2, Modifier.width(width).height(square))
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    Thumb(0, Modifier.size(square))
                    Thumb(1, Modifier.size(square))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    Thumb(2, Modifier.size(square))
                    if (images.size == 4) {
                        Thumb(3, Modifier.size(square))
                    } else {
                        Box(
                            Modifier
                                .size(square)
                                .clip(shape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                                .clickable { open(3) },
                            contentAlignment = Alignment.Center,
                        ) {
                            RemoteImage(images[3].feedUrl(), contentDescription = null, modifier = Modifier.fillMaxSize().alpha(0.25f))
                            Text(
                                "${images.size - 3}+",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Port of `PreviewLink`: OpenGraph card, 88dp tall. Tap opens the URL; long-press copies it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LinkPreviewCard(url: String, modifier: Modifier = Modifier, fallbackImage: String? = null) {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val nav = rememberNav()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val preview by produceState<LinkPreview?>(appContainer.previews.cached(url), url) {
        if (value == null) value = appContainer.previews.load(url)
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(88.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            .combinedClickable(
                onClick = { appUi.openUrl(context, url, nav) },
                onLongClick = {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("URL", url))) }
                    appUi.message("Link copied")
                },
            )
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                preview?.title ?: "No title detected",
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(cleanUrl(url), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alpha(0.5f))
            Text(
                preview?.description ?: "No description detected",
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp,
                modifier = Modifier.alpha(0.75f),
            )
        }
        val image = preview?.image ?: fallbackImage
        Box(
            Modifier.size(76.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                RemoteImage(image, contentDescription = null, modifier = Modifier.fillMaxSize())
            } else if (preview == null) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.alpha(0.5f))
            }
        }
    }
}

/** Port of `RedditMediaPost`: a card for links to Reddit posts, subreddits and users that opens them in-app. */
@Composable
fun RedditLinkCard(route: RedditRoute, url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val nav = rememberNav()
    val linkedPost by produceState<PostData?>(null, route) {
        if (route is RedditRoute.Post) {
            value = appContainer.posts.get(route.postId) ?: runCatching {
                appContainer.api.fetchPostsByFullname(listOf("t3_${route.postId}")).firstOrNull()?.also { appContainer.posts.put(it) }
            }.getOrNull()
        }
    }
    val (icon, title, subtitle) = when (route) {
        is RedditRoute.Post -> Triple(Icons.Filled.Forum, linkedPost?.title ?: "Reddit post", linkedPost?.let { "r/${it.subreddit} · u/${it.author}" } ?: route.subreddit?.let { "r/$it" } ?: cleanUrl(url))
        is RedditRoute.Subreddit -> Triple(Icons.Filled.Tag, "r/${route.name}", "Subreddit")
        is RedditRoute.User -> Triple(Icons.Filled.Person, "u/${route.name}", "User")
        is RedditRoute.Multi -> Triple(Icons.Filled.Tag, route.name, "Custom feed")
        else -> Triple(Icons.Filled.Link, hostOf(url), cleanUrl(url))
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(88.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            .clickable { appUi.openUrl(context, url, nav) }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alpha(0.6f))
        }
    }
}

/** Port of `OnlyURL`: the compact-mode link chip. */
@Composable
fun UrlChip(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val nav = rememberNav()
    Row(
        modifier
            .height(22.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
            .clickable { appUi.openUrl(context, url, nav) }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Filled.Link, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        Text(hostOf(url), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Port of the compact thumbnail: a square of 75dp × the size setting. */
@Composable
fun CompactThumbnail(post: PostData, media: ExtractedMedia?, size: Dp, cornerRadius: Dp, blur: Boolean, showPlaceholder: Boolean) {
    val appUi = LocalAppUi.current
    val shape = RoundedCornerShape(cornerRadius)
    val base = Modifier.size(size).clip(shape)
    when (media) {
        is ExtractedMedia.Images -> NsfwBlur(blur, small = true) {
            Box(base.clickable { appUi.openMedia(MediaRequest.Gallery(media.images, 0, post.id)) }) {
                RemoteImage(media.images.first().feedUrl(), contentDescription = null, modifier = Modifier.fillMaxSize())
                if (media.images.size > 1) {
                    Text(
                        "${media.images.size - 1}+",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
        is ExtractedMedia.Video -> NsfwBlur(blur, small = true) {
            InlineVideo(media, modifier = base, postId = post.id, cornerRadius = cornerRadius, compact = true)
        }
        is ExtractedMedia.YouTube -> YouTubeMedia(media, base, cornerRadius = cornerRadius, compact = true)
        is ExtractedMedia.Streamable -> StreamableMedia(media, base, postId = post.id, cornerRadius = cornerRadius, compact = true)
        is ExtractedMedia.Link -> LinkThumb(media.url, media.previewImage, base)
        is ExtractedMedia.RedditLink -> LinkThumb(media.url, null, base)
        is ExtractedMedia.Repost -> {
            val inner = remember(media.post.id) { lo.cafe.winston.data.media.MediaExtractor.extract(media.post) }
            val img = (inner as? ExtractedMedia.Images)?.images?.firstOrNull()?.feedUrl()
            LinkThumb(media.post.permalinkUrl, img, base)
        }
        null -> if (showPlaceholder) {
            Box(base.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                Image(
                    painterResource(R.drawable.winston_flat),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)),
                    modifier = Modifier.size(size * 0.6f),
                )
            }
        }
    }
}

@Composable
private fun LinkThumb(url: String, image: String?, modifier: Modifier) {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val nav = rememberNav()
    val preview by produceState<LinkPreview?>(appContainer.previews.cached(url), url) {
        if (value == null && image == null) value = appContainer.previews.load(url)
    }
    Box(
        modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)).clickable { appUi.openUrl(context, url, nav) },
        contentAlignment = Alignment.Center,
    ) {
        val img = image ?: preview?.image
        if (img != null) {
            RemoteImage(img, contentDescription = null, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.alpha(0.5f))
        }
    }
}

/** Remembers the extracted media for a post. */
@Composable
fun rememberMedia(post: PostData): ExtractedMedia? = remember(post.id, post.url, post.isGallery) {
    lo.cafe.winston.data.media.MediaExtractor.extract(post)
}

