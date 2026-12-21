package lo.cafe.winston.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import lo.cafe.winston.data.settings.AdaptiveSettings
import lo.cafe.winston.ui.adaptive.LocalWindowState
import lo.cafe.winston.ui.adaptive.PaneSplit
import lo.cafe.winston.ui.adaptive.WindowPosition
import lo.cafe.winston.ui.adaptive.computePaneSplit
import lo.cafe.winston.ui.adaptive.trackWindowPosition

/** Where a screen is being shown. [child] is the destination open in the pane to its right, if any. */
@Immutable
data class PaneInfo(val isDual: Boolean = false, val isLeftPane: Boolean = false, val child: Dest? = null)

val LocalPaneInfo = staticCompositionLocalOf { PaneInfo() }

@Composable
fun rememberNav(): Nav {
    val navigator = LocalNavigator.current
    val entry = LocalBackEntry.current
    return remember(navigator, entry) { Nav(navigator, entry) }
}

/**
 * Shows the current tab's back stack: one pane on compact windows, or the top two entries side by side on wide
 * windows and unfolded foldables (split exactly at the hinge when there is one). Screen state survives moving
 * between panes (fold/unfold) because every entry is rendered through its own movable content.
 */
@Composable
fun AdaptiveNavHost(
    navigator: Navigator,
    adaptive: AdaptiveSettings,
    modifier: Modifier = Modifier,
    placeholder: @Composable () -> Unit,
    content: @Composable (BackEntry) -> Unit,
) {
    val holder = rememberSaveableStateHolder()
    val currentContent by rememberUpdatedState(content)
    val movables = remember { HashMap<String, @Composable (PaneInfo) -> Unit>() }

    fun movable(entry: BackEntry): @Composable (PaneInfo) -> Unit = movables.getOrPut(entry.key) {
        movableContentOf { pane: PaneInfo ->
            holder.SaveableStateProvider(entry.key) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides entry,
                    LocalBackEntry provides entry,
                    LocalPaneInfo provides pane,
                ) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        currentContent(entry)
                    }
                }
            }
        }
    }

    LaunchedEffect(navigator) {
        snapshotFlow { navigator.removedKeys.toList() }
            .filter { it.isNotEmpty() }
            .collect { keys ->
                delay(900)
                keys.forEach { k ->
                    holder.removeState(k)
                    movables.remove(k)
                }
                navigator.consumeRemoved(keys)
            }
    }

    BackHandler(enabled = navigator.canGoBack) { navigator.back() }

    val window = LocalWindowState.current
    val density = LocalDensity.current
    val position = remember { WindowPosition() }

    BoxWithConstraints(modifier.trackWindowPosition(position)) {
        val split = computePaneSplit(window, adaptive, maxWidth, position.offset.x, density)
        val stack = navigator.stack()
        when (split) {
            PaneSplit.Single -> {
                val top = stack.last()
                AnimatedContent(
                    targetState = top,
                    contentKey = { it.key },
                    transitionSpec = { navTransition(navigator.lastAction) },
                    label = "nav",
                ) { entry ->
                    movable(entry)(PaneInfo())
                }
            }
            is PaneSplit.Dual -> {
                val left = if (stack.size >= 2) stack[stack.size - 2] else stack.last()
                val right = if (stack.size >= 2) stack.last() else null
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.width(split.first).fillMaxHeight()) {
                        key(left.key) {
                            movable(left)(PaneInfo(isDual = true, isLeftPane = true, child = right?.dest))
                        }
                    }
                    if (split.gap > 0.dp) {
                        Spacer(Modifier.width(split.gap).fillMaxHeight().background(MaterialTheme.colorScheme.background))
                    } else {
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (right == null) {
                            placeholder()
                        } else {
                            key(right.key) {
                                PaneEnter {
                                    movable(right)(PaneInfo(isDual = true, isLeftPane = false))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.animation.AnimatedContentTransitionScope<BackEntry>.navTransition(action: NavAction): ContentTransform {
    val duration = 280
    return when (action) {
        NavAction.Push -> (
            slideInHorizontally(tween(duration, easing = FastOutSlowInEasing)) { it } togetherWith
                slideOutHorizontally(tween(duration, easing = FastOutSlowInEasing)) { -it / 4 } + fadeOut(tween(duration))
            ).apply { targetContentZIndex = 1f }
        NavAction.Pop -> (
            slideInHorizontally(tween(duration, easing = FastOutSlowInEasing)) { -it / 4 } + fadeIn(tween(duration)) togetherWith
                slideOutHorizontally(tween(duration, easing = FastOutSlowInEasing)) { it }
            ).apply { targetContentZIndex = -1f }
        NavAction.Tab, NavAction.Replace -> fadeIn(tween(160)) togetherWith fadeOut(tween(120))
    }
}

/** A short slide/fade when a screen appears in the detail pane. Never keeps the previous screen composed. */
@Composable
private fun PaneEnter(content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = 0.4f + 0.6f * progress.value
                translationX = (1f - progress.value) * 48.dp.toPx()
            },
    ) { content() }
}
