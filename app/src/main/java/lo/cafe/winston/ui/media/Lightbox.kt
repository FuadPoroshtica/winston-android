package lo.cafe.winston.ui.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import lo.cafe.winston.data.media.MediaImage
import lo.cafe.winston.ui.AppUi
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.MediaRequest
import lo.cafe.winston.ui.adaptive.TabletopLayout
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.util.RedditRoute
import lo.cafe.winston.util.parseRedditUrl

/** Longest side of the decode used once the user zooms in (the resting decode is screen-sized). */
private const val HI_RES_MAX_PX = 4096

/**
 * Port of `LightBoxImage`: a black full-screen pager of zoomable images with an overlay (post title, caption,
 * counter, save/share/link buttons) that a single tap toggles. On a half-open foldable with a horizontal hinge
 * (tabletop) the images sit above the fold and the overlay becomes a permanent panel below it.
 */
@Composable
internal fun LightboxViewer(request: MediaRequest.Gallery, dismiss: DismissState, closing: Boolean, close: () -> Unit) {
    val images = request.images
    if (images.isEmpty()) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val nav = rememberNav()
    val settings = LocalAppSettings.current
    val pagerState = rememberPagerState(initialPage = request.index.coerceIn(0, images.lastIndex)) { images.size }
    var overlayVisible by remember { mutableStateOf(true) }
    val overlayAlpha by animateFloatAsState(if (overlayVisible) 1f else 0f, tween(200), label = "lightboxOverlay")
    val post = rememberPostCaption(request.postId)
    val playVideos = !closing

    val scope = rememberCoroutineScope()
    val actions = remember(scope, context, appUi) { LightboxActions(scope, context, appUi) }
    var pendingSave by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val url = pendingSave
        pendingSave = null
        if (granted && url != null) actions.save(url) else if (!granted) appUi.message("Allow storage access to save images")
    }

    val index = pagerState.currentPage.coerceIn(0, images.lastIndex)
    val image = images[index]
    val controls = LightboxControls(
        post = post,
        image = image,
        index = index,
        count = images.size,
        onSave = {
            val legacy = Build.VERSION.SDK_INT < 29 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            if (legacy) {
                pendingSave = image.url
                permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                actions.save(image.url)
            }
        },
        onShare = { actions.share(image.url) },
        onOpenLink = { url ->
            // In-app destinations open behind the viewer, so close it first; external links open on top of it.
            if (parseRedditUrl(url) !is RedditRoute.External && parseRedditUrl(url) !is RedditRoute.YouTube) close()
            appUi.openUrl(context, url, nav)
        },
        onClose = close,
    )
    val pager = @Composable {
        LightboxPager(
            images = images,
            pagerState = pagerState,
            dismiss = dismiss,
            playVideos = playVideos,
            onTap = { overlayVisible = !overlayVisible },
            onZoomIn = { overlayVisible = false },
            close = close,
        )
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - dismiss.progress }
                .background(Color.Black),
        )
        TabletopLayout(
            modifier = Modifier.fillMaxSize(),
            enabled = settings.adaptive.tabletopMode,
            top = { pager() },
            bottom = { LightboxPanel(controls, alpha = { 1f - dismiss.progress }) },
            fallback = {
                Box(Modifier.fillMaxSize()) {
                    pager()
                    if (overlayVisible || overlayAlpha > 0f) {
                        LightboxOverlay(controls, alpha = { overlayAlpha * (1f - dismiss.progress) })
                    }
                }
            },
        )
        BusyIndicator(actions.busy)
    }
}

@Composable
private fun LightboxPager(
    images: List<MediaImage>,
    pagerState: PagerState,
    dismiss: DismissState,
    playVideos: Boolean,
    onTap: () -> Unit,
    onZoomIn: () -> Unit,
    close: () -> Unit,
) {
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        pageSpacing = 24.dp,
        beyondViewportPageCount = 1,
    ) { page ->
        LightboxPage(
            image = images[page],
            isCurrent = page == pagerState.settledPage,
            playVideo = playVideos,
            dismiss = dismiss,
            onTap = onTap,
            onZoomIn = onZoomIn,
            close = close,
        )
    }
}

/**
 * One page: pinch-zoom up to 20×, double-tap zoom, single tap toggles the overlay, and drag-to-dismiss at 1×. The
 * drag offset only moves the settled page (iOS used the opening index here, so it broke after paging).
 */
