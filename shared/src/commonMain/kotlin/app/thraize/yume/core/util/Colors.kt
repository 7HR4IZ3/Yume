package app.thraize.yume.core.util

import androidx.compose.ui.graphics.Color

/** AniList's `#RRGGBB` cover colors. Null for anything that is not one. */
fun parseHexColor(hex: String?): Color? {
    val h = hex?.trim()?.removePrefix("#") ?: return null
    if (h.length != 6) return null
    val v = h.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or v)
}
