package lo.cafe.winston.ui.post

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.outlined.SentimentSatisfied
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.repo.FlairRepository
import lo.cafe.winston.ui.components.Avatar
import lo.cafe.winston.ui.components.Tag
import lo.cafe.winston.ui.components.formatBigNumber
import lo.cafe.winston.ui.components.timeSince
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.LocalWinstonTheme
import lo.cafe.winston.ui.theme.WColors
import lo.cafe.winston.ui.theme.color
import lo.cafe.winston.ui.theme.parseHex
import lo.cafe.winston.ui.theme.style
import lo.cafe.winston.data.theme.BadgeTheme

// region haptics

/** Haptics that respect the "Haptics" setting. */
class Haptics(private val enabled: Boolean, private val feedback: androidx.compose.ui.hapticfeedback.HapticFeedback) {
    fun tick() { if (enabled) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    fun confirm() { if (enabled) feedback.performHapticFeedback(HapticFeedbackType.Confirm) }
    fun threshold() { if (enabled) feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    fun long() { if (enabled) feedback.performHapticFeedback(HapticFeedbackType.LongPress) }
}

@Composable
fun rememberHaptics(): Haptics {
    val enabled = LocalAppSettings.current.behavior.hapticsEnabled
    val feedback = LocalHapticFeedback.current
    return remember(enabled, feedback) { Haptics(enabled, feedback) }
}

// endregion

// region title + tags

data class TitleTag(val text: String, val background: Color, val foreground: Color)

fun postTags(post: PostData): List<TitleTag> = buildList {
    if (post.over18) add(TitleTag("NSFW", WColors.Red.copy(alpha = 0.9f), Color.White))
    if (post.spoiler) add(TitleTag("SPOILER", Color(0xFF8E8E93), Color.White))
    FlairRepository.flairData(post)?.let { flair ->
        add(TitleTag(flair.text, parseHex(flair.backgroundColor), parseHex(flair.textColor)))
    }
}

/** Port of `PostLinkTitle`: the title with inline tag pills (NSFW, flair). */
@Composable
fun PostTitle(post: PostData, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val tags = remember(post.id, post.over18, post.spoiler, post.linkFlairText) { postTags(post) }
    if (tags.isEmpty()) {
        Text(post.title, style = style, modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tagSize: TextUnit = ((style.fontSize.value - 2f) * 100f / 120f).coerceAtLeast(9f).sp
    val tagStyle = TextStyle(fontSize = tagSize, fontWeight = FontWeight.SemiBold)
    val inline = remember(tags, tagSize) {
        tags.mapIndexed { i, tag ->
            val width = measurer.measure(AnnotatedString(tag.text), tagStyle, maxLines = 1).size.width
            val widthSp = with(density) { (width.toDp() + 10.dp).toSp() }
            val heightSp = with(density) { (tagSize.toDp() * 1.45f).toSp() }
            "tag$i" to InlineTextContent(Placeholder(widthSp, heightSp, PlaceholderVerticalAlign.TextCenter)) {
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)).background(tag.background),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tag.text, style = tagStyle.copy(color = tag.foreground), maxLines = 1)
                }
            }
        }.toMap()
    }
    val text = remember(post.title, tags) {
        buildAnnotatedString {
            append(post.title)
            tags.indices.forEach { i ->
                append(" ")
                appendInlineContent("tag$i", tags[i].text)
            }
        }
    }
    Text(text, style = style, inlineContent = inline, modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

// endregion

// region badge

/** Data for [BadgeRow] (port of `BadgeView`). */
data class BadgeInfo(
    val author: String,
    val authorFullname: String? = null,
    val avatarUrl: String? = null,
    val isOp: Boolean = false,
    val authorFlair: String? = null,
    val subreddit: String? = null,
    val comments: Int? = null,
    val newComments: Int = 0,
    val score: Int? = null,
    val likes: Boolean? = null,
    val created: Double? = null,
    val edited: Boolean = false,
    val saved: Boolean = false,
    val unseen: Boolean = false,
    val distinguished: String? = null,
) {
    companion object
}

@Composable
fun BadgeRow(
    info: BadgeInfo,
    theme: BadgeTheme,
    modifier: Modifier = Modifier,
    showAuthor: Boolean = true,
    onAuthor: (() -> Unit)? = null,
    onSubreddit: (() -> Unit)? = null,
    unseenDotColor: Color = Color.Unspecified,
) {
    val authorStyle = theme.authorText.style()
    val statsStyle = theme.statsText.style()
    val statsColor = statsStyle.color
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(theme.spacing.dp)) {
        if (theme.avatar.visible) {
            Box {
                Avatar(
                    url = info.avatarUrl,
                    name = info.author,
                    size = theme.avatar.size.dp,
                    cornerRadius = theme.avatar.cornerRadius.dp,
                    userFullname = info.authorFullname,
                    modifier = if (onAuthor != null) Modifier.clickable(onClick = onAuthor) else Modifier,
                )
                // Saved indicator: a green bookmark peeking out under the avatar.
                SavedMark(info.saved, Modifier.align(Alignment.BottomCenter).offset(y = 10.dp))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            if (showAuthor) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val authorColor = when {
                        info.author == "[deleted]" -> WColors.Red
                        info.distinguished == "moderator" -> WColors.Green
                        info.distinguished == "admin" -> WColors.Red
                        info.isOp -> WColors.Green
                        else -> authorStyle.color
                    }
                    Text(
                        info.author,
                        style = authorStyle.copy(color = authorColor),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (onAuthor != null) Modifier.clickable(onClick = onAuthor) else Modifier,
                    )
                    if (info.unseen) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (unseenDotColor == Color.Unspecified) MaterialTheme.colorScheme.primary else unseenDotColor))
                    }
                    info.authorFlair?.let { raw ->
                        FlairRepository.flairSegments(raw).take(2).forEach { segment ->
                            Text(
                                segment,
                                style = theme.flairText.style(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(theme.flairBackground.color())
                                    .padding(horizontal = 4.dp)
                                    .heightIn(max = 18.dp),
                            )
                        }
                    }
                    info.subreddit?.let { sub ->
                        if (theme.forceSubsAsTags) {
                            Tag("r/$sub", onClick = onSubreddit)
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = if (onSubreddit != null) Modifier.clickable(onClick = onSubreddit) else Modifier,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size((theme.authorText.size * 0.75f).dp).alpha(0.5f),
                                    tint = authorStyle.color,
                                )
                                Text(
                                    sub,
                                    style = authorStyle.copy(color = theme.subColor.color(), fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!showAuthor && info.subreddit != null) Tag("r/${info.subreddit}", onClick = onSubreddit)
                info.comments?.let { count ->
                    Stat(Icons.Filled.ChatBubble, formatBigNumber(count), statsStyle)
                    if (info.newComments > 0) {
                        Text("(${info.newComments})", style = statsStyle.copy(color = MaterialTheme.colorScheme.primary))
                    }
                }
                info.score?.let { score ->
                    val c = when (info.likes) { true -> WColors.Orange; false -> WColors.Blue; null -> statsColor }
                    Stat(Icons.Filled.ArrowUpward, formatBigNumber(score), statsStyle.copy(color = c), tint = c)
                }
                info.created?.let { created ->
                    Stat(Icons.Filled.HourglassBottom, timeSince(created) + if (info.edited) "*" else "", statsStyle)
                }
            }
        }
    }
}

@Composable
private fun SavedMark(visible: Boolean, modifier: Modifier) {
    AnimatedVisibility(visible, modifier = modifier) {
        Icon(Icons.Filled.Bookmark, contentDescription = "Saved", tint = WColors.Green, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun Stat(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, style: TextStyle, tint: Color = style.color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((style.fontSize.value * 0.95f).dp))
        Text(text, style = style, maxLines = 1)
    }
}

// endregion

// region votes

val UpvoteColor get() = WColors.Orange
val DownvoteColor get() = WColors.Blue

/** Port of `VotesCluster`: ↑ score ↓ with the optional upvote ratio. */
@Composable
fun VotesCluster(
    likes: Boolean?,
    score: Int,
    modifier: Modifier = Modifier,
    ratio: Double? = null,
    vertical: Boolean = false,
    showScore: Boolean = true,
    size: Dp = 22.dp,
    onVote: (up: Boolean) -> Unit,
) {
    val scoreColor = when (likes) { true -> UpvoteColor; false -> DownvoteColor; null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f) }
    val content: @Composable () -> Unit = {
        VoteArrow(up = true, active = likes == true, size = size, onClick = { onVote(true) })
        if (showScore) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatBigNumber(score), color = scoreColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (ratio != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Icon(Icons.Outlined.SentimentSatisfied, contentDescription = null, modifier = Modifier.size(11.dp), tint = Color.Gray)
                        Text("${(ratio * 100).toInt()}%", color = Color.Gray, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        VoteArrow(up = false, active = likes == false, size = size, onClick = { onVote(false) })
    }
    if (vertical) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (ratio != null) 4.dp else 8.dp)) { content() }
    }
}

