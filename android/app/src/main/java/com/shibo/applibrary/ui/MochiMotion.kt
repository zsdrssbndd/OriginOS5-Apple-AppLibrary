/*
 * Copyright 2026 mochi-compose contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Faithfully ported from feice11/mochi-compose (MochiMotionTokens.kt & docs/zh_CN/guide/spring-system.md)
 * to pure Kotlin damped-harmonic spring physics for native Android Views (no Jetpack Compose runtime).
 * See META-INF/mochi-compose/ for attribution.
 */
package com.shibo.applibrary.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mochi spring physics specification with unit mass (m = 1):
 *   omega = 2 * PI / response
 *   stiffness = (2 * PI / response)^2
 *   dampingRatio < 1 -> underdamped (organic overshoot)
 *   dampingRatio == 1 -> critically damped (monotonic from rest, zero wobble)
 *   dampingRatio > 1 -> overdamped
 */
internal data class MochiSpringSpec(
    val response: Float,
    val dampingRatio: Float
) {
    val omega: Float = (2.0 * PI / response.coerceAtLeast(1e-4f)).toFloat()
    val stiffness: Float = omega * omega
}

/**
 * Calibrated Q-elastic Mochi spring token table (adapted from feice11/mochi-compose MochiMotionTokens.kt).
 */
internal object MochiMotionTokens {
    /** 1:1 horizontal home <-> App Library page settle (critically damped, zero edge-expose bounce). */
    val Page = MochiSpringSpec(response = 0.42f, dampingRatio = 1.00f)

    /** Folder open & search open (clearly noticeable Q-elastic overshoot on spatial scale/position). */
    val Present = MochiSpringSpec(response = 0.40f, dampingRatio = 0.72f)

    /** Long-press context menu bloom (lively bubble-like spring pop). */
    val Pop = MochiSpringSpec(response = 0.36f, dampingRatio = 0.64f)

    /** Search capsule morph & UI control shifts. */
    val Control = MochiSpringSpec(response = 0.34f, dampingRatio = 0.70f)

    /** Folder close & search close (critically damped for rock-solid zero-ghosting landing). */
    val Settle = MochiSpringSpec(response = 0.28f, dampingRatio = 1.00f)

    /** Short-distance dismissal & context menu close. */
    val QuickSettle = MochiSpringSpec(response = 0.16f, dampingRatio = 1.00f)

    /** Pull-down cancel bounce & podScrollView bottom overscroll rubber-band rebound. */
    val ElasticRebound = MochiSpringSpec(response = 0.32f, dampingRatio = 0.72f)

    /** Playful spring feedback / tap pulse rebound. */
    val Bounce = MochiSpringSpec(response = 0.34f, dampingRatio = 0.55f)

    /** Tactile elastic press down (silky jelly dip). */
    val PressDown = MochiSpringSpec(response = 0.22f, dampingRatio = 0.52f)

    /** Tactile elastic release rebound (unmistakable Mochi rebound past 1.0f and back). */
    val PressRelease = MochiSpringSpec(response = 0.40f, dampingRatio = 0.48f)
}

/**
 * Exact closed-form analytical damped harmonic oscillator for Mochi spring physics.
 *
 * - Retargeting (`target = ...`, `spring = ...`) preserves exact position and velocity.
 * - Finger drag takeover (`snapTo(value)`) zeroes velocity by default.
 * - Reduce motion (`reduceMotion = true`) snaps cleanly to target with zero velocity.
 */
internal class MochiSpringTrack(
    initial: Float,
    private val positionTolerance: Float = 0.0005f,
    private val velocityTolerance: Float = 0.01f
) {
    var value: Float = initial
        private set
    var velocity: Float = 0f
        private set
    var target: Float = initial
    var spring: MochiSpringSpec = MochiMotionTokens.Control

    val settled: Boolean
        get() = abs(value - target) <= positionTolerance && abs(velocity) <= velocityTolerance

    fun snapTo(value: Float, velocity: Float = 0f) {
        this.value = value
        this.velocity = velocity
        this.target = value
    }

    fun advance(seconds: Float, reduceMotion: Boolean = false) {
        if (reduceMotion) {
            value = target
            velocity = 0f
            return
        }
        val dt = seconds.coerceAtLeast(0f)
        if (dt == 0f) return

        val w = spring.omega
        val z = spring.dampingRatio.coerceAtLeast(0.01f)
        val x = value - target
        val v = velocity

        if (z < 1f - 1e-4f) {
            // Underdamped: natural organic overshoot
            val decay = exp(-z * w * dt)
            val wd = w * sqrt(1f - z * z)
            val c = cos(wd * dt)
            val s = sin(wd * dt)
            val coeff = (v + z * w * x) / wd
            value = target + decay * (x * c + coeff * s)
            velocity = decay * (v * c - (z * w * v + w * w * x) / wd * s)
        } else if (z <= 1f + 1e-4f) {
            // Critically damped: fastest monotonic convergence from rest
            val decay = exp(-w * dt)
            val b = v + w * x
            value = target + decay * (x + b * dt)
            velocity = decay * (v - w * b * dt)
        } else {
            // Overdamped
            val root = w * sqrt(z * z - 1f)
            val r1 = -z * w + root
            val r2 = -z * w - root
            val c1 = (v - r2 * x) / (r1 - r2)
            val c2 = x - c1
            val e1 = exp(r1 * dt)
            val e2 = exp(r2 * dt)
            value = target + c1 * e1 + c2 * e2
            velocity = c1 * r1 * e1 + c2 * r2 * e2
        }

        if (settled) {
            value = target
            velocity = 0f
        }
    }
}
