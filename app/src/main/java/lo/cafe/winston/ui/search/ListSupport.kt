package lo.cafe.winston.ui.search

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import lo.cafe.winston.R
import lo.cafe.winston.data.net.NotAuthenticatedException
import lo.cafe.winston.data.net.RedditApiException
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.LoadingBox
import lo.cafe.winston.ui.theme.WColors

/*
 * Small building blocks shared by the secondary screens (Inbox, profiles, Search, subreddit info, Posts Box).
 */

/** Lists in secondary screens never get wider than this, so rows stay readable in wide panes. */
val ContentMaxWidth: Dp = 720.dp

/** Full width up to [ContentMaxWidth]; centre the item with `horizontalAlignment = CenterHorizontally`. */
fun Modifier.contentWidth(): Modifier = this.widthIn(max = ContentMaxWidth).fillMaxWidth()

/**
 * Rounded row surface for list rows (port of `themedListRowLikeBG()` + `RR(20)`): the theme's list-row colour,
 * tinted with the accent when the row's destination is open in the pane to the right.
 */
@Composable
fun LinkCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val base = MaterialTheme.colorScheme.surfaceVariant
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f).compositeOver(base) else base,
        label = "linkCardBg",
    )
    val clickable = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick)
    } else {
        Modifier
    }
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .then(clickable)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = verticalAlignment,
        content = content,
    )
}

/**
 * Pull to refresh whose indicator appears below the top bar ([indicatorTop]) while the list itself can still
 * scroll underneath it.
 */
@Composable
fun RefreshBox(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTop: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = refreshing,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = indicatorTop),
            )
        },
        content = content,
    )
}

/**
 * Infinite scroll: calls [onLoadMore] when the last visible item is within [threshold] items of the end (iOS loads
 * at `count - 7`). It fires again whenever the item count changes while still near the end, so short pages keep
 * loading until the screen is filled.
 */
@Composable
fun LoadMoreEffect(state: LazyListState, threshold: Int = 7, onLoadMore: () -> Unit) {
    val current by rememberUpdatedState(onLoadMore)
    LaunchedEffect(state) {
        snapshotFlow {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (info.totalItemsCount > 0 && last >= info.totalItemsCount - threshold) info.totalItemsCount else -1
        }
            .distinctUntilChanged()
            .filter { it >= 0 }
            .collect { current() }
    }
}

/** Footer of a paged list: first-load spinner, paging spinner, errors with retry, and the empty state. */
@Composable
fun ListFooter(
    loading: Boolean,
    error: String?,
    isEmpty: Boolean,
    reachedEnd: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    empty: @Composable () -> Unit,
    end: @Composable () -> Unit = {},
) {
    Box(modifier.contentWidth(), contentAlignment = Alignment.Center) {
        when {
            error != null && isEmpty -> EmptyState(
                title = "Something went wrong",
                message = error,
                action = { TextButton(onClick = onRetry) { Text("Try again") } },
            )
            error != null -> lo.cafe.winston.ui.components.ErrorRow(error, onRetry = onRetry)
            loading -> LoadingBox(minHeight = if (isEmpty) 320.dp else 96.dp)
            isEmpty && reachedEnd -> empty()
            reachedEnd -> end()
        }
    }
}

/**
 * Blurs an image (subreddit icon, avatar, banner) of NSFW content when "Blur NSFW" is on; tap to reveal. Android
 * versions without blur support (< 12) hide the image entirely instead.
 */
@Composable
fun NsfwGate(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    large: Boolean = false,
    content: @Composable () -> Unit,
) {
    var revealed by rememberSaveable { mutableStateOf(false) }
    if (!enabled || revealed) {
        Box(modifier, contentAlignment = Alignment.Center) { content() }
        return
    }
    Box(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .clickable(onClickLabel = "Show NSFW image") { revealed = true },
        contentAlignment = Alignment.Center,
    ) {
        val hide = if (Build.VERSION.SDK_INT >= 31) Modifier.blur(if (large) 28.dp else 10.dp) else Modifier.alpha(0f)
        Box(hide, contentAlignment = Alignment.Center) { content() }
        Text(
            "NSFW",
            color = Color.White,
            fontSize = if (large) 13.sp else 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(WColors.Red)
                .padding(horizontal = if (large) 10.dp else 6.dp, vertical = 2.dp),
        )
    }
}

/** Shown by screens that need a Reddit account when none is signed in. */
@Composable
fun LoggedOutState(message: String, modifier: Modifier = Modifier) {
    val appUi = LocalAppUi.current
    EmptyState(
        title = "You're not logged in",
        modifier = modifier,
        message = message,
        image = R.drawable.winston_no_bg,
        action = {
            FilledTonalButton(onClick = { appUi.accountSwitcher = true }) {
                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Add an account")
            }
        },
    )
}

/** Human-readable error text for failed Reddit requests. */
fun friendlyError(e: Throwable, fallback: String): String = when (e) {
    is NotAuthenticatedException -> "Log in to a Reddit account to see this"
    is RedditApiException -> when (e.code) {
        401, 403 -> "You don't have access to this"
        404 -> "Couldn't find it on Reddit"
        429 -> "Reddit is rate limiting requests. Try again in a moment."
        in 500..599 -> "Reddit is having trouble right now. Try again later."
        else -> fallback
    }
    is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
        "You seem to be offline"
    else -> fallback
}
