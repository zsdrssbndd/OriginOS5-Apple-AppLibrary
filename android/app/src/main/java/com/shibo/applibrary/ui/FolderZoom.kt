package com.shibo.applibrary.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.shibo.applibrary.ui.LibraryMotion.lerp

/** The expanding clip, the preview icons and the content share a single linear clock. */
internal class FolderZoom(context: Context, private val grid: ViewGroup) : FrameLayout(context) {
    private class Tile(val source: ImageView, val target: ImageView) {
        val start = Rect()
        val end = Rect()
    }

    private val tiles = ArrayList<Tile>(7)
    private val origin = Rect()
    private val frame = RectF()
    private val mask = Path()
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG)
    private var animator: ValueAnimator? = null
    private var fraction = 0f
    private var pod: AppLibraryPodView? = null
    private var sharedIcons = false
    val running get() = animator != null

    fun open(anchor: AppLibraryPodView, icons: List<ImageView>) {
        pod = anchor
        anchor.previewIcons.forEachIndexed { i, image -> tiles.add(Tile(image, icons[i])) }
        captureOrigin(anchor)
        visibility = VISIBLE
        animateFraction(1f, true) {}
    }

    fun close(atTop: Boolean, complete: () -> Unit) {
        val anchor = pod?.takeIf { it.isAttachedToWindow }
        if (anchor != null) captureOrigin(anchor)
        animateFraction(0f, atTop && anchor != null) {
            reset()
            complete()
        }
    }

    private fun captureOrigin(anchor: AppLibraryPodView) {
        // Both layers move together during a page swipe. Store grid-local coordinates.
        fun bounds(view: View, out: Rect) {
            out.set(0, 0, view.width, view.height)
            grid.offsetDescendantRectToMyCoords(view, out)
        }
        bounds(anchor.glassPodBox, origin)
        for (tile in tiles) bounds(tile.source, tile.start)
    }

    private fun stop() {
        animator?.run {
            removeAllUpdateListeners()
            removeAllListeners()
            cancel()
        }
        animator = null
    }

    fun reset() {
        stop()
        visibility = GONE
        for (tile in tiles) {
            tile.source.alpha = 1f
            tile.target.alpha = 1f
        }
        tiles.clear()
        pod = null
        fraction = 0f
        grid.alpha = 1f
    }

    private fun animateFraction(to: Float, match: Boolean, complete: () -> Unit) {
        stop()
        sharedIcons = match
        val durationMs = LibraryMotion.folderDuration(fraction, to)
        if (!ValueAnimator.areAnimatorsEnabled() || durationMs == 0L) {
            render(to)
            complete()
            return
        }
        render(fraction)
        val clock = ValueAnimator.ofFloat(fraction, to)
        animator = clock
        clock.interpolator = LinearInterpolator()
        clock.duration = durationMs
        clock.addUpdateListener { render(it.animatedValue as Float) }
        clock.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                animator = null
                render(to)
                complete()
            }
        })
        clock.start()
    }

    private fun render(t: Float) {
        fraction = t
        grid.alpha = 1f - t
        getChildAt(0).alpha = t
        for (tile in tiles) {
            tile.source.alpha = if (sharedIcons) 0f else 1f
            tile.target.alpha = if (sharedIcons && t < 1f) 0f else 1f
        }
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val t = fraction
        canvas.drawColor(Color.argb((66 * t).toInt(), 8, 10, 18))
        if (t >= 1f || origin.isEmpty || width == 0) {
            super.dispatchDraw(canvas)
            return
        }
        frame.set(origin.left * (1f - t), origin.top * (1f - t),
            lerp(origin.right.toFloat(), width.toFloat(), t),
            lerp(origin.bottom.toFloat(), height.toFloat(), t))
        val radius = origin.width() * .216f * (1f - t)
        plate.color = Color.argb((112 * t * (1f - t)).toInt(), 218, 231, 255)
        canvas.drawRoundRect(frame, radius, radius, plate)
        canvas.save()
        mask.rewind()
        mask.addRoundRect(frame, radius, radius, Path.Direction.CW)
        canvas.clipPath(mask)
        canvas.save()
        canvas.translate(frame.left, frame.top)
        val scale = frame.width() / width
        canvas.scale(scale, scale)
        super.dispatchDraw(canvas)
        canvas.restore()
        // Draw each preview exactly once. The grid and remaining rows fade underneath.
        if (sharedIcons) for (tile in tiles) {
            val icon = tile.target
            val from = tile.start
            val to = tile.end
            if (icon.width == 0 || from.isEmpty) continue
            to.set(0, 0, icon.width, icon.height)
            offsetDescendantRectToMyCoords(icon, to)
            val side = lerp(from.width().toFloat(), to.width().toFloat(), t)
            val left = lerp(from.exactCenterX(), to.exactCenterX(), t) - side / 2
            val top = lerp(from.exactCenterY(), to.exactCenterY(), t) - side / 2
            canvas.save()
            canvas.translate(left, top)
            canvas.scale(side / icon.width, side / icon.width)
            if (icon.clipToOutline) {
                mask.rewind()
                val r = icon.width * .235f
                mask.addRoundRect(0f, 0f, icon.width.toFloat(), icon.height.toFloat(), r, r, Path.Direction.CW)
                canvas.clipPath(mask)
            }
            icon.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }
}
