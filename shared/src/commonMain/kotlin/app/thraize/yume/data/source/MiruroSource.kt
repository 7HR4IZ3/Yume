package app.thraize.yume.data.source

import app.thraize.yume.data.TtlCache
import app.thraize.yume.data.remote.miruro.MiruroClient
import app.thraize.yume.data.remote.miruro.MiruroEpisode
import app.thraize.yume.data.remote.miruro.MiruroParser
import app.thraize.yume.data.remote.miruro.MiruroProvider
import app.thraize.yume.data.remote.miruro.MiruroShow
import app.thraize.yume.data.remote.miruro.MiruroSkip
import app.thraize.yume.data.remote.miruro.MiruroWatch
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.EpisodeMedia
import app.thraize.yume.domain.SkipKind
import app.thraize.yume.domain.SkipTime
import app.thraize.yume.domain.SourceEpisode
import app.thraize.yume.domain.StreamOption
import app.thraize.yume.domain.SubtitleTrack
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Which show of the source an AniList title is. Null inside means "looked, and it is not there". */
private class ShowMatch(val show: MiruroShow?)

/**
 * The watch source ani-cli uses: Miruro. A show is found by searching its title and keeping the result whose AniList id
 * matches, so a sequel or spin-off can never be played in place of the show.
 */
class MiruroSource(private val client: MiruroClient) : WatchSource {
    override val id = "miruro"
    override val name = "Miruro"

    private val matches = TtlCache<Int, ShowMatch>(2.hours)
    private val pages = TtlCache<String, String>(10.minutes)

    suspend fun findShow(anime: Anime): MiruroShow? = matches.getOrLoad(anime.id) {
        val queries = listOfNotNull(anime.titleEnglish, anime.title, anime.titleNative).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        var found: MiruroShow? = null
        for (q in queries) {
            found = chooseShow(anime, client.search(q))
            if (found != null) break
        }
        ShowMatch(found)
    }.show

    private suspend fun page(show: MiruroShow, episode: Int): String =
        pages.getOrLoad("${show.id}#$episode") { client.watchPage(show.id, episode) }

    override suspend fun episodes(anime: Anime): List<SourceEpisode> {
        val show = findShow(anime) ?: return emptyList()
        return mapEpisodes(MiruroParser.parseEpisodes(page(show, 1)))
    }

    override suspend fun modes(anime: Anime): Set<AudioMode> {
        val show = findShow(anime) ?: return emptySet()
        return if (show.hasDub) setOf(AudioMode.Sub, AudioMode.Dub) else setOf(AudioMode.Sub)
    }

    override suspend fun media(anime: Anime, episode: Int, mode: AudioMode): EpisodeMedia? {
        val show = findShow(anime) ?: return null
        return mapMedia(MiruroParser.parseWatch(page(show, episode)), mode)
    }

    override fun forget() {
        matches.clear()
        pages.clear()
    }

    companion object {
        private fun norm(s: String?) = s.orEmpty().lowercase().filter { it.isLetterOrDigit() }

        /** The result for [anime]: the one carrying its AniList id. Without any id on offer, an exact title match is accepted. */
        fun chooseShow(anime: Anime, results: List<MiruroShow>): MiruroShow? {
            results.firstOrNull { it.anilistId == anime.id }?.let { return it }
            if (results.any { it.anilistId != null }) return null // ids are present, and none of them is this show
            val wanted = listOfNotNull(anime.title, anime.titleEnglish).map(::norm).filter { it.isNotEmpty() }.toSet()
            return results.firstOrNull { r -> listOf(r.title.english, r.title.romaji).any { norm(it) in wanted } }
        }

        /** Whole-numbered episodes only: a recap "12.5" has no slot in an episode list keyed by number. */
        fun mapEpisodes(list: List<MiruroEpisode>): List<SourceEpisode> = list
            .filter { it.number % 1.0 == 0.0 && it.number >= 1.0 }
            .map {
                SourceEpisode(
                    number = it.number.toInt(),
                    title = it.title?.takeIf { t -> t.isNotBlank() },
                    thumbnail = it.image,
                    airDate = it.airDate,
                    durationSec = it.duration,
                    description = it.description?.takeIf { d -> d.isNotBlank() },
                    filler = it.filler,
                )
            }

        private fun trackKinds(mode: AudioMode) = when (mode) {
            // Soft subtitles first: a separate file can be chosen, resized and kept offline. Burned-in subs are the fallback.
            AudioMode.Sub -> listOf("ssub", "sub")
            AudioMode.Dub -> listOf("dub")
        }

        private fun skipKind(kind: String): SkipKind {
            val k = kind.lowercase()
            return when {
                "recap" in k -> SkipKind.Recap
                "intro" in k || k == "op" || k.endsWith("-op") || k == "opening" -> SkipKind.Intro
                "outro" in k || k == "ed" || k.endsWith("-ed") || k == "ending" -> SkipKind.Outro
                else -> SkipKind.Other
            }
        }

        private fun MiruroSkip.toSkip() = SkipTime(skipKind(kind), start.toInt(), end.toInt())

        fun mapMedia(watch: MiruroWatch, mode: AudioMode): EpisodeMedia? {
            for (kind in trackKinds(mode)) {
                val track = watch.tracks.firstOrNull { it.track == kind } ?: continue
                val providers = orderProviders(track.providers, watch.providerOrder)
                val streams = providers.flatMap { p -> streamsOf(p) }
                if (streams.isNotEmpty()) return EpisodeMedia(mode, hardSub = kind == "sub", streams = streams)
            }
            return null
        }

        private fun orderProviders(providers: List<MiruroProvider>, order: List<String>): List<MiruroProvider> =
            providers.sortedBy { p -> order.indexOf(p.provider).let { if (it < 0) Int.MAX_VALUE else it } }

        private fun streamsOf(p: MiruroProvider): List<StreamOption> {
            val subs = p.subtitles.orEmpty()
                .filter { it.file.isNotBlank() && (it.format == null || it.format.equals("vtt", true)) }
                .map { SubtitleTrack(it.language, it.label.ifBlank { it.language }, it.file, it.default) }
            val skips = p.skipTimes.map { it.toSkip() }.filter { it.endSec > it.startSec }.distinct()
            return p.servers.flatMap { server ->
                server.streams.filter { it.url.isNotBlank() }.map { s ->
                    StreamOption(
                        provider = p.provider,
                        server = server.server,
                        url = s.url,
                        headers = server.headers,
                        hls = s.format.equals("hls", true) || s.url.substringBefore('?').endsWith(".m3u8"),
                        subtitles = subs,
                        skipTimes = skips,
                    )
                }
            }
        }
    }
}
