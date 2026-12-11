package app.thraize.yume.data.downloads

import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.SkipTime
import app.thraize.yume.domain.StreamOption
import app.thraize.yume.domain.SubtitleTrack
import kotlinx.serialization.Serializable

@Serializable
enum class DownloadState { Queued, Downloading, Paused, Done, Failed }

@Serializable
enum class DownloadKind { Hls, Mp4 }

/** A subtitle file that has been saved next to the episode. */
@Serializable
data class SavedSubtitle(val language: String, val label: String, val fileName: String, val default: Boolean = false)

/** One episode saved (or being saved) on this device. */
@Serializable
data class DownloadItem(
    val id: String,
    val animeId: Int,
    val episode: Int,
    val title: String,
    val episodeTitle: String? = null,
    val coverUrl: String? = null,
    val coverColor: String? = null,
    val mode: AudioMode = AudioMode.Sub,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val kind: DownloadKind = DownloadKind.Hls,
    /** The tallest picture to keep, for a stream that offers several; null keeps the best. */
    val maxHeight: Int? = null,
    /** The audio language to keep for a stream with several (what the viewer had chosen); null follows sub or dub. */
    val audioLanguage: String? = null,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val skipTimes: List<SkipTime> = emptyList(),
    val state: DownloadState = DownloadState.Queued,
    /** Segments saved so far, for an HLS stream. */
    val doneUnits: Int = 0,
    val totalUnits: Int = 0,
    val bytes: Long = 0,
    /** Total size when the server said, for a progressive file. */
    val totalBytes: Long = 0,
    val error: String? = null,
    val createdAt: Long = 0,
    /** The file to play once done, inside the item's folder (`index.m3u8` or `video.mp4`). */
    val playable: String? = null,
    val savedSubtitles: List<SavedSubtitle> = emptyList(),
) {
    val folder: String get() = "dl/$id"

    /** 0..1: segments for a stream, bytes for a file. */
    val fraction: Float
        get() = when {
            state == DownloadState.Done -> 1f
            kind == DownloadKind.Hls -> if (totalUnits > 0) doneUnits.toFloat() / totalUnits else 0f
            else -> if (totalBytes > 0) (bytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
        }
}

@Serializable
data class DownloadsDoc(val items: List<DownloadItem> = emptyList())

/** What to save: one episode, by one of the ways a source offers it. */
data class DownloadRequest(
    val anime: Anime,
    val episode: Int,
    val episodeTitle: String?,
    val mode: AudioMode,
    val stream: StreamOption,
    val maxHeight: Int? = null,
    /** The audio language the viewer has chosen, kept in the saved copy. Null follows sub or dub. */
    val audioLanguage: String? = null,
    /** Subtitle languages to keep next to the video; empty keeps none. */
    val keepLanguages: Set<String> = setOf("en"),
)

/** The id an episode is saved under, so asking for the same one twice finds the first. */
fun downloadIdOf(animeId: Int, episode: Int, mode: AudioMode): String = "a$animeId-e$episode-${mode.name.lowercase()}"
