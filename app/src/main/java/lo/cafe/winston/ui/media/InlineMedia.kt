package lo.cafe.winston.ui.media

import android.annotation.SuppressLint
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.media.ExtractedMedia
import lo.cafe.winston.data.repo.StreamableResolver
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.MediaRequest
import lo.cafe.winston.ui.adaptive.LocalWindowState
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.theme.LocalAppSettings
import kotlin.math.min
import kotlin.math.roundToInt

/** A card must stay on screen this long before it borrows a player, so videos flung past never start loading. */
private const val AUTOPLAY_DELAY_MS = 150L

/**
 * Inline (feed / post page) video, port of the feed half of `VideoPlayerPost`. The caller sizes it via [modifier];
 * it is cropped to fill and rounded with [cornerRadius] ([compact]: the small square thumbnail variant).
 *
 * - With "autoplay" on it plays muted (and loops, per "loop"; GIFs always loop) once at least half of it is on screen.
 * - It hands its player back to the app-wide [VideoPlayerPool] when it scrolls away (rewinding, like iOS), when a
 *   full-screen viewer covers it, and when the app goes to the background; it resumes when it comes back.
 * - The thumbnail shows until the first frame; a play icon shows when autoplay is off.
 * - Tap opens the full-screen player at the current position. It picks up this card's player, already buffered.
 */
