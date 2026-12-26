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

    // 1:1 push transition: desktop slides out at the same speed App Library slides in.
    const val parallax = 1f

    fun desktopOffset(progress: Float, width: Int): Float =
        -width * parallax * progress.coerceIn(0f, 1f)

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

    // In-page App Library top pull-down-to-search (settled grid mode only, excluding top status bar).
    fun canArmPullDownToSearch(
        pageProgress: Float,
        inSubMode: Boolean,
        inTransition: Boolean,
        downY: Float,
        viewportHeight: Int,
        topGuardPx: Float,
        inHeaderZone: Boolean,
        atScrollTop: Boolean
    ): Boolean =
        pageProgress >= 0.99f &&
            !inSubMode &&
            !inTransition &&
            viewportHeight > 0 &&
            downY >= topGuardPx &&
            downY < viewportHeight &&
            (inHeaderZone || atScrollTop)

    // Clear downward vertical intent so horizontal right-swipe close stays unblocked.
    fun isPullDownIntent(dx: Float, dy: Float, slop: Int): Boolean =
        dy > slop && dy > abs(dx) * 1.25f

    // Upward scroll or horizontal drag disarms pull-down for the current touch stream.
    fun cancelsPullDownArm(dx: Float, dy: Float, slop: Int): Boolean =
        dy < -slop || (abs(dx) > slop && abs(dx) >= abs(dy))

    // Smooth rubber-band damping for downward pull distance (rawDownPx >= 0).
    fun pullDownDampedShift(rawDownPx: Float, maxShiftPx: Float): Float {
        if (rawDownPx <= 0f || maxShiftPx <= 0f) return 0f
        val k = maxShiftPx * 1.8f
        return maxShiftPx * (rawDownPx / (rawDownPx + k))
    }

    fun pullDownReadiness(rawDownPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 0f
        return (rawDownPx / thresholdPx).coerceIn(0f, 1f)
    }

    fun shouldTriggerPullDownSearch(
        rawDownPx: Float,
        thresholdPx: Float,
        cancelled: Boolean
    ): Boolean = !cancelled && thresholdPx > 0f && rawDownPx >= thresholdPx

    data class PullDownVisuals(
        val podShiftPx: Float,
        val podScale: Float,
        val podAlpha: Float,
        val capsuleShiftPx: Float,
        val capsuleInnerScale: Float,
        val capsuleGlowAlpha: Float,
        val readiness: Float
    )

    fun pullDownVisualsFromShift(
        shiftPx: Float,
        thresholdPx: Float,
        maxShiftPx: Float
    ): PullDownVisuals {
        val clamped = shiftPx.coerceAtLeast(0f)
        val thresholdShift = pullDownDampedShift(thresholdPx, maxShiftPx).coerceAtLeast(1f)
        val readiness = (clamped / thresholdShift).coerceIn(0f, 1f)
        val eased = smooth(readiness)
        return PullDownVisuals(
            podShiftPx = clamped,
            podScale = 1f - 0.032f * eased,
            podAlpha = 1f - 0.24f * eased,
            capsuleShiftPx = clamped * 0.22f,
            capsuleInnerScale = 1f + 0.045f * eased,
            capsuleGlowAlpha = 0.22f * eased,
            readiness = readiness
        )
    }

    // Seamless handoff from pull-down pre-transition into search open (t: 0 -> 1) and clean reverse on close.
    fun searchGridShift(t: Float, startShiftPx: Float, targetEndShiftPx: Float): Float {
        val clampedT = t.coerceIn(0f, 1f)
        val endShift = maxOf(targetEndShiftPx, startShiftPx + targetEndShiftPx * 0.65f)
        return lerp(startShiftPx, endShift, clampedT)
    }

    fun searchGridScale(t: Float, startScale: Float, endScale: Float = 0.935f): Float =
        lerp(startScale, endScale, t.coerceIn(0f, 1f))

    fun searchGridAlpha(t: Float, startAlpha: Float): Float =
        startAlpha * (1f - smooth(t.coerceIn(0f, 1f) * 1.65f))
}
