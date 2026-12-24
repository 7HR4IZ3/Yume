package app.thraize.yume.data.hls

/** Why a playlist could not be used. */
class HlsException(message: String) : Exception(message)

class HlsKey(val uri: String, val iv: ByteArray?)

class HlsSegment(
    val url: String,
    val duration: Double,
    /** Position in the playlist, 0-based. */
    val index: Int,
    val key: HlsKey?,
    /** The 16-byte IV to decrypt this segment with, or null when it is not encrypted. */
    val iv: ByteArray?,
)

class MediaPlaylist(val targetDuration: Int, val ended: Boolean, val segments: List<HlsSegment>) {
    val duration: Double get() = segments.sumOf { it.duration }
}

/** One quality of a master playlist. [audioGroup] names the audio renditions it plays with, when audio is a separate playlist. */
class HlsVariant(val url: String, val height: Int?, val bandwidth: Long, val audioGroup: String? = null)

/** An audio track kept in its own playlist (`#EXT-X-MEDIA:TYPE=AUDIO`): a language, or a dub. A video-only variant needs one. */
class AudioRendition(val groupId: String, val name: String, val language: String?, val default: Boolean, val url: String)

sealed interface ParsedPlaylist {
    class Media(val playlist: MediaPlaylist) : ParsedPlaylist
    class Master(val variants: List<HlsVariant>, val audio: List<AudioRendition> = emptyList()) : ParsedPlaylist
}

/** [ref] resolved against [base]: absolute, protocol-relative, root-relative and plain relative references. */
fun resolveUrl(base: String, ref: String): String {
    if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(ref)) return ref
    val scheme = base.substringBefore("://", "https")
    if (ref.startsWith("//")) return "$scheme:$ref"
    val withoutQuery = base.substringBefore('?').substringBefore('#')
    val origin = withoutQuery.substringBefore("://") + "://" + withoutQuery.substringAfter("://").substringBefore('/')
    if (ref.startsWith("/")) return origin + ref
    val dir = withoutQuery.substringBeforeLast('/', origin)
    return "${if (dir.length < origin.length) origin else dir}/$ref"
}

private fun ivFromNumber(n: Long): ByteArray {
    val iv = ByteArray(16)
    for (i in 0 until 8) iv[15 - i] = (n shr (8 * i)).toByte()
    return iv
}

private fun parseHex(s: String): ByteArray {
    val h = s.removePrefix("0x").removePrefix("0X").padStart(32, '0')
    return ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

private fun attrs(s: String): Map<String, String> =
    Regex("([A-Z0-9-]+)=(\"([^\"]*)\"|[^,]*)").findAll(s).associate { it.groupValues[1] to (it.groups[3]?.value ?: it.groupValues[2]) }

/**
 * Reads a playlist. A master playlist yields its variants; a media playlist yields its segments.
 *
 * IV rule: an explicit `IV=` wins. Otherwise it is the number in the segment's file name (`segment-5-v1-a1.jpg` is 5),
 * because that is what kwik-style streams are really encrypted with (checked on real segments: the playlist-position
 * rule the HLS spec gives corrupts the first 16 bytes of every segment). A name without a number falls back to the
 * spec rule, MEDIA-SEQUENCE plus position.
 */
fun parsePlaylist(text: String, baseUrl: String): ParsedPlaylist {
    val lines = text.lineSequence().map { it.trim() }.toList()
    if (lines.firstOrNull() != "#EXTM3U") throw HlsException("Not an HLS playlist")

    if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
        val variants = mutableListOf<HlsVariant>()
        val audio = mutableListOf<AudioRendition>()
        var pending: Map<String, String>? = null
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MEDIA:") -> {
                    val a = attrs(line.removePrefix("#EXT-X-MEDIA:"))
                    val uri = a["URI"]
                    if (a["TYPE"] == "AUDIO" && uri != null) {
                        audio += AudioRendition(a["GROUP-ID"].orEmpty(), a["NAME"].orEmpty(), a["LANGUAGE"], a["DEFAULT"] == "YES", resolveUrl(baseUrl, uri))
                    }
                }
                line.startsWith("#EXT-X-STREAM-INF:") -> pending = attrs(line.removePrefix("#EXT-X-STREAM-INF:"))
                line.isNotEmpty() && !line.startsWith("#") && pending != null -> {
                    val a = pending
                    variants += HlsVariant(
                        url = resolveUrl(baseUrl, line),
                        height = a["RESOLUTION"]?.substringAfter('x')?.toIntOrNull(),
                        bandwidth = a["BANDWIDTH"]?.toLongOrNull() ?: 0L,
                        audioGroup = a["AUDIO"],
                    )
                    pending = null
                }
            }
        }
        if (variants.isEmpty()) throw HlsException("Master playlist has no variants")
        return ParsedPlaylist.Master(variants, audio)
    }

    var target = 0
    var mediaSequence = 0L
    var ended = false
    var key: HlsKey? = null
    var pendingDuration = 0.0
    val segments = mutableListOf<HlsSegment>()
    for (line in lines) {
        when {
            line.startsWith("#EXT-X-TARGETDURATION:") -> target = line.substringAfter(':').trim().toIntOrNull() ?: 0
            line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
            line == "#EXT-X-ENDLIST" -> ended = true
            line.startsWith("#EXT-X-KEY:") -> {
                val a = attrs(line.removePrefix("#EXT-X-KEY:"))
                key = when (a["METHOD"]) {
                    null, "NONE" -> null
                    "AES-128" -> HlsKey(resolveUrl(baseUrl, a["URI"] ?: throw HlsException("Key without URI")), a["IV"]?.let(::parseHex))
                    else -> throw HlsException("Unsupported encryption ${a["METHOD"]}")
                }
            }
            line.startsWith("#EXTINF:") -> pendingDuration = line.removePrefix("#EXTINF:").substringBefore(',').toDoubleOrNull() ?: 0.0
            line.isNotEmpty() && !line.startsWith("#") -> {
                val index = segments.size
                val url = resolveUrl(baseUrl, line)
                val k = key
                val iv = if (k == null) null else k.iv
                    ?: Regex("segment-(\\d+)").find(url.substringBefore('?').substringAfterLast('/'))?.groupValues?.get(1)?.toLongOrNull()?.let(::ivFromNumber)
                    ?: ivFromNumber(mediaSequence + index)
                segments += HlsSegment(url, pendingDuration, index, k, iv)
                pendingDuration = 0.0
            }
        }
    }
    if (segments.isEmpty()) throw HlsException("Playlist has no segments")
    return ParsedPlaylist.Media(MediaPlaylist(target, ended, segments))
}

