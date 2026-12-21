package lo.cafe.winston.ui.post

import android.content.ClipData
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.model.CommentData
import lo.cafe.winston.data.settings.SwipeActionIds
import lo.cafe.winston.ui.AppUi
import lo.cafe.winston.ui.ComposerRequest
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.formatBigNumber
import lo.cafe.winston.ui.markdown.Markdown
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.LocalWinstonTheme
import lo.cafe.winston.ui.theme.WColors
import lo.cafe.winston.ui.theme.color
import lo.cafe.winston.ui.theme.style

private val INDENT = 16.dp
private val LINE_X = 7.dp
private val CURVE = 10.dp

/** Card shape for a row inside a thread card: rounded top on the first row, rounded bottom on the last. */
fun threadShape(first: Boolean, last: Boolean, radius: Dp) = RoundedCornerShape(
    topStart = if (first) radius else 0.dp,
    topEnd = if (first) radius else 0.dp,
    bottomStart = if (last) radius else 0.dp,
    bottomEnd = if (last) radius else 0.dp,
)

/** Draws Winston's thread lines (port of `Arrows.swift`): straight lines for open ancestors, a curve into the avatar. */
fun Modifier.threadLines(lines: List<Boolean>, depth: Int, isLastChild: Boolean, color: Color, avatarCenterY: Dp, startPad: Dp): Modifier =
    if (depth == 0) this else drawBehind {
        val stroke = 2.dp.toPx()
        val curve = CURVE.toPx()
        val cy = avatarCenterY.toPx()
        for (level in 1..depth) {
            val x = startPad.toPx() + (level - 1) * INDENT.toPx() + LINE_X.toPx()
            val continues = lines.getOrNull(level - 1) == true
            if (level < depth) {
                if (continues) drawLine(color, Offset(x, 0f), Offset(x, size.height), stroke, StrokeCap.Round)
            } else {
                val path = Path().apply {
                    moveTo(x, 0f)
                    lineTo(x, cy - curve)
                    arcTo(Rect(x, cy - 2 * curve, x + 2 * curve, cy), 180f, -90f, false)
                }
                drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
                if (!isLastChild) drawLine(color, Offset(x, cy - curve), Offset(x, size.height), stroke, StrokeCap.Round)
            }
        }
    }

