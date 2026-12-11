package app.thraize.yume.data.remote

import app.thraize.yume.domain.AiringInfo
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AnimeDetail
import app.thraize.yume.domain.AnimeFormat
import app.thraize.yume.domain.AnimeStatus
import app.thraize.yume.domain.AnimeTag
import app.thraize.yume.domain.ExternalLink
import app.thraize.yume.domain.LinkType
import app.thraize.yume.domain.Relation
import app.thraize.yume.domain.ScheduleItem
import app.thraize.yume.domain.Season
import app.thraize.yume.domain.StreamingEpisode
import app.thraize.yume.domain.Trailer

/** AniList's descriptions are HTML-ish even when asked for plain text (`<br>`, `<i>`, entities). Make them plain. */
fun cleanDescription(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("<[^>]*>"), "")
        .replace("&quot;", "\"").replace("&#039;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&amp;", "&")
        .replace(Regex("[ \\t]+\\n"), "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

private fun statusOf(s: String?) = when (s) {
    "RELEASING" -> AnimeStatus.Airing
    "FINISHED" -> AnimeStatus.Finished
    "NOT_YET_RELEASED" -> AnimeStatus.Upcoming
    "CANCELLED" -> AnimeStatus.Cancelled
    "HIATUS" -> AnimeStatus.Hiatus
    else -> AnimeStatus.Unknown
}

private fun formatOf(s: String?) = AnimeFormat.entries.firstOrNull { it.api == s && it.api.isNotEmpty() } ?: AnimeFormat.Unknown

private fun seasonOf(s: String?) = Season.entries.firstOrNull { it.api == s }

/** The title to show: English when AniList has one, otherwise the romaji. */
fun TitleDto.display(): String = english?.takeIf { it.isNotBlank() } ?: romaji?.takeIf { it.isNotBlank() } ?: native.orEmpty()

fun MediaDto.toAnime(): Anime = Anime(
    id = id,
    title = title.display(),
    titleEnglish = title.english,
    titleNative = title.native,
    description = cleanDescription(description),
    coverUrl = coverImage?.extraLarge ?: coverImage?.large,
    coverColor = coverImage?.color,
    bannerUrl = bannerImage,
    genres = genres.filterNotNull(),
    format = formatOf(format),
    status = statusOf(status),
    episodes = episodes,
    durationMin = duration,
    season = seasonOf(season),
    year = seasonYear,
    score = averageScore,
    popularity = popularity,
    studios = studios?.nodes?.mapNotNull { it?.name }.orEmpty(),
    nextAiring = nextAiringEpisode?.let { AiringInfo(it.episode, it.airingAt) },
    trailer = trailer?.let { t -> if (t.id != null && t.site != null) Trailer(t.site, t.id) else null },
    malId = idMal,
    isAdult = isAdult,
)

private fun FuzzyDateDto?.text(): String? {
    val y = this?.year ?: return null
    val m = this.month ?: return "$y"
    val d = this.day ?: return "$y-${m.toString().padStart(2, '0')}"
    return "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
}

private fun linkTypeOf(s: String?) = when (s) {
    "STREAMING" -> LinkType.Streaming
    "INFO" -> LinkType.Info
    "SOCIAL" -> LinkType.Social
    else -> LinkType.Other
}

/** Related titles that are anime only: a manga or novel source is not something this app can open. */
fun MediaDto.toDetail(): AnimeDetail = AnimeDetail(
    anime = toAnime(),
    tags = tags.filterNotNull().map { AnimeTag(it.name, it.rank ?: 0, it.isMediaSpoiler) }.sortedByDescending { it.rank },
    relations = relations?.edges.orEmpty().mapNotNull { e ->
        val node = e?.node ?: return@mapNotNull null
        if (node.type != "ANIME" || node.isAdult) return@mapNotNull null
        Relation(e.relationType.orEmpty(), node.toAnime())
    },
    recommendations = recommendations?.nodes.orEmpty()
        .mapNotNull { it?.mediaRecommendation }
        .filter { !it.isAdult }
        .map { it.toAnime() },
    streamingEpisodes = streamingEpisodes.filterNotNull().mapNotNull {
        if (it.title.isNullOrBlank()) null else StreamingEpisode(it.title, it.thumbnail, it.url, it.site)
    },
    links = externalLinks.filterNotNull()
        .filter { it.isDisabled != true && !it.url.isNullOrBlank() && !it.site.isNullOrBlank() }
        .map { ExternalLink(it.site!!, it.url!!, linkTypeOf(it.type), it.language) },
    startDate = startDate.text(),
    endDate = endDate.text(),
    sourceMaterial = source?.lowercase()?.split('_')?.joinToString(" ") { it.replaceFirstChar(Char::uppercase) },
)

fun ScheduleDto.toItem(): ScheduleItem? {
    val m = media ?: return null
    if (m.isAdult) return null
    return ScheduleItem(id, episode, airingAt, m.toAnime())
}
