package lo.cafe.winston.ui.post

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.api.CommentSort
import lo.cafe.winston.data.media.ExtractedMedia
import lo.cafe.winston.data.model.CommentData
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.ui.ComposerRequest
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.adaptive.TabletopLayout
import lo.cafe.winston.ui.components.ErrorRow
import lo.cafe.winston.ui.components.LoadingBox
import lo.cafe.winston.ui.components.QuirkyMessages
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.components.SubredditIcon
import lo.cafe.winston.ui.components.formatBigNumber
import lo.cafe.winston.ui.markdown.Markdown
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.LocalWinstonTheme
import lo.cafe.winston.ui.theme.background
import lo.cafe.winston.ui.theme.color
import lo.cafe.winston.ui.theme.style

fun CommentSort.icon(): ImageVector = when (this) {
    CommentSort.Confidence -> Icons.Filled.LocalFireDepartment
    CommentSort.New -> Icons.Filled.Newspaper
    CommentSort.Top -> Icons.Filled.EmojiEvents
    CommentSort.Controversial -> Icons.Filled.Bolt
    CommentSort.Old -> Icons.Filled.History
    CommentSort.QA -> Icons.Filled.QuestionAnswer
}

/**
 * Port of `PostView`: the post, its action pill and the comment tree. On a half-open foldable (tabletop) the
 * post's media stays in the top half while the text and comments scroll in the bottom half.
 */
