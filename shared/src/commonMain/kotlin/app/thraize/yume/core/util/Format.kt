package app.thraize.yume.core.util

private fun oneDecimal(v: Double): String {
    val tenths = (v * 10).toInt()
    return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

/** 1234 -> "1.2k", 321164 -> "321k", 2_400_000 -> "2.4M" */
fun compactCount(n: Int): String = when {
    n >= 1_000_000 -> oneDecimal(n / 1_000_000.0) + "M"
    n >= 10_000 -> "${n / 1_000}k"
    n >= 1_000 -> oneDecimal(n / 1_000.0) + "k"
    else -> n.toString()
}

/** 9.326 -> "9.3" */
fun ratingText(v: Double): String = oneDecimal(v)

/** 1_500_000 -> "1.5 MB" (decimal units, like the OS storage screens). */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> oneDecimal(bytes / 1_000_000_000.0) + " GB"
    bytes >= 1_000_000L -> "${bytes / 1_000_000} MB"
    bytes >= 1_000L -> "${bytes / 1_000} KB"
    else -> "$bytes B"
}

/** 754_000 -> "12:34", 3_723_000 -> "1:02:03". Negative or unknown values read as "0:00". */
fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val ss = s.toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$ss" else "$m:$ss"
}

/** 1_800_000 -> "30 min left", 4_000_000 -> "1 h 7 min left". */
fun timeLeftText(remainingMs: Long): String {
    val minutes = ((remainingMs.coerceAtLeast(0) + 59_999) / 60_000).toInt()
    return when {
        minutes <= 0 -> "Almost done"
        minutes < 60 -> "$minutes min left"
        else -> "${minutes / 60} h ${minutes % 60} min left".replace(" 0 min", "")
    }
}

/** "in 3d 4h", "in 5h 20m", "in 12m", "now": how long until [epochSeconds], from [nowSeconds]. */
fun countdownText(epochSeconds: Long, nowSeconds: Long): String {
    val s = epochSeconds - nowSeconds
    if (s <= 60) return "now"
    val d = s / 86_400
    val h = (s % 86_400) / 3_600
    val m = (s % 3_600) / 60
    return when {
        d > 0 -> "in ${d}d ${h}h"
        h > 0 -> "in ${h}h ${m}m"
        else -> "in ${m}m"
    }
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** `2022-10-08` -> "Oct 8, 2022". Anything else is returned as it came. */
fun prettyDate(iso: String?): String? {
    val p = iso?.split('-') ?: return null
    val y = p.getOrNull(0)?.toIntOrNull() ?: return iso
    val m = p.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 } ?: return "$y"
    val d = p.getOrNull(2)?.toIntOrNull() ?: return "${MONTHS[m - 1]} $y"
    return "${MONTHS[m - 1]} $d, $y"
}

/** 1440 seconds -> "24 min". */
fun minutesText(seconds: Int?): String? = seconds?.takeIf { it > 0 }?.let { "${(it + 30) / 60} min" }
