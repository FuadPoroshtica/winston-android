package lo.cafe.winston.ui.postsbox

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tag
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.settings.PostInBox
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.RemoteImage
import lo.cafe.winston.ui.components.SubredditIcon
import lo.cafe.winston.ui.components.formatBigNumber
import lo.cafe.winston.ui.components.timeSince
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.post.rememberSeenInfo
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors

private val CardMinHeight = 120.dp

/**
 * Port of `PostInBoxLink`: sub icon and name, the title in two lines, then comments with "(N)" new ones, the age,
 * and the score capsule. An image post shows its picture faintly behind the card (while "Blur NSFW" is on, only once
 * the post is known not to be NSFW). Live data from the post cache wins over the stored snapshot.
 */
@Composable
fun PostInBoxCard(
    item: PostInBox,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val blurNsfw = LocalAppSettings.current.postLink.blurNSFW
    val liveFlow = remember(item.id) { appContainer.posts.observe(item.id) }
    val livePost by liveFlow.collectAsStateWithLifecycle(initialValue = appContainer.posts.get(item.id))
    val live = livePost
    val seen = rememberSeenInfo(item.id)
    val comments = live?.numComments ?: item.commentsCount ?: 0
    // Opening the post records its comment count, so "(N)" clears as soon as you come back.
    val newComments = seen?.numComments?.let { (comments - it).coerceAtLeast(0) } ?: (item.newCommentsCount ?: 0)
    val image = item.img?.takeIf { it.isNotBlank() && (!blurNsfw || (live != null && !live.over18)) }
    var menu by remember { mutableStateOf(false) }
    val bg = if (selected) colors.primary.copy(alpha = 0.14f).compositeOver(colors.surfaceVariant) else colors.surfaceVariant

    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .combinedClickable(onClick = onOpen, onLongClick = { menu = true }),
    ) {
        if (image != null) {
            RemoteImage(image, contentDescription = null, modifier = Modifier.matchParentSize().alpha(0.15f), placeholder = Color.Transparent)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = CardMinHeight)
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SubredditIcon(item.subredditIconURL, item.subredditName, item.subColor, size = 20.dp)
                    Text(item.subredditName, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    item.title,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Stat(Icons.Filled.ChatBubble, formatBigNumber(comments))
                    if (newComments > 0) {
                        Text("($newComments)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.primary)
                    }
                    item.createdAt?.let { Stat(Icons.Filled.HourglassBottom, timeSince(it)) }
                }
                ScoreCapsule(live?.score ?: item.score ?: 0, live?.likes)
            }
        }
        BoxCardMenu(menu, onDismiss = { menu = false }, item = item, onOpen = onOpen, onRemove = onRemove)
    }
}

@Composable
private fun Stat(icon: ImageVector, text: String) {
    val faded = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Icon(icon, contentDescription = null, tint = faded, modifier = Modifier.size(13.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = faded, maxLines = 1)
    }
}

/** Gray "↑ score ↓" capsule; tinted when you voted on the post. */
@Composable
private fun ScoreCapsule(score: Int, likes: Boolean?) {
    val tint = when (likes) {
        true -> WColors.Orange
        false -> WColors.Blue
        null -> WColors.Gray
    }
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Filled.ArrowUpward, contentDescription = null, tint = if (likes == true) tint else WColors.Gray, modifier = Modifier.size(14.dp))
        Text(formatBigNumber(score), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tint)
        Icon(Icons.Filled.ArrowDownward, contentDescription = null, tint = if (likes == false) tint else WColors.Gray, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun BoxCardMenu(expanded: Boolean, onDismiss: () -> Unit, item: PostInBox, onOpen: () -> Unit, onRemove: () -> Unit) {
    val nav = rememberNav()
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Open post") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
            onClick = { onDismiss(); onOpen() },
        )
        DropdownMenuItem(
            text = { Text("r/${item.subredditName}") },
            leadingIcon = { Icon(Icons.Filled.Tag, contentDescription = null) },
            onClick = { onDismiss(); nav.push(Dest.Feed(item.subredditName)) },
        )
        if (item.authorName.isNotBlank()) {
            DropdownMenuItem(
                text = { Text("u/${item.authorName}") },
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                onClick = { onDismiss(); nav.push(Dest.User(item.authorName)) },
            )
        }
        DropdownMenuItem(
            text = { Text("Share") },
            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
            onClick = { onDismiss(); appUi.share(context, "https://www.reddit.com/comments/${item.id}", item.title) },
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Remove from Posts Box", color = WColors.Red) },
            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = WColors.Red) },
            onClick = { onDismiss(); onRemove() },
        )
    }
}