@Composable
fun VoteArrow(up: Boolean, active: Boolean, size: Dp, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val scale by animateFloatAsState(if (active) 1.15f else 1f, label = "vote")
    val color = if (active) (if (up) UpvoteColor else DownvoteColor) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    Box(
        Modifier
            .size(maxOf(size + 12.dp, 37.dp))
            .clip(CircleShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = androidx.compose.material3.ripple(bounded = false)) {
                haptics.tick()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
            contentDescription = if (up) "Upvote" else "Downvote",
            tint = color,
            modifier = Modifier.size(size).scale(scale),
        )
    }
}

// endregion

// region seen dot / nsfw

/** Port of the unseen dot: a glowing green dot in the card's corner that shrinks away once the post is seen. */
@Composable
fun BoxScope.UnseenDot(visible: Boolean, color: Color) {
    AnimatedVisibility(
        visible,
        exit = scaleOut(targetScale = 0.1f) + fadeOut(),
        modifier = Modifier.align(Alignment.TopEnd).padding(11.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            // Unbounded edges, or the glow is cut to a square.
            Box(Modifier.size(10.dp).blur(4.dp, BlurredEdgeTreatment.Unbounded).clip(CircleShape).background(color))
            Box(Modifier.size(5.dp).clip(CircleShape).background(WColors.UnseenCore))
        }
    }
}

