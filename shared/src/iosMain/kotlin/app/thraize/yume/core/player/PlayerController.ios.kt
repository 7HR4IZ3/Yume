@file:OptIn(ExperimentalForeignApi::class, ExperimentalComposeUiApi::class)

package app.thraize.yume.core.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import app.thraize.yume.core.util.AppLifecycle
import app.thraize.yume.domain.MediaSpec
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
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
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.AVFAudio.outputVolume
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaCharacteristicAudible
import platform.AVFoundation.AVMediaCharacteristicLegible
import platform.AVFoundation.AVMediaSelectionGroup
import platform.AVFoundation.AVMediaSelectionOption
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerTimeControlStatusPaused
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.CMTimeRangeValue
import platform.AVFoundation.asset
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentMediaSelection
import platform.AVFoundation.mediaSelectionGroupForMediaCharacteristic
import platform.AVFoundation.preferredMaximumResolution
import platform.AVFoundation.selectMediaOption
import platform.AVFoundation.selectedMediaOptionInMediaSelectionGroup
import platform.AVFoundation.currentTime
import platform.AVFoundation.defaultRate
import platform.AVFoundation.duration
import platform.AVFoundation.loadedTimeRanges
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.timeControlStatus
import platform.AVKit.AVPictureInPictureController
import platform.AVKit.AVRoutePickerView
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.CoreMedia.CMTimeRangeGetEnd
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSValue
import platform.Foundation.localeIdentifier
import platform.MediaPlayer.MPChangePlaybackPositionCommandEvent
import platform.MediaPlayer.MPVolumeView
import platform.UIKit.UISlider
import platform.UIKit.UIApplication
import platform.UIKit.UIWindowScene
import platform.MediaPlayer.MPMediaItemPropertyPlaybackDuration
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyElapsedPlaybackTime
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIScreen
import platform.UIKit.UIView

private val ZERO = CMTimeMake(0, 1)

/** The view the video layer lives in: the layer is resized whenever the view is laid out. */
private class PlayerContainer(private val onLayout: () -> Unit) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    override fun layoutSubviews() {
        super.layoutSubviews()
        onLayout()
    }
}

/**
 * AVPlayer behind the common [PlayerController]. State is read by polling a few times a second instead of key-value
 * observing, which keeps the Kotlin/Native bridge small. The same AVFoundation HLS stack plays Miruro's streams (checked
 * on macOS: `.jpg`-named segments, separate audio renditions and custom Origin/Referer headers all work).
 */
