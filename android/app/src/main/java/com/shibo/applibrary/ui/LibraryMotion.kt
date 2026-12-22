package com.shibo.applibrary.ui

import io.github.neoruaa.glasmio.scaffold.HeaderSpring
import kotlin.math.abs

/** Glasmio IosNavigationMotion.kt (Apache-2.0) adapted to normalized View coordinates. */
internal object LibraryMotion {
    val navigation = HeaderSpring(.235f, 0f)

    // A new DOWN on the exposed desktop should immediately start a real launcher stream.
    fun canHandOffToHome(target: Float, progress: Float, x: Float, width: Int, slop: Int): Boolean =
        target == 0f && progress <= .5f && x + slop < width * (1f - progress)

    fun atRestPixel(position: Float, target: Float, velocity: Float, width: Int): Boolean =
        width > 0 && abs(position - target) * width <= 1f && (target - position) * velocity >= 0f

    const val parallax = .30f

    fun reachedEdge(position: Float, velocity: Float, target: Float): Boolean =
        (target == 0f && position <= 0f && velocity <= 0f) ||
            (target == 1f && position >= 1f && velocity >= 0f)

    fun reverses(target: Float, dx: Float, dy: Float, slop: Int): Boolean =
        abs(dx) > slop && abs(dx) > 1.2f * abs(dy) && (if (target == 0f) dx < 0 else dx > 0)

    fun lerp(from: Float, to: Float, t: Float) = from + (to - from) * t

    fun folderDuration(from: Float, to: Float) = (260 * abs(to - from)).toLong()

    fun drag(start: Float, deltaX: Float, width: Int): Float =
        (start - deltaX / width.coerceAtLeast(1)).coerceIn(0f, 1f)

    // A deliberate reversal wins over a stale distance threshold. Velocity is in pages/s.
    fun destination(p: Float, velocity: Float, origin: Float, cancelled: Boolean): Float {
        if (cancelled) return origin
        val projected = p + velocity.coerceIn(-4f, 4f) * .16f
        val threshold = if (origin == 0f) .36f else .64f
        return when {
            velocity > 1.25f -> 1f
            velocity < -1.25f -> 0f
            projected >= threshold -> 1f
            else -> 0f
        }
    }

    fun smooth(progress: Float): Float {
        val t = progress.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
