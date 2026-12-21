package lo.cafe.winston.ui.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import lo.cafe.winston.appContainer
import lo.cafe.winston.ui.MediaRequest

/**
 * Full-screen media viewer: the lightbox for images and galleries (port of `LightBoxImage`) and the video player
 * (port of `FullScreenVP`). `GlobalOverlays` shows it above both panes, inside the main window rather than a Dialog,
 * so hinge coordinates stay valid for the tabletop layout; it fades it in and out.
 *
 * While open the system bars are hidden. They come back as soon as a drag-to-dismiss starts or the viewer closes,
 * so the app underneath already has its final insets when it is revealed. Back closes it, and touches never reach
 * the app underneath.
 */
@Composable
fun MediaViewer(request: MediaRequest, onDismiss: () -> Unit) {
    val view = LocalView.current
    val bars = remember(view) { SystemBarsController(view) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    DisposableEffect(bars) { onDispose { bars.restore() } }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier
                .fillMaxSize()
                // Touch shield: the viewer is an overlay in the app's window, so nothing below may react.
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        ) {
            key(request) {
                var closing by remember { mutableStateOf(false) }
                val close: () -> Unit = remember {
                    {
                        if (!closing) {
                            closing = true
                            bars.restore()
                            currentOnDismiss()
                        }
                    }
                }
                val dismiss = rememberDismissState()
                val barsShown = closing || dismiss.isActive
                LaunchedEffect(barsShown) {
                    when {
                        closing -> Unit // already restored by close()
                        barsShown -> bars.show()
                        else -> {
                            // First time: wait for the fade-in to cover the app, so its inset change isn't visible.
                            if (!bars.engaged) delay(250)
                            bars.hide()
                        }
                    }
                }
                BackHandler(enabled = !closing, onBack = close)
                when (request) {
                    is MediaRequest.Gallery -> LightboxViewer(request, dismiss, closing, close)
                    is MediaRequest.Video -> VideoViewer(request, dismiss, closing, close)
                }
            }
        }
    }
}

/** Safe area for viewer controls that doesn't change when the bars hide or show, so the controls never jump. */
internal val WindowInsets.Companion.viewerSafe: WindowInsets
    @Composable get() = systemBarsIgnoringVisibility.union(displayCutout)

/** Drag-to-dismiss with the iOS numbers: 100dp to close (or a fast fling). */
@Composable
internal fun rememberDismissState(): DismissState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    return remember(scope, density) {
        with(density) { DismissState(scope, thresholdPx = 100.dp.toPx(), flingPx = 1_200.dp.toPx()) }
    }
}

/** Title and "r/sub · u/author" of the post the media belongs to, when it's in the post store. */
internal data class PostCaption(val title: String, val subtitle: String)

@Composable
internal fun rememberPostCaption(postId: String?): PostCaption? = remember(postId) {
    postId?.let(appContainer.posts::get)?.let { post ->
        val subtitle = listOfNotNull(
            post.subreddit.takeIf { it.isNotBlank() }?.let { "r/$it" },
            post.author.takeIf { it.isNotBlank() }?.let { "u/$it" },
        ).joinToString(" · ")
        PostCaption(post.title, subtitle)
    }
}

/** Round, borderless icon button (port of iOS `LightBoxButton`, 56pt). */
@Composable
internal fun ViewerButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    iconSize: Dp = 24.dp,
    background: Color = Color.Transparent,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(iconSize))
    }
}

/**
 * Hides the status and navigation bars for a full-screen viewer (a swipe shows them transiently) with light icons,
 * and puts back the app's bars and icon appearance on [restore].
 */
@Stable
internal class SystemBarsController(private val view: View) {
    private var controller: WindowInsetsControllerCompat? = null
    private var lightStatusBars = false
    private var lightNavigationBars = false
    private var behavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT

    /** True between the first [hide] and [restore]. */
    val engaged: Boolean get() = controller != null

    private fun engage(): WindowInsetsControllerCompat? {
        controller?.let { return it }
        val window = view.context.findActivity()?.window ?: return null
        val c = WindowCompat.getInsetsController(window, view)
        lightStatusBars = c.isAppearanceLightStatusBars
        lightNavigationBars = c.isAppearanceLightNavigationBars
        behavior = c.systemBarsBehavior
        c.isAppearanceLightStatusBars = false
        c.isAppearanceLightNavigationBars = false
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller = c
        return c
    }

    fun hide() {
        engage()?.hide(WindowInsetsCompat.Type.systemBars())
    }

    /** Shows the bars but keeps the viewer's light icons (during a drag-to-dismiss). */
    fun show() {
        controller?.show(WindowInsetsCompat.Type.systemBars())
    }

    fun restore() {
        val c = controller ?: return
        controller = null
        c.show(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = behavior
        c.isAppearanceLightStatusBars = lightStatusBars
        c.isAppearanceLightNavigationBars = lightNavigationBars
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