/** Port of the NSFW blur modifier: blurred content with an "NSFW" capsule; tap to unblur (per view, not saved). */
@Composable
fun NsfwBlur(enabled: Boolean, modifier: Modifier = Modifier, small: Boolean = false, content: @Composable () -> Unit) {
    var revealed by remember { mutableStateOf(false) }
    if (!enabled || revealed) {
        Box(modifier) { content() }
        return
    }
    Box(modifier.clickable { revealed = true }, contentAlignment = Alignment.Center) {
        Box(Modifier.blur(if (small) 12.dp else 30.dp).alpha(0.75f).scale(0.95f)) { content() }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "NSFW",
                color = Color.White,
                fontSize = if (small) 11.sp else 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(CircleShape).background(WColors.Red).padding(horizontal = if (small) 6.dp else 10.dp, vertical = 2.dp),
            )
            if (!small) Text("Tap to unblur", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

// endregion

/** Number of comments added since the post was last opened. */
fun BadgeInfo.Companion.forPost(post: PostData, showSub: Boolean, newComments: Int, showScore: Boolean): BadgeInfo = BadgeInfo(
    author = post.author,
    authorFullname = post.authorFullname,
    authorFlair = post.authorFlairText,
    subreddit = if (showSub) post.subreddit else null,
    comments = post.numComments,
    newComments = newComments,
    score = if (showScore) post.score else null,
    likes = post.likes,
    created = post.createdUtc,
    edited = post.editedAt != null,
    saved = post.saved,
    distinguished = post.distinguished,
)