class AvPlayerController : PlayerController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state

    val container: UIView = PlayerContainer { layout() }.apply { backgroundColor = UIColor.blackColor; autoresizingMask = 18uL /* flexible width + height */ }
    private var player: AVPlayer? = null
    private var layer: AVPlayerLayer? = null
    private var pip: AVPictureInPictureController? = null
    private var audioGroup: AVMediaSelectionGroup? = null
    private var audioOptions: List<AVMediaSelectionOption> = emptyList()
    private var speed = 1f
    private var fill = false
    private var maxHeight: Int? = null
    private var nowTitle: String? = null
    private var nowSubtitle: String? = null
    private var ticks = 0
    /** A seek asked for before the stream could take it; applied the moment it can. */
    private var pendingSeekMs: Long? = null
    private var lastPip = false

    init {
        installRemoteCommands()
        // Leaving the app: audio carries on (UIBackgroundModes: audio) but a video layer left attached would be suspended, so it is
        // detached for the time away. Picture-in-picture keeps its own layer.
        scope.launch {
            AppLifecycle.inForeground.collect { foreground ->
                if (foreground) layer?.setPlayer(player)
                else {
                    // Picture-in-picture starts as the app goes away; give it a moment to take the layer before deciding to detach.
                    delay(700)
                    if (!AppLifecycle.inForeground.value && pip?.isPictureInPictureActive() != true) layer?.setPlayer(null)
                }
            }
        }
    }

    private fun seconds(t: kotlinx.cinterop.CValue<platform.CoreMedia.CMTime>): Double {
        val s = CMTimeGetSeconds(t)
        return if (s.isNaN() || s.isInfinite()) 0.0 else s
    }

    override fun load(media: MediaSpec, startMs: Long, autoplay: Boolean) {
        release()
        AVAudioSession.sharedInstance().apply {
            setCategory(AVAudioSessionCategoryPlayback, error = null)
            setActive(true, error = null)
        }
        val url = NSURL.URLWithString(media.url) ?: run {
            _state.update { it.copy(error = "Can't open this file") }
            return
        }
        val options: Map<Any?, *> = if (media.headers.isEmpty()) emptyMap<Any?, Any?>() else mapOf("AVURLAssetHTTPHeaderFieldsKey" to media.headers)
        val item = AVPlayerItem(AVURLAsset(uRL = url, options = options))
        applyMaxHeight(item)
        val p = AVPlayer(playerItem = item)
        p.defaultRate = speed
        player = p

        layer = AVPlayerLayer.playerLayerWithPlayer(p).apply {
            videoGravity = if (fill) AVLayerVideoGravityResizeAspectFill else AVLayerVideoGravityResizeAspect
            frame = container.bounds
        }
        container.layer.addSublayer(layer!!)
        pip = layer?.let { AVPictureInPictureController(playerLayer = it) }?.also { it.canStartPictureInPictureAutomaticallyFromInline = true }
        pendingSeekMs = null
        lastPip = false
        audioGroup = null
        audioOptions = emptyList()
        _state.update { it.copy(error = null, ended = false, audioTracks = emptyList(), audioIndex = 0) }

        if (startMs > 0) p.seekToTime(CMTimeMakeWithSeconds(startMs / 1000.0, 600), toleranceBefore = ZERO, toleranceAfter = ZERO)
        if (autoplay) { p.play(); p.rate = speed }
        scope.launch { while (isActive) { sync(); delay(250) } }
    }

    private fun applyMaxHeight(item: AVPlayerItem?) {
        val h = maxHeight
        item?.preferredMaximumResolution = if (h == null) CGSizeMake(0.0, 0.0) else CGSizeMake(h * 16.0 / 9.0, h.toDouble())
    }

    /** Reads the audio tracks once the asset has loaded them. */
    private fun readAudio(item: AVPlayerItem) {
        if (audioGroup != null) return
        val group = item.asset.mediaSelectionGroupForMediaCharacteristic(AVMediaCharacteristicAudible) ?: return
        val options = group.options.filterIsInstance<AVMediaSelectionOption>()
        if (options.isEmpty()) return
        audioGroup = group
        audioOptions = options
        val selected = item.currentMediaSelection.selectedMediaOptionInMediaSelectionGroup(group)
        _state.update {
            it.copy(
                audioTracks = options.mapIndexed { i, o -> AudioTrackInfo(i, o.displayName, o.locale?.localeIdentifier?.substringBefore('_')?.substringBefore('-')) },
                audioIndex = options.indexOf(selected).coerceAtLeast(0),
            )
        }
    }

    private fun sync() {
        val p = player ?: return
        val item = p.currentItem ?: return
        val position = (seconds(p.currentTime()) * 1000).toLong()
        val duration = (seconds(item.duration) * 1000).toLong()
        val status = p.timeControlStatus
        val failed = item.status == AVPlayerItemStatusFailed
        if (duration > 0) readAudio(item)
        val buffered = (item.loadedTimeRanges.lastOrNull() as? NSValue)?.let { v ->
            v.CMTimeRangeValue.useContents { (seconds(CMTimeRangeGetEnd(this.readValue())) * 1000).toLong() }
        } ?: 0L
        val playing = status == AVPlayerTimeControlStatusPlaying
        // A seek that came in while the stream was still opening goes through as soon as it can.
        pendingSeekMs?.let { ms ->
            if (item.status == AVPlayerItemStatusReadyToPlay) {
                pendingSeekMs = null
                p.seekToTime(CMTimeMakeWithSeconds(ms / 1000.0, 600), toleranceBefore = ZERO, toleranceAfter = ZERO)
            }
        }
        _state.update {
            it.copy(
                ready = duration > 0,
                isPlaying = playing,
                playWhenReady = status != AVPlayerTimeControlStatusPaused,
                buffering = status == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate,
                positionMs = position,
                durationMs = if (duration > 0) duration else it.durationMs,
                bufferedMs = buffered,
                ended = duration > 0 && position >= duration - 500 && !playing,
                speed = speed,
                fill = fill,
                pictureInPicture = pip?.isPictureInPictureActive() == true,
                error = if (failed) (item.error?.localizedDescription ?: "Playback failed") else null,
            )
        }
        // In the popup the app's own subtitle text isn't drawn, so the stream's native subtitle track (added by SubtitleWrapper) is
        // switched on while the popup is up and off again when it ends.
        val pipNow = pip?.isPictureInPictureActive() == true
        if (pipNow != lastPip) { lastPip = pipNow; selectLegible(pipNow) }
        if (++ticks % 4 == 0) updateNowPlaying(position, duration, playing)
    }

    private fun selectLegible(on: Boolean) {
        val item = player?.currentItem ?: return
        val group = item.asset.mediaSelectionGroupForMediaCharacteristic(AVMediaCharacteristicLegible) ?: return
        val option = if (on) group.options.filterIsInstance<AVMediaSelectionOption>().firstOrNull() else null
        item.selectMediaOption(option, inMediaSelectionGroup = group)
    }

    private fun updateNowPlaying(positionMs: Long, durationMs: Long, playing: Boolean) {
        val title = nowTitle ?: return
        val info = mutableMapOf<Any?, Any?>(
            MPMediaItemPropertyTitle to title,
            MPNowPlayingInfoPropertyElapsedPlaybackTime to NSNumber(double = positionMs / 1000.0),
            MPNowPlayingInfoPropertyPlaybackRate to NSNumber(double = if (playing) speed.toDouble() else 0.0),
        )
        nowSubtitle?.let { info[MPMediaItemPropertyArtist] = it }
        if (durationMs > 0) info[MPMediaItemPropertyPlaybackDuration] = NSNumber(double = durationMs / 1000.0)
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = info
    }

    private fun installRemoteCommands() {
        val c = MPRemoteCommandCenter.sharedCommandCenter()
        c.playCommand.addTargetWithHandler { _ -> play(); MPRemoteCommandHandlerStatusSuccess }
        c.pauseCommand.addTargetWithHandler { _ -> pause(); MPRemoteCommandHandlerStatusSuccess }
        c.togglePlayPauseCommand.addTargetWithHandler { _ -> if (_state.value.isPlaying) pause() else play(); MPRemoteCommandHandlerStatusSuccess }
        c.skipForwardCommand.preferredIntervals = listOf(NSNumber(double = 10.0))
        c.skipBackwardCommand.preferredIntervals = listOf(NSNumber(double = 10.0))
        // "Skip forward" jumps the whole intro or outro when one is playing, else ten seconds.
        c.skipForwardCommand.addTargetWithHandler { _ -> remoteSkip?.invoke() ?: seekTo(_state.value.positionMs + 10_000); MPRemoteCommandHandlerStatusSuccess }
        // Next track (headphones, car, Control Center) plays the next episode.
        c.nextTrackCommand.enabled = false
        c.nextTrackCommand.addTargetWithHandler { _ -> remoteNext?.invoke(); MPRemoteCommandHandlerStatusSuccess }
        c.skipBackwardCommand.addTargetWithHandler { _ -> seekTo(_state.value.positionMs - 10_000); MPRemoteCommandHandlerStatusSuccess }
        c.changePlaybackPositionCommand.addTargetWithHandler { e ->
            (e as? MPChangePlaybackPositionCommandEvent)?.let { seekTo((it.positionTime * 1000).toLong()) }
            MPRemoteCommandHandlerStatusSuccess
        }
    }

    private fun removeRemoteCommands() {
        val c = MPRemoteCommandCenter.sharedCommandCenter()
        listOf(c.playCommand, c.pauseCommand, c.togglePlayPauseCommand, c.skipForwardCommand, c.skipBackwardCommand, c.changePlaybackPositionCommand, c.nextTrackCommand)
            .forEach { it.removeTarget(null) }
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
    }

    fun layout() {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        layer?.frame = container.bounds
        CATransaction.commit()
    }

    override fun play() { player?.play(); player?.rate = speed }
    override fun pause() { player?.pause() }
    override fun seekTo(ms: Long) {
        val p = player ?: return
        val target = ms.coerceAtLeast(0)
        if (p.currentItem?.status == AVPlayerItemStatusReadyToPlay) {
            p.seekToTime(CMTimeMakeWithSeconds(target / 1000.0, 600), toleranceBefore = ZERO, toleranceAfter = ZERO)
        } else pendingSeekMs = target
        // The bar answers at once; the real position catches up on the next tick.
        _state.update { it.copy(positionMs = target, ended = false) }
    }
    override fun setSpeed(speed: Float) {
        this.speed = speed
        player?.defaultRate = speed
        if (_state.value.isPlaying) player?.rate = speed
        sync()
    }
    override val supportsNativeSubtitles: Boolean get() = true

    private var remoteNext: (() -> Unit)? = null
    private var remoteSkip: (() -> Unit)? = null

    override fun setRemoteActions(next: (() -> Unit)?, skip: (() -> Unit)?) {
        remoteNext = next
        remoteSkip = skip
        MPRemoteCommandCenter.sharedCommandCenter().nextTrackCommand.enabled = next != null
    }

    override fun enterPictureInPicture() { pip?.takeIf { it.isPictureInPicturePossible() }?.startPictureInPicture() }

    override fun selectAudio(index: Int) {
        val group = audioGroup ?: return
        val option = audioOptions.getOrNull(index) ?: return
        player?.currentItem?.selectMediaOption(option, inMediaSelectionGroup = group)
        _state.update { it.copy(audioIndex = index) }
    }

    override fun setFill(fill: Boolean) {
        this.fill = fill
        layer?.videoGravity = if (fill) AVLayerVideoGravityResizeAspectFill else AVLayerVideoGravityResizeAspect
        _state.update { it.copy(fill = fill) }
    }

    override fun setMaxHeight(height: Int?) {
        maxHeight = height
        applyMaxHeight(player?.currentItem)
    }

    override fun setNowPlaying(title: String, subtitle: String?, artworkUrl: String?) {
        nowTitle = title
        nowSubtitle = subtitle
    }

    override fun release() {
        player?.pause()
        player?.replaceCurrentItemWithPlayerItem(null)
        layer?.removeFromSuperlayer()
        layer = null
        pip = null
        player = null
        audioGroup = null
    }

    fun destroy() {
        release()
        removeRemoteCommands()
        scope.cancel()
    }
}

