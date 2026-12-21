@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package lo.cafe.winston.ui.media

import android.content.Context
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.roundToInt

/**
 * One video's playback, backed by a player borrowed from [VideoPlayerPool], with the player's state mirrored into
 * Compose state. [start] borrows and loads, [stop] gives the player back; if the pool takes the player away for
 * another video, [revoked] becomes true and [player] null.
 *
 * Port of the bits of iOS `SharedVideo`/`VideoPlayerPost` that matter on Android, plus the fallback retry: when the
 * HLS/DASH stream fails, the MP4 fallback is tried from the same position.
 */
@Stable
internal class VideoPlayback(
    private val appContext: Context,
    /** Identifies the video in the pool (the primary URL); equal keys share warm players. */
    val key: String,
    private val priority: Int,
) : VideoPlayerPool.Owner, Player.Listener {
    var player by mutableStateOf<ExoPlayer?>(null)
        private set
    var firstFrameRendered by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var playWhenReady by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var hasEnded by mutableStateOf(false)
        private set
    var hasAudio by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var revoked by mutableStateOf(false)
        private set

    /** Bumped on every successful [start]: effects that configure the player key on it (the pool may hand back the
     *  same player instance, reset to defaults). */
    var session by mutableIntStateOf(0)
        private set

    /** Display aspect ratio of the decoded video, 0 until known. */
    var videoAspect by mutableFloatStateOf(0f)
        private set

    private var sources: List<String> = emptyList()
    private var sourceIndex = 0

    /**
     * Borrows a player and starts loading [url] at [startPositionMs] (unless the borrowed player already has this
     * video, in which case it simply continues). [configure] applies volume/looping/track limits before loading.
     * Returns false when no player is available.
     */
    fun start(url: String, fallbackUrl: String?, startPositionMs: Long = 0L, configure: (ExoPlayer) -> Unit): Boolean {
        if (player != null) return true
        val lease = VideoPlayerPool.acquire(appContext, key, priority, this) ?: return false
        val p = lease.player
        sources = listOfNotNull(url, fallbackUrl?.takeIf { it.isNotBlank() && it != url })
        revoked = false
        failed = false
        firstFrameRendered = false
        p.addListener(this)
        configure(p)
        if (!lease.warm || p.playerError != null || p.mediaItemCount == 0) {
            load(p, 0, startPositionMs)
        } else {
            sourceIndex = sources.indexOf(p.currentMediaItem?.mediaId).coerceAtLeast(0)
            when (p.playbackState) {
                Player.STATE_IDLE -> p.prepare()
                Player.STATE_ENDED -> p.seekToDefaultPosition()
            }
        }
        sync(p)
        player = p
        session++
        return true
    }

    /** Gives the player back to the pool (see [VideoPlayerPool.release]). */
    fun stop(keepWarm: Boolean = true, resetPosition: Boolean = false) {
        val p = player ?: return
        p.removeListener(this)
        player = null
        clearFrameState()
        VideoPlayerPool.release(this, keepWarm, resetPosition)
    }

    /** Tries again from the first source after a failure. */
    fun retry() {
        val p = player ?: return
        failed = false
        load(p, 0, p.currentPosition)
    }

    override fun onPlayerRevoked() {
        player?.removeListener(this)
        player = null
        clearFrameState()
        revoked = true
    }

    private fun load(p: ExoPlayer, index: Int, positionMs: Long) {
        sourceIndex = index
        p.setMediaSource(VideoPlayerPool.mediaSource(sources[index]), positionMs.coerceAtLeast(0L))
        p.prepare()
    }

    private fun clearFrameState() {
        firstFrameRendered = false
        isPlaying = false
        isBuffering = false
    }

    private fun sync(p: ExoPlayer) {
        isPlaying = p.isPlaying
        playWhenReady = p.playWhenReady
        isBuffering = p.playbackState == Player.STATE_BUFFERING
        hasEnded = p.playbackState == Player.STATE_ENDED
        hasAudio = p.currentTracks.containsType(C.TRACK_TYPE_AUDIO)
        updateAspect(p.videoSize)
    }

    private fun updateAspect(size: VideoSize) {
        if (size.width > 0 && size.height > 0) videoAspect = size.width * size.pixelWidthHeightRatio / size.height
    }

    override fun onRenderedFirstFrame() {
        firstFrameRendered = true
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        this.isPlaying = isPlaying
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        this.playWhenReady = playWhenReady
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        isBuffering = playbackState == Player.STATE_BUFFERING
        hasEnded = playbackState == Player.STATE_ENDED
    }

    override fun onTracksChanged(tracks: Tracks) {
        hasAudio = tracks.containsType(C.TRACK_TYPE_AUDIO)
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        updateAspect(videoSize)
    }

    override fun onPlayerError(error: PlaybackException) {
        val p = player ?: return
        if (sourceIndex + 1 < sources.size) {
            load(p, sourceIndex + 1, p.currentPosition)
        } else {
            failed = true
        }
    }
}

