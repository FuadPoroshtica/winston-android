package lo.cafe.winston.ui.inbox

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Visibility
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import lo.cafe.winston.data.model.MessageData
import lo.cafe.winston.ui.components.timeSince
import lo.cafe.winston.ui.markdown.Markdown
import lo.cafe.winston.ui.markdown.MarkdownPreviewText
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.post.SwipeActionUi
import lo.cafe.winston.ui.post.SwipeActionsBox
import lo.cafe.winston.ui.post.SwipeSlots
import lo.cafe.winston.ui.search.LinkCard
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors
import lo.cafe.winston.ui.theme.contrasting

/** Opacity of messages that were already read (iOS value). */
private const val READ_ALPHA = 0.65f

/**
 * Port of `MessageLink`: a coloured badge, "u/x commented on your post in r/y" (or "replied to your comment in"),
 * and the body in two lines. Read messages are drawn at 0.65 opacity. Swiping left toggles read/unread (as on iOS);
 * swiping right replies. Long-press opens a menu. Private messages expand in place to show the whole text.
 */
@Composable
fun MessageRow(
    message: MessageData,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    expanded: Boolean = false,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onReply: () -> Unit,
) {
    val read = !message.isNew
    var menu by remember { mutableStateOf(false) }
    val swipeEnabled = !LocalAppSettings.current.behavior.disableSwipeActions
    val slots = SwipeSlots(
        leftFirst = SwipeActionUi(
            id = "toggle-read",
            label = if (read) "Mark as unread" else "Mark as read",
            icon = if (read) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            color = Color.White,
            background = WColors.Blue,
            run = onToggleRead,
        ),
        rightFirst = SwipeActionUi(
            id = "reply",
            label = "Reply",
            icon = Icons.AutoMirrored.Filled.Reply,
            color = WColors.Blue,
            background = WColors.DarkAction,
            run = onReply,
        ),
    )
    SwipeActionsBox(slots, modifier, enabled = swipeEnabled) {
        Box {
            LinkCard(
                modifier = Modifier.fillMaxWidth().alpha(if (read) READ_ALPHA else 1f),
                selected = selected,
                onClick = onOpen,
                onLongClick = { menu = true },
                verticalAlignment = Alignment.Top,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                MessageBadge(message)
                MessageText(message, expanded, Modifier.weight(1f))
            }
            MessageMenu(menu, onDismiss = { menu = false }, message = message, onToggleRead = onToggleRead, onReply = onReply)
        }
    }
}

@Composable
private fun MessageText(message: MessageData, expanded: Boolean, modifier: Modifier) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val bodyStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, color = onSurface.copy(alpha = 0.75f))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(messageHeadline(message), fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (message.isNew) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
                Text(timeSince(message.createdUtc), fontSize = 12.sp, color = onSurface.copy(alpha = 0.5f), maxLines = 1)
            }
        }
        if (message.isPrivateMessage) {
            message.subject?.takeIf { it.isNotBlank() }?.let { subject ->
                Text(subject, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (expanded) {
            Markdown(message.body, style = bodyStyle.copy(color = onSurface), selectable = true)
        } else {
            MarkdownPreviewText(message.body, bodyStyle, maxLines = 2)
        }
    }
}

/** "**u/author** commented on your post in **r/sub**" and its variants. */
private fun messageHeadline(message: MessageData): AnnotatedString = buildAnnotatedString {
    val bold = SpanStyle(fontWeight = FontWeight.Bold)
    withStyle(bold) { append("u/${message.author.orEmpty()}") }
    if (message.isPrivateMessage) {
        append(" sent you a message")
        return@buildAnnotatedString
    }
    append(
        when (message.type) {
            "post_reply" -> " commented on your post in "
            "username_mention" -> " mentioned you in "
            else -> " replied to your comment in "
        },
    )
    withStyle(bold) { append("r/${message.subreddit.orEmpty()}") }
}

@Composable
private fun MessageBadge(message: MessageData) {
    val (icon: ImageVector, color: Color) = when {
        message.isPrivateMessage -> Icons.Filled.Mail to WColors.Teal
        message.type == "post_reply" -> Icons.Filled.ChatBubble to MaterialTheme.colorScheme.primary
        message.type == "username_mention" -> Icons.Filled.AlternateEmail to WColors.Orange
        else -> Icons.AutoMirrored.Filled.Reply to WColors.Green
    }
    Box(Modifier.size(28.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = color.contrasting(), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun MessageMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    message: MessageData,
    onToggleRead: () -> Unit,
    onReply: () -> Unit,
) {
    val nav = rememberNav()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Reply") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
            onClick = { onDismiss(); onReply() },
        )
        DropdownMenuItem(
            text = { Text(if (message.isNew) "Mark as read" else "Mark as unread") },
            leadingIcon = {
                Icon(if (message.isNew) Icons.Filled.MarkEmailRead else Icons.Filled.MarkEmailUnread, contentDescription = null)
            },
            onClick = { onDismiss(); onToggleRead() },
        )
        message.postDestination()?.let { dest ->
            DropdownMenuItem(
                text = { Text("Open in post") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = { onDismiss(); nav.push(dest) },
            )
        }
        HorizontalDivider()
        message.author?.takeIf { it.isNotBlank() }?.let { author ->
            DropdownMenuItem(
                text = { Text("u/$author") },
                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                onClick = { onDismiss(); nav.push(Dest.User(author)) },
            )
        }
        message.subreddit?.takeIf { it.isNotBlank() }?.let { sub ->
            DropdownMenuItem(
                text = { Text("r/$sub") },
                leadingIcon = { Icon(Icons.Filled.Tag, contentDescription = null) },
                onClick = { onDismiss(); nav.push(Dest.Feed(sub)) },
            )
        }
        DropdownMenuItem(
            text = { Text("Copy text") },
            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
            onClick = {
                onDismiss()
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Message", message.body))) }
            },
        )
    }
}
