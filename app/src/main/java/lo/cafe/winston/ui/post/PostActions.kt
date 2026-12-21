package lo.cafe.winston.ui.post

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.graphics.Color
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.settings.SwipeActionIds
import lo.cafe.winston.data.settings.SwipeActionsSet
import lo.cafe.winston.ui.AppUi
import lo.cafe.winston.ui.ComposerRequest
import lo.cafe.winston.ui.theme.WColors

/** Port of the post entries of `allPostSwipeActions` (labels, icons and colours from iOS). */
object PostActions {
    val labels = mapOf(
        SwipeActionIds.UPVOTE_POST to "Upvote",
        SwipeActionIds.DOWNVOTE_POST to "Downvote",
        SwipeActionIds.SAVE_POST to "Save",
        SwipeActionIds.REPLY_POST to "Reply",
        SwipeActionIds.SEEN_POST to "See/Unsee",
        SwipeActionIds.FILTER_SUBREDDIT to "Filter Subreddit",
        SwipeActionIds.SHARE_POST to "Share",
        SwipeActionIds.NONE to "None",
    )

    fun build(id: String, post: PostData, seen: Boolean, filtered: Boolean, appUi: AppUi, context: Context): SwipeActionUi? {
        val store = appContainer.posts
        return when (id) {
            SwipeActionIds.UPVOTE_POST -> SwipeActionUi(
                id, "Upvote", Icons.Filled.ArrowUpward, color = Color.White, background = WColors.Orange,
                activeBackground = WColors.Red, active = post.likes == true,
            ) { store.vote(post.id, true) }
            SwipeActionIds.DOWNVOTE_POST -> SwipeActionUi(
                id, "Downvote", Icons.Filled.ArrowDownward, color = Color.White, background = WColors.Blue,
                activeBackground = WColors.Red, active = post.likes == false,
            ) { store.vote(post.id, false) }
            SwipeActionIds.SAVE_POST -> SwipeActionUi(
                id, "Save", Icons.Filled.Bookmark, Icons.Filled.BookmarkRemove, color = Color.White, background = WColors.Green,
                activeBackground = WColors.Red, active = post.saved,
            ) { store.toggleSave(post.id) }
            SwipeActionIds.REPLY_POST -> SwipeActionUi(
                id, "Reply", Icons.AutoMirrored.Filled.Reply, color = WColors.Blue, background = WColors.DarkAction,
            ) { appUi.reply(ComposerRequest(post.fullname, quoteAuthor = post.author, quote = post.title)) }
            SwipeActionIds.SEEN_POST -> SwipeActionUi(
                id, "See/Unsee", Icons.Filled.Visibility, Icons.Filled.VisibilityOff, color = WColors.Blue, background = WColors.DarkAction,
                active = seen,
            ) {
                store.setSeen(post.id, !seen)
                if (appContainer.settings.current.postLink.hideOnRead) store.setHidden(post.id, !seen)
            }
            SwipeActionIds.FILTER_SUBREDDIT -> SwipeActionUi(
                id, "Filter Subreddit", Icons.Filled.PanTool, Icons.Filled.DoNotTouch, color = WColors.Blue, background = WColors.DarkAction,
                active = filtered,
            ) { store.toggleFilterSubreddit(post.subreddit) }
            SwipeActionIds.SHARE_POST -> SwipeActionUi(
                id, "Share", Icons.Filled.Share, color = WColors.Blue, background = WColors.DarkAction,
            ) { appUi.share(context, "https://reddit.com${post.permalink}", post.title) }
            else -> null
        }
    }

    fun slots(set: SwipeActionsSet, post: PostData, seen: Boolean, filtered: Boolean, appUi: AppUi, context: Context) = SwipeSlots(
        leftFirst = build(set.leftFirst, post, seen, filtered, appUi, context),
        leftSecond = build(set.leftSecond, post, seen, filtered, appUi, context),
        rightFirst = build(set.rightFirst, post, seen, filtered, appUi, context),
        rightSecond = build(set.rightSecond, post, seen, filtered, appUi, context),
    )

    /** Context-menu order (iOS catalogue order). */
    val menuOrder = listOf(
        SwipeActionIds.UPVOTE_POST, SwipeActionIds.DOWNVOTE_POST, SwipeActionIds.SAVE_POST, SwipeActionIds.REPLY_POST,
        SwipeActionIds.SEEN_POST, SwipeActionIds.FILTER_SUBREDDIT,
    )

    @Suppress("unused")
    val noneIcon = Icons.Filled.Circle
}
