package app.thraize.yume.core.storage

import okio.Path

/** Turns a saved file into a URL a player can open. */
fun interface MediaUrlProvider {
    suspend fun urlFor(file: Path): String
}

/** Plain `file://` URLs: right for players that open local files, and for tests. */
object FileUrls : MediaUrlProvider {
    override suspend fun urlFor(file: Path): String = fileUrl(file)
}
