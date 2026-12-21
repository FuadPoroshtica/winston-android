package lo.cafe.winston.ui.media

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/**
 * Pinch-zoom state of one lightbox page (port of the iOS `ZoomableScrollView`, max 20×). The content is drawn fitted
 * inside [viewport] and transformed by [scale] around the page centre plus [offset]; pans are bounded so the zoomed
 * content always covers the page.
 */
@Stable
internal class ZoomState(private val maxScale: Float = 20f) {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    /** Page size in pixels. */
    var viewport by mutableStateOf(Size.Zero)

    /** Width / height of the content; 0 means "fills the page". */
    var contentAspect by mutableFloatStateOf(0f)

    val isZoomed: Boolean get() = scale > 1.01f

    private var job: Job? = null

    private fun fittedSize(): Size {
        val v = viewport
        if (contentAspect <= 0f || v.width <= 0f || v.height <= 0f) return v
        return if (contentAspect > v.width / v.height) Size(v.width, v.width / contentAspect) else Size(v.height * contentAspect, v.height)
    }

    /** Largest |offset| on each axis at scale [s]. */
    private fun bounds(s: Float): Offset {
        val fitted = fittedSize()
        return Offset(
            ((fitted.width * s - viewport.width) / 2f).coerceAtLeast(0f),
            ((fitted.height * s - viewport.height) / 2f).coerceAtLeast(0f),
        )
    }

    private fun clamp(o: Offset, s: Float): Offset {
        val b = bounds(s)
        return Offset(o.x.coerceIn(-b.x, b.x), o.y.coerceIn(-b.y, b.y))
    }

    /** False when the content already shows its edge in the direction of a horizontal drag of [dx]. */
    fun canPanHorizontally(dx: Float): Boolean {
        val b = bounds(scale).x
        return if (dx > 0f) offset.x < b - 1f else offset.x > -b + 1f
    }

    fun stopAnimation() {
        job?.cancel()
        job = null
    }

    fun reset() {
        stopAnimation()
        scale = 1f
        offset = Offset.Zero
    }

    /** One pinch/pan step: zooms by [zoom] around [centroid] (page coordinates) and pans by [pan]. */
    fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        val old = scale
        val new = (old * zoom).coerceIn(MIN_PINCH_SCALE, maxScale)
        val c = if (centroid.isSpecified) centroid - viewport.center else Offset.Zero
        // Keep the content point under the fingers in place while scaling.
        val raw = c - (c - offset) * (new / old) + pan
        scale = new
        offset = clamp(raw, new)
    }

    /** End of a pinch/pan: springs back from below 1×, otherwise flings the pan with [velocity]. */
    fun settle(scope: CoroutineScope, velocity: Velocity, decay: DecayAnimationSpec<Float>) {
        stopAnimation()
        job = scope.launch {
            if (scale < 1f) {
                animateTo(1f, Offset.Zero)
                return@launch
            }
            val b = bounds(scale)
            coroutineScope {
                if (b.x > 0f && velocity.x != 0f) launch {
                    val x = Animatable(offset.x).apply { updateBounds(-b.x, b.x) }
                    x.animateDecay(velocity.x, decay) { offset = offset.copy(x = value) }
                }
                if (b.y > 0f && velocity.y != 0f) launch {
                    val y = Animatable(offset.y).apply { updateBounds(-b.y, b.y) }
                    y.animateDecay(velocity.y, decay) { offset = offset.copy(y = value) }
                }
            }
        }
    }

    /**
     * Double tap: zooms in around [tap] so roughly a 100dp square fills the page (at least 3×, like iOS'
     * `zoom(to: 100×100 rect)`), or back out to 1× when already zoomed. Returns true when zooming in.
     */
    fun toggle(scope: CoroutineScope, tap: Offset, density: Density): Boolean {
        stopAnimation()
        val zoomIn = !isZoomed
        job = scope.launch {
            if (!zoomIn) {
                animateTo(1f, Offset.Zero)
            } else {
                val shortSide = min(viewport.width, viewport.height)
                val target = (shortSide / with(density) { 100.dp.toPx() }).coerceIn(3f, 6f)
                val c = tap - viewport.center
                val contentPoint = (c - offset) / scale
                animateTo(target, clamp(c - contentPoint * target, target))
            }
        }
        return zoomIn
    }

    private suspend fun animateTo(targetScale: Float, targetOffset: Offset) {
        val fromScale = scale
        val fromOffset = offset
        animate(0f, 1f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { f, _ ->
            scale = lerp(fromScale, targetScale, f)
            offset = lerp(fromOffset, targetOffset, f)
        }
    }

    private companion object {
        /** Pinching below 1× is allowed a little and springs back (UIScrollView `bouncesZoom`). */
        const val MIN_PINCH_SCALE = 0.75f
    }
}

/**
 * Drag-to-dismiss shared by the lightbox and the video player (port of the iOS behaviour): the media follows the
 * finger, shrinks to 0.9 at [thresholdPx] (100dp) while the background and controls fade, and letting go past the
 * threshold, or flinging faster than [flingPx]/s, closes the viewer.
 */
