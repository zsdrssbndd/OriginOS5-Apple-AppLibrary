package com.shibo.applibrary.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import kotlin.math.roundToInt
import io.github.neoruaa.glasmio.scaffold.HeaderSprings

object IosStyleUtils {

    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density).roundToInt()

    fun dpF(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    /**
     * Exact Apple iOS continuous icon corner ratio (~22.5% of icon size).
     */
    fun applyIosIconShape(view: View, cornerRatio: Float = 0.225f) {
        view.clipToOutline = true
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                val w = v.width
                val h = v.height
                if (w > 0 && h > 0) {
                    val radius = minOf(w, h) * cornerRatio
                    outline.setRoundRect(0, 0, w, h, radius)
                }
            }
        }
    }

    /**
     * Fixed corner-radius outline matching a Liquid Glass card's exact cornerRadiusDp.
     */
    fun applyFixedCornerRadius(view: View, cornerRadiusDp: Float) {
        val radiusPx = dpF(view.context, cornerRadiusDp)
        view.clipToOutline = true
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                val w = v.width
                val h = v.height
                if (w > 0 && h > 0) {
                    outline.setRoundRect(0, 0, w, h, minOf(radiusPx, minOf(w, h) * 0.5f))
                }
            }
        }
    }

    /**
     * Authentic iOS App Library frosted-glass category pod background.
     */
    fun createPodGlassDrawable(context: Context): Drawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(92, 42, 46, 58),
                Color.argb(78, 28, 32, 44)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(context, 28f)
            setStroke(dp(context, 0.75f).coerceAtLeast(1), Color.argb(66, 255, 255, 255))
        }
    }

    /**
     * Authentic iOS translucent search bar capsule.
     */
    fun createSearchCapsuleDrawable(context: Context): Drawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(96, 44, 48, 60),
                Color.argb(82, 30, 34, 46)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(context, 16f)
            setStroke(dp(context, 0.7f).coerceAtLeast(1), Color.argb(62, 255, 255, 255))
        }
    }

    /**
     * iOS Haptic Touch floating glass menu surface.
     */
    fun createContextMenuDrawable(context: Context): Drawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(context, 16f)
            setColor(Color.argb(232, 34, 36, 42))
            setStroke(dp(context, 0.6f).coerceAtLeast(1), Color.argb(46, 255, 255, 255))
        }
    }

    /**
     * Authentic iOS 26/27 Liquid Glass spring press-bounce animation on icons/pods.
     */
    fun attachPressBounce(view: View, pressedScale: Float = 0.90f) {
        // A single track owns both axes even on rapid repeated taps.
        val motion = GlassSpring(view, 1f) { scale ->
            view.scaleX = scale
            view.scaleY = scale
            if (view is LiquidGlassFrameLayout) view.invalidate()
        }
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> motion.animate(pressedScale, HeaderSprings.interactive)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> motion.animate(1f, HeaderSprings.geometry)
            }
            false
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) { motion.snap(1f) }
        })
    }

    fun performTapHaptic(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun performLongPressHaptic(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun performIndexTickHaptic(view: View) {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(flag)
    }

    /**
     * Crisp vector magnifying glass icon (zero resource dependency).
     */
    fun createSearchIconDrawable(context: Context, color: Int = Color.argb(205, 255, 255, 255)): Drawable {
        val sizePx = dp(context, 17f)
        return object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = dpF(context, 1.85f)
                strokeCap = Paint.Cap.ROUND
            }

            override fun getIntrinsicWidth(): Int = sizePx
            override fun getIntrinsicHeight(): Int = sizePx

            override fun draw(canvas: Canvas) {
                val b = bounds
                val w = b.width().toFloat().coerceAtLeast(sizePx.toFloat())
                val h = b.height().toFloat().coerceAtLeast(sizePx.toFloat())
                val cx = b.left + w * 0.43f
                val cy = b.top + h * 0.43f
                val r = minOf(w, h) * 0.28f
                canvas.drawCircle(cx, cy, r, paint)
                val startX = cx + r * 0.72f
                val startY = cy + r * 0.72f
                canvas.drawLine(startX, startY, b.left + w * 0.86f, b.top + h * 0.86f, paint)
            }

            override fun setAlpha(alpha: Int) {
                paint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                paint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    /**
     * Crisp vector circular clear (x) button icon.
     */
    fun createClearIconDrawable(context: Context): Drawable {
        val sizePx = dp(context, 18f)
        return object : Drawable() {
            private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 255, 255, 255)
                style = Paint.Style.FILL
            }
            private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(235, 30, 32, 38)
                style = Paint.Style.STROKE
                strokeWidth = dpF(context, 1.7f)
                strokeCap = Paint.Cap.ROUND
            }

            override fun getIntrinsicWidth(): Int = sizePx
            override fun getIntrinsicHeight(): Int = sizePx

            override fun draw(canvas: Canvas) {
                val b = bounds
                val cx = b.exactCenterX()
                val cy = b.exactCenterY()
                val r = minOf(b.width(), b.height()) * 0.46f
                canvas.drawCircle(cx, cy, r, circlePaint)
                val d = r * 0.42f
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, crossPaint)
                canvas.drawLine(cx + d, cy - d, cx - d, cy + d, crossPaint)
            }

            override fun setAlpha(alpha: Int) {
                circlePaint.alpha = alpha
                crossPaint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                circlePaint.colorFilter = colorFilter
                crossPaint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }
}
