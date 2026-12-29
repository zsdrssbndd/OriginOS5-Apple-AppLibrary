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

    // Category folder zoom springs: critically damped (bounce = 0f, zero wobble),
    // ~340ms visual settle matching the iOS App Library folder open & close choreography.
    val folderOpen = HeaderSpring(.30f, 0f)
    val folderClose = HeaderSpring(.28f, 0f)

    data class FolderIconPose(
        val centerX: Float,
        val centerY: Float,
        val size: Float,
        val alpha: Float
    )

    fun folderIconPose(
        startCx: Float,
        startCy: Float,
        startSize: Float,
        endCx: Float,
        endCy: Float,
        endSize: Float,
        t: Float,
        alpha: Float = 1f
    ): FolderIconPose {
        val p = t.coerceIn(0f, 1f)
        return FolderIconPose(
            centerX = lerp(startCx, endCx, p),
            centerY = lerp(startCy, endCy, p),
            size = lerp(startSize, endSize, p),
            alpha = alpha.coerceIn(0f, 1f)
        )
    }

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

    // Fullscreen dark backdrop intensifies smoothly behind the borderless expanded folder.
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

    fun folderTitleScale(t: Float): Float {
        val u = ((t.coerceIn(0f, 1f) - 0.15f) / 0.85f).coerceIn(0f, 1f)
        return lerp(0.92f, 1f, smooth(u))
    }

    fun folderTitleTranslationY(t: Float, maxRisePx: Float): Float {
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
        startAlpha * (1f - smooth(t.coerceIn(0f, 1f) * 1.45f))

    // iOS 27 real-time RenderEffect blur-out / blur-in search transition curves.
    // Pull-down begins a gentle follow-finger pre-blur so the handoff into search has zero jump.
    fun pullDownBlurRadiusPx(readiness: Float, maxPreviewBlurPx: Float): Float {
        if (maxPreviewBlurPx <= 0f) return 0f
        return maxPreviewBlurPx * smooth(readiness.coerceIn(0f, 1f))
    }

    // Smoothly ramps blur radius from startBlurPx up to maxBlurPx as search opens (t: 0 -> 1),
    // and unblurs smoothly back to 0 when closing (startBlurPx = 0f, t: 1 -> 0).
    fun searchBlurRadiusPx(t: Float, startBlurPx: Float, maxBlurPx: Float): Float {
        if (maxBlurPx <= 0f) return 0f
        val p = t.coerceIn(0f, 1f)
        if (p <= 0.001f && startBlurPx <= 0.001f) return 0f
        val start = startBlurPx.coerceIn(0f, maxBlurPx)
        // Ease in rapidly enough so the pods visibly blur before fading out, and unblur clearly on exit.
        val curve = smooth((p * 1.18f).coerceIn(0f, 1f))
        return lerp(start, maxBlurPx, curve)
    }

    // Gentle depth blur on background pod grid during folder zoom open/close (clears at rest and when fully hidden).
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
        cancelSlotWidthPx.coerceAtLeast(0f) * smooth(t.coerceIn(0f, 1f))

    fun searchCancelAlpha(t: Float): Float =
        smooth(((t.coerceIn(0f, 1f) - 0.16f) / 0.84f).coerceIn(0f, 1f))

    fun searchCancelSlidePx(t: Float, maxSlidePx: Float): Float =
        maxSlidePx * (1f - smooth(t.coerceIn(0f, 1f)))

    // Progressive top status-bar frost veil as category pods scroll behind the floating search pill.
    fun scrollUnderTopVeilAlpha(scrollY: Int, fadeRangePx: Float): Float {
        if (scrollY <= 0 || fadeRangePx <= 0f) return 0f
        return smooth((scrollY / fadeRangePx).coerceIn(0f, 1f))
    }

    // Glasmio v0.1.7 recovered QuartzCore Metal AIR maxLuma + chroma-preserving attenuation math
    // (mirrors NativeGlassMaterialFunctions in AGSL for deterministic JVM verification).
    fun glassLuminance(r: Float, g: Float, b: Float): Float =
        0.2126f * r + 0.7152f * g + 0.0722f * b

    fun glassMaxLumaGain(luma: Float, maxLuma: Float): Float =
        (1f - luma.coerceIn(0f, 1f) * (1f - maxLuma.coerceIn(0f, 1f))).coerceIn(0f, 1f)

    fun glassMaxLumaChromaBoost(gain: Float): Float =
        1f + 0.3f * (1f - gain.coerceIn(0f, 1f))

    data class GlassRgb(val r: Float, val g: Float, val b: Float)

    fun applyMaxLumaChroma(r: Float, g: Float, b: Float, maxLuma: Float): GlassRgb {
        val y = glassLuminance(r, g, b)
        val gain = glassMaxLumaGain(y, maxLuma)
        val chroma = glassMaxLumaChromaBoost(gain)
        val gray = gain * y
        return GlassRgb(
            r = (gray + (gain * r - gray) * chroma).coerceIn(0f, 1f),
            g = (gray + (gain * g - gray) * chroma).coerceIn(0f, 1f),
            b = (gray + (gain * b - gray) * chroma).coerceIn(0f, 1f)
        )
    }
}
