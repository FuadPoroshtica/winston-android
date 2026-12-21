package lo.cafe.winston.ui.subreddit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.model.SubredditData
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.post.rememberHaptics
import lo.cafe.winston.ui.theme.WColors

/** Whether the signed-in account is subscribed: a cached subscription row exists (same rule as iOS). */
@Composable
fun rememberIsSubscribed(sub: SubredditData): Boolean {
    val subs by appContainer.session.subscriptions.collectAsStateWithLifecycle()
    return remember(subs, sub.fullname, sub.displayName) {
        subs.any { it.name == sub.fullname || it.displayName.equals(sub.displayName, ignoreCase = true) }
    }
}

/**
 * Port of `SubscribeButton`. [small] is the 56×28 pill used in search rows (accent outline with "Sub", or a green
 * check); the large one is a full button ("Subscribe" / "Subscribed"). Subscribing is optimistic and reverts with a
 * message when Reddit refuses.
 */
@Composable
fun SubscribeButton(sub: SubredditData, modifier: Modifier = Modifier, small: Boolean = false) {
    val subscribed = rememberIsSubscribed(sub)
    val appUi = LocalAppUi.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var loading by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        when {
            subscribed -> WColors.Green
            small -> Color.Transparent
            else -> colors.onSurface.copy(alpha = 0.1f)
        },
        label = "subscribeBg",
    )
    val fg = when {
        subscribed -> Color.White
        small -> colors.primary
        else -> colors.onSurface
    }
    val shape = RoundedCornerShape(16.dp)
    val outline = when {
        subscribed -> Modifier
        small -> Modifier.border(2.dp, colors.primary, shape)
        else -> Modifier.border(1.5.dp, colors.onSurface.copy(alpha = 0.15f), shape)
    }

    fun toggle() {
        if (loading) return
        if (appContainer.session.activeCredentialId.value == null) {
            appUi.message("Log in to subscribe to communities")
            return
        }
        haptics.tick()
        loading = true
        scope.launch {
            val ok = appContainer.session.setSubscribed(sub, !subscribed)
            loading = false
            if (ok) haptics.confirm()
            else appUi.message(if (subscribed) "Couldn't unsubscribe from r/${sub.displayName}" else "Couldn't subscribe to r/${sub.displayName}")
        }
    }

    Box(
        modifier
            .then(if (small) Modifier.size(width = 56.dp, height = 28.dp) else Modifier.heightIn(min = 44.dp))
            .clip(shape)
            .background(bg)
            .then(outline)
            .clickable(
                role = Role.Button,
                onClickLabel = if (subscribed) "Unsubscribe" else "Subscribe",
                onClick = ::toggle,
            )
            .padding(horizontal = if (small) 0.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = loading to subscribed,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.8f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.8f)) },
            label = "subscribeContent",
        ) { (busy, isSubbed) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    busy -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = fg)
                    small && isSubbed -> Icon(Icons.Filled.Check, contentDescription = "Subscribed", tint = fg, modifier = Modifier.size(18.dp))
                    small -> Text("Sub", color = fg, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    else -> Icon(
                        if (isSubbed) Icons.Filled.CheckCircle else Icons.Filled.Add,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (!small) {
                    Text(
                        if (isSubbed) "Subscribed" else "Subscribe",
                        color = fg,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
