package app.thraize.yume.core.player

/** One subtitle line to show between two moments. [text] has the markup removed; [italic] says the line was in `<i>`. */
data class Cue(val startMs: Long, val endMs: Long, val text: String, val italic: Boolean = false)

private val TIME = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})""")
private val TAG = Regex("""<[^>]*>""")

private fun parseTime(s: String): Long? {
    val m = TIME.matchEntire(s.trim()) ?: return null
    val (h, min, sec, ms) = m.destructured.let { listOf(m.groupValues[1].ifEmpty { "0" }, it.component2(), it.component3(), it.component4()) }
    return h.toLong() * 3_600_000 + min.toLong() * 60_000 + sec.toLong() * 1_000 + ms.padEnd(3, '0').toLong()
}

private fun decode(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&amp;", "&")

/**
 * Reads WebVTT. Cue settings after the times, NOTE/STYLE/REGION blocks, identifiers, a byte-order mark and CRLF line
 * endings are all tolerated; markup tags are dropped. Malformed cues are skipped, never fatal.
 */
fun parseVtt(text: String): List<Cue> {
    val lines = text.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val cues = ArrayList<Cue>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        if ("-->" !in line) { i++; continue }
        val start = parseTime(line.substringBefore("-->"))
        val end = parseTime(line.substringAfter("-->").trim().substringBefore(' '))
        i++
        val body = ArrayList<String>()
        while (i < lines.size && lines[i].isNotBlank()) { body += lines[i]; i++ }
        if (start == null || end == null || end <= start || body.isEmpty()) continue
        val raw = body.joinToString("\n")
        val clean = decode(raw.replace(TAG, "")).trim()
        if (clean.isNotEmpty()) cues += Cue(start, end, clean, italic = raw.trimStart().startsWith("<i>") && raw.trimEnd().endsWith("</i>"))
    }
    return cues.sortedBy { it.startMs }
}

/** The cue to show at [positionMs]: the latest one that has started and not yet ended. Cues must be sorted by start. */
fun activeCue(cues: List<Cue>, positionMs: Long): Cue? {
    if (cues.isEmpty()) return null
    var lo = 0
    var hi = cues.size - 1
    var found = -1
    while (lo <= hi) { // the last cue that starts at or before the position
        val mid = (lo + hi) ushr 1
        if (cues[mid].startMs <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
    }
    var i = found
    while (i >= 0 && i > found - 4) { // a long cue can still be showing under a short one that started later
        if (cues[i].endMs > positionMs) return cues[i]
        i--
    }
    return null
}

private val ASS_TAGS = Regex("""\{[^}]*\}""")

private fun parseAssTime(s: String): Long? {
    val m = Regex("""(\d+):(\d{1,2}):(\d{1,2})[.,](\d{1,3})""").matchEntire(s.trim()) ?: return null
    val (h, min, sec, frac) = m.destructured
    return h.toLong() * 3_600_000 + min.toLong() * 60_000 + sec.toLong() * 1_000 + frac.padEnd(3, '0').toLong()
}

/**
 * Reads Advanced SubStation Alpha (`.ass`), which many releases ship under another name. Only the spoken lines are kept:
 * styling is dropped, and so are drawings and lines placed on the picture (`\pos`, `\move`), which are sign translations.
 */
fun parseAss(text: String): List<Cue> {
    val lines = text.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n').split('\n')
    var format: List<String> = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
    var inEvents = false
    val cues = ArrayList<Cue>()
    for (line in lines) {
        val l = line.trim()
        if (l.startsWith("[")) { inEvents = l.equals("[Events]", ignoreCase = true); continue }
        if (!inEvents) continue
        if (l.startsWith("Format:", ignoreCase = true)) { format = l.substringAfter(':').split(',').map { it.trim().lowercase() }; continue }
        if (!l.startsWith("Dialogue:", ignoreCase = true)) continue
        val parts = l.substringAfter(':').trimStart().split(',', limit = format.size)
        if (parts.size < format.size) continue
        val start = parseAssTime(parts[format.indexOf("start").takeIf { it >= 0 } ?: continue]) ?: continue
        val end = parseAssTime(parts[format.indexOf("end").takeIf { it >= 0 } ?: continue]) ?: continue
        val raw = parts[format.indexOf("text").takeIf { it >= 0 } ?: continue]
        val overrides = ASS_TAGS.findAll(raw).joinToString("") { it.value }
        if (end <= start || "\\pos(" in overrides || "\\move(" in overrides || Regex("""\\p[1-9]""").containsMatchIn(overrides)) continue
        val clean = raw.replace(ASS_TAGS, "").replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ").trim()
        if (clean.isNotEmpty()) cues += Cue(start, end, clean, italic = false)
    }
    return cues.sortedBy { it.startMs }
}

/** Reads whichever subtitle format [text] is in: ASS when it looks like a script, otherwise WebVTT or SRT. */
fun parseSubtitles(text: String): List<Cue> =
    if ("[Script Info]" in text.take(400) || "[Events]" in text) parseAss(text) else parseVtt(text)
