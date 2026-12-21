package lo.cafe.winston.ui.post

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.data.model.CommentData
import lo.cafe.winston.ui.markdown.Markdown
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.theme.LocalWinstonTheme
import lo.cafe.winston.ui.theme.color
import lo.cafe.winston.ui.theme.style

/** Port of `ShortCommentPostLink`: "{post title} · r/{sub}". */
@Composable
fun CommentPostHeader(comment: CommentData, modifier: Modifier = Modifier) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val text = buildAnnotatedString {
        withStyle(SpanStyle(fontSize = 15.sp, color = onSurface.copy(alpha = 0.75f))) { append(comment.linkTitle ?: "Oops") }
        withStyle(SpanStyle(fontSize = 13.sp, color = onSurface.copy(alpha = 0.5f))) { append("  ·  ") }
        withStyle(SpanStyle(fontSize = 14.sp, fontStyle = FontStyle.Italic, color = onSurface.copy(alpha = 0.75f))) {
            append(comment.subredditNamePrefixed ?: comment.subreddit?.let { "r/$it" } ?: "")
        }
    }
    Text(
        text,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.075f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/**
 * A comment outside its thread (saved items, user profiles): the post it belongs to, the badge and the body.
 * Tapping opens the post focused on this comment (iOS only collapsed it).
 */
@Composable
fun SavedCommentCard(comment: CommentData, modifier: Modifier = Modifier) {
    val nav = rememberNav()
    val cardTheme = LocalWinstonTheme.current.postLinks.theme
    val commentTheme = LocalWinstonTheme.current.comments.theme
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardTheme.cornerRadius.dp))
            .background(cardTheme.bg.color.color())
            .clickable {
                val postId = comment.postId ?: return@clickable
                nav.push(Dest.Post(postId, comment.subreddit, highlightCommentId = comment.id))
            }
            .padding(horizontal = cardTheme.innerPadding.horizontal.dp, vertical = cardTheme.innerPadding.vertical.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CommentPostHeader(comment)
        Row(verticalAlignment = Alignment.CenterVertically) {
            BadgeRow(
                info = BadgeInfo(
                    author = comment.author,
                    authorFullname = comment.authorFullname,
                    authorFlair = comment.authorFlairText,
                    score = comment.score,
                    likes = comment.likes,
                    created = comment.createdUtc,
                    edited = comment.editedAt != null,
                    saved = comment.saved,
                ),
                theme = commentTheme.badge,
                onAuthor = { nav.push(Dest.User(comment.author)) },
                modifier = Modifier.weight(1f),
            )
        }
        Markdown(comment.body, style = commentTheme.bodyText.style())
    }
}
