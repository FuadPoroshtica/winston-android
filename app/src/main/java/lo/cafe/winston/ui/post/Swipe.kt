package lo.cafe.winston.ui.post

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** One swipe action as shown in the bubble and context menus (port of `SwipeActionItem`). */
@Immutable
data class SwipeActionUi(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val activeIcon: ImageVector = icon,
    val color: Color,
    val background: Color,
    val activeColor: Color = color,
    val activeBackground: Color = background,
    val active: Boolean = false,
    val run: () -> Unit,
) {
    val currentIcon: ImageVector get() = if (active) activeIcon else icon
    val currentColor: Color get() = if (active) activeColor else color
    val currentBackground: Color get() = if (active) activeBackground else background
}

/** The four swipe slots. Finger moving left triggers the left slots, like iOS ("Drag Left" / "Long Drag Left"). */
@Immutable
data class SwipeSlots(
    val leftFirst: SwipeActionUi? = null,
    val leftSecond: SwipeActionUi? = null,
    val rightFirst: SwipeActionUi? = null,
    val rightSecond: SwipeActionUi? = null,
) {
    val isEmpty: Boolean get() = leftFirst == null && leftSecond == null && rightFirst == null && rightSecond == null
}

private val FIRST = 75.dp
private val SECOND = 150.dp
private val BUBBLE = 36.dp

/**
 * Port of `SwipeUI`: drag horizontally past 75dp for the first action and 150dp for the second; the action runs
 * when the finger is released. Haptics fire when crossing thresholds.
 */
@Composable
fun SwipeActionsBox(
    slots: SwipeSlots,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled || slots.isEmpty) {
        Box(modifier) { content() }
        return
    }
    val density = LocalDensity.current
    val first = with(density) { FIRST.toPx() }
    val second = with(density) { SECOND.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val currentSlots by rememberUpdatedState(slots)
    var stage by remember { mutableIntStateOf(0) }
    var width by remember { mutableIntStateOf(0) }

    fun actionsFor(dx: Float): Pair<SwipeActionUi?, SwipeActionUi?> =
        if (dx < 0) currentSlots.leftFirst to currentSlots.leftSecond else currentSlots.rightFirst to currentSlots.rightSecond

    fun stageFor(dx: Float): Int {
        val (a, b) = actionsFor(dx)
        val d = abs(dx)
        return when {
            d >= second && b != null -> 2
            d >= first && a != null -> 1
            d >= second && a != null -> 1
            else -> 0
        }
    }

    val dragState = rememberDraggableState { delta ->
        val current = offset.value
        val (a, b) = actionsFor(current + delta)
        val hasActions = a != null || b != null
        val limit = if (hasActions) second * 1.25f else first * 0.3f
        val resisted = if (abs(current) > limit && sign(delta) == sign(current)) delta * 0.25f else delta
        val next = current + resisted
        scope.launch { offset.snapTo(next) }
        val newStage = stageFor(next)
        if (newStage > stage) haptics.threshold() else if (newStage < stage) haptics.tick()
        stage = newStage
    }

    Box(
        modifier
            .onSizeChanged { width = it.width }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStopped = {
                    val dx = offset.value
                    val (a, b) = actionsFor(dx)
                    val action = when (stageFor(dx)) {
                        2 -> b
                        1 -> a ?: b
                        else -> null
                    }
                    stage = 0
                    offset.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                    action?.run?.invoke()
                },
            ),
    ) {
        // Drag deltas are physical pixels, so offsets and the bubble position stay physical too (no RTL mirroring).
        Box(Modifier.absoluteOffset { IntOffset(offset.value.roundToInt(), 0) }) { content() }
        val dx = offset.value
        if (dx != 0f) {
            val (a, b) = actionsFor(dx)
            val showSecond = stage == 2 || a == null
            val action = if (showSecond) b else a
            if (action != null) {
                val progress = (abs(dx) / first).coerceIn(0f, 1f)
                val scale = when (stage) {
                    2 -> 1.1f
                    1 -> 1f
                    else -> 0.05f + 0.8f * progress
                }
                val bubblePx = with(density) { BUBBLE.toPx() }
                val inset = with(density) { 8.dp.toPx() }
                val x = if (dx < 0) width + dx + inset else dx - inset - bubblePx
                Box(
                    Modifier
                        .align(AbsoluteAlignment.CenterLeft)
                        .absoluteOffset { IntOffset(x.roundToInt(), 0) }
                        .size(BUBBLE)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = progress
                        }
                        .clip(CircleShape)
                        .background(action.currentBackground),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(action.currentIcon, contentDescription = action.label, tint = action.currentColor, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