@Composable
fun PostScreen(dest: Dest.Post) {
    val vm: PostViewModel = viewModel(key = "post:${dest.id}:${dest.highlightCommentId}") {
        PostViewModel(dest.id, dest.subreddit, dest.highlightCommentId, dest.context)
    }
    val stored = vm.post
    val post = stored?.let { rememberLivePost(it) }
    val settings = LocalAppSettings.current
    val theme = LocalWinstonTheme.current
    val nav = rememberNav()
    val listState = rememberLazyListState()
    val media = post?.let { rememberMedia(it) }

    ScreenScaffold(
        title = post?.title ?: "Post",
        titleContent = {
            Column {
                Text(post?.title ?: "Loading...", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                if (post != null) {
                    Text(
                        "r/${post.subreddit} • ${formatBigNumber(post.numComments)} comments",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        },
        actions = {
            CommentSortMenu(vm)
            post?.srDetail?.let { sr ->
                SubredditIcon(
                    url = (sr.communityIcon?.takeIf { it.isNotBlank() } ?: sr.iconImg)?.let { lo.cafe.winston.data.model.cleanImageUrl(it) },
                    name = post.subreddit,
                    color = sr.keyColor ?: sr.primaryColor,
                    size = 30.dp,
                    modifier = Modifier.padding(end = 8.dp).clip(CircleShape).clickable { nav.push(Dest.SubredditInfo(post.subreddit)) },
                )
            }
        },
        overlay = {
            if (post != null) {
                if (!theme.posts.inlineFloatingPill) {
                    FloatingPill(post, Modifier.align(Alignment.BottomEnd).padding(12.dp), onReplied = { vm.addReply(null, it) })
                }
                if (settings.commentsSection.commentSkipper) {
                    CommentSkipper(vm, listState, Modifier.align(if (theme.posts.inlineFloatingPill) Alignment.BottomEnd else Alignment.BottomStart).padding(12.dp))
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().background(theme.posts.bg.background())) {
            val tabletopMedia = media != null && media !is ExtractedMedia.Link && media !is ExtractedMedia.RedditLink && media !is ExtractedMedia.Repost
            TabletopLayout(
                modifier = Modifier.fillMaxSize(),
                enabled = settings.adaptive.tabletopMode && tabletopMedia,
                top = {
                    if (post != null && media != null) {
                        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).padding(8.dp), contentAlignment = Alignment.Center) {
                            PostMediaNormal(post, media, theme.postLinks.theme.mediaCornerRadius.dp, blur = settings.postPage.blurNSFW && post.over18)
                        }
                    }
                },
                bottom = { PostList(vm, post, media, showMedia = false, listState, PaddingValues(bottom = padding.calculateBottomPadding())) },
                fallback = { PostList(vm, post, media, showMedia = true, listState, padding) },
            )
        }
    }
}

@Composable
private fun PostList(
    vm: PostViewModel,
    post: PostData?,
    media: ExtractedMedia?,
    showMedia: Boolean,
    listState: LazyListState,
    padding: PaddingValues,
) {
    val theme = LocalWinstonTheme.current
    val commentsTheme = theme.comments
    val outer = commentsTheme.theme.outerHPadding.dp.let { if (it == 0.dp) commentsTheme.theme.innerPadding.horizontal.dp else it }
    val rows = vm.rows
    val highlight = vm.highlightCommentId?.removePrefix("t1_")
    var scrolledToHighlight by rememberSaveable { mutableStateOf(false) }
    val headerCount = 2 + if (theme.posts.inlineFloatingPill) 1 else 0

    LaunchedEffect(rows, highlight) {
        if (highlight != null && !scrolledToHighlight && rows.isNotEmpty()) {
            val index = rows.indexOfFirst { it is CommentRowItem.Comment && it.node.data.id == highlight }
            if (index >= 0) {
                scrolledToHighlight = true
                listState.animateScrollToItem(index + headerCount, scrollOffset = -300)
            }
        }
    }

    PullToRefreshBox(isRefreshing = vm.refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 72.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "post") {
                if (post == null) {
                    if (vm.error != null) ErrorRow(vm.error ?: "", onRetry = { vm.refresh() }) else LoadingBox(minHeight = 400.dp)
                } else {
                    PostContent(post, media, showMedia)
                }
            }
            if (theme.posts.inlineFloatingPill && post != null) {
                item(key = "pill") { InlinePill(post, Modifier.padding(horizontal = 8.dp, vertical = 6.dp), onReplied = { vm.addReply(null, it) }) }
            }
            item(key = "commentsHeader") {
                Text(
                    "Comments",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = outer + 4.dp, vertical = 12.dp),
                )
            }
            when {
                vm.loading && rows.isEmpty() -> item(key = "loading") { LoadingBox() }
                vm.error != null && rows.isEmpty() && post != null -> item(key = "error") { ErrorRow(vm.error ?: "", onRetry = { vm.refresh() }) }
                !vm.loading && rows.isEmpty() && post != null -> item(key = "empty") {
                    val message = remember { QuirkyMessages.noComments() }
                    Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                        Text(message, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp).alpha(0.25f), fontSize = 17.sp)
                    }
                }
            }
            items(rows, key = { it.key }, contentType = { it::class.simpleName }) { row ->
                val gapTop = if (row.firstInThread && row.threadIndex > 0) commentsTheme.spacing.dp / 2 else 0.dp
                val gapBottom = if (row.lastInThread) commentsTheme.spacing.dp / 2 else 0.dp
                val modifier = Modifier.padding(start = outer, end = outer, top = gapTop, bottom = gapBottom)
                when (row) {
                    is CommentRowItem.Comment -> CommentRow(row, vm, highlighted = row.node.data.id == vm.highlightCommentId?.removePrefix("t1_"), modifier = modifier)
                    is CommentRowItem.More -> MoreCommentsRow(row, vm, modifier)
                }
            }
            if (vm.focused) {
                item(key = "fullConversation") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = outer, vertical = 12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                            .clickable { vm.showFullConversation() }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.OpenInFull, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("View full conversation", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** Port of `PostContent`: title, media, selftext and the badge; tapping the title collapses the body. */
@Composable
private fun PostContent(post: PostData, media: ExtractedMedia?, showMedia: Boolean) {
    val theme = LocalWinstonTheme.current.posts
    val cardTheme = LocalWinstonTheme.current.postLinks.theme
    val settings = LocalAppSettings.current
    val nav = rememberNav()
    var collapsed by rememberSaveable(post.id) { mutableStateOf(false) }
    val newComments = 0
    Column(
        Modifier.fillMaxWidth().padding(horizontal = theme.padding.horizontal.dp + 8.dp, vertical = theme.padding.vertical.dp),
        verticalArrangement = Arrangement.spacedBy(theme.spacing.dp),
    ) {
        PostTitle(
            post,
            theme.titleText.style().copy(fontWeight = FontWeight.SemiBold),
            Modifier.clickable { collapsed = !collapsed },
        )
        if (collapsed) {
            Text("Collapsed...", fontStyle = FontStyle.Italic, modifier = Modifier.alpha(0.5f).clickable { collapsed = false })
        } else {
            NsfwBlur(settings.postPage.blurNSFW && post.over18) {
                Column(verticalArrangement = Arrangement.spacedBy(theme.spacing.dp)) {
                    if (showMedia && media != null) {
                        PostMediaNormal(post, media, cardTheme.mediaCornerRadius.dp, blur = false)
                    }
                    if (post.selftext.isNotBlank()) {
                        Markdown(post.selftext, style = theme.bodyText.style())
                    }
                }
            }
        }
        BadgeRow(
            info = BadgeInfo.forPost(post, showSub = true, newComments = newComments, showScore = false),
            theme = theme.badge,
            onAuthor = { nav.push(Dest.User(post.author)) },
            onSubreddit = { nav.push(Dest.Feed(post.subreddit)) },
        )
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }
}

@Composable
private fun CommentSortMenu(vm: PostViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(vm.sort.icon(), contentDescription = "Comment sort: ${vm.sort.label}", tint = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CommentSort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(sort.label, fontWeight = if (sort == vm.sort) FontWeight.SemiBold else FontWeight.Normal) },
                    trailingIcon = { Icon(sort.icon(), contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = {
                        open = false
                        vm.changeSort(sort)
                    },
                )
            }
        }
    }
}

/** Port of `PostFloatingPill`: share, Posts Box, reply and votes over the bottom-right of the page. */
@Composable
private fun FloatingPill(post: PostData, modifier: Modifier = Modifier, onReplied: (CommentData) -> Unit) {
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val settings = LocalAppSettings.current
    val inBox = settings.postsInBox.any { it.id == post.id }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.shadow(16.dp, CircleShape),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            PillButton(Icons.Filled.Share, "Share") { appUi.share(context, "https://reddit.com${post.permalink}", post.title) }
            PillButton(if (inBox) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2, if (inBox) "Remove from Posts Box" else "Add to Posts Box") {
                appContainer.posts.toggleInBox(post)
            }
            PillButton(Icons.AutoMirrored.Filled.Reply, "Reply") {
                appUi.reply(ComposerRequest(post.fullname, quoteAuthor = post.author, quote = post.title, onDone = { it?.let(onReplied) }))
            }
            VotesCluster(
                likes = post.likes,
                score = post.score,
                ratio = if (settings.postPage.showUpVoteRatio) post.upvoteRatio else null,
                size = 20.dp,
                modifier = Modifier.padding(end = 4.dp),
                onVote = { up -> appContainer.posts.vote(post.id, up) },
            )
        }
    }
}

