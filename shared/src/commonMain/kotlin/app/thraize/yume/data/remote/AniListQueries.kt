package app.thraize.yume.data.remote

/** The GraphQL documents. Plain strings: they are the whole contract with AniList, and they are checked against the live API. */
object AniListQueries {
    /** What a card or row needs. Detail adds tags, relations and links on top. */
    private const val MEDIA_FIELDS = """
        id idMal title { romaji english native } description(asHtml: false)
        coverImage { extraLarge large color } bannerImage genres format status episodes duration
        season seasonYear averageScore popularity isAdult
        studios(isMain: true) { nodes { name } }
        nextAiringEpisode { episode airingAt }
        trailer { id site }
    """

    private const val MEDIA_LITE = """
        id title { romaji english native } coverImage { extraLarge large color }
        format status episodes averageScore isAdult type
    """

    /** Five lists in one request, so Home costs one slot of AniList's 30 a minute. */
    const val HOME = """
        query (${'$'}season: MediaSeason, ${'$'}year: Int, ${'$'}nextSeason: MediaSeason, ${'$'}nextYear: Int) {
          trending: Page(page: 1, perPage: 20) { media(type: ANIME, sort: TRENDING_DESC, isAdult: false) { ...M } }
          season: Page(page: 1, perPage: 20) { media(type: ANIME, season: ${'$'}season, seasonYear: ${'$'}year, sort: POPULARITY_DESC, isAdult: false) { ...M } }
          popular: Page(page: 1, perPage: 20) { media(type: ANIME, sort: POPULARITY_DESC, isAdult: false) { ...M } }
          top: Page(page: 1, perPage: 20) { media(type: ANIME, sort: SCORE_DESC, isAdult: false) { ...M } }
          upcoming: Page(page: 1, perPage: 20) { media(type: ANIME, season: ${'$'}nextSeason, seasonYear: ${'$'}nextYear, sort: POPULARITY_DESC, isAdult: false) { ...M } }
        }
        fragment M on Media { $MEDIA_FIELDS }
    """

    /** One filtered, sorted page. Browse pages, Explore and search all use it. */
    const val BROWSE = """
        query (${'$'}page: Int, ${'$'}perPage: Int, ${'$'}sort: [MediaSort], ${'$'}search: String, ${'$'}genre: String,
               ${'$'}format: MediaFormat, ${'$'}status: MediaStatus, ${'$'}season: MediaSeason, ${'$'}year: Int, ${'$'}adult: Boolean,
               ${'$'}genreIn: [String], ${'$'}tag: String, ${'$'}epsLess: Int, ${'$'}epsMore: Int, ${'$'}minScore: Int) {
          Page(page: ${'$'}page, perPage: ${'$'}perPage) {
            pageInfo { hasNextPage currentPage }
            media(type: ANIME, sort: ${'$'}sort, search: ${'$'}search, genre: ${'$'}genre, format: ${'$'}format, status: ${'$'}status,
                  season: ${'$'}season, seasonYear: ${'$'}year, isAdult: ${'$'}adult, genre_in: ${'$'}genreIn, tag: ${'$'}tag,
                  episodes_lesser: ${'$'}epsLess, episodes_greater: ${'$'}epsMore, averageScore_greater: ${'$'}minScore) { ...M }
          }
        }
        fragment M on Media { $MEDIA_FIELDS }
    """

    const val DETAIL = """
        query (${'$'}id: Int) {
          Media(id: ${'$'}id, type: ANIME) {
            ...M
            tags { name rank isMediaSpoiler }
            startDate { year month day } endDate { year month day } source
            relations { edges { relationType(version: 2) node { ...L } } }
            recommendations(sort: RATING_DESC, perPage: 10) { nodes { mediaRecommendation { ...L } } }
            streamingEpisodes { title thumbnail url site }
            externalLinks { site url type language isDisabled }
          }
        }
        fragment L on Media { $MEDIA_LITE }
        fragment M on Media { $MEDIA_FIELDS }
    """

    /** Everything airing between two moments, soonest first. */
    const val SCHEDULE = """
        query (${'$'}page: Int, ${'$'}from: Int, ${'$'}to: Int) {
          Page(page: ${'$'}page, perPage: 50) {
            pageInfo { hasNextPage currentPage }
            airingSchedules(airingAt_greater: ${'$'}from, airingAt_lesser: ${'$'}to, sort: TIME) {
              id episode airingAt
              media { $MEDIA_LITE countryOfOrigin }
            }
          }
        }
    """
}
