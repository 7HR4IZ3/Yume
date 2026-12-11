package app.thraize.yume.core.player

import app.thraize.yume.domain.SkipKind
import app.thraize.yume.domain.SkipTime

enum class TapZone { Back, Center, Forward }

/** A tap on the left 40% seeks back, the right 40% forward, the middle 20% is neutral. */
fun tapZone(x: Float, width: Float): TapZone = when {
    width <= 0f -> TapZone.Center
    x < width * 0.4f -> TapZone.Back
    x > width * 0.6f -> TapZone.Forward
    else -> TapZone.Center
}

/** [positionMs] moved by [deltaMs], kept inside the episode. */
fun seekTarget(positionMs: Long, deltaMs: Long, durationMs: Long): Long {
    val max = if (durationMs > 0) durationMs else Long.MAX_VALUE
    return (positionMs + deltaMs).coerceIn(0L, max)
}

/**
 * The skip to offer at [positionSec]: the stretch it falls in, if skipping is on for its kind. It is offered a moment
 * after the stretch starts and until just before it ends, so the button does not flash at the very edge.
 */
fun activeSkip(skips: List<SkipTime>, positionSec: Double, intro: Boolean, outro: Boolean): SkipTime? =
    skips.firstOrNull { s ->
        val enabled = when (s.kind) { SkipKind.Intro -> intro; SkipKind.Outro -> outro; SkipKind.Recap -> intro; SkipKind.Other -> false }
        enabled && positionSec >= s.startSec - 1.0 && positionSec < s.endSec - 1.0
    }

fun SkipKind.buttonLabel(): String = when (this) {
    SkipKind.Intro -> "Skip intro"
    SkipKind.Outro -> "Skip outro"
    SkipKind.Recap -> "Skip recap"
    SkipKind.Other -> "Skip"
}

/** Progress is written at most this often while playing, and always when leaving. */
const val PROGRESS_SAVE_INTERVAL_MS = 5_000L

fun shouldSaveProgress(lastSavedPositionMs: Long, positionMs: Long): Boolean =
    kotlin.math.abs(positionMs - lastSavedPositionMs) >= PROGRESS_SAVE_INTERVAL_MS

/** The episode after [current] in [available], or null at the end. */
fun nextEpisode(current: Int, available: List<Int>): Int? = available.filter { it > current }.minOrNull()

/** The speed after [current] in the usual ladder, wrapping round. */
fun nextSpeed(current: Float, ladder: List<Float>): Float {
    val i = ladder.indexOfFirst { it > current + 0.001f }
    return if (i < 0) ladder.first() else ladder[i]
}
