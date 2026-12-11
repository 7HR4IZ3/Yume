package app.thraize.yume.domain

import kotlinx.serialization.Serializable

/** Something the player can load: a stream or a file, and how to ask for it. */
@Serializable
data class MediaSpec(
    /** `https://…` for a stream, `file://…` for a file on the device. */
    val url: String,
    /** Sent with every request the player makes for this media (Origin and Referer, for streams that want them). */
    val headers: Map<String, String> = emptyMap(),
) {
    val isLocal: Boolean get() = url.startsWith("file:")
}

@Serializable
enum class AudioMode(val label: String) { Sub("Sub"), Dub("Dub") }

/** A separate subtitle file (WebVTT) the player draws itself, so it works the same for streams and downloads. */
@Serializable
data class SubtitleTrack(val language: String, val label: String, val url: String, val default: Boolean = false)

@Serializable
enum class SkipKind { Intro, Outro, Recap, Other }

/** A stretch of an episode the viewer can jump over, in seconds. */
@Serializable
data class SkipTime(val kind: SkipKind, val startSec: Int, val endSec: Int)

/** One way to get an episode: a stream URL, the headers its CDN insists on, and what goes with it. */
@Serializable
data class StreamOption(
    val provider: String,
    val server: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val hls: Boolean = true,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val skipTimes: List<SkipTime> = emptyList(),
)

/** Everything a source has for one episode in one audio mode. [hardSub] means the subtitles are burned into the video. */
data class EpisodeMedia(val mode: AudioMode, val hardSub: Boolean, val streams: List<StreamOption>)

/** An episode as a source lists it. */
data class SourceEpisode(
    val number: Int,
    val title: String? = null,
    val thumbnail: String? = null,
    /** `yyyy-MM-dd`. */
    val airDate: String? = null,
    val durationSec: Int? = null,
    val description: String? = null,
    val filler: Boolean = false,
)

/** What the player screen is asked to play. */
@Serializable
data class PlayRequest(
    val media: MediaSpec,
    val title: String,
    /** "Episode 3", shown under the title. */
    val subtitle: String? = null,
    /** The show this belongs to, so progress and Continue watching can find it again. */
    val animeId: Int? = null,
    val episode: Int? = null,
    /** The imported file this plays, when it plays one. */
    val localId: String? = null,
    /** Where to start, in ms. 0 means use whatever progress is stored. */
    val startMs: Long = 0L,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val skipTimes: List<SkipTime> = emptyList(),
    val mode: AudioMode? = null,
    /** Other servers that have this episode, tried in turn if this one fails and offered in the player's options. */
    val alternatives: List<StreamOption> = emptyList(),
) {
    /** The progress key: a show's episode, or an imported file on its own. */
    val progressKey: String? get() = progressKeyOf(animeId, episode, localId)
}

fun progressKeyOf(animeId: Int?, episode: Int?, localId: String?): String? = when {
    animeId != null && episode != null -> "a$animeId:e$episode"
    localId != null -> "f$localId"
    else -> null
}

/** A video the user brought from their device. It can be linked to a show's episode, or stand alone. */
@Serializable
data class LocalMedia(
    val id: String,
    /** The name shown: the file name without its extension, or what the user renamed it to. */
    val name: String,
    /** File name inside the app's media folder. */
    val fileName: String,
    val sizeBytes: Long = 0,
    val addedAt: Long = 0,
    val animeId: Int? = null,
    val episode: Int? = null,
)