@Composable
fun InlineVideo(
    video: ExtractedMedia.Video,
    modifier: Modifier = Modifier,
    postId: String? = null,
    cornerRadius: Dp,
    compact: Boolean = false,
) {
    val appUi = LocalAppUi.current
    val settings = LocalAppSettings.current.video
    val appContext = LocalContext.current.applicationContext
    val isStarted = rememberIsStarted()
    val playback = remember(video.url) { VideoPlayback(appContext, video.url, VideoPlayerPool.PRIORITY_INLINE) }
    val onScreen = remember { OnScreenTracker() }
    val viewerOpen = appUi.media != null
    val wantsToPlay = settings.autoPlay && onScreen.visible && !viewerOpen
    val loop = settings.loop || video.isGif
    val play = {
        playback.start(video.url, video.fallbackUrl) { player ->
            player.configureMutedLoop(loop, onScreen.sizePx)
            player.playWhenReady = true
        }
    }

    LaunchedEffect(playback, wantsToPlay) {
        if (wantsToPlay) {
            delay(AUTOPLAY_DELAY_MS)
            if (isStarted()) play()
        } else {
            // Scrolled away: rewind (iOS). Covered by a full-screen viewer: keep the position for the hand-off.
            playback.stop(keepWarm = true, resetPosition = !onScreen.visible)
        }
    }
    // Background: pause and give the player back right away; resume on return if still wanted.
    OnLifecycleStartStop(
        onStart = { if (wantsToPlay) play() },
        onStop = { playback.stop(keepWarm = true) },
    )
    LaunchedEffect(playback.player, loop) { playback.player?.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    DisposableEffect(playback) { onDispose { playback.stop(keepWarm = true) } }

    val player = playback.player
    val showingVideo = player != null && playback.firstFrameRendered
    val thumbnailAlpha by animateFloatAsState(
        targetValue = if (showingVideo) 0f else 1f,
        animationSpec = if (showingVideo) tween(150) else snap(),
        label = "videoThumbnail",
    )
    val aspect = playback.videoAspect.takeIf { it > 0f } ?: video.aspectRatio ?: 0f
    Box(
        modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .onGloballyPositioned(onScreen::update)
            .semantics { contentDescription = if (video.isGif) "GIF" else "Video" }
            .clickable(onClickLabel = "Open video") {
                appUi.openMedia(
                    MediaRequest.Video(
                        url = video.url,
                        width = video.width,
                        height = video.height,
                        isGif = video.isGif,
                        fallbackUrl = video.fallbackUrl,
                        positionMs = playback.player?.currentPosition ?: 0L,
                        postId = postId,
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (player != null) {
            VideoSurface(playback, aspect, crop = true, modifier = Modifier.matchParentSize())
        }
        if (thumbnailAlpha > 0f && video.thumbnailUrl != null) {
            AsyncImage(
                model = video.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = thumbnailAlpha },
            )
        }
        if (!settings.autoPlay || playback.revoked || playback.failed) {
            PlayGlyph(Icons.Filled.PlayArrow, if (compact) 22.dp else 32.dp)
        }
        if (!compact && showingVideo && playback.hasAudio) {
            MuteBadge(Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
    }
}

/**
 * Port of `YTMediaPostPlayer`: the thumbnail (cropped) with a play icon. Tapping opens YouTube (the app when
 * "open YouTube app" is on, otherwise the browser) when that setting is on or in compact mode; otherwise it swaps to
 * an inline embedded player, which goes back to the thumbnail when it leaves the screen.
 */
@Composable
fun YouTubeMedia(
    media: ExtractedMedia.YouTube,
    modifier: Modifier = Modifier,
    cornerRadius: Dp,
    compact: Boolean = false,
) {
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val nav = rememberNav()
    val openExternally = LocalAppSettings.current.behavior.openYoutubeApp || compact
    var playing by remember(media.videoId) { mutableStateOf(false) }
    // A full-screen viewer on top stops it (the app going to the background is handled inside the embed).
    val covered = appUi.media != null
    LaunchedEffect(covered) { if (covered) playing = false }

    Box(
        modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color.Black)
            // Scrolled out of view but still composed (a list keeps the item of a focused WebView): stop it too.
            .onGloballyPositioned { if (playing && visibleFraction(it) == 0f) playing = false },
        contentAlignment = Alignment.Center,
    ) {
        if (playing) {
            YouTubeEmbed(media.videoId, Modifier.matchParentSize(), onStopped = { playing = false })
        } else {
            AsyncImage(
                model = media.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            PlayGlyph(Icons.Filled.PlayCircle, if (compact) 22.dp else 32.dp, alpha = 0.9f)
            Box(
                Modifier
                    .matchParentSize()
                    .semantics { contentDescription = "YouTube video" + (media.author?.let { " by $it" } ?: "") }
                    .clickable(onClickLabel = "Play video") {
                        if (openExternally) appUi.openUrl(context, media.watchUrl, nav) else playing = true
                    },
            )
        }
    }
}

/**
 * Streamable link: resolves the MP4 through `api.streamable.com` (spinner meanwhile, 100dp tall), then plays it as
 * an [InlineVideo] sized to the video (capped like other media at "max media height"); a link chip if it fails.
 * In normal mode pass a width-only [modifier]: the height comes from the resolved video.
 */
@Composable
fun StreamableMedia(
    media: ExtractedMedia.Streamable,
    modifier: Modifier = Modifier,
    postId: String? = null,
    cornerRadius: Dp,
    compact: Boolean = false,
) {
    val state by produceState<StreamableState>(StreamableState.Loading, media.shortCode) {
        value = appContainer.streamable.resolve(media.shortCode)?.let(StreamableState::Ready) ?: StreamableState.Failed
    }
    when (val s = state) {
        StreamableState.Loading -> Box(
            if (compact) modifier else modifier.fillMaxWidth().height(100.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(if (compact) 20.dp else 28.dp), strokeWidth = if (compact) 2.dp else 3.dp)
        }
        StreamableState.Failed -> StreamableLink(media.url, modifier, compact, cornerRadius)
        is StreamableState.Ready -> {
            val video = remember(s.resolved) {
                ExtractedMedia.Video(url = s.resolved.url, width = s.resolved.width, height = s.resolved.height)
            }
            val sized = if (compact) {
                modifier
            } else {
                val maxPercent = LocalAppSettings.current.postLink.maxMediaHeightScreenPercentage
                val windowHeight = LocalWindowState.current.height
                val maxHeight = if (maxPercent >= 110f) null else windowHeight * (maxPercent / 100f)
                modifier.fillMaxWidth().aspectHeight(video.aspectRatio ?: (16f / 9f), maxHeight)
            }
            InlineVideo(video, sized, postId = postId, cornerRadius = cornerRadius, compact = compact)
        }
    }
}

private sealed interface StreamableState {
    data object Loading : StreamableState
    data object Failed : StreamableState
    data class Ready(val resolved: StreamableResolver.Resolved) : StreamableState
}

/** Port of `OnlyURL`: a link chip (or, in compact mode, a link tile) that opens the original URL. */
@Composable
private fun StreamableLink(url: String, modifier: Modifier, compact: Boolean, cornerRadius: Dp) {
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val nav = rememberNav()
    val accent = MaterialTheme.colorScheme.primary
    if (compact) {
        Box(
            modifier
                .clip(RoundedCornerShape(cornerRadius))
                .background(accent.copy(alpha = 0.15f))
                .clickable(onClickLabel = "Open link") { appUi.openUrl(context, url, nav) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Link, contentDescription = url, tint = accent)
        }
        return
    }
    val label = remember(url) {
        val uri = Uri.parse(url)
        ((uri.host?.removePrefix("www.") ?: "") + (uri.path ?: "")).ifBlank { url }
    }
    Row(
        modifier
            .heightIn(min = 22.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.15f))
            .clickable(onClickLabel = "Open link") { appUi.openUrl(context, url, nav) }
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Filled.Link, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        Text(label, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Inline YouTube player: the `youtube-nocookie` embed in a WebView. The embed is loaded inside an iframe of a page
 * whose origin is `https://<package name>`, because YouTube now refuses embeds that arrive without a referrer
 * ("Error 153"). The player's full-screen button is supported through WebView's custom view; links inside the player
 * open through the app's link handling.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeEmbed(videoId: String, modifier: Modifier = Modifier, onStopped: () -> Unit) {
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val nav = rememberNav()
    val openLink by rememberUpdatedState(newValue = { url: String -> appUi.openUrl(context, url, nav) })
    val fullscreen = remember { WebFullscreen() }
    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    BackHandler(enabled = fullscreen.active) { fullscreen.exit() }
    DisposableEffect(fullscreen) { onDispose { fullscreen.exit() } }
    // WebView keeps playing in the background: blank it from the ON_STOP callback, back to the thumbnail on return.
    OnLifecycleStartStop(
        onStart = {},
        onStop = {
            fullscreen.exit()
            webViewRef[0]?.loadUrl("about:blank")
            onStopped()
        },
    )
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).also { webViewRef[0] = it }.apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                webChromeClient = object : WebChromeClient() {
                    override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) =
                        fullscreen.show(this@apply, view, callback)
                    override fun onHideCustomView() = fullscreen.hide()
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (!request.isForMainFrame) return false
                        openLink(request.url.toString())
                        return true
                    }
                }
                loadDataWithBaseURL("https://${ctx.packageName}/", youTubeEmbedHtml(videoId), "text/html", "utf-8", null)
            }
        },
        onRelease = { webView ->
            fullscreen.exit()
            webViewRef[0] = null
            webView.stopLoading()
            webView.destroy()
        },
    )
}

