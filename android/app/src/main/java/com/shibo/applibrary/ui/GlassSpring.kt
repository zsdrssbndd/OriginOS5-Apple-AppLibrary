package com.shibo.applibrary.ui

import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import android.view.Choreographer
import android.view.View

/**
 * One Choreographer frame callback per spring track powered by Mochi spring physics.
 *
 * - Mid-flight retargeting preserves exact position and velocity.
 * - `snap()` zeroes velocity when a finger takes over dragging.
 * - Respects system reduce-motion (`ANIMATOR_DURATION_SCALE == 0f` or animators disabled).
 */
internal class GlassSpring(
    private val owner: View,
    initial: Float,
    private val render: (Float) -> Unit
) : Choreographer.FrameCallback {
    companion object {
        fun isReduceMotionEnabled(context: Context): Boolean {
            if (!ValueAnimator.areAnimatorsEnabled() || ValueAnimator.getDurationScale() <= 0f) {
                return true
            }
            return runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) <= 0f
            }.getOrDefault(false)
        }
    }

    private val track = MochiSpringTrack(initial)
    private var pageRelease = false
    private var previous = 0L
    private var end: (() -> Unit)? = null

    var running = false
        private set
    val value get() = track.value
    val target get() = track.target
    val velocity get() = track.velocity

    fun cancel() {
        if (running) Choreographer.getInstance().removeFrameCallback(this)
        running = false
        pageRelease = false
        end = null
        previous = 0L
    }

    fun snap(value: Float, draw: Boolean = true) {
        cancel()
        track.snapTo(value, velocity = 0f)
        if (draw) render(value)
    }

    fun animate(target: Float, spec: MochiSpringSpec, complete: (() -> Unit)? = null) {
        end = complete
        track.target = target
        track.spring = spec
        if (isReduceMotionEnabled(owner.context) || track.settled) {
            finish()
        } else if (!running) {
            running = true
            previous = System.nanoTime()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /**
     * Velocity-preserving handoff from finger drag into spring settle.
     * For page navigation (`pageEdgeClamp = true`), clamps velocity to +/-5 pages/s and exits
     * cleanly once the page hits its screen edge without exposing off-screen margins.
     */
    fun release(
        from: Float,
        velocity: Float,
        target: Float,
        spec: MochiSpringSpec = LibraryMotion.navigation,
        pageEdgeClamp: Boolean = true,
        complete: (() -> Unit)? = null
    ) {
        cancel()
        if (pageEdgeClamp && LibraryMotion.reachedEdge(from, velocity, target)) {
            snap(target)
            complete?.invoke()
            return
        }
        pageRelease = pageEdgeClamp
        val clampedVel = if (pageEdgeClamp) velocity.coerceIn(-5f, 5f) else velocity.coerceIn(-6000f, 6000f)
        track.snapTo(from, clampedVel)
        animate(target, spec, complete)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (!owner.isAttachedToWindow) {
            // A temporary detach must not leave a half-hidden page on reattach.
            finish()
            return
        }
        val scale = ValueAnimator.getDurationScale()
        if (scale <= 0f || isReduceMotionEnabled(owner.context)) {
            finish()
            return
        }
        val dt = ((frameTimeNanos - previous) * 1e-9f / scale).coerceIn(0f, .1f)
        previous = frameTimeNanos
        track.advance(dt, reduceMotion = false)
        // A page is clamped at the edge. Do not intercept input during an invisible overshoot.
        if (track.settled || pageRelease && (
                LibraryMotion.reachedEdge(track.value, track.velocity, track.target) ||
                LibraryMotion.atRestPixel(track.value, track.target, track.velocity, owner.width)
            )) {
            finish()
            return
        }
        render(track.value)
        if (running) Choreographer.getInstance().postFrameCallback(this)
    }

    private fun finish() {
        val callback = end
        snap(track.target)
        callback?.invoke()
    }
}