@Composable
actual fun PlayerSurface(controller: PlayerController, modifier: Modifier) {
    val av = controller as AvPlayerController
    // The picture's view is one object that moves between hosts (full screen, mini player), so a host that is torn
    // down must not pull it out from under the one that has taken it over.
    UIKitView(
        factory = { UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)).apply { clipsToBounds = true } },
        modifier = modifier,
        update = { host ->
            if (av.container.superview !== host) {
                av.container.removeFromSuperview()
                host.addSubview(av.container)
            }
            av.container.setFrame(host.bounds)
            av.layout()
        },
        onRelease = { host -> if (av.container.superview === host) av.container.removeFromSuperview() },
        properties = UIKitInteropProperties(isInteractive = false, isNativeAccessibilityEnabled = false),
    )
}

private val volumeView: MPVolumeView by lazy { MPVolumeView(frame = CGRectMake(-1000.0, -1000.0, 10.0, 10.0)).apply { alpha = 0.01 } }

/** The system volume slider hidden inside an MPVolumeView: the only way to set the volume from code on iOS. */
private fun volumeSlider(): UISlider? {
    if (volumeView.superview == null) {
        val scene = UIApplication.sharedApplication.connectedScenes.firstNotNullOfOrNull { it as? UIWindowScene }
        scene?.keyWindow?.addSubview(volumeView)
    }
    return volumeView.subviews.filterIsInstance<UISlider>().firstOrNull()
}

