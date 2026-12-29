package com.shibo.applibrary.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/**
 * Authentic iOS right-edge vertical A-Z # quick-scrub index bar.
 */
class IosAlphabetIndexView(
    context: Context,
    private val onLetterSelected: (Char) -> Unit
) : View(context) {

    private val letters = (('A'..'Z').toList() + '#').toCharArray()
    private var lastSelectedIndex = -1

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 255, 255, 255)
        textSize = IosStyleUtils.dpF(context, 10.2f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        setShadowLayer(3f, 0f, 1f, Color.argb(110, 0, 0, 0))
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = IosStyleUtils.dpF(context, 12f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        setShadowLayer(5f, 0f, 1f, Color.argb(150, 0, 0, 0))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (height <= 0 || width <= 0) return
        val topPad = IosStyleUtils.dpF(context, 6f)
        val usableH = (height - topPad * 2).coerceAtLeast(1f)
        val step = usableH / letters.size
        val cx = width * 0.5f
        val fm = textPaint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) * 0.5f

        for (i in letters.indices) {
            val cy = topPad + step * (i + 0.5f)
            val paint = if (i == lastSelectedIndex) activePaint else textPaint
            canvas.drawText(letters[i].toString(), cx, cy + baselineOffset, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val idx = ((event.y / height.coerceAtLeast(1)) * letters.size)
                    .toInt()
                    .coerceIn(0, letters.lastIndex)
                if (idx != lastSelectedIndex) {
                    lastSelectedIndex = idx
                    IosStyleUtils.performIndexTickHaptic(this)
                    onLetterSelected(letters[idx])
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (lastSelectedIndex != -1) {
                    lastSelectedIndex = -1
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
