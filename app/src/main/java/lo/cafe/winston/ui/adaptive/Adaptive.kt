package lo.cafe.winston.ui.adaptive

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.map
import lo.cafe.winston.data.settings.AdaptiveSettings
import lo.cafe.winston.data.settings.PaneMode

/*
 * Foldable and large-screen support.
 *
 * - Window size classes (compact < 600dp ≤ medium < 840dp ≤ expanded) drive bottom bar vs navigation rail
 *   and single vs dual pane.
 * - Jetpack WindowManager's FoldingFeature gives the hinge position and posture. Dual panes are split exactly
 *   at a vertical fold (book posture, or a flat foldable/dual-screen device) so no content sits on the crease.
 * - In tabletop posture (half-open, horizontal fold) media screens put the media above the fold and the
 *   controls/comments below it.
 */

enum class SizeClass { Compact, Medium, Expanded }
enum class Posture { Flat, Tabletop, Book }

@Immutable
data class Hinge(
    /** Bounds in window pixels. */
    val boundsPx: Rect,
    val isVertical: Boolean,
    val isSeparating: Boolean,
    val isOccluding: Boolean,
    val isHalfOpened: Boolean,
)

@Immutable
data class WindowState(
    val width: Dp = 400.dp,
    val height: Dp = 800.dp,
    val hinge: Hinge? = null,
) {
    val widthClass: SizeClass = when {
        width < 600.dp -> SizeClass.Compact
        width < 840.dp -> SizeClass.Medium
        else -> SizeClass.Expanded
    }
    val heightClass: SizeClass = when {
        height < 480.dp -> SizeClass.Compact
        height < 900.dp -> SizeClass.Medium
        else -> SizeClass.Expanded
    }
    val posture: Posture = when {
        hinge?.isHalfOpened == true && !hinge.isVertical -> Posture.Tabletop
        hinge?.isHalfOpened == true && hinge.isVertical -> Posture.Book
        else -> Posture.Flat
    }
    val isTabletop: Boolean get() = posture == Posture.Tabletop
    val isBook: Boolean get() = posture == Posture.Book

    /** Navigation rail instead of a bottom bar on medium/expanded widths (and landscape phones). */
    val useNavRail: Boolean get() = widthClass != SizeClass.Compact

    /** A horizontal hinge that content should not straddle (tabletop or a flat dual-screen device). */
    val horizontalSplitHinge: Hinge? get() = hinge?.takeIf { !it.isVertical && (it.isHalfOpened || it.isSeparating || it.isOccluding) }

    val verticalHinge: Hinge? get() = hinge?.takeIf { it.isVertical }
}

val LocalWindowState = staticCompositionLocalOf { WindowState() }

private fun FoldingFeature.toHinge(): Hinge = Hinge(
    boundsPx = Rect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat()),
    isVertical = orientation == FoldingFeature.Orientation.VERTICAL,
    isSeparating = isSeparating,
    isOccluding = occlusionType == FoldingFeature.OcclusionType.FULL,
    isHalfOpened = state == FoldingFeature.State.HALF_OPENED,
)

/** Observes window size and fold state for [activity] and provides [LocalWindowState]. */
@Composable
fun ProvideWindowState(activity: Activity, content: @Composable () -> Unit) {
    val hingeFlow = remember(activity) {
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity)
            .map { info -> info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()?.toHinge() }
    }
    val hinge by hingeFlow.collectAsStateWithLifecycle(initialValue = null)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val state = remember(maxWidth, maxHeight, hinge) { WindowState(maxWidth, maxHeight, hinge) }
        CompositionLocalProvider(LocalWindowState provides state) { content() }
    }
}

sealed interface PaneSplit {
    data object Single : PaneSplit
    /** [first] is the width of the first pane, [gap] the hinge width between panes (0 for a flat fold). */
    data class Dual(val first: Dp, val gap: Dp, val alignedToHinge: Boolean) : PaneSplit
}

/**
 * Decides whether a container of [containerWidth] whose left edge is at [containerLeftPx] (window pixels)
 * shows one or two panes, and where to split them.
 */
fun computePaneSplit(
    window: WindowState,
    settings: AdaptiveSettings,
    containerWidth: Dp,
    containerLeftPx: Float,
    density: Density,
): PaneSplit {
    if (settings.paneMode == PaneMode.Never) return PaneSplit.Single
    val minPane = 280.dp
    val vertical = window.verticalHinge
    if (vertical != null && settings.avoidHinge) {
        with(density) {
            val left = (vertical.boundsPx.left - containerLeftPx).toDp()
            val right = (vertical.boundsPx.right - containerLeftPx).toDp()
            val wantsSplit = window.widthClass != SizeClass.Compact || vertical.isSeparating || vertical.isHalfOpened
            if (wantsSplit && left >= minPane && containerWidth - right >= minPane) {
                return PaneSplit.Dual(left, (right - left).coerceAtLeast(0.dp), alignedToHinge = true)
            }
        }
    }
    val dual = window.widthClass == SizeClass.Expanded ||
        (settings.paneMode == PaneMode.Always && window.widthClass == SizeClass.Medium)
    if (!dual) return PaneSplit.Single
    val first = (containerWidth * 0.4f).coerceIn(300.dp, 440.dp)
    return if (containerWidth - first < 320.dp) PaneSplit.Single else PaneSplit.Dual(first, 0.dp, alignedToHinge = false)
}

