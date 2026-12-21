package lo.cafe.winston.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.map
import lo.cafe.winston.appContainer
import lo.cafe.winston.ui.theme.LocalWinstonTheme
import lo.cafe.winston.ui.theme.WColors
import lo.cafe.winston.ui.theme.contrasting
import lo.cafe.winston.ui.theme.parseHexOrNull
import kotlin.math.absoluteValue

/** Remote image with a neutral placeholder (port of `URLImage`). */
@Composable
fun RemoteImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
) {
    AsyncImage(
        model = url,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        placeholder = ColorPainter(placeholder),
        error = ColorPainter(placeholder),
    )
}

/** Deterministic colour for subreddits/users without a key colour. */
fun fallbackColorFor(name: String): Color {
    val palette = listOf(
        Color(0xFF0B84FE), Color(0xFFFF9F0A), Color(0xFF30D158), Color(0xFFFF375F), Color(0xFFBF5AF2),
        Color(0xFF64D2FF), Color(0xFFFFD60A), Color(0xFF5E5CE6), Color(0xFFFF453A), Color(0xFF66D4CF),
    )
    return palette[name.lowercase().hashCode().absoluteValue % palette.size]
}

/**
 * Port of `Avatar`/`AvatarRaw`: the user's image, or their initial; a trash icon for deleted users. When only the
 * author's fullname is known, the image is fetched in batches through [lo.cafe.winston.data.repo.AvatarRepository].
 */
@Composable
fun Avatar(
    url: String?,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    userFullname: String? = null,
    cornerRadius: Dp = size / 2,
) {
    val shape = if (cornerRadius >= size / 2) CircleShape else RoundedCornerShape(cornerRadius)
    if (name == "[deleted]") {
        Box(modifier.size(size).clip(shape).background(WColors.Red.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Delete, contentDescription = "Deleted user", tint = WColors.Red, modifier = Modifier.size(size * 0.55f))
        }
        return
    }
    val resolved: String? = if (url != null || userFullname == null) {
        url
    } else {
        val avatars = appContainer.avatars
        LaunchedEffect(userFullname) { avatars.request(listOf(userFullname)) }
        val fromRepo by remember(userFullname) { avatars.avatars.map { it[userFullname] } }
            .collectAsStateWithLifecycle(initialValue = avatars.avatars.value[userFullname])
        fromRepo
    }
    Box(modifier.size(size).clip(shape).background(fallbackColorFor(name).copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        val fontSize = with(LocalDensity.current) { (size * 0.5f).toSp() }
        Text(name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontSize = fontSize, fontWeight = FontWeight.SemiBold)
        if (!resolved.isNullOrBlank()) {
            RemoteImage(resolved, contentDescription = "u/$name", modifier = Modifier.size(size), placeholder = Color.Transparent)
        }
    }
}

/** Port of `SubredditIcon`: the community icon, or its initial on the subreddit's colour. */
@Composable
fun SubredditIcon(
    url: String?,
    name: String,
    color: String?,
    size: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    val bg = parseHexOrNull(color) ?: fallbackColorFor(name)
    Box(modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        val fontSize = with(LocalDensity.current) { (size * 0.535f).toSp() }
        Text(
            name.removePrefix("r/").firstOrNull()?.uppercase() ?: "?",
            color = bg.contrasting(),
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
        )
        if (!url.isNullOrBlank()) {
            RemoteImage(url, contentDescription = "r/$name", modifier = Modifier.size(size), placeholder = Color.Transparent)
        }
    }
}

/** Current theme's post-card media corner radius. */
@Composable
fun mediaCorner(): Dp = LocalWinstonTheme.current.postLinks.theme.mediaCornerRadius.dp