@Stable
internal class DismissState(
    private val scope: CoroutineScope,
    private val thresholdPx: Float,
    private val flingPx: Float,
) {
    var offset by mutableStateOf(Offset.Zero)
        private set
    var isDragging by mutableStateOf(false)
        private set
    var isDismissing by mutableStateOf(false)
        private set
    private var isSettling by mutableStateOf(false)

    /** Dragging, springing back, or flying out. */
    val isActive: Boolean get() = isDragging || isSettling || isDismissing

    /** 0 at rest, 1 at (and beyond) the threshold. */
    val progress: Float get() = (abs(offset.y) / thresholdPx).coerceIn(0f, 1f)
    val scale: Float get() = 1f - 0.1f * progress

    private var job: Job? = null

    fun start() {
        job?.cancel()
        isDragging = true
    }

    fun drag(delta: Offset) {
        offset += delta
    }

    fun end(velocityY: Float, travelPx: Float, onDismiss: () -> Unit) {
        isDragging = false
        val y = offset.y
        val flung = abs(velocityY) > flingPx && (y == 0f || sign(velocityY) == sign(y))
        job = scope.launch {
            if (abs(y) > thresholdPx || flung) {
                isDismissing = true
                val direction = if (y != 0f) sign(y) else sign(velocityY)
                animate(
                    Offset.VectorConverter,
                    offset,
                    Offset(offset.x, direction * travelPx),
                    animationSpec = tween(180, easing = FastOutLinearInEasing),
                ) { value, _ -> offset = value }
                onDismiss()
            } else {
                isSettling = true
                try {
                    animate(
                        Offset.VectorConverter,
                        offset,
                        Offset.Zero,
                        animationSpec = spring(dampingRatio = 0.75f, stiffness = 300f),
                    ) { value, _ -> offset = value }
                } finally {
                    isSettling = false
                }
            }
        }
    }
}

private enum class GestureMode { Undecided, Transform, Dismiss, PassThrough }

/**
 * The lightbox/video pointer handling, in one detector so the gestures can't fight:
 * - two fingers pinch-zoom (when [zoom] is given);
 * - while zoomed, one finger pans the content with a fling. A horizontal drag that starts at the content's edge is
 *   left to the parent pager, so it pages instead (iOS kept paging even while zoomed);
 * - at 1×, a mostly vertical drag drags-to-dismiss and a mostly horizontal one is left to the pager.
 *
 * Taps are handled separately (`detectTapGestures`), which this detector doesn't disturb: it only consumes moves.
 * [onDismiss] and [onPinch] must be stable (they are captured when the detector starts).
 */
internal fun Modifier.mediaGestures(
    zoom: ZoomState?,
    dismiss: DismissState,
    onDismiss: () -> Unit,
    onPinch: () -> Unit = {},
): Modifier = pointerInput(zoom, dismiss) {
    val decay = splineBasedDecay<Float>(this)
    val touchSlop = viewConfiguration.touchSlop
    coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            zoom?.stopAnimation()
            var mode = if (dismiss.isDismissing) GestureMode.PassThrough else GestureMode.Undecided
            var travelled = Offset.Zero
            val tracker = VelocityTracker()
            var trackedPointers = 1
            tracker.addPosition(down.uptimeMillis, down.position)

            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.count { it.pressed }
                if (pressed == 0) break
                if (mode == GestureMode.PassThrough) continue

                val zoomChange = event.calculateZoom()
                val pan = event.calculatePan()
                val centroid = event.calculateCentroid(useCurrent = true)
                if (pressed != trackedPointers) {
                    tracker.resetTracking()
                    trackedPointers = pressed
                }
                if (centroid.isSpecified) tracker.addPosition(event.changes.first().uptimeMillis, centroid)

                if (mode == GestureMode.Undecided) {
                    travelled += pan
                    val horizontal = abs(travelled.x) > abs(travelled.y)
                    mode = when {
                        zoom != null && pressed >= 2 -> GestureMode.Transform.also { onPinch() }
                        travelled.getDistance() < touchSlop -> GestureMode.Undecided
                        zoom != null && zoom.isZoomed ->
                            if (horizontal && !zoom.canPanHorizontally(travelled.x)) GestureMode.PassThrough else GestureMode.Transform
                        !horizontal -> GestureMode.Dismiss.also { dismiss.start() }
                        else -> GestureMode.PassThrough
                    }
                }
                when (mode) {
                    GestureMode.Transform -> {
                        zoom?.transform(centroid, pan, zoomChange)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    GestureMode.Dismiss -> {
                        dismiss.drag(pan)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    else -> Unit
                }
            }

            val velocity = tracker.calculateVelocity()
            when (mode) {
                GestureMode.Transform -> zoom?.settle(this@coroutineScope, velocity, decay)
                GestureMode.Dismiss -> dismiss.end(velocity.y, size.height.toFloat(), onDismiss)
                else -> Unit
            }
        }
    }
}
