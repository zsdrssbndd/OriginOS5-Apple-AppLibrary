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
 * Adapted from feice11/mochi-compose (MochiPressRhythm.kt) for native Android Views.
 * See META-INF/mochi-compose/ for attribution.
 */
package com.shibo.applibrary.ui

import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

/**
 * Mochi touch press rhythm for native Android Views:
 *
 * - Outside scroll containers (`inScrollContainer = false`): immediate `PressDown` on ACTION_DOWN,
 *   immediate `PressRelease` on ACTION_UP / ACTION_CANCEL.
 * - Inside scroll containers (`inScrollContainer = true`, e.g. pods & icons inside `podScrollView`):
 *   - Delays press-down scale & glass touch highlight by [PRESS_DELAY_MILLIS] (90ms) so vertical
 *     scrolling never makes cards flash or dip.
 *   - Cancels cleanly if finger moves past `touchSlop` or parent scroll/page drag intercepts.
 *   - On a fast tap (ACTION_UP before 90ms without moving past `touchSlop`), plays a complete
 *     [TAP_PULSE_MILLIS] (90ms) elastic press pulse + `PressRelease` spring rebound concurrently
 *     with the click action.
 */
internal object MochiPressRhythm {

    const val PRESS_DELAY_MILLIS: Long = 90L
    const val TAP_PULSE_MILLIS: Long = 90L

    fun attach(
        view: View,
        pressedScale: Float = 0.90f,
        inScrollContainer: Boolean = false
    ) {
        val touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
        val glassView = view as? LiquidGlassFrameLayout
        if (inScrollContainer && glassView != null) {
            glassView.deferTouchHighlight = true
        }

        val motion = GlassSpring(view, 1f) { scale ->
            view.scaleX = scale
            view.scaleY = scale
            glassView?.invalidate()
        }

        var downRawX = 0f
        var downRawY = 0f
        var lastLocalX = 0f
        var lastLocalY = 0f
        var movedPastSlop = false
        var pressed = false
        var pointerActive = false

        fun activatePress(x: Float, y: Float) {
            pressed = true
            if (GlassSpring.isReduceMotionEnabled(view.context)) {
                motion.snap(1f)
            } else {
                motion.animate(pressedScale, MochiMotionTokens.PressDown)
            }
            glassView?.updateTouchHighlight(x, y, 1f)
        }

        fun releasePress() {
            pressed = false
            if (GlassSpring.isReduceMotionEnabled(view.context)) {
                motion.snap(1f)
            } else {
                motion.animate(1f, MochiMotionTokens.PressRelease)
            }
            glassView?.updateTouchHighlight(lastLocalX, lastLocalY, 0f)
        }

        val delayedPressRunnable = Runnable {
            if (pointerActive && !movedPastSlop && !pressed) {
                activatePress(lastLocalX, lastLocalY)
            }
        }

        val tapPulseReleaseRunnable = Runnable {
            if (pressed && !pointerActive) {
                releasePress()
            }
        }

        fun cancelPendingRunnables() {
            view.removeCallbacks(delayedPressRunnable)
            view.removeCallbacks(tapPulseReleaseRunnable)
        }

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelPendingRunnables()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    lastLocalX = event.x
                    lastLocalY = event.y
                    movedPastSlop = false
                    pointerActive = true
                    if (!inScrollContainer) {
                        activatePress(lastLocalX, lastLocalY)
                    } else {
                        pressed = false
                        view.postDelayed(delayedPressRunnable, PRESS_DELAY_MILLIS)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!pointerActive) return@setOnTouchListener false
                    lastLocalX = event.x
                    lastLocalY = event.y
                    if (!movedPastSlop && hypot(event.rawX - downRawX, event.rawY - downRawY) > touchSlop) {
                        movedPastSlop = true
                        view.removeCallbacks(delayedPressRunnable)
                        if (inScrollContainer && pressed) {
                            releasePress()
                        }
                    } else if (pressed) {
                        glassView?.updateTouchHighlight(lastLocalX, lastLocalY, 1f)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val wasActive = pointerActive
                    pointerActive = false
                    view.removeCallbacks(delayedPressRunnable)
                    if (pressed) {
                        releasePress()
                    } else if (wasActive && inScrollContainer && !movedPastSlop &&
                        !GlassSpring.isReduceMotionEnabled(view.context) &&
                        ValueAnimator.areAnimatorsEnabled()
                    ) {
                        // Fast tap inside scroll container: play full 90ms press pulse + spring rebound.
                        activatePress(lastLocalX, lastLocalY)
                        view.postDelayed(tapPulseReleaseRunnable, TAP_PULSE_MILLIS)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    pointerActive = false
                    cancelPendingRunnables()
                    if (pressed) {
                        releasePress()
                    }
                }
            }
            false
        }

        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                pointerActive = false
                pressed = false
                cancelPendingRunnables()
                motion.snap(1f)
                glassView?.updateTouchHighlight(0f, 0f, 0f)
            }
        })
    }
}
