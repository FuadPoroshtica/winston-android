package lo.cafe.winston.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.media.MediaImage
import lo.cafe.winston.data.model.CommentData
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.Nav
import lo.cafe.winston.util.RedditRoute
import lo.cafe.winston.util.parseRedditUrl

/** Full-screen media requests (port of the iOS lightbox and video fullscreen presenters). */
@Immutable
sealed interface MediaRequest {
    val postId: String?

    data class Gallery(val images: List<MediaImage>, val index: Int = 0, override val postId: String? = null) : MediaRequest

    data class Video(
        val url: String,
        val width: Int = 0,
        val height: Int = 0,
        val isGif: Boolean = false,
        val fallbackUrl: String? = null,
        val positionMs: Long = 0,
        override val postId: String? = null,
    ) : MediaRequest
}

/** Reply/edit composer (port of `ReplyModalPost`, `ReplyModalComment` and `EditReplyModal`). */
@Immutable
data class ComposerRequest(
    /** Thing replied to (t3_ or t1_), or the comment being edited. */
    val targetFullname: String,
    val quoteAuthor: String? = null,
    val quote: String? = null,
    val editing: Boolean = false,
    val initialText: String = "",
    /** Called with the new comment after a reply was posted (null if Reddit didn't return it). */
    val onDone: (CommentData?) -> Unit = {},
    /** Called with the new text after an edit was saved. */
    val onEdited: (String) -> Unit = {},
)

/**
 * App-wide UI controller: overlays that must sit above both panes (and keep their window coordinates so tabletop
 * layouts can find the hinge), snackbars, and link handling.
 */
class AppUi(private val scope: CoroutineScope) {
    val snackbar = SnackbarHostState()

    var media by mutableStateOf<MediaRequest?>(null)
    var composer by mutableStateOf<ComposerRequest?>(null)
    var accountSwitcher by mutableStateOf(false)

    fun message(text: String, long: Boolean = false) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }

    fun openMedia(request: MediaRequest) {
        media = request
        val postId = request.postId
        if (postId != null && appContainer.settings.current.postLink.lightboxReadsPost) {
            appContainer.posts.setSeen(postId, true)
        }
    }

    fun reply(request: ComposerRequest) {
        composer = request
    }

    /**
     * Port of the iOS link handling: Reddit links open in-app, YouTube optionally in its app, everything else in a
     * Custom Tab (Safari View Controller on iOS) or the default browser.
     */
    fun openUrl(context: Context, url: String, nav: Nav?) {
        when (val route = parseRedditUrl(url)) {
            is RedditRoute.Post -> nav?.push(Dest.Post(route.postId, route.subreddit, route.commentId)) ?: openExternal(context, url)
            is RedditRoute.Subreddit -> nav?.push(Dest.Feed(route.name)) ?: openExternal(context, url)
            is RedditRoute.User -> nav?.push(Dest.User(route.name)) ?: openExternal(context, url)
            is RedditRoute.Multi -> nav?.push(Dest.Multi(route.path, route.name)) ?: openExternal(context, url)
            is RedditRoute.ShareLink -> scope.launch {
                val resolved = appContainer.shareLinks.resolve(route.url)
                if (resolved != null && parseRedditUrl(resolved) !is RedditRoute.ShareLink) openUrl(context, resolved, nav)
                else openBrowser(context, url)
            }
            is RedditRoute.YouTube -> {
                if (appContainer.settings.current.behavior.openYoutubeApp) {
                    val app = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:${route.videoId}"))
                    try {
                        context.startActivity(app)
                    } catch (_: ActivityNotFoundException) {
                        openBrowser(context, url)
                    }
                } else {
                    openBrowser(context, url)
                }
            }
            is RedditRoute.External -> openBrowser(context, route.url)
        }
    }

    fun openBrowser(context: Context, url: String, toolbar: Color? = null) {
        val fixed = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        if (appContainer.settings.current.behavior.openLinksInApp) {
            try {
                val builder = CustomTabsIntent.Builder().setShowTitle(true).setShareState(CustomTabsIntent.SHARE_STATE_ON)
                toolbar?.let {
                    builder.setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(it.toArgb()).build())
                }
                builder.build().launchUrl(context, Uri.parse(fixed))
                return
            } catch (_: ActivityNotFoundException) {
                // No Custom Tabs browser: fall through to a plain VIEW intent.
            }
        }
        openExternal(context, fixed)
    }

    fun openExternal(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            message("No app can open this link")
        }
    }

    fun share(context: Context, text: String, title: String? = null) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            title?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
        }
        context.startActivity(Intent.createChooser(send, title))
    }
}

val LocalAppUi = staticCompositionLocalOf<AppUi> { error("AppUi not provided") }
