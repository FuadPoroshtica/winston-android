@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package lo.cafe.winston.ui.media

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.delay
import lo.cafe.winston.ui.MediaRequest
import lo.cafe.winston.ui.adaptive.TabletopLayout
import lo.cafe.winston.ui.theme.LocalAppSettings

private val MovieAudio: AudioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
    .build()

/**
 * Full-screen video (port of `FullScreenVP` plus the full-screen half of `VideoPlayerPost`). It borrows the pool's
 * player for this URL, so a video opened from a feed card continues from the same buffer. Sound follows the "mute"
 * setting (GIFs are always silent), it loops per "loop", and with sound on it takes audio focus when
 * "pause background audio" is set. Tap toggles the controls; drag vertically to dismiss. In tabletop posture the
 * video sits above the hinge and the controls below it.
 */
@Composable
internal fun VideoViewer(request: MediaRequest.Video, dismiss: DismissState, closing: Boolean, close: () -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val settings = LocalAppSettings.current
    val videoSettings = settings.video
    val playback = remember(request.url) { VideoPlayback(appContext, request.url, VideoPlayerPool.PRIORITY_FULLSCREEN) }
    val progress = remember { PlaybackProgress(request.positionMs) }
    val post = rememberPostCaption(request.postId)
    var muted by remember { mutableStateOf(videoSettings.mute || request.isGif) }
    var userPaused by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactions by remember { mutableIntStateOf(0) }
    val isStarted = rememberIsStarted()
    val loop = videoSettings.loop || request.isGif
    val begin = {
        playback.start(request.url, request.fallbackUrl, progress.positionMs) { player ->
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, request.isGif)
                .clearVideoSizeConstraints()
                .setViewportSizeToPhysicalDisplaySize(true)
                .build()
            player.setHandleAudioBecomingNoisy(true)
            player.applyAudio(muted, videoSettings.pauseBGAudioOnFullscreen)
            player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            player.playWhenReady = !userPaused
        }
    }

    // Borrow the player while showing and in the foreground; give it back (warm, for the feed card) when closing
    // or going to the background.
    LaunchedEffect(playback, closing) {
        if (!closing && isStarted()) begin() else playback.stop(keepWarm = true)
    }
    OnLifecycleStartStop(
        onStart = { if (!closing) begin() },
        onStop = { playback.stop(keepWarm = true) },
    )
    DisposableEffect(playback) { onDispose { playback.stop(keepWarm = true) } }

    // Changes while playing (mute button, settings); `begin` applies the same on every acquisition.
    val player = playback.player
    val session = playback.session
    LaunchedEffect(player, session, loop) { player?.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    LaunchedEffect(player, session, muted, videoSettings.pauseBGAudioOnFullscreen) {
        player?.applyAudio(muted, videoSettings.pauseBGAudioOnFullscreen)
    }
    LaunchedEffect(player, session) {
        if (player == null) return@LaunchedEffect
        // Only while it's still ours (in the background the player can be returned without a recomposition).
        while (playback.player === player) {
            if (!progress.scrubbing) progress.positionMs = player.currentPosition
            player.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { progress.durationMs = it }
            delay(if (player.isPlaying) 50 else 250)
        }
    }
    LaunchedEffect(controlsVisible, playback.isPlaying, progress.scrubbing, interactions) {
        if (controlsVisible && playback.isPlaying && !progress.scrubbing) {
            delay(3_000)
            controlsVisible = false
        }
    }
    val view = LocalView.current
    DisposableEffect(view, playback.isPlaying) {
        view.keepScreenOn = playback.isPlaying
        onDispose { view.keepScreenOn = false }
    }

    val controls = VideoControls(
        playback = playback,
        progress = progress,
        muted = muted,
        canMute = !request.isGif,
        onToggleMute = {
            muted = !muted
            interactions++
        },
        onTogglePlay = {
            playback.player?.let { p ->
                interactions++
                if (p.playWhenReady && p.playbackState != Player.STATE_ENDED) {
                    p.pause()
                    userPaused = true
                } else {
                    if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
                    p.play()
                    userPaused = false
                }
            }
        },
        onClose = close,
        onInteraction = { interactions++ },
    )

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - dismiss.progress }
                .background(Color.Black),
        )
        TabletopLayout(
            modifier = Modifier.fillMaxSize(),
            enabled = settings.adaptive.tabletopMode,
            // Controls are always on screen below the hinge, so a tap on the video plays/pauses.
            top = { VideoStage(playback, request, dismiss, close, onTap = controls.onTogglePlay) },
            bottom = { VideoPanel(controls, post, alpha = { 1f - dismiss.progress }) },
            fallback = {
                Box(Modifier.fillMaxSize()) {
                    VideoStage(playback, request, dismiss, close, onTap = {
                        controlsVisible = !controlsVisible
                        interactions++
                    })
                    VideoOverlay(controls, visible = controlsVisible, alpha = { 1f - dismiss.progress })
                }
            },
        )
    }
}