@Composable
private fun PillButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
    }
}

/** Inline variant of the action bar (theme option `posts.inlineFloatingPill`), with Save. */
@Composable
private fun InlinePill(post: PostData, modifier: Modifier = Modifier, onReplied: (CommentData) -> Unit) {
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val settings = LocalAppSettings.current
    val inBox = settings.postsInBox.any { it.id == post.id }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(LocalWinstonTheme.current.comments.theme.bg.color())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillButton(if (post.saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, "Save") { appContainer.posts.toggleSave(post.id) }
        PillButton(Icons.Filled.Share, "Share") { appUi.share(context, "https://reddit.com${post.permalink}", post.title) }
        PillButton(if (inBox) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2, "Posts Box") { appContainer.posts.toggleInBox(post) }
        PillButton(Icons.AutoMirrored.Filled.Reply, "Reply") {
            appUi.reply(ComposerRequest(post.fullname, quoteAuthor = post.author, quote = post.title, onDone = { it?.let(onReplied) }))
        }
        VotesCluster(
            likes = post.likes,
            score = post.score,
            ratio = if (settings.postPage.showUpVoteRatio) post.upvoteRatio else null,
            size = 20.dp,
            onVote = { up -> appContainer.posts.vote(post.id, up) },
        )
    }
}

/** Port of `CommentSkipper`: jumps to the next top-level comment. */
@Composable
private fun CommentSkipper(vm: PostViewModel, listState: LazyListState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val headerCount = 2 + if (LocalWinstonTheme.current.posts.inlineFloatingPill) 1 else 0
    val visible by remember { derivedStateOf { vm.rows.isNotEmpty() } }
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
            shadowElevation = 6.dp,
            onClick = {
                haptics.tick()
                val first = listState.firstVisibleItemIndex - headerCount
                val next = vm.topLevelIndices().firstOrNull { it > first }
                if (next != null) scope.launch { listState.animateScrollToItem(next + headerCount) }
            },
            modifier = Modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Jump to next comment")
            }
        }
    }
}