@Composable
private fun LightboxPage(
    image: MediaImage,
    isCurrent: Boolean,
    playVideo: Boolean,
    dismiss: DismissState,
    onTap: () -> Unit,
    onZoomIn: () -> Unit,
    close: () -> Unit,
) {
    val zoom = remember { ZoomState() }
    val scope = rememberCoroutineScope()
    val tap by rememberUpdatedState(onTap)
    val zoomIn by rememberUpdatedState(onZoomIn)
    val dismissAction by rememberUpdatedState(close)
    LaunchedEffect(isCurrent) { if (!isCurrent) zoom.reset() }
    LaunchedEffect(image) { image.aspectRatio?.let { zoom.contentAspect = it } }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { zoom.viewport = it.toSize() }
            .pointerInput(zoom) {
                detectTapGestures(
                    onTap = { tap() },
                    onDoubleTap = { position -> if (zoom.toggle(scope, position, this)) zoomIn() },
                )
            }
            .mediaGestures(zoom, dismiss, onDismiss = { dismissAction() }, onPinch = { zoomIn() })
            .graphicsLayer {
                val drag = if (isCurrent) dismiss else null
                val s = zoom.scale * (drag?.scale ?: 1f)
                scaleX = s
                scaleY = s
                translationX = zoom.offset.x + (drag?.offset?.x ?: 0f)
                translationY = zoom.offset.y + (drag?.offset?.y ?: 0f)
            },
        contentAlignment = Alignment.Center,
    ) {
        val mp4 = image.mp4Url
        if (image.isAnimated && mp4 != null) {
            AnimatedImageVideo(image, mp4, play = isCurrent && playVideo, zoom = zoom, isCurrent = isCurrent)
        } else {
            ZoomableImage(image, zoom, isCurrent)
        }
    }
}

/**
 * Full-resolution image, fitted. The preview rendition (usually already in memory from the feed) shows while the full
 * image loads; once zoomed past 1.3× a high-resolution decode is layered on top so detail holds up when zooming.
 * GIFs without an MP4 rendition animate through Coil.
 */
@Composable
private fun ZoomableImage(image: MediaImage, zoom: ZoomState, isCurrent: Boolean) {
    val context = LocalContext.current
    var loaded by remember(image.url) { mutableStateOf(false) }
    var failed by remember(image.url) { mutableStateOf(false) }
    val preview = image.previewUrl?.takeIf { it != image.url }
    val fullRequest = remember(image.url, preview) {
        // With the preview underneath, swap instantly instead of crossfading over it.
        ImageRequest.Builder(context).data(image.url).apply { if (preview != null) crossfade(false) }.build()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!loaded && preview != null) {
            AsyncImage(model = preview, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        AsyncImage(
            model = fullRequest,
            contentDescription = image.caption ?: "Image",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            onSuccess = { state ->
                loaded = true
                if (zoom.contentAspect <= 0f) {
                    val size = state.painter.intrinsicSize
                    if (size.isSpecified && size.width > 0f && size.height > 0f) zoom.contentAspect = size.width / size.height
                }
            },
            onError = { failed = true },
        )
        val zoomedIn by remember { derivedStateOf { zoom.scale > 1.3f } }
        if (isCurrent && loaded && zoomedIn && !image.isAnimated) {
            val hiRes = remember(image.url) {
                ImageRequest.Builder(context)
                    .data(image.url)
                    .size(HI_RES_MAX_PX)
                    .precision(Precision.INEXACT)
                    .scale(Scale.FIT)
                    .memoryCachePolicy(CachePolicy.DISABLED) // too big to evict the feed's thumbnails for
                    .crossfade(false)
                    .build()
            }
            AsyncImage(model = hiRes, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        if (!loaded && !failed && preview == null) {
            CircularProgressIndicator(Modifier.size(32.dp), color = Color.White, strokeWidth = 3.dp)
        }
        if (failed && !loaded) {
            Icon(Icons.Filled.BrokenImage, contentDescription = "Couldn't load the image", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(48.dp))
        }
    }
}

/** Animated gallery item / GIF with an MP4 rendition: a muted looping video while its page is showing. */
@Composable
private fun AnimatedImageVideo(image: MediaImage, mp4Url: String, play: Boolean, zoom: ZoomState, isCurrent: Boolean) {
    val appContext = LocalContext.current.applicationContext
    val playback = remember(mp4Url) { VideoPlayback(appContext, mp4Url, VideoPlayerPool.PRIORITY_LIGHTBOX) }
    val isStarted = rememberIsStarted()
    val begin = {
        playback.start(mp4Url, fallbackUrl = null) { player ->
            player.configureMutedLoop(loop = true, viewportPx = null)
            player.playWhenReady = true
        }
    }
    LaunchedEffect(playback, play) {
        if (play && isStarted()) begin() else playback.stop(keepWarm = true)
    }
    OnLifecycleStartStop(
        onStart = { if (play) begin() },
        onStop = { playback.stop(keepWarm = true) },
    )
    DisposableEffect(playback) { onDispose { playback.stop(keepWarm = true) } }
    val aspect = playback.videoAspect.takeIf { it > 0f } ?: image.aspectRatio ?: 0f
    LaunchedEffect(aspect) { if (aspect > 0f) zoom.contentAspect = aspect }

    if (playback.failed) {
        // The MP4 rendition failed: fall back to the original (GIF) through Coil.
        ZoomableImage(image, zoom, isCurrent)
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        VideoSurface(playback, aspect, crop = false, modifier = Modifier.fillMaxSize())
        if (play && !playback.firstFrameRendered) {
            CircularProgressIndicator(Modifier.size(32.dp), color = Color.White, strokeWidth = 3.dp)
        }
    }
}

/** Everything the overlay and the tabletop panel show. */
private class LightboxControls(
    val post: PostCaption?,
    val image: MediaImage,
    val index: Int,
    val count: Int,
    val onSave: () -> Unit,
    val onShare: () -> Unit,
    val onOpenLink: (String) -> Unit,
    val onClose: () -> Unit,
)

/** Port of `LightBoxOverlay`: 150dp black gradients, title on top, counter and buttons at the bottom. */
@Composable
private fun LightboxOverlay(controls: LightboxControls, alpha: () -> Float) {
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(150.dp)
                .background(Brush.verticalGradient(listOf(Color.Black, Color.Transparent))),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(150.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))),
        )
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.viewerSafe)
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f).padding(top = 12.dp)) {
                    controls.post?.let { PostTitle(it, maxLines = 4) }
                }
                ViewerButton(Icons.Filled.Close, "Close", controls.onClose, size = 48.dp)
            }
            Spacer(Modifier.weight(1f))
            controls.image.caption?.takeIf { it.isNotBlank() }?.let { caption ->
                Text(
                    caption,
                    style = shadowed(15.sp),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp, bottom = 12.dp),
                )
            }
            CounterAndButtons(controls)
        }
    }
}