/** The video itself, fitted, with the tap and drag-to-dismiss gestures, a buffering spinner and the error state. */
@Composable
private fun VideoStage(
    playback: VideoPlayback,
    request: MediaRequest.Video,
    dismiss: DismissState,
    close: () -> Unit,
    onTap: () -> Unit,
) {
    val tap by rememberUpdatedState(onTap)
    val dismissAction by rememberUpdatedState(close)
    val requestAspect = if (request.width > 0 && request.height > 0) request.width.toFloat() / request.height else 0f
    val aspect = playback.videoAspect.takeIf { it > 0f } ?: requestAspect
    val waiting = playback.player != null && !playback.failed && (playback.isBuffering || !playback.firstFrameRendered)
    var showSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        if (waiting) {
            delay(300)
            showSpinner = true
        } else {
            showSpinner = false
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { tap() }) }
            .mediaGestures(zoom = null, dismiss = dismiss, onDismiss = { dismissAction() })
            .graphicsLayer {
                scaleX = dismiss.scale
                scaleY = dismiss.scale
                translationX = dismiss.offset.x
                translationY = dismiss.offset.y
            },
        contentAlignment = Alignment.Center,
    ) {
        VideoSurface(playback, aspect, crop = false, modifier = Modifier.fillMaxSize())
        when {
            playback.failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(40.dp))
                Text("Couldn't play this video", color = Color.White, fontSize = 15.sp)
                TextButton(onClick = playback::retry) { Text("Try again", color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
            showSpinner -> CircularProgressIndicator(Modifier.size(36.dp), color = Color.White, strokeWidth = 3.dp)
        }
    }
}

/**
 * Volume and audio focus (port of `setAudioToMixWithOthers`): with sound on, take audio focus, pausing other apps'
 * audio, when "pause background audio" is set; otherwise mix with them.
 */
private fun ExoPlayer.applyAudio(muted: Boolean, pauseOthers: Boolean) {
    volume = if (muted) 0f else 1f
    setAudioAttributes(MovieAudio, /* handleAudioFocus = */ !muted && pauseOthers)
}

private class VideoControls(
    val playback: VideoPlayback,
    val progress: PlaybackProgress,
    val muted: Boolean,
    val canMute: Boolean,
    val onToggleMute: () -> Unit,
    val onTogglePlay: () -> Unit,
    val onClose: () -> Unit,
    val onInteraction: () -> Unit,
)

/** Overlay controls: close and mute on top, play/pause in the middle, the scrubber at the bottom. */
@Composable
private fun VideoOverlay(controls: VideoControls, visible: Boolean, alpha: () -> Float) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(120.dp)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))),
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(150.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))),
            )
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.viewerSafe.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewerButton(Icons.Filled.Close, "Close", controls.onClose, size = 48.dp, background = Color.Black.copy(alpha = 0.35f))
                Spacer(Modifier.weight(1f))
                if (controls.canMute) MuteButton(controls, background = Color.Black.copy(alpha = 0.35f))
            }
            PlayPauseButton(controls, Modifier.align(Alignment.Center))
            Scrubber(
                controls,
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.viewerSafe.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }
    }
}