private fun youTubeEmbedHtml(videoId: String): String {
    val id = videoId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
    val src = "https://www.youtube-nocookie.com/embed/$id?autoplay=1&playsinline=1"
    return """<!DOCTYPE html><html><head>
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{position:fixed;top:0;left:0;width:100%;height:100%;border:0}</style>
        </head><body>
        <iframe src="$src" allow="autoplay; encrypted-media; fullscreen; picture-in-picture" allowfullscreen referrerpolicy="strict-origin-when-cross-origin"></iframe>
        </body></html>"""
}

/** The embed's full-screen element (WebView custom view), shown above the whole activity with the bars hidden. */
@Stable
private class WebFullscreen {
    var active by mutableStateOf(false)
        private set
    private var customView: View? = null
    private var callback: WebChromeClient.CustomViewCallback? = null
    private var bars: SystemBarsController? = null

    fun show(host: View, view: View, callback: WebChromeClient.CustomViewCallback) {
        val decor = host.context.findActivity()?.window?.decorView as? ViewGroup
        if (decor == null || customView != null) {
            callback.onCustomViewHidden()
            return
        }
        view.setBackgroundColor(android.graphics.Color.BLACK)
        decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        customView = view
        this.callback = callback
        active = true
        bars = SystemBarsController(host).also { it.hide() }
    }

    /** WebView left full screen. */
    fun hide() {
        val view = customView ?: return
        (view.parent as? ViewGroup)?.removeView(view)
        customView = null
        callback = null
        active = false
        bars?.restore()
        bars = null
    }

    /** Leave full screen (back, or the player going away). */
    fun exit() {
        val cb = callback ?: return
        cb.onCustomViewHidden()
        hide()
    }
}

/** How much of a card is on screen (clipped by its scrolling parents and the window), with hysteresis around 50%. */
@Stable
private class OnScreenTracker {
    var visible by mutableStateOf(false)
        private set
    var sizePx = IntSize.Zero
        private set

    fun update(coordinates: LayoutCoordinates) {
        sizePx = coordinates.size
        val fraction = visibleFraction(coordinates)
        val next = if (visible) fraction >= 0.4f else fraction >= 0.5f
        if (next != visible) visible = next
    }
}

/** Share of the layout's area that is on screen, clipped by its scrolling parents and the window (0..1). */
private fun visibleFraction(coordinates: LayoutCoordinates): Float {
    val area = coordinates.size.width.toFloat() * coordinates.size.height
    if (area <= 0f || !coordinates.isAttached) return 0f
    val bounds = coordinates.boundsInWindow()
    return bounds.width * bounds.height / area
}

/** Port of the iOS `play.fill` overlay: white glyph with a soft shadow underneath. */
@Composable
private fun PlayGlyph(icon: ImageVector, size: Dp, alpha: Float = 0.75f) {
    Box(contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .offset(y = size * 0.15f)
                .size(size * 2.2f)
                .background(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))),
        )
        Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = alpha), modifier = Modifier.size(size))
    }
}

@Composable
private fun MuteBadge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(24.dp)
            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = "Muted", tint = Color.White, modifier = Modifier.size(14.dp))
    }
}

/** Full width, height from [aspectRatio], capped at [maxHeight] (the media is cropped to fill). */
private fun Modifier.aspectHeight(aspectRatio: Float, maxHeight: Dp?): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth || aspectRatio <= 0f) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val width = constraints.maxWidth
    val natural = (width / aspectRatio).roundToInt()
    val capped = maxHeight?.let { min(natural, it.roundToPx()) } ?: natural
    val height = capped.coerceIn(constraints.minHeight, constraints.maxHeight)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}