/** The best variant not taller than [maxHeight] (any when null); the tallest one when all are too tall. */
fun pickVariant(variants: List<HlsVariant>, maxHeight: Int? = null): HlsVariant {
    val ranked = variants.sortedWith(compareByDescending<HlsVariant> { it.height ?: 0 }.thenByDescending { it.bandwidth })
    if (maxHeight == null) return ranked.first()
    return ranked.firstOrNull { (it.height ?: 0) <= maxHeight } ?: ranked.last()
}

/** The playlist saved next to the decrypted segments, so a player can open the folder as ordinary HLS with no key. */
fun localPlaylist(playlist: MediaPlaylist, fileNames: List<String>): String = buildString {
    appendLine("#EXTM3U")
    appendLine("#EXT-X-VERSION:3")
    appendLine("#EXT-X-TARGETDURATION:${maxOf(playlist.targetDuration, playlist.segments.maxOfOrNull { kotlin.math.ceil(it.duration).toInt() } ?: 1)}")
    appendLine("#EXT-X-MEDIA-SEQUENCE:0")
    appendLine("#EXT-X-PLAYLIST-TYPE:VOD")
    playlist.segments.forEachIndexed { i, s ->
        appendLine("#EXTINF:${s.duration},")
        appendLine(fileNames[i])
    }
    appendLine("#EXT-X-ENDLIST")
}

/**
 * The audio track to keep with [variant]: from its audio group, the one for [dub] (English) or the original (the default,
 * else Japanese); the first of the group when neither is there. Null when the variant has its audio muxed in.
 */
fun pickAudio(audio: List<AudioRendition>, variant: HlsVariant, dub: Boolean, language: String? = null): AudioRendition? {
    val group = variant.audioGroup ?: return null
    val candidates = audio.filter { it.groupId == group }
    if (candidates.isEmpty()) return null
    val wanted = normalizeLanguage(language) ?: if (dub) "en" else "ja"
    return candidates.firstOrNull { normalizeLanguage(it.language) == wanted }
        ?: candidates.firstOrNull { it.default }
        ?: candidates.first()
}

/** Two-letter form of a language code (`jpn` and `ja-JP` both become `ja`), so the player's code matches a playlist's. */
fun normalizeLanguage(code: String?): String? {
    val c = code?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    val map = mapOf("jpn" to "ja", "eng" to "en", "spa" to "es", "fre" to "fr", "fra" to "fr", "ger" to "de", "deu" to "de", "por" to "pt", "ita" to "it", "rus" to "ru", "kor" to "ko", "chi" to "zh", "zho" to "zh", "fil" to "tl", "ara" to "ar")
    return map[c.substringBefore('-').substringBefore('_')] ?: c.substringBefore('-').substringBefore('_').take(2)
}

/**
 * A master playlist with one quality and one audio track: what is saved with a download (names of local playlists), and what
 * the desktop player is given (web addresses). Without [audio] the sound is part of the video playlist.
 */
fun localMaster(audio: AudioRendition?, variant: HlsVariant, videoName: String, audioName: String?): String = buildString {
    appendLine("#EXTM3U")
    appendLine("#EXT-X-VERSION:4")
    val lang = audio?.language?.let { ",LANGUAGE=\"$it\"" }.orEmpty()
    if (audio != null) appendLine("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio\",NAME=\"${audio.name.replace('"', ' ')}\"$lang,DEFAULT=YES,AUTOSELECT=YES,URI=\"$audioName\"")
    val res = variant.height?.let { ",RESOLUTION=${(it * 16) / 9}x$it" }.orEmpty()
    appendLine("#EXT-X-STREAM-INF:BANDWIDTH=${maxOf(variant.bandwidth, 1L)}$res${if (audio != null) ",AUDIO=\"audio\"" else ""}")
    appendLine(videoName)
}
