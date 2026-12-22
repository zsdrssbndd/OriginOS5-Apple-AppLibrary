package com.shibo.applibrary.ui

import android.animation.ValueAnimator
import android.view.Choreographer
import android.view.View
import io.github.neoruaa.glasmio.scaffold.HeaderSpring
import io.github.neoruaa.glasmio.scaffold.HeaderTrack

/** One frame callback per track. Reversals keep the current velocity. */
internal class GlassSpring(
    private val owner: View,
    initial: Float,
    private val render: (Float) -> Unit
) : Choreographer.FrameCallback {
    private val track = HeaderTrack(initial)
    private var pageRelease = false
    private var previous = 0L
    private var end: (() -> Unit)? = null
    var running = false
        private set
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
        track.snap(value)
        if (draw) render(value)
    }

    fun animate(target: Float, spec: HeaderSpring, complete: (() -> Unit)? = null) {
        end = complete
        track.target = target
        track.spring = spec
        if (!ValueAnimator.areAnimatorsEnabled() || track.settled) {
            finish()
        } else if (!running) {
            running = true
            previous = System.nanoTime()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun release(from: Float, velocity: Float, target: Float, complete: () -> Unit) {
        cancel()
        if (LibraryMotion.reachedEdge(from, velocity, target)) {
            snap(target)
            complete()
            return
        }
        pageRelease = true
        track.snap(from, velocity.coerceIn(-5f, 5f))
        animate(target, LibraryMotion.navigation, complete)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (!owner.isAttachedToWindow) {
            // A temporary detach must not leave a half-hidden page on reattach.
            finish()
            return
        }
        val scale = ValueAnimator.getDurationScale()
        if (scale <= 0f) { finish(); return }
        val dt = ((frameTimeNanos - previous) * 1e-9f / scale).coerceIn(0f, .1f)
        previous = frameTimeNanos
        track.advance(dt)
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