/** Tabletop: the overlay's content as a permanent panel below the hinge. */
@Composable
private fun LightboxPanel(controls: LightboxControls, alpha: () -> Float) {
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha() }
            .windowInsetsPadding(WindowInsets.viewerSafe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f).padding(top = 8.dp)) {
                controls.post?.let { PostTitle(it, maxLines = 2) }
            }
            ViewerButton(Icons.Filled.Close, "Close", controls.onClose, size = 48.dp)
        }
        controls.image.caption?.takeIf { it.isNotBlank() }?.let { caption ->
            Text(
                caption,
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 15.sp,
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(end = 8.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        CounterAndButtons(controls)
    }
}

@Composable
private fun ColumnScope.CounterAndButtons(controls: LightboxControls) {
    if (controls.count > 1) {
        Text(
            "${controls.index + 1}/${controls.count}",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(CircleShape)
                .background(Color(0xFF3A3A3C).copy(alpha = 0.85f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    ) {
        ViewerButton(Icons.Filled.Download, "Save to gallery", controls.onSave)
        ViewerButton(Icons.Filled.Share, "Share", controls.onShare)
        controls.image.outboundUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ViewerButton(Icons.Filled.Link, "Open link", { controls.onOpenLink(url) })
        }
    }
}

@Composable
internal fun PostTitle(post: PostCaption, maxLines: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            post.title,
            style = shadowed(20.sp, FontWeight.SemiBold).copy(lineHeight = 25.sp),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (post.subtitle.isNotEmpty()) {
            Text(post.subtitle, style = shadowed(14.sp, FontWeight.Medium).copy(color = Color.White.copy(alpha = 0.75f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** White text with a soft shadow, legible on top of any image. */
private fun shadowed(size: TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(
    color = Color.White,
    fontSize = size,
    fontWeight = weight,
    shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f),
)

private enum class Busy { Idle, Working, Done }

/** Save/share with the iOS feedback: a spinner, then a check mark for 0.5s after saving. */
@Stable
private class LightboxActions(private val scope: CoroutineScope, private val context: Context, private val appUi: AppUi) {
    var busy by mutableStateOf(Busy.Idle)
        private set

    fun save(url: String) {
        if (busy != Busy.Idle) return
        busy = Busy.Working
        scope.launch {
            if (MediaFiles.saveToGallery(context, url)) {
                busy = Busy.Done
                delay(500)
            } else {
                appUi.message("Couldn't save the image")
            }
            busy = Busy.Idle
        }
    }

    fun share(url: String) {
        if (busy != Busy.Idle) return
        busy = Busy.Working
        scope.launch {
            val shared = runCatching { MediaFiles.share(context, url) }.getOrDefault(false)
            busy = Busy.Idle
            if (!shared) appUi.message("Couldn't share the image")
        }
    }
}

@Composable
private fun BusyIndicator(busy: Busy) {
    AnimatedVisibility(visible = busy != Busy.Idle, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Crossfade(targetState = busy, label = "busy") { state ->
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    when (state) {
                        Busy.Done -> AnimatedCheck()
                        Busy.Working -> CircularProgressIndicator(Modifier.size(32.dp), color = Color.White, strokeWidth = 3.dp)
                        Busy.Idle -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedCheck() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(visible = shown, enter = scaleIn(initialScale = 0.6f) + fadeIn(), exit = scaleOut() + fadeOut()) {
        Icon(Icons.Filled.CheckCircle, contentDescription = "Saved", tint = Color.White, modifier = Modifier.size(40.dp))
    }
}