/** Tabletop: the controls as a permanent panel below the hinge. */
@Composable
private fun VideoPanel(controls: VideoControls, post: PostCaption?, alpha: () -> Float) {
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha() }
            .windowInsetsPadding(WindowInsets.viewerSafe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        post?.let { PostTitle(it, maxLines = 2) }
        Scrubber(controls, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            if (controls.canMute) MuteButton(controls) else Spacer(Modifier.size(56.dp))
            PlayPauseButton(controls, background = Color.White.copy(alpha = 0.12f))
            ViewerButton(Icons.Filled.Close, "Close", controls.onClose)
        }
    }
}

@Composable
private fun PlayPauseButton(controls: VideoControls, modifier: Modifier = Modifier, background: Color = Color.Black.copy(alpha = 0.35f)) {
    val playback = controls.playback
    val (icon, label) = when {
        playback.hasEnded -> Icons.Filled.Replay to "Replay"
        playback.playWhenReady -> Icons.Filled.Pause to "Pause"
        else -> Icons.Filled.PlayArrow to "Play"
    }
    ViewerButton(icon, label, controls.onTogglePlay, modifier, size = 72.dp, iconSize = 40.dp, background = background, enabled = playback.player != null)
}

@Composable
private fun MuteButton(controls: VideoControls, background: Color = Color.Transparent) {
    ViewerButton(
        if (controls.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
        if (controls.muted) "Unmute" else "Mute",
        controls.onToggleMute,
        size = 48.dp,
        background = background,
    )
}

@Composable
private fun Scrubber(controls: VideoControls, modifier: Modifier = Modifier) {
    val progress = controls.progress
    val player = controls.playback.player
    val duration = progress.durationMs.coerceAtLeast(1L)
    val timeStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(formatPlaybackTime(progress.displayPositionMs), style = timeStyle)
        Slider(
            value = progress.displayPositionMs.coerceIn(0L, duration).toFloat(),
            onValueChange = { value ->
                progress.scrub(player, value.toLong())
                controls.onInteraction()
            },
            onValueChangeFinished = { progress.endScrub(player) },
            valueRange = 0f..duration.toFloat(),
            enabled = player != null && progress.durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                disabledThumbColor = Color.White.copy(alpha = 0.5f),
                disabledActiveTrackColor = Color.White.copy(alpha = 0.5f),
                disabledInactiveTrackColor = Color.White.copy(alpha = 0.2f),
            ),
            modifier = Modifier.weight(1f),
        )
        Text(formatPlaybackTime(progress.durationMs), style = timeStyle)
    }
}

/**
 * Position/duration for the scrubber. While scrubbing the player pauses and seeks to key frames (throttled) so the
 * picture follows the thumb; releasing does an exact seek and resumes.
 */
@Stable
private class PlaybackProgress(initialPositionMs: Long) {
    var positionMs by mutableLongStateOf(initialPositionMs)
    var durationMs by mutableLongStateOf(0L)
    var scrubbing by mutableStateOf(false)
        private set
    private var scrubPositionMs by mutableLongStateOf(0L)
    private var resumeAfterScrub = false
    private var lastSeekAt = 0L

    val displayPositionMs: Long get() = if (scrubbing) scrubPositionMs else positionMs

    fun scrub(player: ExoPlayer?, toMs: Long) {
        if (!scrubbing) {
            scrubbing = true
            resumeAfterScrub = player?.playWhenReady == true
            player?.pause()
            player?.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        }
        scrubPositionMs = toMs
        val now = SystemClock.uptimeMillis()
        if (player != null && now - lastSeekAt > 80) {
            player.seekTo(toMs)
            lastSeekAt = now
        }
    }

    fun endScrub(player: ExoPlayer?) {
        if (!scrubbing) return
        player?.setSeekParameters(SeekParameters.DEFAULT)
        player?.seekTo(scrubPositionMs)
        if (resumeAfterScrub) player?.play()
        positionMs = scrubPositionMs
        scrubbing = false
    }
}
