package app.thraize.yume.core.storage

import okio.Path

private const val SAFE = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~/"

/** `file://` URL for [path], percent-encoded: iOS's data folder is "Application Support", and NSURL rejects a bare space. */
fun fileUrl(path: Path): String = buildString {
    append("file://")
    for (b in path.toString().encodeToByteArray()) {
        val c = b.toInt().toChar()
        if (b >= 0 && c in SAFE) append(c) else append('%').append((b.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0'))
    }
}

/** The file path inside a [fileUrl] (or any `file://` URL), decoded. */
fun pathOfFileUrl(url: String): String {
    val raw = url.removePrefix("file://")
    val out = ArrayList<Byte>(raw.length)
    var i = 0
    val bytes = raw.encodeToByteArray()
    while (i < bytes.size) {
        if (bytes[i] == '%'.code.toByte() && i + 2 < bytes.size) {
            val h = raw.substring(i + 1, i + 3).toIntOrNull(16)
            if (h != null) { out += h.toByte(); i += 3; continue }
        }
        out += bytes[i]; i++
    }
    return out.toByteArray().decodeToString()
}