actual fun currentVolume(): Float {
    volumeSlider()
    return AVAudioSession.sharedInstance().outputVolume
}

actual fun setVolume(value: Float) { volumeSlider()?.value = value.coerceIn(0f, 1f) }

actual fun currentBrightness(): Float = UIScreen.mainScreen.brightness.toFloat()

actual fun setBrightness(value: Float) {
    UIScreen.mainScreen.brightness = value.coerceIn(0f, 1f).toDouble()
}

actual val routePickerAvailable: Boolean = true

private val routeView: AVRoutePickerView by lazy {
    AVRoutePickerView(frame = CGRectMake(-1000.0, -1000.0, 40.0, 40.0)).apply { alpha = 0.01; prioritizesVideoDevices = true }
}

/** The app draws its own AirPlay button; this presses the system picker's hidden one so the usual sheet comes up. */
actual fun showRoutePicker() {
    if (routeView.superview == null) {
        val scene = UIApplication.sharedApplication.connectedScenes.firstNotNullOfOrNull { it as? UIWindowScene }
        scene?.keyWindow?.addSubview(routeView)
    }
    routeView.subviews.filterIsInstance<platform.UIKit.UIButton>().firstOrNull()?.sendActionsForControlEvents(platform.UIKit.UIControlEventTouchUpInside)
}

@Composable
actual fun RoutePickerButton(modifier: Modifier) {
    UIKitView(
        factory = {
            AVRoutePickerView().apply {
                tintColor = UIColor.whiteColor
                activeTintColor = UIColor.whiteColor
                backgroundColor = UIColor.clearColor
                prioritizesVideoDevices = true
            }
        },
        modifier = modifier,
        properties = UIKitInteropProperties(isInteractive = true, isNativeAccessibilityEnabled = true),
    )
}
