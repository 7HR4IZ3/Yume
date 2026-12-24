package app.thraize.yume.core.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.thraize.yume.domain.MediaSpec
import kotlinx.coroutines.flow.StateFlow

/** An audio track of the media being played (a language or a dub). */
data class AudioTrackInfo(val index: Int, val label: String, val language: String?)

data class PlayerState(
    val ready: Boolean = false,
    val isPlaying: Boolean = false,
    /** Playback has been asked for: true while it plays and while it waits for data to play. The play button follows this. */
    val playWhenReady: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    val speed: Float = 1f,
    val ended: Boolean = false,
    val error: String? = null,
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val audioIndex: Int = 0,
    /** The picture fills the screen (cropping) rather than fitting inside it. */
    val fill: Boolean = false,
    val pictureInPicture: Boolean = false,
)

/** What the app asks of a platform video player. One for the whole app, owned by the player session; the platform decides how to play the media. */
interface PlayerController {
    val state: StateFlow<PlayerState>

    /** Loads [media] and seeks to [startMs]. Headers in the spec go with every request the player makes. */
    fun load(media: MediaSpec, startMs: Long, autoplay: Boolean)
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun setSpeed(speed: Float)
    fun release()

    /**
     * True when the system's popup player can only show subtitles the stream itself declares, so the app wraps the stream with
     * its subtitle file (see SubtitleWrapper) and the controller turns that track on while the popup is up.
     */
    val supportsNativeSubtitles: Boolean get() = false

    /** Picture-in-picture, where the platform has it. */
    fun enterPictureInPicture() {}

    /** The language media loaded from now on should start in, for players that open one audio track rather than all of them. */
    fun preferAudio(language: String?) {}

    /** Picks one of [PlayerState.audioTracks]. */
    fun selectAudio(index: Int) {}

    /** Fit the picture inside the screen, or fill the screen and crop. */
    fun setFill(fill: Boolean) {}

    /** Caps the picture height of an adaptive stream (null = no cap). */
    fun setMaxHeight(height: Int?) {}

    /** What the lock screen and Control Center show while this plays. */
    fun setNowPlaying(title: String, subtitle: String?, artworkUrl: String?) {}

    /**
     * The lock screen's and the popup's extra buttons: [next] plays the next episode (null hides it), [skip] jumps the
     * intro or outro now playing (null when there is none, so "skip forward" just skips ahead).
     */
    fun setRemoteActions(next: (() -> Unit)?, skip: (() -> Unit)?) {}

    /** Whether the system popup can show the app's own buttons (Android). Where it can't (iOS), intros are skipped by themselves there. */
    val popupHasButtons: Boolean get() = false
}

/** The screen's brightness, 0..1, for the swipe-to-adjust gesture. */
expect fun currentBrightness(): Float
expect fun setBrightness(value: Float)

/** The media volume, 0..1, for the swipe-to-adjust gesture on the right. */
expect fun currentVolume(): Float
expect fun setVolume(value: Float)

/** Whether [RoutePickerButton] draws anything on this platform. */
expect val routePickerAvailable: Boolean

/** Opens the system route picker (AirPlay) from the app's own button. Does nothing where there is none. */
expect fun showRoutePicker()

/** The system route picker (AirPlay) as a button, where the platform has one; draws nothing elsewhere. */
@Composable
expect fun RoutePickerButton(modifier: Modifier)

/** The picture. It fills its box. */
@Composable
expect fun PlayerSurface(controller: PlayerController, modifier: Modifier)