/** Port of `CommentLink` / `CommentLinkContent` for one comment row of the post page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommentRow(
    row: CommentRowItem.Comment,
    vm: PostViewModel,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val node = row.node
    val comment = node.data
    val theme = LocalWinstonTheme.current.comments.theme
    val settings = LocalAppSettings.current
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val nav = rememberNav()
    val me by appContainer.session.me.collectAsStateWithLifecycle()
    val isOwn = me?.name != null && me?.name == comment.author
    var selecting by remember(comment.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copy: (String) -> Unit = { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Comment", text))) } }

    val flash = remember { Animatable(if (highlighted) 1f else 0f) }
    LaunchedEffect(highlighted) {
        if (highlighted) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(4000, easing = LinearEasing))
        }
    }

    val postAuthor = vm.post?.author
    val avatarSize = theme.badge.avatar.size.dp
    val topPad = if (row.firstInThread) 10.dp else maxOf(0.dp, (theme.innerPadding.vertical + theme.repliesSpacing).dp)
    val startPad = theme.innerPadding.horizontal.dp
    val indent = INDENT * row.depth
    val shape = threadShape(row.firstInThread, row.lastInThread, theme.cornerRadius.dp)
    val actions = remember(comment, isOwn, selecting, node.collapsed) {
        CommentActions(node, vm, appUi, context, isOwn, selecting, onSelect = { selecting = !selecting }, copy = copy)
    }
    val slots = if (settings.behavior.disableSwipeActions) SwipeSlots() else actions.slots(settings.commentLink.swipeActions)

    SwipeActionsBox(slots, modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(theme.bg.color())
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f * flash.value))
                .threadLines(row.lines, row.depth, row.isLastChild, theme.indentColor.color(), topPad + avatarSize / 2, startPad)
                .combinedClickable(
                    onClick = { if (!selecting) vm.toggleCollapse(node) },
                    onLongClick = { if (!selecting) menu = true },
                )
                .padding(start = startPad + indent, end = startPad, top = topPad, bottom = if (row.lastInThread) 10.dp else 0.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.alpha(if (node.collapsed) 0.5f else 1f)) {
                    BadgeRow(
                        info = BadgeInfo(
                            author = comment.author,
                            authorFullname = comment.authorFullname,
                            isOp = comment.author == postAuthor || comment.isSubmitter,
                            authorFlair = comment.authorFlairText,
                            created = comment.createdUtc,
                            edited = comment.editedAt != null,
                            unseen = vm.isNew(comment),
                            distinguished = comment.distinguished,
                        ),
                        theme = theme.badge,
                        onAuthor = { nav.push(Dest.User(comment.author)) },
                        unseenDotColor = theme.unseenDot.color(),
                        modifier = Modifier.weight(1f),
                    )
                    if (comment.saved) {
                        Icon(Icons.Filled.Bookmark, contentDescription = "Saved", tint = WColors.Green, modifier = Modifier.size(14.dp).padding(end = 2.dp))
                    }
                    if (selecting) {
                        Row(
                            Modifier
                                .padding(horizontal = 4.dp)
                                .clip(CircleShape)
                                .background(WColors.Orange)
                                .clickable { selecting = false }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White))
                            Text("SELECTING", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (node.collapsed) {
                        Icon(Icons.Filled.VisibilityOff, contentDescription = "Collapsed", modifier = Modifier.size(16.dp).alpha(0.5f))
                    } else {
                        VoteCapsule(comment, onVote = { up -> vm.vote(node, up) })
                    }
                }
                if (!node.collapsed) {
                    Markdown(
                        comment.body,
                        style = theme.bodyText.style(),
                        selectable = selecting,
                        modifier = Modifier.padding(top = theme.bodyAuthorSpacing.dp, bottom = 4.dp),
                    )
                }
            }
            CommentMenu(menu, onDismiss = { menu = false }, actions = actions)
        }
    }
}

@Composable
private fun VoteCapsule(comment: CommentData, onVote: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    val scoreColor = when (comment.likes) { true -> UpvoteColor; false -> DownvoteColor; null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f) }
    Row(
        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.ArrowUpward,
            contentDescription = "Upvote",
            tint = if (comment.likes == true) UpvoteColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.clip(CircleShape).clickable { haptics.tick(); onVote(true) }.padding(6.dp).size(14.dp),
        )
        Text(
            if (comment.scoreHidden) "•" else formatBigNumber(comment.score),
            color = scoreColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Icon(
            Icons.Filled.ArrowDownward,
            contentDescription = "Downvote",
            tint = if (comment.likes == false) DownvoteColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.clip(CircleShape).clickable { haptics.tick(); onVote(false) }.padding(6.dp).size(14.dp),
        )
    }
}

/** Port of the comment entries of `allCommentSwipeActions`. */
class CommentActions(
    private val node: CommentNode,
    private val vm: PostViewModel,
    private val appUi: AppUi,
    private val context: Context,
    private val isOwn: Boolean,
    private val selecting: Boolean,
    private val onSelect: () -> Unit,
    private val copy: (String) -> Unit,
) {
    fun build(id: String): SwipeActionUi? {
        val c = node.data
        return when (id) {
            SwipeActionIds.UPVOTE_COMMENT -> SwipeActionUi(id, "Upvote", Icons.Filled.ArrowUpward, color = Color.White, background = WColors.Orange, activeBackground = WColors.Red, active = c.likes == true) { vm.vote(node, true) }
            SwipeActionIds.DOWNVOTE_COMMENT -> SwipeActionUi(id, "Downvote", Icons.Filled.ArrowDownward, color = Color.White, background = WColors.Blue, activeBackground = WColors.Red, active = c.likes == false) { vm.vote(node, false) }
            SwipeActionIds.SAVE_COMMENT -> SwipeActionUi(id, "Save", Icons.Filled.Bookmark, Icons.Filled.BookmarkRemove, color = Color.White, background = WColors.Green, activeBackground = WColors.Red, active = c.saved) { vm.toggleSave(node) }
            SwipeActionIds.REPLY_COMMENT -> SwipeActionUi(id, "Reply", Icons.AutoMirrored.Filled.Reply, color = WColors.Blue, background = WColors.DarkAction) {
                appUi.reply(ComposerRequest(c.fullname, quoteAuthor = c.author, quote = c.body, onDone = { reply -> reply?.let { vm.addReply(node, it) } }))
            }
            SwipeActionIds.EDIT_COMMENT -> if (!isOwn) null else SwipeActionUi(id, "Edit comment", Icons.Filled.Edit, color = WColors.Blue, background = WColors.DarkAction) {
                appUi.reply(ComposerRequest(c.fullname, editing = true, initialText = c.body, onEdited = { text -> vm.applyEdit(node, null, text) }))
            }
            SwipeActionIds.SELECT_TEXT_COMMENT -> SwipeActionUi(id, "Select text", Icons.Filled.TextFields, color = WColors.Blue, background = WColors.DarkAction, active = selecting) { onSelect() }
            SwipeActionIds.COPY_COMMENT -> SwipeActionUi(id, "Copy text", Icons.Filled.ContentCopy, color = WColors.Blue, background = WColors.DarkAction) {
                copy(c.body)
                appUi.message("Copied")
            }
            SwipeActionIds.DELETE_COMMENT -> if (!isOwn) null else SwipeActionUi(id, "Delete comment", Icons.Filled.Delete, color = Color.White, background = WColors.Red) {
                vm.delete(node) { ok -> appUi.message(if (ok) "Comment deleted" else "Couldn't delete the comment") }
            }
            SwipeActionIds.COLLAPSE_COMMENT -> SwipeActionUi(id, "Collapse comment", Icons.Filled.VisibilityOff, color = Color.White, background = WColors.Orange) { vm.toggleCollapse(node) }
            SwipeActionIds.SHARE_COMMENT -> SwipeActionUi(id, "Share", Icons.Filled.Share, color = WColors.Blue, background = WColors.DarkAction) { share() }
            else -> null
        }
    }

    fun share() {
        val c = node.data
        val link = c.permalink?.let { "https://reddit.com$it" } ?: "https://reddit.com/comments/${vm.postId}/_/${c.id}"
        appUi.share(context, link)
    }

    fun slots(set: lo.cafe.winston.data.settings.SwipeActionsSet) = SwipeSlots(
        leftFirst = build(set.leftFirst),
        leftSecond = build(set.leftSecond),
        rightFirst = build(set.rightFirst),
        rightSecond = build(set.rightSecond),
    )

    val menuOrder = listOf(
        SwipeActionIds.UPVOTE_COMMENT, SwipeActionIds.DOWNVOTE_COMMENT, SwipeActionIds.SAVE_COMMENT, SwipeActionIds.REPLY_COMMENT,
        SwipeActionIds.EDIT_COMMENT, SwipeActionIds.SELECT_TEXT_COMMENT, SwipeActionIds.COPY_COMMENT, SwipeActionIds.DELETE_COMMENT,
        SwipeActionIds.COLLAPSE_COMMENT,
    )
}

