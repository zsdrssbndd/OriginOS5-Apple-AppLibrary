package com.shibo.applibrary.model

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import kotlin.math.roundToInt

/** One workspace per launcher query, used only on the app-loading worker. */
internal class IconNormalizer(private val resources: Resources) {
    private val size = (resources.displayMetrics.density * 60).roundToInt().coerceIn(96, 192)
    private val scratch = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(scratch)
    private val pixels = IntArray(size * size)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun normalize(source: Drawable): Drawable {
        val old = source.copyBounds()
        val w = source.intrinsicWidth.coerceAtLeast(1)
        val h = source.intrinsicHeight.coerceAtLeast(1)
        val scale = size.toFloat() / maxOf(w, h)
        scratch.eraseColor(0)
        try {
            source.setBounds(0, 0, (w * scale).roundToInt(), (h * scale).roundToInt())
            source.draw(canvas)
        } finally {
            source.bounds = old
        }
        scratch.getPixels(pixels, 0, size, 0, 0, size, size)
        val crop = IconBounds.find(pixels, size) ?: return source
        val target = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val marginX = (size - crop.width * crop.scale) * .5f
        val marginY = (size - crop.height * crop.scale) * .5f
        Canvas(target).drawBitmap(scratch, Rect(crop.left, crop.top, crop.right, crop.bottom),
            RectF(marginX, marginY, size - marginX, size - marginY), paint)
        return BitmapDrawable(resources, target)
    }
}
