package lo.cafe.winston.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.data.model.SubredditData
import lo.cafe.winston.data.model.UserData
import lo.cafe.winston.ui.components.Avatar
import lo.cafe.winston.ui.components.SubredditIcon
import lo.cafe.winston.ui.components.formatBigNumber
import lo.cafe.winston.ui.markdown.MarkdownPreviewText
import lo.cafe.winston.ui.subreddit.SubscribeButton
import lo.cafe.winston.ui.theme.LocalAppSettings

private val TitleSize = 18.sp

@Composable
private fun descriptionStyle(): TextStyle =
    TextStyle(fontSize = 15.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))

@Composable
private fun SecondaryLine(text: String) {
    Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), maxLines = 1)
}

/**
 * Port of `SubredditLink`: 64dp icon (blurred for NSFW subs when "Blur NSFW" is on), "r/name" with a small subscribe
 * button, the subscriber count and a two-line description. Tapping opens the feed.
 */
@Composable
fun SubredditLinkRow(
    sub: SubredditData,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val blur = LocalAppSettings.current.postLink.blurNSFW && sub.over18 == true
    LinkCard(modifier, selected = selected, onClick = onClick, onLongClick = onLongClick) {
        NsfwGate(blur, Modifier.size(64.dp)) {
            SubredditIcon(sub.iconUrl, sub.displayName, sub.color, size = 64.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "r/${sub.displayName}",
                    fontSize = TitleSize,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SubscribeButton(sub, small = true)
            }
            SecondaryLine("${formatBigNumber(sub.subscribers ?: 0)} subscribers")
            sub.publicDescription?.takeIf { it.isNotBlank() }?.let { description ->
                MarkdownPreviewText(description, descriptionStyle(), maxLines = 2)
            }
        }
    }
}

/** Port of `UserLink`: 64dp avatar, "u/name", karma and a two-line profile description. Tapping opens the profile. */
@Composable
fun UserLinkRow(
    user: UserData,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val blur = LocalAppSettings.current.postLink.blurNSFW && user.subreddit?.over18 == true
    val karma = user.totalKarma ?: ((user.linkKarma ?: 0) + (user.commentKarma ?: 0))
    LinkCard(modifier, selected = selected, onClick = onClick) {
        NsfwGate(blur, Modifier.size(64.dp)) {
            Avatar(url = user.avatarUrl, name = user.name, size = 64.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("u/${user.name}", fontSize = TitleSize, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SecondaryLine("${formatBigNumber(karma)} karma")
            user.subreddit?.publicDescription?.takeIf { it.isNotBlank() }?.let { description ->
                MarkdownPreviewText(description, descriptionStyle(), maxLines = 2)
            }
        }
    }
}
