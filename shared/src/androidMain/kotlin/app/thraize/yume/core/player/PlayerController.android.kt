package app.thraize.yume.core.player

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.domain.MediaSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ExoPlayerController(private val context: Context) : PlayerController {
    internal var player: ExoPlayer? = null
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state
    private var speed = 1f

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) = sync()
        override fun onIsPlayingChanged(isPlaying: Boolean) = sync()
        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(error = error.message ?: "Playback failed", isPlaying = false, buffering = false) }
        }
    }

    private fun sync() {
        val p = player ?: return
        _state.update {
            it.copy(
                ready = p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_ENDED,
                isPlaying = p.isPlaying,
                playWhenReady = p.playWhenReady && p.playbackState != Player.STATE_ENDED,
                buffering = p.playbackState == Player.STATE_BUFFERING,
                positionMs = p.currentPosition.coerceAtLeast(0),
                durationMs = p.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                bufferedMs = p.bufferedPosition.coerceAtLeast(0),
                ended = p.playbackState == Player.STATE_ENDED,
                speed = speed,
            )
        }
    }

    override fun load(media: MediaSpec, startMs: Long, autoplay: Boolean) {
        release()
        _state.update { it.copy(error = null, ended = false, audioTracks = emptyList(), audioIndex = 0) }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(YumeConfig.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(media.headers)
        val factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))
        val exo = ExoPlayer.Builder(context).setMediaSourceFactory(factory).build()
        exo.addListener(listener)
        val item = MediaItem.Builder().setUri(Uri.parse(media.url)).apply {
            if (media.url.substringBefore('?').endsWith(".m3u8")) setMimeType(MimeTypes.APPLICATION_M3U8)
        }.build()
        exo.setMediaItem(item, startMs.coerceAtLeast(0))
        exo.playbackParameters = PlaybackParameters(speed)
        exo.prepare()
        exo.playWhenReady = autoplay
        player = exo
        scope.launch { while (isActive) { sync(); delay(250) } }
    }

    override fun play() { player?.play() }
    override fun pause() { player?.pause() }
    override fun seekTo(ms: Long) {
        player?.seekTo(ms.coerceAtLeast(0))
        _state.update { it.copy(positionMs = ms.coerceAtLeast(0), ended = false) }
    }
    override fun setSpeed(speed: Float) {
        this.speed = speed
        player?.playbackParameters = PlaybackParameters(speed)
        sync()
    }

    override fun setFill(fill: Boolean) {
        _state.update { it.copy(fill = fill) }
    }

    override fun setMaxHeight(height: Int?) {
        player?.let { p ->
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setMaxVideoSize(Int.MAX_VALUE, height ?: Int.MAX_VALUE).build()
        }
    }

    override val popupHasButtons: Boolean get() = true

    override fun enterPictureInPicture() { app.thraize.yume.core.platform.ActivityBridge.enterPip?.invoke() }

    override fun release() {
        player?.removeListener(listener)
        player?.release()
        player = null
    }

    fun destroy() {
        release()
        scope.cancel()
    }
}

@Composable
actual fun PlayerSurface(controller: PlayerController, modifier: Modifier) {
    val exo = controller as ExoPlayerController
    // The player is created when media is loaded, so the view is bound again whenever it changes.
    controller.state.collectAsState().value.ready
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        update = { view -> if (view.player !== exo.player) view.player = exo.player },
    )
}

actual fun currentBrightness(): Float = app.thraize.yume.core.platform.ActivityBridge.getBrightness?.invoke() ?: 0.5f

actual fun setBrightness(value: Float) { app.thraize.yume.core.platform.ActivityBridge.setBrightness?.invoke(value) }

actual fun currentVolume(): Float = app.thraize.yume.core.platform.ActivityBridge.getVolume?.invoke() ?: 0.5f

actual fun setVolume(value: Float) { app.thraize.yume.core.platform.ActivityBridge.setVolume?.invoke(value) }

actual val routePickerAvailable: Boolean = false

actual fun showRoutePicker() {}

@Composable
actual fun RoutePickerButton(modifier: Modifier) {}
