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
    private var previous = 0L
    private var end: (() -> Unit)? = null
    var running = false
        private set
    val target get() = track.target
    val velocity get() = track.velocity

    fun cancel() {
        if (running) Choreographer.getInstance().removeFrameCallback(this)
        running = false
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
        track.snap(from, velocity.coerceIn(-5f, 5f))
        animate(target, LibraryMotion.navigation, complete)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (!owner.isAttachedToWindow) {
            cancel()
            return
        }
        val scale = ValueAnimator.getDurationScale()
        if (scale <= 0f) { finish(); return }
        val dt = ((frameTimeNanos - previous) * 1e-9f / scale).coerceIn(0f, .1f)
        previous = frameTimeNanos
        track.advance(dt)
        if (track.settled) { finish(); return }
        render(track.value)
        if (running) Choreographer.getInstance().postFrameCallback(this)
    }

    private fun finish() {
        val callback = end
        snap(track.target)
        callback?.invoke()
    }
}