/**
 * Calls [onStart]/[onStop] straight from the activity's lifecycle callbacks. Compose pauses recomposition while the
 * activity is stopped, so effects keyed on lifecycle *state* would only react after returning: a player has to be
 * paused from the callback itself. [onStart] also runs once when this enters composition in a started activity.
 */
@Composable
internal fun OnLifecycleStartStop(onStart: () -> Unit, onStop: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val start by rememberUpdatedState(onStart)
    val stop by rememberUpdatedState(onStop)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> start()
                Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

/** True while the activity is at least started (read imperatively, e.g. after a delay in an effect). */
@Composable
internal fun rememberIsStarted(): () -> Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return { lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
}

/**
 * Silent playback for feed cards and animated images: no audio decoder or audio download at all, and the rendition
 * limited to [viewportPx] (the card size) or the screen.
 */
internal fun ExoPlayer.configureMutedLoop(loop: Boolean, viewportPx: IntSize?) {
    volume = 0f
    repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
        .clearVideoSizeConstraints()
        .apply {
            if (viewportPx != null && viewportPx.width > 0 && viewportPx.height > 0) {
                setViewportSize(viewportPx.width, viewportPx.height, false)
            } else {
                setViewportSizeToPhysicalDisplaySize(true)
            }
        }
        .build()
}

/** Which player (and which borrowing session of it) a TextureView is attached to. */
private class SurfaceBinding(var player: Player? = null, var session: Int = -1)

/**
 * Renders [playback]'s player into a TextureView (unlike SurfaceView it can be clipped to rounded corners, faded,
 * scaled and moved by the drag-to-dismiss gesture). The video is laid out at [aspectRatio], cropped to fill ([crop])
 * or fitted inside the bounds; with an unknown ratio (0) it fills the bounds.
 *
 * The view re-attaches on every new borrowing session, not just a new player: the pool may hand the same player
 * back (after the app was in the background, say) with its output cleared.
 */
@Composable
internal fun VideoSurface(playback: VideoPlayback, aspectRatio: Float, crop: Boolean, modifier: Modifier = Modifier) {
    val player = playback.player
    val session = playback.session
    Box(modifier.clipToBounds()) {
        AndroidView(
            factory = { context -> TextureView(context).apply { tag = SurfaceBinding() } },
            modifier = Modifier.aspectFrame(aspectRatio, crop),
            update = { view ->
                val binding = view.tag as SurfaceBinding
                if (binding.player !== player || binding.session != session) {
                    binding.player?.clearVideoTextureView(view)
                    player?.setVideoTextureView(view)
                    binding.player = player
                    binding.session = session
                }
            },
            onRelease = { view ->
                val binding = view.tag as SurfaceBinding
                binding.player?.clearVideoTextureView(view)
                binding.player = null
            },
        )
    }
}

/** Lays the child out at [aspectRatio] inside the incoming bounds, centred: covering them ([crop]) or fitting. */
internal fun Modifier.aspectFrame(aspectRatio: Float, crop: Boolean): Modifier = layout { measurable, constraints ->
    if (!aspectRatio.isFinite() || aspectRatio <= 0f || !constraints.hasBoundedWidth || !constraints.hasBoundedHeight ||
        constraints.maxWidth == 0 || constraints.maxHeight == 0
    ) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val boxWidth = constraints.maxWidth
    val boxHeight = constraints.maxHeight
    val boxAspect = boxWidth.toFloat() / boxHeight
    // Bounds the overflow of absurd ratios when cropping (a size Constraints can't hold would crash).
    val ratio = aspectRatio.coerceIn(boxAspect / 32f, boxAspect * 32f)
    // Crop: a wider video takes the full height and overflows sideways. Fit: a wider video takes the full width.
    val matchWidth = if (crop) ratio < boxAspect else ratio >= boxAspect
    val width = if (matchWidth) boxWidth else (boxHeight * ratio).roundToInt()
    val height = if (matchWidth) (boxWidth / ratio).roundToInt() else boxHeight
    val placeable = measurable.measure(Constraints.fixed(width.coerceAtLeast(1), height.coerceAtLeast(1)))
    layout(boxWidth, boxHeight) { placeable.place((boxWidth - placeable.width) / 2, (boxHeight - placeable.height) / 2) }
}

/** `m:ss`, or `h:mm:ss` for long videos. */
internal fun formatPlaybackTime(ms: Long): String {
    val total = ms.coerceAtLeast(0L) / 1000
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
