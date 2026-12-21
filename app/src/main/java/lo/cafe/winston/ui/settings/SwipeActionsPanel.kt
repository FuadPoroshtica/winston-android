package lo.cafe.winston.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HighlightAlt
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwipeLeft
import androidx.compose.material.icons.filled.SwipeLeftAlt
import androidx.compose.material.icons.filled.SwipeRight
import androidx.compose.material.icons.filled.SwipeRightAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lo.cafe.winston.data.settings.SwipeActionIds
import lo.cafe.winston.data.settings.SwipeActionsSet
import lo.cafe.winston.ui.components.GroupedRow
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors

/** How a swipe action looks (port of the iOS `SwipeActionItem` icons and colours). */
data class SwipeActionUi(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val background: Color,
)

/** Labels, icons and colours of every swipe action, from Winston's `allPostSwipeActions`/`allCommentSwipeActions`. */
object SwipeActionCatalog {
    private val darkBg = WColors.DarkAction

    private val all: Map<String, SwipeActionUi> = listOf(
        SwipeActionUi(SwipeActionIds.UPVOTE_POST, "Upvote", Icons.Filled.ArrowUpward, Color.White, WColors.Orange),
        SwipeActionUi(SwipeActionIds.DOWNVOTE_POST, "Downvote", Icons.Filled.ArrowDownward, Color.White, WColors.Blue),
        SwipeActionUi(SwipeActionIds.SAVE_POST, "Save", Icons.Filled.Bookmark, Color.White, WColors.Green),
        SwipeActionUi(SwipeActionIds.REPLY_POST, "Reply", Icons.AutoMirrored.Filled.Reply, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.SEEN_POST, "See/Unsee", Icons.Filled.Visibility, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.FILTER_SUBREDDIT, "Filter Subreddit", Icons.Filled.PanTool, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.SHARE_POST, "Share", Icons.Filled.Share, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.UPVOTE_COMMENT, "Upvote", Icons.Filled.ArrowUpward, Color.White, WColors.Orange),
        SwipeActionUi(SwipeActionIds.DOWNVOTE_COMMENT, "Downvote", Icons.Filled.ArrowDownward, Color.White, WColors.Blue),
        SwipeActionUi(SwipeActionIds.REPLY_COMMENT, "Reply", Icons.AutoMirrored.Filled.Reply, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.SAVE_COMMENT, "Save", Icons.Filled.Bookmark, Color.White, WColors.Green),
        SwipeActionUi(SwipeActionIds.SELECT_TEXT_COMMENT, "Select text", Icons.Filled.HighlightAlt, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.COPY_COMMENT, "Copy text", Icons.Filled.ContentCopy, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.EDIT_COMMENT, "Edit comment", Icons.Filled.Edit, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.DELETE_COMMENT, "Delete comment", Icons.Filled.Delete, Color.White, WColors.Red),
        SwipeActionUi(SwipeActionIds.COLLAPSE_COMMENT, "Collapse comment", Icons.Filled.VisibilityOff, Color.White, WColors.Orange),
        SwipeActionUi(SwipeActionIds.SHARE_COMMENT, "Share comment", Icons.Filled.Share, WColors.Blue, darkBg),
        SwipeActionUi(SwipeActionIds.NONE, "None", Icons.Filled.RadioButtonUnchecked, Color(0xFF7F7F80), Color.Black),
    ).associateBy { it.id }

    fun get(id: String): SwipeActionUi = all[id] ?: all.getValue(SwipeActionIds.NONE)
}

/** Port of `PostSwipePanel` / `CommentSwipePanel`. */
@Composable
fun SwipeActionsPanel(posts: Boolean) {
    val settings = LocalAppSettings.current
    val set = if (posts) settings.postLink.swipeActions else settings.commentLink.swipeActions
    val options = if (posts) SwipeActionIds.POST_PICKER else SwipeActionIds.COMMENT_PICKER
    val defaults = if (posts) SwipeActionIds.DEFAULT_POST else SwipeActionIds.DEFAULT_COMMENT

    fun update(transform: (SwipeActionsSet) -> SwipeActionsSet) = updateSettings { s ->
        if (posts) s.copy(postLink = s.postLink.copy(swipeActions = transform(s.postLink.swipeActions)))
        else s.copy(commentLink = s.commentLink.copy(swipeActions = transform(s.commentLink.swipeActions)))
    }

    SettingsPage(if (posts) "Posts Swipe Settings" else "Comments Swipe Settings") {
        SwipePreview(set, posts)
        SettingsSection(
            footer = if (settings.behavior.disableSwipeActions) "Swipe actions are turned off in Behavior." else "A long drag goes past the first action to trigger the second one.",
            dividerIndent = IconRowIndent,
        ) {
            row { SwipeSlotRow("Drag Left", Icons.Filled.SwipeLeft, set.leftFirst, options) { id -> update { it.copy(leftFirst = id) } } }
            row { SwipeSlotRow("Long Drag Left", Icons.Filled.SwipeLeftAlt, set.leftSecond, options) { id -> update { it.copy(leftSecond = id) } } }
            row { SwipeSlotRow("Drag Right", Icons.Filled.SwipeRight, set.rightFirst, options) { id -> update { it.copy(rightFirst = id) } } }
            row { SwipeSlotRow("Long Drag Right", Icons.Filled.SwipeRightAlt, set.rightSecond, options) { id -> update { it.copy(rightSecond = id) } } }
        }
        SettingsSection(dividerIndent = IconRowIndent) {
            row {
                ActionRow("Restore defaults", Icons.Filled.RestartAlt, tint = TileColors.Gray, enabled = set != defaults) { update { defaults } }
            }
        }
    }
}

@Composable
private fun SwipeSlotRow(title: String, icon: ImageVector, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = SwipeActionCatalog.get(selected)
    Box(Modifier.fillMaxWidth()) {
        GroupedRow(
            title = title,
            icon = icon,
            iconTint = TileColors.Gray,
            onClick = { expanded = true },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwipeActionBadge(current, size = 24.dp)
                    MenuValue(current.label)
                }
            },
        )
        Box(Modifier.align(Alignment.TopEnd)) {
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { id ->
                    val action = SwipeActionCatalog.get(id)
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        leadingIcon = { SwipeActionBadge(action, size = 28.dp) },
                        trailingIcon = if (id == selected) ({ Icon(Icons.Filled.Check, contentDescription = "Selected") }) else null,
                        onClick = {
                            expanded = false
                            if (id != selected) onSelect(id)
                        },
                    )
                }
            }
        }
    }
}

/** The round indicator shown while swiping (36pt circle in iOS). */
@Composable
fun SwipeActionBadge(action: SwipeActionUi, size: Dp = 36.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(action.background), contentAlignment = Alignment.Center) {
        Icon(action.icon, contentDescription = null, tint = action.color, modifier = Modifier.size(size * 0.55f))
    }
}

/** A mock row showing which action appears on each side. Dragging right reveals actions on the left edge. */
@Composable
private fun SwipePreview(set: SwipeActionsSet, posts: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SwipeActionBadge(SwipeActionCatalog.get(set.rightSecond), 30.dp)
            SwipeActionBadge(SwipeActionCatalog.get(set.rightFirst), 30.dp)
            Box(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (posts) "A post" else "A comment",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SwipeActionBadge(SwipeActionCatalog.get(set.leftFirst), 30.dp)
            SwipeActionBadge(SwipeActionCatalog.get(set.leftSecond), 30.dp)
        }
        Row(Modifier.fillMaxWidth()) {
            Text("Revealed by dragging right", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("Revealed by dragging left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
