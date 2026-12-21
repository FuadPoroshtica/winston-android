@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package lo.cafe.winston.ui.media

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import lo.cafe.winston.appContainer

/**
 * App-wide pool of at most [MAX_PLAYERS] ExoPlayers, shared by inline feed videos, the full-screen player and
 * animated lightbox items.
 *
 * Port note: iOS keeps one AVPlayer per video in `Caches.videos` (up to 50) and AVFoundation multiplexes decoders
 * behind the scenes. MediaCodec does not, and real devices only have a handful of hardware decoder instances, so on
 * Android a long feed borrows players from this pool instead: a card takes a player while it is on screen and gives
 * it back when it scrolls away.
 *
 * A returned player keeps its media for a few seconds ("warm"), so scrolling back, or opening the same video full
 * screen, continues instantly without rebuffering. Idle players are stopped when the app goes to the background and
 * released when the system asks to trim memory. Everything here runs on the main thread (the players' looper).
 */
@MainThread
internal object VideoPlayerPool {
    const val PRIORITY_INLINE = 0
    const val PRIORITY_LIGHTBOX = 1
    const val PRIORITY_FULLSCREEN = 2

    private const val MAX_PLAYERS = 3

    /** How long a returned player keeps its decoder and buffer before it is stopped. */
    private const val WARM_MS = 5_000L

    /** Whoever currently holds a player. */
    interface Owner {
        /** The pool handed this owner's player to someone more important (or to a more recently shown video). */
        fun onPlayerRevoked()
    }

    /** [warm] is true when the player already has this key's media loaded (possibly stopped or failed). */
    class Lease(val player: ExoPlayer, val warm: Boolean)

    private class Slot(val player: ExoPlayer) {
        var key: String? = null
        var owner: Owner? = null
        var priority = 0
        var lastUsed = 0L
    }

    private val slots = ArrayList<Slot>(MAX_PLAYERS)
    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null

    // Shares the app client's connection pool and dispatcher, but skips its HTTP cache: video segments would
    // otherwise evict API responses from it.
    private val dataSourceFactory by lazy { OkHttpDataSource.Factory(appContainer.okHttp.newBuilder().cache(null).build()) }
    private val hlsFactory by lazy { HlsMediaSource.Factory(dataSourceFactory) }
    private val dashFactory by lazy { DashMediaSource.Factory(dataSourceFactory) }
    private val progressiveFactory by lazy { ProgressiveMediaSource.Factory(dataSourceFactory) }

    /**
     * Borrows a player for [key] (the video URL). Preference order: an idle player that already has this video,
     * the same video held by an owner of equal or lower priority (a seamless hand-off: feed card to post page or to
     * full screen; the same video never decodes twice), any idle player, a new player while under the cap, and
     * finally the least recently used player of equal or lower priority. Returns null only when every player is
     * held by higher-priority owners.
     */
    fun acquire(context: Context, key: String, priority: Int, owner: Owner): Lease? {
        init(context)
        slots.firstOrNull { it.owner === owner }?.let { mine ->
            if (mine.key == key) return Lease(mine.player, warm = true)
            release(owner, keepWarm = false, resetPosition = false)
        }
        val slot = slots.firstOrNull { it.owner == null && it.key == key }
            ?: slots.firstOrNull { it.owner != null && it.key == key && it.priority <= priority }?.also(::revoke)
            ?: slots.filter { it.owner == null }.minByOrNull { it.lastUsed }
            ?: (if (slots.size < MAX_PLAYERS) Slot(buildPlayer(appContext ?: context.applicationContext)).also(slots::add) else null)
            ?: slots.filter { it.priority <= priority }.minByOrNull { it.lastUsed }?.also(::revoke)
            ?: return null

        handler.removeCallbacksAndMessages(slot)
        val player = slot.player
        val warm = slot.key == key
        player.clearVideoSurface()
        if (!warm) {
            player.stop()
            player.clearMediaItems()
            slot.key = key
        }
        resetSettings(player)
        slot.owner = owner
        slot.priority = priority
        slot.lastUsed = SystemClock.uptimeMillis()
        return Lease(player, warm)
    }

    /**
     * Gives [owner]'s player back. With [keepWarm] the player is only paused (and stopped after [WARM_MS] if nobody
     * takes it); otherwise it is stopped right away, which frees its decoder and buffer but keeps the media item.
     * [resetPosition] rewinds it, like iOS does when a feed video disappears.
     */
    fun release(owner: Owner, keepWarm: Boolean, resetPosition: Boolean) {
        val slot = slots.firstOrNull { it.owner === owner } ?: return
        slot.owner = null
        slot.lastUsed = SystemClock.uptimeMillis()
        val player = slot.player
        player.playWhenReady = false
        // A paused player would otherwise keep audio focus (and other apps paused) until it is reused.
        player.setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
        if (resetPosition && player.mediaItemCount > 0) player.seekToDefaultPosition()
        if (keepWarm) {
            handler.postAtTime({ if (slot.owner == null) player.stop() }, slot, slot.lastUsed + WARM_MS)
        } else {
            player.stop()
        }
    }

    /** Builds the media source for [url]: HLS for `.m3u8`, DASH for `.mpd`, progressive (MP4/WebM) otherwise. */
    fun mediaSource(url: String): MediaSource {
        val item = MediaItem.Builder().setUri(url).setMediaId(url).build()
        val path = (Uri.parse(url).path ?: url).lowercase()
        return when {
            path.endsWith(".m3u8") -> hlsFactory.createMediaSource(item)
            path.endsWith(".mpd") -> dashFactory.createMediaSource(item)
            else -> progressiveFactory.createMediaSource(item)
        }
    }

    private fun revoke(slot: Slot) {
        val previous = slot.owner ?: return
        slot.owner = null
        slot.player.clearVideoSurface()
        previous.onPlayerRevoked()
    }

    /** Neutral defaults; each owner then applies what it needs (volume, audio focus, looping, track limits). */
    private fun resetSettings(player: ExoPlayer) {
        player.volume = 0f
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
        player.setHandleAudioBecomingNoisy(false)
        player.setSeekParameters(SeekParameters.DEFAULT)
    }

    private fun buildPlayer(context: Context): ExoPlayer {
        // Decoder fallback lets a video play on a software decoder when the hardware ones are all taken.
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        // Feed clips are short: small buffers keep memory and data use down with several players alive.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(4_000, 15_000, 1_000, 2_000)
            .setTargetBufferBytes(12 * 1024 * 1024)
            .build()
        return ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl)
            .build()
            .apply {
                volume = 0f
                playWhenReady = false
            }
    }

    private fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) = stopIdle()
        })
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) releaseIdle()
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = releaseIdle()
        })
    }

    /** App went to the background: idle players drop their decoders and buffers. */
    private fun stopIdle() {
        slots.filter { it.owner == null }.forEach {
            handler.removeCallbacksAndMessages(it)
            it.player.stop()
        }
    }

    /** Memory pressure: idle players are released entirely; new ones are built on demand. */
    private fun releaseIdle() {
        val idle = slots.filter { it.owner == null }
        idle.forEach {
            handler.removeCallbacksAndMessages(it)
            it.player.release()
        }
        slots.removeAll(idle.toSet())
    }
}