/** Tracks a composable's position in the window, which is needed to map hinge bounds into local space. */
class WindowPosition {
    var offset by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)
}

fun Modifier.trackWindowPosition(position: WindowPosition): Modifier = onGloballyPositioned { coords ->
    position.offset = coords.positionInWindow()
    position.size = coords.size
}

/**
 * Tabletop layout: when a horizontal fold crosses this container, [top] goes above the fold and [bottom]
 * below it. Otherwise [fallback] is shown. Port-only feature (iOS has no foldables).
 */
@Composable
fun TabletopLayout(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHalf: Dp = 120.dp,
    top: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
    fallback: @Composable () -> Unit,
) {
    val window = LocalWindowState.current
    val density = LocalDensity.current
    val position = remember { WindowPosition() }
    val hinge = window.horizontalSplitHinge
    Box(modifier.trackWindowPosition(position)) {
        val split = if (enabled && hinge != null && position.size.height > 0) {
            with(density) {
                val topHeight = (hinge.boundsPx.top - position.offset.y).toDp()
                val gap = (hinge.boundsPx.height).toDp()
                val totalHeight = position.size.height.toDp()
                val bottomHeight = totalHeight - topHeight - gap
                if (topHeight >= minHalf && bottomHeight >= minHalf) Triple(topHeight, gap, bottomHeight) else null
            }
        } else null
        if (split == null) {
            fallback()
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(split.first)) { top() }
                Spacer(Modifier.height(split.second))
                Box(Modifier.fillMaxWidth().height(split.third)) { bottom() }
            }
        }
    }
}

/** True when a horizontal fold crosses the current container and tabletop layouts are enabled. */
@Composable
fun rememberIsTabletop(settings: AdaptiveSettings): Boolean {
    val window = LocalWindowState.current
    return settings.tabletopMode && window.horizontalSplitHinge != null
}

/** Simple dual-pane row used by screens that split their own content (e.g. settings detail). */
@Composable
fun DualPaneRow(
    split: PaneSplit.Dual,
    modifier: Modifier = Modifier,
    first: @Composable () -> Unit,
    divider: @Composable () -> Unit = {},
    second: @Composable () -> Unit,
) {
    Row(modifier.fillMaxSize()) {
        Box(Modifier.width(split.first).fillMaxHeight()) { first() }
        if (split.gap > 0.dp) Spacer(Modifier.width(split.gap)) else divider()
        Box(Modifier.weight(1f).fillMaxHeight()) { second() }
    }
}

/**
 * Padding that keeps a window-wide overlay (a sheet, a snackbar) on the detail side of a vertical fold, the side
 * where the dual-pane layout shows the open page. Null when there is no such fold or it does not split the window.
 */
@Composable
fun rememberDetailSideInsets(settings: AdaptiveSettings): PaddingValues? {
    val window = LocalWindowState.current
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val hinge = window.verticalHinge ?: return null
    if (!settings.avoidHinge || settings.paneMode == PaneMode.Never) return null
    return with(density) {
        val left = hinge.boundsPx.left.toDp()
        val right = hinge.boundsPx.right.toDp()
        when {
            left < 280.dp || window.width - right < 280.dp -> null
            // The detail pane is the second one: right of the fold, or left of it in right-to-left layouts.
            rtl -> PaddingValues(start = window.width - left)
            else -> PaddingValues(start = right)
        }
    }
}

/**
 * A bottom sheet drawn inside the window on the detail side of a vertical fold (see [rememberDetailSideInsets]),
 * instead of a window-wide modal sheet that would straddle the crease. It must sit in a full-window container.
 */
@Composable
fun FoldSideSheet(
    sidePadding: PaddingValues,
    onDismissRequest: () -> Unit,
    containerColor: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    BackHandler(onBack = onDismissRequest)
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .pointerInput(onDismissRequest) { detectTapGestures { onDismissRequest() } },
            )
        }
        Box(Modifier.fillMaxSize().padding(sidePadding), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(shown, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                // A non-clickable Surface still swallows touches, so taps on the sheet never reach the scrim.
                Surface(
                    shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                    color = containerColor,
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                ) { Column(content = content) }
            }
        }
    }
}
