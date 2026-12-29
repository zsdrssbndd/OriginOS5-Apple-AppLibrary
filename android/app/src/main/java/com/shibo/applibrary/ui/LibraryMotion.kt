package com.shibo.applibrary.ui

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Unified motion choreography, Mochi spring token assignments, category pod geometry,
 * and optical math helpers shared between Android Views and deterministic JVM checks.
 */
internal object LibraryMotion {
    // Calibrated Q-elastic Mochi spring physics tokens (feice11/mochi-compose)
    val navigation: MochiSpringSpec = MochiMotionTokens.Page             // 0.42s, damping 1.00 (zero seam gap)
    val folderOpen: MochiSpringSpec = MochiMotionTokens.Present          // 0.40s, damping 0.72 (Q-elastic overshoot)
    val folderClose: MochiSpringSpec = MochiMotionTokens.Settle          // 0.28s, damping 1.00 (zero ghosting)
    val searchOpen: MochiSpringSpec = MochiMotionTokens.Present          // 0.40s, damping 0.72
    val searchClose: MochiSpringSpec = MochiMotionTokens.Settle          // 0.28s, damping 1.00
    val menuOpen: MochiSpringSpec = MochiMotionTokens.Pop                // 0.36s, damping 0.64 (lively bubble pop)
    val menuClose: MochiSpringSpec = MochiMotionTokens.QuickSettle       // 0.16s, damping 1.00
    val control: MochiSpringSpec = MochiMotionTokens.Control             // 0.34s, damping 0.70
    val pullDownReturn: MochiSpringSpec = MochiMotionTokens.ElasticRebound   // 0.32s, damping 0.72 (bouncy rebound)
    val overscrollReturn: MochiSpringSpec = MochiMotionTokens.ElasticRebound // 0.32s, damping 0.72 (bouncy rebound)

    // Sleeker concentric category pod corner geometry (~16.4% of pod width, clamped 24dp-26dp)
    // Pairs concentrically with innerPad (~8.8%) + innerIconCorner (22.5% of icon size).
    const val podCornerRatio = 0.164f
    const val podCornerMinDp = 24f
    const val podCornerMaxDp = 26f
    const val podInnerPadRatio = 0.078f
    const val podCellGapRatio = 0.068f
    const val iosIconCornerRatio = 0.225f

    fun podCornerRadiusDp(podSizePx: Int, density: Float): Float {
        if (podSizePx <= 0 || density <= 0f) return podCornerMinDp
        return (podSizePx * podCornerRatio / density).coerceIn(podCornerMinDp, podCornerMaxDp)
    }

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

    data class FolderIconPose(
        val centerX: Float,
        val centerY: Float,
        val size: Float,
        val alpha: Float
    )

    /**
     * Spatial icon pose keeps `t` unclamped so Mochi's underdamped `Present` spring can express
     * its subtle organic overshoot on open, while strictly clamping `alpha` and non-negative `size`.
     */
    fun folderIconPose(
        startCx: Float,
        startCy: Float,
        startSize: Float,
        endCx: Float,
        endCy: Float,
        endSize: Float,
        t: Float,
        alpha: Float = 1f
    ): FolderIconPose = FolderIconPose(
        centerX = lerp(startCx, endCx, t),
        centerY = lerp(startCy, endCy, t),
        size = lerp(startSize, endSize, t).coerceAtLeast(0f),
        alpha = alpha.coerceIn(0f, 1f)
    )

    // Background App Library grid recedes subtly into depth (1.0 -> 0.89) and fades out cleanly in the first ~54%.
    const val folderGridMinScale = 0.89f

    fun folderGridScale(t: Float): Float {
        val u = (t.coerceIn(0f, 1f) / 0.72f).coerceIn(0f, 1f)
        return lerp(1f, folderGridMinScale, u)
    }

    fun folderGridAlpha(t: Float): Float {
        val u = (t.coerceIn(0f, 1f) / 0.54f).coerceIn(0f, 1f)
        return 1f - smooth(u)
    }

    // Fullscreen backdrop intensifies smoothly behind the borderless expanded folder (strictly clamped).
    fun folderBackdropAlpha(t: Float): Float = smooth(t.coerceIn(0f, 1f))

