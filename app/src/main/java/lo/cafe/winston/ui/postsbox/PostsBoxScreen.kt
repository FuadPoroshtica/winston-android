package lo.cafe.winston.ui.postsbox

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.settings.PostInBox
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.post.rememberHaptics
import lo.cafe.winston.ui.search.RefreshBox
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors

/** The box refresh only refetches posts older than two minutes (iOS `updatePostsInBox`), so a short tick is cheap. */
private const val REFRESH_TICK_MS = 30_000L

/**
 * Port of `PostsInBoxView` as its own screen: the posts pinned with "Add to Posts Box", kept fresh every two minutes
 * while visible (pull to refresh forces it), with their new comment counts. Swipe a card sideways to discard it.
 */
@Composable
fun PostsBoxScreen() {
    val box = LocalAppSettings.current.postsInBox
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    PostsBoxAutoRefresh(enabled = box.isNotEmpty())

    ScreenScaffold(
        title = "Posts Box",
        subtitle = when (box.size) {
            0 -> null
            1 -> "1 post"
            else -> "${box.size} posts"
        },
        actions = {
            if (box.isNotEmpty()) {
                IconButton(onClick = { confirmClear = true }) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear Posts Box")
                }
            }
        },
    ) { padding ->
        RefreshBox(
            refreshing = refreshing,
            onRefresh = {
                if (!refreshing) {
                    refreshing = true
                    scope.launch {
                        try {
                            appContainer.posts.refreshPostsInBox(force = true)
                        } finally {
                            refreshing = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
            indicatorTop = padding.calculateTopPadding(),
        ) {
            if (box.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = "Your Posts Box is empty",
                        message = "Long-press a post and choose “Add to Posts Box” to keep it here and follow its new comments.",
                    )
                }
            } else {
                PostsBoxGrid(box, padding)
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear Posts Box?") },
            text = { Text(if (box.size == 1) "The post will be removed from your Posts Box." else "All ${box.size} posts will be removed from your Posts Box.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    appContainer.settings.update { it.copy(postsInBox = emptyList()) }
                }) { Text("Clear", color = WColors.Red) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

/** Phones get one column; wide panes fit as many ~300dp cards as there is room for. */
@Composable
private fun PostsBoxGrid(box: List<PostInBox>, padding: PaddingValues) {
    val nav = rememberNav()
    val child = LocalPaneInfo.current.child
    val layoutDirection = LocalLayoutDirection.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 300.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(layoutDirection) + 16.dp,
            end = padding.calculateEndPadding(layoutDirection) + 16.dp,
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 32.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(box, key = { it.id }) { item ->
            val remove = { appContainer.posts.removeFromBox(item.id) }
            SwipeToDiscard(onDiscard = remove, modifier = Modifier.animateItem()) {
                PostInBoxCard(
                    item = item,
                    selected = (child as? Dest.Post)?.let { it.id == item.id && it.highlightCommentId == null } == true,
                    onOpen = { nav.push(Dest.Post(item.id, item.subredditName)) },
                    onRemove = remove,
                )
            }
        }
    }
}

/**
 * Stand-in for the iOS long-press-and-drag gesture: swiping a card past 40% of its width either way reveals a red
 * "DISCARD" and removes it once released.
 */
@Composable
private fun SwipeToDiscard(onDiscard: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val discard by rememberUpdatedState(onDiscard)
    val haptics = rememberHaptics()
    val state = rememberSwipeToDismissBoxState(positionalThreshold = { width -> width * 0.4f })
    val armed = state.targetValue != SwipeToDismissBoxValue.Settled
    LaunchedEffect(armed) { if (armed) haptics.threshold() }
    LaunchedEffect(state.currentValue) {
        if (state.currentValue != SwipeToDismissBoxValue.Settled) discard()
    }
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        backgroundContent = { DiscardBackground(state, armed) },
    ) { content() }
}

@Composable
private fun DiscardBackground(state: SwipeToDismissBoxState, armed: Boolean) {
    val color by animateColorAsState(if (armed) WColors.Red else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), label = "discardColor")
    val scale by animateFloatAsState(if (armed) 1f else 0.85f, label = "discardScale")
    val alignment = if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) Alignment.CenterEnd else Alignment.CenterStart
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(WColors.Red.copy(alpha = if (armed) 0.16f else 0.08f))
            .padding(horizontal = 24.dp),
        contentAlignment = alignment,
    ) {
        Row(
            Modifier.scale(scale),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Filled.Delete, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Text("DISCARD", color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** iOS refreshes the box when it appears; here it keeps refreshing while the screen is visible and the app is open. */
@Composable
private fun PostsBoxAutoRefresh(enabled: Boolean) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, enabled) {
        if (!enabled) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val posts = appContainer.posts
            val box = appContainer.settings.current.postsInBox
            posts.loadSeen(box.map { it.id })
            // After a restart the posts aren't cached yet: fetch them all once so votes and NSFW flags are known.
            posts.refreshPostsInBox(force = box.any { posts.get(it.id) == null })
            while (true) {
                delay(REFRESH_TICK_MS)
                posts.refreshPostsInBox()
            }
        }
    }
}
