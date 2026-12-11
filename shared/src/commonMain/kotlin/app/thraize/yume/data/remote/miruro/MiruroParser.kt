package app.thraize.yume.data.remote.miruro

import app.thraize.yume.core.network.YumeJson
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Reads Miruro's pages. Pure functions over HTML, so they are tested with saved pages. */
object MiruroParser {
    fun parseSearch(html: String): List<MiruroShow> {
        val items = JsState.literalAfter(html, "items:") as? JsonArray ?: return emptyList()
        return YumeJson.decodeFromJsonElement(ListSerializer(MiruroShow.serializer()), items)
    }

    /**
     * The episode list of a watch page, with titles, thumbnails and air dates. A page that does not carry the rich list
     * falls back to the bare numbers, the way ani-cli reads them.
     */
    fun parseEpisodes(html: String): List<MiruroEpisode> {
        val state = runCatching { JsState.evaluate(html, "airDate:") }.getOrNull()
        val list = state?.let { findEpisodeArray(it) }
        if (list != null) {
            return YumeJson.decodeFromJsonElement(ListSerializer(MiruroEpisode.serializer()), list)
                .distinctBy { it.number }
                .sortedBy { it.number }
        }
        return Regex("""[,{;]number:(\d+(?:\.\d+)?)|[.]number=(\d+(?:\.\d+)?)""").findAll(html)
            .mapNotNull { (it.groupValues[1].ifEmpty { it.groupValues[2] }).toDoubleOrNull() }
            .distinct().sorted().map { MiruroEpisode(number = it) }.toList()
    }

    /** The tracks (sources) of the episode a watch page was loaded for. */
    fun parseWatch(html: String): MiruroWatch {
        val state = JsState.evaluate(html, "tracks:[") ?: throw JsParseException("No sources on this page")
        val node = findObjectWith(state, "tracks") ?: throw JsParseException("No sources on this page")
        return YumeJson.decodeFromJsonElement(MiruroWatch.serializer(), node)
    }

    private fun findEpisodeArray(e: JsonElement): JsonArray? = when (e) {
        is JsonArray -> if (e.isNotEmpty() && (e[0] as? JsonObject)?.let { "airDate" in it && "number" in it } == true) e
        else e.firstNotNullOfOrNull { findEpisodeArray(it) }
        is JsonObject -> e.values.firstNotNullOfOrNull { findEpisodeArray(it) }
        else -> null
    }

    private fun findObjectWith(e: JsonElement, key: String): JsonObject? = when (e) {
        is JsonObject -> if (key in e) e else e.values.firstNotNullOfOrNull { findObjectWith(it, key) }
        is JsonArray -> e.firstNotNullOfOrNull { findObjectWith(it, key) }
        else -> null
    }
}