@Composable
private fun CommentMenu(expanded: Boolean, onDismiss: () -> Unit, actions: CommentActions) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        actions.menuOrder.forEach { id ->
            val action = actions.build(id) ?: return@forEach
            val label = if (action.active && id != SwipeActionIds.COLLAPSE_COMMENT) "Undo ${action.label.lowercase()}" else action.label
            val tint = if (action.background == WColors.DarkAction) {
                if (action.color == Color.White) WColors.Blue else action.color
            } else action.background
            DropdownMenuItem(
                text = { Text(label) },
                leadingIcon = { Icon(action.currentIcon, contentDescription = null, tint = tint) },
                onClick = { onDismiss(); action.run() },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Share") },
            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
            onClick = { onDismiss(); actions.share() },
        )
    }
}

/** Port of `CommentLinkMore` / `CommentLinkFull`: "Load N more" and "View full conversation" rows. */
@Composable
fun MoreCommentsRow(row: CommentRowItem.More, vm: PostViewModel, modifier: Modifier = Modifier) {
    val theme = LocalWinstonTheme.current.comments.theme
    val nav = rememberNav()
    val loading = row.more.id in vm.loadingMore
    val startPad = theme.innerPadding.horizontal.dp
    val shape = threadShape(row.firstInThread, row.lastInThread, theme.cornerRadius.dp)
    val topPad = if (row.firstInThread) 10.dp else (theme.innerPadding.vertical + theme.repliesSpacing).dp
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(theme.bg.color())
            .threadLines(row.lines, row.depth, isLastChild = true, color = theme.indentColor.color(), avatarCenterY = topPad + 14.dp, startPad = startPad)
            .padding(start = startPad + INDENT * row.depth, end = startPad, top = topPad, bottom = if (row.lastInThread) 10.dp else 4.dp),
    ) {
        if (row.isContinueThread) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(theme.indentColor.color().copy(alpha = 0.5f))
                    .clickable {
                        val parentId = row.more.parentId.removePrefix("t1_")
                        nav.push(Dest.Post(vm.postId, vm.post?.subreddit, highlightCommentId = parentId))
                    }
                    .padding(vertical = 12.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.AddComment, contentDescription = null, tint = theme.loadMoreText.color.color(), modifier = Modifier.size(16.dp))
                Text("View full conversation", style = theme.loadMoreText.style())
            }
        } else {
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(theme.loadMoreBackground.color())
                    .clickable(enabled = !loading) { vm.loadMore(row) }
                    .padding(horizontal = theme.loadMoreInnerPadding.horizontal.dp, vertical = theme.loadMoreInnerPadding.vertical.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.AddComment, contentDescription = null, tint = theme.loadMoreText.color.color(), modifier = Modifier.size(16.dp))
                Text(if (loading) "Loading ${row.more.count} more..." else "Load ${row.more.count} more", style = theme.loadMoreText.style())
            }
        }
    }
}
