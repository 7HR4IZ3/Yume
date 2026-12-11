package app.thraize.yume.core.config

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * How long a stored answer from AniList is reused before it is asked again. Pull to refresh ignores them all.
 * They are "how often to even ask": AniList allows 30 requests a minute, and every screen shares that budget.
 */
object CacheTtl {
    /** Home rows and browse pages. */
    val LIST = 15.minutes

    /** Search results. */
    val SEARCH = 10.minutes

    /** A title's description, tags, relations and links: rarely changes. */
    val DETAIL = 2.hours

    /** The airing schedule: times shift a little, and it is what "Expected today" reads. */
    val SCHEDULE = 20.minutes
}

object YumeConfig {
    /** An honest, non-spoofed User-Agent on every request. */
    const val USER_AGENT = "Yume/0.1.0 (app.thraize.yume)"

    const val ANILIST_API = "https://graphql.anilist.co"

    /**
     * Miruro, the source ani-cli scrapes. It serves what anonymous visitors can see; review its terms and the licensing of
     * what it carries before any public build, as with any unofficial source.
     */
    const val MIRURO_BASE = "https://miruro.cx"
    const val MIRURO_INTERVAL_MS = 800L

    /** AniList allows 30 requests a minute (it can be degraded to fewer). */
    const val ANILIST_INTERVAL_MS = 2_200L

    const val MAX_RETRIES = 2

    /** Per-request timeouts, so one slow call never stalls a screen. */
    const val BROWSE_TIMEOUT_MS = 12_000L
    const val DETAIL_TIMEOUT_MS = 15_000L

    /** Watching past this fraction of an episode counts it as watched. */
    const val WATCHED_FRACTION = 0.9

    /** Resuming within this many ms of the start (or the end) just starts over. */
    const val RESUME_MIN_MS = 15_000L
}
