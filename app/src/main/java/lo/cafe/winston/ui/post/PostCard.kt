package lo.cafe.winston.ui.post

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.repo.SeenInfo
import lo.cafe.winston.data.settings.HSide
import lo.cafe.winston.data.settings.VSide
import lo.cafe.winston.data.theme.UnseenType
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.Tag
import lo.cafe.winston.ui.markdown.MarkdownPreviewText
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.LocalWinstonTheme
import lo.cafe.winston.ui.theme.color
import lo.cafe.winston.ui.theme.style

/** Live post data from the shared [lo.cafe.winston.data.repo.PostStore], falling back to [post]. */
@Composable
fun rememberLivePost(post: PostData): PostData {
    val flow = remember(post.id) { appContainer.posts.observe(post.id) }
    val live by flow.collectAsStateWithLifecycle(initialValue = appContainer.posts.get(post.id) ?: post)
    return live ?: post
}

@Composable
fun rememberSeenInfo(postId: String): SeenInfo? {
    val flow = remember(postId) { appContainer.posts.seen.map { it[postId] }.distinctUntilChanged() }
    val info by flow.collectAsStateWithLifecycle(initialValue = appContainer.posts.seen.value[postId])
    return info
}

/**
 * Port of `PostLink`: a post card in normal or compact layout, with swipe actions, a long-press menu and the
 * unseen dot. [secondary] is the embedded crosspost style.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PostCard(
    post: PostData,
    modifier: Modifier = Modifier,
    showSub: Boolean,
    compact: Boolean,
    secondary: Boolean = false,
    selected: Boolean = false,
    onOpen: (() -> Unit)? = null,
) {
    val live = rememberLivePost(post)
    val settings = LocalAppSettings.current
    val theme = LocalWinstonTheme.current.postLinks.theme
    val nav = rememberNav()
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val seenInfo = rememberSeenInfo(live.id)
    val seen = seenInfo?.seen == true
    val newComments = if (seenInfo?.numComments != null) (live.numComments - seenInfo.numComments).coerceAtLeast(0) else 0
    val filtered = live.subreddit in settings.filteredSubreddits
    var menu by remember { mutableStateOf(false) }
    val media = rememberMedia(live)

    val open: () -> Unit = onOpen ?: { nav.push(Dest.Post(live.id, live.subreddit)) }
    val openUser: () -> Unit = { nav.push(Dest.User(live.author)) }
    val openSub: () -> Unit = { nav.push(Dest.Feed(live.subreddit)) }

    val shape = RoundedCornerShape(theme.cornerRadius.dp)
    val sticky = live.stickied && !secondary
    val bg = when {
        secondary -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> theme.bg.color.color()
    }
    val fade = theme.unseenType is UnseenType.Fade && seen && !secondary
    val slots = if (secondary || settings.behavior.disableSwipeActions) SwipeSlots() else
        PostActions.slots(settings.postLink.swipeActions, live, seen, filtered, appUi, context)

    SwipeActionsBox(slots, modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(bg)
                .then(if (sticky) Modifier.border(theme.stickyPostBorderColor.thickness.dp, theme.stickyPostBorderColor.color.color(), shape) else Modifier)
                .combinedClickable(onClick = open, onLongClick = { menu = true })
                .alpha(if (fade) theme.unseenFadeOpacity else 1f)
                .padding(horizontal = theme.innerPadding.horizontal.dp, vertical = theme.innerPadding.vertical.dp),
        ) {
            if (compact) {
                CompactLayout(live, media, showSub, newComments, openUser, openSub)
            } else {
                NormalLayout(live, media, showSub, secondary, newComments, openUser, openSub, open)
            }
            val unseen = theme.unseenType
            if (unseen is UnseenType.Dot && !secondary) {
                Box(Modifier.matchParentSize()) {
                    UnseenDot(visible = !seen, color = unseen.color.color())
                }
            }
            PostMenu(menu, onDismiss = { menu = false }, post = live, seen = seen, filtered = filtered)
        }
    }
}

@Composable
private fun NormalLayout(
    post: PostData,
    media: lo.cafe.winston.data.media.ExtractedMedia?,
    showSub: Boolean,
    secondary: Boolean,
    newComments: Int,
    openUser: () -> Unit,
    openSub: () -> Unit,
    open: () -> Unit,
) {
    val settings = LocalAppSettings.current.postLink
    val theme = LocalWinstonTheme.current.postLinks.theme
    val mediaBlock: @Composable () -> Unit = {
        if (media != null) {
            PostMediaNormal(
                post = post,
                media = media,
                cornerRadius = theme.mediaCornerRadius.dp,
                blur = settings.blurNSFW && post.over18,
                tappable = settings.isMediaTappable,
                onOpenPost = open,
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(theme.verticalElementsSpacing.dp)) {
        if (theme.showDivider && settings.dividerPosition == VSide.Top) CardDivider()
        if (settings.titlePosition == VSide.Bottom) mediaBlock()
        PostTitle(post, theme.titleText.style(), Modifier.padding(bottom = 5.dp))
        if (settings.showSelfText && post.selftext.isNotBlank() && !secondary) {
            MarkdownPreviewText(post.selftext, theme.bodyText.style(), maxLines = 3)
        }
        if (settings.titlePosition == VSide.Top) mediaBlock()
        if (theme.showDivider && settings.dividerPosition == VSide.Bottom) CardDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            BadgeRow(
                info = BadgeInfo.forPost(post, showSub || secondary, newComments, showScore = !settings.showVotesCluster),
                theme = theme.badge,
                showAuthor = settings.showAuthor,
                onAuthor = openUser,
                onSubreddit = openSub,
                modifier = Modifier.weight(1f),
            )
            if (settings.showVotesCluster) {
                VotesCluster(
                    likes = post.likes,
                    score = post.score,
                    ratio = if (settings.showUpVoteRatio) post.upvoteRatio else null,
                    onVote = { up -> appContainer.posts.vote(post.id, up) },
                )
            }
        }
    }
}

@Composable
private fun CompactLayout(
    post: PostData,
    media: lo.cafe.winston.data.media.ExtractedMedia?,
    showSub: Boolean,
    newComments: Int,
    openUser: () -> Unit,
    openSub: () -> Unit,
) {
    val settings = LocalAppSettings.current.postLink
    val compact = settings.compactMode
    val theme = LocalWinstonTheme.current.postLinks.theme
    val thumbSize = (75f * compact.thumbnailSize.factor).dp
    val thumb: @Composable () -> Unit = {
        if (compact.thumbnailSize.factor > 0f) {
            CompactThumbnail(
                post, media, thumbSize, theme.mediaCornerRadius.dp,
                blur = settings.blurNSFW && post.over18,
                showPlaceholder = compact.showPlaceholderThumbnail,
            )
        }
    }
    val votes: @Composable () -> Unit = {
        if (settings.showVotesCluster) {
            VotesCluster(
                likes = post.likes,
                score = post.score,
                vertical = true,
                showScore = false,
                size = 18.dp,
                modifier = Modifier.width(30.dp),
                onVote = { up -> appContainer.posts.vote(post.id, up) },
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        if (compact.voteButtonsSide == HSide.Leading) votes()
        if (compact.thumbnailSide == HSide.Leading) thumb()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PostTitle(post, theme.titleText.style())
            when (media) {
                is lo.cafe.winston.data.media.ExtractedMedia.Link -> UrlChip(media.url)
                is lo.cafe.winston.data.media.ExtractedMedia.RedditLink -> UrlChip(media.url)
                is lo.cafe.winston.data.media.ExtractedMedia.Repost -> UrlChip(media.post.permalinkUrl)
                else -> Unit
            }
            val avatarVisible = theme.badge.avatar.visible
            BadgeRow(
                info = BadgeInfo.forPost(post, showSub && !avatarVisible, newComments, showScore = true),
                theme = theme.badge,
                showAuthor = settings.showAuthor,
                onAuthor = openUser,
                onSubreddit = openSub,
            )
            if (showSub && avatarVisible) Tag("r/${post.subreddit}", onClick = openSub)
        }
        if (compact.thumbnailSide == HSide.Trailing) thumb()
        if (compact.voteButtonsSide == HSide.Trailing) votes()
    }
}

@Composable
private fun CardDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 2.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
}

/** Port of `PostLinkContext`: the long-press menu (all post actions + Android extras). */
@Composable
fun PostMenu(expanded: Boolean, onDismiss: () -> Unit, post: PostData, seen: Boolean, filtered: Boolean) {
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val nav = rememberNav()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val settings = LocalAppSettings.current
    val inBox = settings.postsInBox.any { it.id == post.id }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        PostActions.menuOrder.forEach { id ->
            val action = PostActions.build(id, post, seen, filtered, appUi, context) ?: return@forEach
            val label = if (action.active) "Undo ${action.label.lowercase()}" else action.label
            val tint = if (action.background == lo.cafe.winston.ui.theme.WColors.DarkAction) {
                if (action.color == Color.White) MaterialTheme.colorScheme.primary else action.color
            } else action.background
            DropdownMenuItem(
                text = { Text(label) },
                leadingIcon = { Icon(action.currentIcon, contentDescription = null, tint = tint) },
                onClick = { onDismiss(); action.run() },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(if (inBox) "Remove from Posts Box" else "Add to Posts Box") },
            leadingIcon = { Icon(Icons.Filled.Inventory2, contentDescription = null) },
            onClick = { onDismiss(); appContainer.posts.toggleInBox(post) },
        )
        DropdownMenuItem(
            text = { Text("Hide post") },
            leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
            onClick = { onDismiss(); appContainer.posts.setHidden(post.id, true); appUi.message("Post hidden") },
        )
        DropdownMenuItem(
            text = { Text("u/${post.author}") },
            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
            onClick = { onDismiss(); nav.push(Dest.User(post.author)) },
        )
        DropdownMenuItem(
            text = { Text("r/${post.subreddit}") },
            leadingIcon = { Icon(Icons.Filled.Tag, contentDescription = null) },
            onClick = { onDismiss(); nav.push(Dest.Feed(post.subreddit)) },
        )
        DropdownMenuItem(
            text = { Text("Share") },
            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
            onClick = { onDismiss(); appUi.share(context, "https://reddit.com${post.permalink}", post.title) },
        )
        DropdownMenuItem(
            text = { Text("Copy link") },
            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
            onClick = {
                onDismiss()
                scope.launch { clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("Link", "https://reddit.com${post.permalink}"))) }
            },
        )
        post.destinationUrl?.takeIf { !post.isSelf }?.let { url ->
            DropdownMenuItem(
                text = { Text("Open link in browser") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = { onDismiss(); appUi.openExternal(context, url) },
            )
        }
    }
}

