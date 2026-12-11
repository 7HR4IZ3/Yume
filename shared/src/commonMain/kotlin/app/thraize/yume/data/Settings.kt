package app.thraize.yume.data

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode(val label: String) { System("System"), Light("Light"), Dark("Dark") }

/** What the user chose in You. The defaults are the quiet ones: no 18+ titles, resume where you left off. */
@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    /** Explicit 18+ titles are an opt-in. */
    val showAdult: Boolean = false,
    /** Start the next episode when one ends. */
    val autoplayNext: Boolean = true,
    /** Pick up where the last session of an episode stopped. */
    val resume: Boolean = true,
    /** How far the skip buttons and double-tap jump, in seconds. */
    val skipSeconds: Int = 10,
    val defaultSpeed: Float = 1f,
    val keepScreenOn: Boolean = true,
    val hapticsOn: Boolean = true,
    /** Offer "Skip intro" and "Skip outro" while they play. */
    val skipIntro: Boolean = true,
    val skipOutro: Boolean = true,
    /** Dubbed rather than subtitled, where a show has both. */
    val preferDub: Boolean = false,
    /** The subtitle language to show first and to keep with downloads, as a language code. */
    val subtitleLanguage: String = "en",
    val showSubtitles: Boolean = true,
    /** Translate the chosen subtitles into this language (a Google Translate code); null shows them as they are. */
    val subtitleTranslateTo: String? = null,
    /** With a translation on, the original line is shown underneath it. */
    val translateKeepOriginal: Boolean = false,
    /** 1 is normal. */
    val subtitleSize: Float = 1f,
    /** The tallest picture a download keeps (480, 720, 1080); null keeps the best a stream offers. */
    val downloadHeight: Int? = null,
    /** Delete an episode's download once it has been watched. */
    val deleteWatchedDownloads: Boolean = false,
    /** Save episodes only on Wi-Fi: on mobile data a download waits. */
    val wifiOnlyDownloads: Boolean = false,
    /** A notification when a show in the library airs a new episode. */
    val airingAlerts: Boolean = false,

    // Subtitle look.
    /** `sans`, `serif` or `mono`. */
    val subtitleFont: String = "sans",
    /** `white`, `yellow` or `cyan`. */
    val subtitleColor: String = "white",
    /** Opacity of the box behind the lines, 0 (none) to 1. */
    val subtitleBackground: Float = 0.55f,
    /** A dark glow round the letters, for reading over a busy picture. */
    val subtitleOutline: Boolean = false,
    /** How far the lines are raised from the bottom of the picture, 0..1. */
    val subtitleLift: Float = 0f,

    // Which touch gestures the player listens for.
    val gestureDoubleTap: Boolean = true,
    val gestureHold: Boolean = true,
    val gestureBrightness: Boolean = true,
    val gestureVolume: Boolean = true,
    val gestureScrub: Boolean = true,
    /** Drag down to fold into the mini bar, up for the episode list. */
    val gestureVertical: Boolean = true,

    /** After an episode ends, quietly save this many of the ones after it (0 is off). Respects Wi-Fi only. */
    val autoDownloadNext: Int = 0,
    /** The most the saved episodes may take, in GB; the oldest watched go first. 0 means no limit. */
    val storageCapGb: Int = 0,
    /** How the library is ordered: `recent`, `title`, `unwatched`, `score`. */
    val librarySort: String = "recent",
) {
    companion object {
        val SkipChoices = listOf(5, 10, 15, 30)
        val SpeedChoices = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        val QualityChoices = listOf<Int?>(null, 1080, 720, 480)
        val SubtitleSizes = listOf(0.8f, 1f, 1.25f, 1.5f)
        val AutoDownloadChoices = listOf(0, 1, 2, 3, 5)
        val StorageCaps = listOf(0, 2, 5, 10, 20)
        val Languages = listOf("en" to "English", "es" to "Spanish", "sp" to "Spanish (Latin America)", "fr" to "French", "de" to "German", "it" to "Italian", "po" to "Portuguese (Brazil)", "ru" to "Russian", "ar" to "Arabic")
    }
}

class SettingsStore(private val doc: DocStore<Settings>) {
    val state get() = doc.state
    val value get() = doc.value
    fun update(transform: (Settings) -> Settings) = doc.update(transform)
}
