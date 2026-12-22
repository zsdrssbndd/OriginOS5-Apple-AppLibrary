// Copyright 2026 NEORUAA. Licensed under Apache-2.0.
// Adapted from Glasmio 53cd0dd4, HeaderMotion.kt. Plain state for the View host,
// no Compose snapshot runtime, no pulse channels. See META-INF/glasmio/.
package io.github.neoruaa.glasmio.scaffold

import kotlin.math.*

/** SwiftUI Spring(duration:bounce:) expressed in seconds and logical units. */
internal data class HeaderSpring(val duration: Float, val bounce: Float) {
    val omega = (2.0 * PI / duration).toFloat()
    val damping = if (bounce >= 0f) 1f - bounce else 1f / (1f + bounce)
}

internal object HeaderSprings {
    val geometry = HeaderSpring(.416f, .25f)
    val interactive = HeaderSpring(.2f, 0f)
    val returning = HeaderSpring(.5f, .166f)
}

/** Exact damped oscillator integration; retargeting preserves both position and velocity. */
internal class HeaderTrack(
    initial: Float,
    private val positionTolerance: Float = .001f,
    private val velocityTolerance: Float = .015f,
) {
    var value = initial
        private set
    var velocity = 0f
        private set
    var target = initial
    var spring = HeaderSprings.geometry
    var delay = 0f
    val settled get() = abs(value - target) < positionTolerance && abs(velocity) < velocityTolerance && delay <= 0f

    fun snap(value: Float, velocity: Float = 0f) {
        this.value = value
        this.velocity = velocity
        target = value
        delay = 0f
    }

    fun advance(seconds: Float, reduceMotion: Boolean = false) {
        val dt = (seconds - delay.coerceAtLeast(0f)).coerceAtLeast(0f)
        delay = (delay - seconds).coerceAtLeast(0f)
        if (dt == 0f) return
        val w = spring.omega
        val z = if (reduceMotion) 1f else spring.damping
        val x = value - target
        val v = velocity
        val decay = exp(-z * w * dt)
        if (z < 1f) {
            val wd = w * sqrt(1f - z * z)
            val c = cos(wd * dt)
            val s = sin(wd * dt)
            value = target + decay * (x * c + (v + z * w * x) / wd * s)
            velocity = decay * (v * c - (z * w * v + w * w * x) / wd * s)
        } else {
            val b = v + w * x
            value = target + decay * (x + b * dt)
            velocity = decay * (v - w * b * dt)
        }
        if (settled) { value = target; velocity = 0f }
    }
}
