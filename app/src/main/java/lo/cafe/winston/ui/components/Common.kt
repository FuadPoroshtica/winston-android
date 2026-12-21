package lo.cafe.winston.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.R
import lo.cafe.winston.ui.nav.rememberNav
import java.util.Locale
import kotlin.random.Random

// region formatting

/** Port of `formatBigNumber`: 1.0K, 2.3M, 1.1B. */
fun formatBigNumber(n: Int): String {
    val abs = kotlin.math.abs(n.toDouble())
    val sign = if (n < 0) "-" else ""
    return when {
        abs >= 1e9 -> sign + String.format(Locale.US, "%.1fB", abs / 1e9)
        abs >= 1e6 -> sign + String.format(Locale.US, "%.1fM", abs / 1e6)
        abs >= 1e3 -> sign + String.format(Locale.US, "%.1fK", abs / 1e3)
        else -> n.toString()
    }
}

/** Port of `timeSince`: 5m, 3h, 12d, 2y (no "ago"). */
fun timeSince(epochSeconds: Double, nowMs: Long = System.currentTimeMillis()): String {
    val seconds = ((nowMs / 1000.0) - epochSeconds).coerceAtLeast(0.0).toLong()
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "now"
        hours < 1 -> "${minutes}m"
        days < 1 -> "${hours}h"
        days < 365 -> "${days}d"
        else -> "${days / 365}y"
    }
}

fun formatDate(epochSeconds: Double): String =
    java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date((epochSeconds * 1000).toLong()))

// endregion

/** Port of `QuirkyMessageUtil`. */
object QuirkyMessages {
    private val endOfFeed = listOf(
        "You've reached the end of the feed! Congrats!",
        "Wow, you made it to the bottom! 👏",
        "You're a feed-finishing champion! ✨",
        "I'm impressed! You've conquered the feed! 🏆",
        "You're a true feed explorer! 🌎",
        "You've reached the end of the road... for now. 😉",
        "Stay tuned for more feed adventures! 🚀",
        "Don't worry, there's always more feed to discover. 🔍",
        "You've reached the end of the feed, but your journey continues. ♾️",
        "The feed may be over, but your curiosity never ends. 💡",
        "Be excellent to each other!",
        "Maybe it’s time to go outside?",
        "Meow meow, you reached the bottom or something, meow meow meow",
        "That's enough internet for today... (pls come back)",
        "You've made it to the bottom! Now go touch grass!",
        "AAAAAAAAAAH! It's the end of the feed!!!",
        "Frostplexx wuz h3re, at the end of the feed.",
        "RIP Apollo!",
        "...this is awkward. You are at the end!",
        "You’ve read all of Reddit. Does that make you feel good about yourself?",
        "Sorry Mario, your post is in another castle.",
        "It’s dangerous to go alone, take another post!",
    )
    private val goAway = listOf(
        "You've discovered the void of nothingness.",
        "No secrets here, just pixels and bytes.",
        "This is not the tap you're looking for.",
        "Go away, or I will taunt you a second time!",
        "The more you tap, the less you find. Strange, isn't it?",
        "The secret is a lie.",
    )
    private val noComments = listOf(
        "No comments here! It's like a comment desert.",
        "This is a comment-free zone. Try a different post.",
        "Comment not found. Maybe it's taking a nap?",
        "Oops, looks like the comment section is on vacation.",
        "The comments seem to be playing hide and seek. Can you find them?",
        "Zero comments detected. Must be a stealthy post.",
        "No comments in sight! Must be a commentless masterpiece.",
        "The comment elves are on break. Please enjoy the silence.",
    )

    fun endOfFeed(random: Random = Random): String = endOfFeed.random(random)
    fun goAway(): String = goAway.random()
    fun noComments(random: Random = Random): String = noComments.random(random)
}

// region scaffolds

/**
 * Standard screen frame: a top bar with a back button when the screen is not the root of its tab, and content
 * padding that already includes the system bars.
 */
@Composable
fun ScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    large: Boolean = false,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val nav = rememberNav()
    val scrollBehavior: TopAppBarScrollBehavior = if (large) {
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    } else {
        TopAppBarDefaults.pinnedScrollBehavior()
    }
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.background,
        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    )
    val navIcon: @Composable () -> Unit = {
        if (nav.canGoBack) {
            IconButton(onClick = { nav.back() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
    }
    val titleSlot: @Composable () -> Unit = titleContent ?: {
        Column {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            if (subtitle != null && !large) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (large) {
                LargeTopAppBar(title = titleSlot, navigationIcon = navIcon, actions = actions, colors = colors, scrollBehavior = scrollBehavior)
            } else {
                TopAppBar(title = titleSlot, navigationIcon = navIcon, actions = actions, colors = colors, scrollBehavior = scrollBehavior)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            content(padding)
            Box(Modifier.fillMaxSize().padding(padding), content = overlay)
        }
    }
}

// endregion

// region small building blocks

/** Port of `Tag`: a small capsule label. */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface, onClick: (() -> Unit)? = null) {
    Text(
        text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.2f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier, minHeight: Dp = 100.dp) {
    Box(modifier.fillMaxWidth().heightIn(min = minHeight), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

/** Empty or error state with the Winston mascot. */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    image: Int = R.drawable.winston_eyes,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(painterResource(image), contentDescription = null, modifier = Modifier.width(160.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.alpha(0.5f))
        if (message != null) {
            Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.invoke()
    }
}

/** Error row with a retry action, used when a request fails (iOS just kept spinning). */
@Composable
fun ErrorRow(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        androidx.compose.material3.TextButton(onClick = onRetry) { Text("Try again") }
    }
}

// endregion

// region grouped lists (iOS inset-grouped style)

/** A rounded card section like iOS `.insetGrouped` lists. */
@Composable
fun GroupedSection(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (title != null) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            content = content,
        )
        if (footer != null) {
            Text(
                footer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }
    }
}

@Composable
fun GroupedDivider(indent: Dp = 52.dp) {
    HorizontalDivider(Modifier.padding(start = indent), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/** One row in a [GroupedSection]: optional coloured icon tile, title, subtitle, trailing content. */
@Composable
fun GroupedRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(iconTint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
        if (showChevron) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
fun GroupedToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
) {
    GroupedRow(
        title = title,
        modifier = modifier,
        subtitle = subtitle,
        icon = icon,
        iconTint = iconTint,
        onClick = { onCheckedChange(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
    )
}

@Composable
fun VSpace(height: Dp) = Spacer(Modifier.height(height))

// endregion

/** A stable random seed per key, so quirky messages don't change on recomposition. */
@Composable
fun rememberRandom(key: Any?): Random = remember(key) { Random(System.nanoTime()) }