    // Staged opacity with continuous mid-flight reversal anchoring (zero alpha jump on direction change).
    fun folderStagedAlpha(
        t: Float,
        closing: Boolean,
        openStart: Float,
        openEnd: Float,
        closeEnd: Float,
        closeStart: Float = 1f,
        anchorT: Float = if (closing) closeStart else 0f,
        anchorAlpha: Float = if (closing) 1f else 0f
    ): Float {
        val p = t.coerceIn(0f, 1f)
        return if (!closing) {
            if (anchorT <= openStart && anchorAlpha <= 0f) {
                val u = ((p - openStart) / (openEnd - openStart).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
                smooth(u)
            } else {
                val startT = if (anchorAlpha <= 0f) maxOf(anchorT, openStart) else anchorT
                val endT = maxOf(openEnd, (startT + 0.18f).coerceAtMost(1f))
                val u = ((p - startT) / (endT - startT).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
                lerp(anchorAlpha.coerceIn(0f, 1f), 1f, smooth(u))
            }
        } else {
            if (anchorT >= closeStart && anchorAlpha >= 1f) {
                val u = ((p - closeEnd) / (closeStart - closeEnd).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
                smooth(u)
            } else {
                if (anchorAlpha <= 0f) return 0f
                val span = (closeStart - closeEnd).coerceAtLeast(0.15f)
                val endT = (anchorT - span).coerceAtLeast(0f)
                if (anchorT <= endT) return 0f
                val u = ((p - endT) / (anchorT - endT).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
                lerp(0f, anchorAlpha.coerceIn(0f, 1f), smooth(u))
            }
        }
    }

    // Icon labels stay hidden during early rapid flight (t < 0.38), fade in 0.38 -> 0.85;
    // on close, fade out first (1.0 -> 0.65) so shrinking icons don't show jittery text.
    fun folderLabelAlpha(
        t: Float,
        closing: Boolean,
        anchorT: Float = if (closing) 1f else 0f,
        anchorAlpha: Float = if (closing) 1f else 0f
    ): Float = folderStagedAlpha(
        t = t,
        closing = closing,
        openStart = 0.38f,
        openEnd = 0.85f,
        closeEnd = 0.65f,
        closeStart = 1f,
        anchorT = anchorT,
        anchorAlpha = anchorAlpha
    )

    // Large category title fades in & subtly rises/scales during mid-to-late open (0.25 -> 0.85),
    // fades out early during close (1.0 -> 0.55).
    fun folderTitleAlpha(
        t: Float,
        closing: Boolean,
        anchorT: Float = if (closing) 1f else 0f,
        anchorAlpha: Float = if (closing) 1f else 0f
    ): Float = folderStagedAlpha(
        t = t,
        closing = closing,
        openStart = 0.25f,
        openEnd = 0.85f,
        closeEnd = 0.55f,
        closeStart = 1f,
        anchorT = anchorT,
        anchorAlpha = anchorAlpha
    )

    /** Spatial title scale preserves subtle Mochi `Present` overshoot above t = 1f. */
    fun folderTitleScale(t: Float): Float {
        if (t > 1f) return 1f + (t - 1f) * 0.12f
        val u = ((t.coerceIn(0f, 1f) - 0.15f) / 0.85f).coerceIn(0f, 1f)
        return lerp(0.92f, 1f, smooth(u))
    }

    /** Spatial title rise preserves subtle Mochi `Present` overshoot above t = 1f. */
    fun folderTitleTranslationY(t: Float, maxRisePx: Float): Float {
        if (t > 1f) return -maxRisePx * (t - 1f) * 0.45f
        val u = ((t.coerceIn(0f, 1f) - 0.15f) / 0.85f).coerceIn(0f, 1f)
        return maxRisePx * (1f - smooth(u))
    }

    // Overflow icons (index >= 7) emerge quickly from the 2x2 mini cluster during open (0.05 -> 0.42),
    // and fade out early during close (0.85 -> 0.25).
    fun folderOverflowAlpha(
        t: Float,
        closing: Boolean,
        anchorT: Float = if (closing) 0.85f else 0f,
        anchorAlpha: Float = if (closing) 1f else 0f
    ): Float = folderStagedAlpha(
        t = t,
        closing = closing,
        openStart = 0.05f,
        openEnd = 0.42f,
        closeEnd = 0.25f,
        closeStart = 0.85f,
        anchorT = anchorT,
        anchorAlpha = anchorAlpha
    )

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

    // Smooth Mochi rubber-band damping for bottom overscroll excess distance.
    fun overscrollDampedShift(rawExcessPx: Float, maxShiftPx: Float): Float {
        if (rawExcessPx <= 0f || maxShiftPx <= 0f) return 0f
        val k = maxShiftPx * 2.1f
        return maxShiftPx * (rawExcessPx / (rawExcessPx + k))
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
    // Spatial shift & scale keep `t` unclamped for organic Mochi spring overshoot; alpha/blur stay clamped.
    fun searchGridShift(t: Float, startShiftPx: Float, targetEndShiftPx: Float): Float {
        val endShift = maxOf(targetEndShiftPx, startShiftPx + targetEndShiftPx * 0.65f)
        return lerp(startShiftPx, endShift, t)
    }

    fun searchGridScale(t: Float, startScale: Float, endScale: Float = 0.935f): Float =
        lerp(startScale, endScale, t).coerceAtLeast(0.5f)

    fun searchGridAlpha(t: Float, startAlpha: Float): Float =
        (startAlpha * (1f - smooth(t.coerceIn(0f, 1f) * 1.45f))).coerceIn(0f, 1f)

    // Real-time RenderEffect blur-out / blur-in search transition curves (strictly clamped >= 0).
    fun pullDownBlurRadiusPx(readiness: Float, maxPreviewBlurPx: Float): Float {
        if (maxPreviewBlurPx <= 0f) return 0f
        return maxPreviewBlurPx * smooth(readiness.coerceIn(0f, 1f))
    }

    fun searchBlurRadiusPx(t: Float, startBlurPx: Float, maxBlurPx: Float): Float {
        if (maxBlurPx <= 0f) return 0f
        val p = t.coerceIn(0f, 1f)
        if (p <= 0.001f && startBlurPx <= 0.001f) return 0f
        val start = startBlurPx.coerceIn(0f, maxBlurPx)
        val curve = smooth((p * 1.18f).coerceIn(0f, 1f))
        return lerp(start, maxBlurPx, curve)
    }

    // Gentle depth blur on background pod grid during folder zoom open/close (clears at rest and when hidden).
    fun folderGridBlurRadiusPx(t: Float, maxBlurPx: Float): Float {
        if (maxBlurPx <= 0f) return 0f
        val p = t.coerceIn(0f, 1f)
        if (p <= 0.001f || folderGridAlpha(p) <= 0.001f) return 0f
        val u = (p / 0.54f).coerceIn(0f, 1f)
        return maxBlurPx * smooth(u)
    }

    // Search capsule morph: active pill narrows smoothly from full width (inset = 0 at t = 0)
    // to narrowed width (inset = cancelSlotWidthPx at t = 1) while borderless white "取消" slides in.
    fun searchCapsuleInsetRightPx(t: Float, cancelSlotWidthPx: Float): Float =
        (cancelSlotWidthPx.coerceAtLeast(0f) * smooth(t.coerceIn(0f, 1f))).coerceAtLeast(0f)

    fun searchCancelAlpha(t: Float): Float =
        smooth(((t.coerceIn(0f, 1f) - 0.16f) / 0.84f).coerceIn(0f, 1f))

    fun searchCancelSlidePx(t: Float, maxSlidePx: Float): Float {
        if (t > 1f) return -maxSlidePx * (t - 1f) * 0.4f
        return maxSlidePx * (1f - smooth(t.coerceIn(0f, 1f)))
    }

    // Progressive top status-bar frost veil as category pods scroll behind the floating search pill.
    fun scrollUnderTopVeilAlpha(scrollY: Int, fadeRangePx: Float): Float {
        if (scrollY <= 0 || fadeRangePx <= 0f) return 0f
        return smooth((scrollY / fadeRangePx).coerceIn(0f, 1f))
    }

    // --- Kyant0/AndroidLiquidGlass deterministic optical math helpers (for JVM verification) ---

    /** Exact Kyant0 circleMap(x) = 1.0 - sqrt(1.0 - x * x). */
    fun kyantCircleMap(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return 1f - sqrt((1f - c * c).coerceAtLeast(0f))
    }

    data class GlassRgb(val r: Float, val g: Float, val b: Float)

    /** Exact Kyant0 ColorFilter.kt vibrancy colorControlsColorFilter(brightness, contrast, saturation). */
    fun applyKyantVibrancy(
        r: Float,
        g: Float,
        b: Float,
        saturation: Float = 1.5f,
        contrast: Float = 1f,
        brightness: Float = 0f
    ): GlassRgb {
        val invSat = 1f - saturation
        val rw = 0.213f * invSat
        val gw = 0.715f * invSat
        val bw = 0.072f * invSat
        val t = 0.5f - contrast * 0.5f + brightness
        val sr = r * (rw + saturation) + g * gw + b * bw
        val sg = r * rw + g * (gw + saturation) + b * bw
        val sb = r * rw + g * gw + b * (bw + saturation)
        return GlassRgb(
            r = (sr * contrast + t).coerceIn(0f, 1f),
            g = (sg * contrast + t).coerceIn(0f, 1f),
            b = (sb * contrast + t).coerceIn(0f, 1f)
        )
    }

    fun glassLuminance(r: Float, g: Float, b: Float): Float =
        0.2126f * r + 0.7152f * g + 0.0722f * b
}
