package com.shibo.applibrary.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Per-icon shared-element shared-clock folder zoom + background grid depth zoom.
 *
 * - First 3 large icons + 2x2 mini cluster icons fly independently from their exact source pod slots
 *   to their expanded 4-column slots (mini icons scaling up from mini size to full icon size).
 * - Overflow icons (index >= 7) emerge from the center of the bottom-right 2x2 mini cluster with
 *   staged opacity, and fade out early during close.
 * - Background gridLayer scales down subtly into depth (1.0 -> 0.89) and fades out cleanly.
 * - Driven by a critically-damped GlassSpring with full mid-flight interruption & reversal continuity.
 */
internal class FolderZoom(
    context: Context,
    private val grid: ViewGroup
) : FrameLayout(context) {

    private class Tile(
        val source: ImageView?,
        val target: ImageView,
        val label: TextView?
    ) {
        val start = Rect()
        val end = Rect()
        var visible = true
        var endCaptured = false
    }

    private val motion = GlassSpring(this, 0f, ::render)
    private val tiles = ArrayList<Tile>()
    private val origin = Rect()
    private val miniClusterRect = Rect()
    private val scrollViewport = Rect()
    private val mask = Path()
    private val titleRisePx = IosStyleUtils.dpF(context, 16f)
    private val maxGridBlurPx = IosStyleUtils.dpF(context, 14f)
    private var appliedGridBlurPx = -1f
    private val veilPaint = Paint()
    private val sheenPaint = Paint()
    private var veilGradientH = -1

    private var pod: AppLibraryPodView? = null
    private var titleView: TextView? = null
    private var scrollView: ScrollView? = null

    private var fraction = 0f
    private var closing = false
    private var scrolledOnClose = false

    // Mid-flight reversal anchors for continuous staged opacity
    private var labelAnchorT = 0f
    private var labelAnchorAlpha = 0f
    private var lastLabelAlpha = 0f

    private var titleAnchorT = 0f
    private var titleAnchorAlpha = 0f
    private var lastTitleAlpha = 0f

    private var overflowAnchorT = 0f
    private var overflowAnchorAlpha = 0f
    private var lastOverflowAlpha = 0f

    val running: Boolean get() = motion.running

    fun isClosingFrom(anchor: AppLibraryPodView): Boolean =
        closing && motion.running && pod === anchor

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // While closing, let touches pass directly through to gridLayer so the user can
        // immediately reverse back open, tap another pod, or tap search.
        if (closing || visibility != VISIBLE) return false
        return super.dispatchTouchEvent(ev)
    }

    fun open(
        anchor: AppLibraryPodView,
        title: TextView,
        scroll: ScrollView,
        icons: List<ImageView>,
        labels: List<TextView>
    ) {
        if (isClosingFrom(anchor)) {
            reopen()
            return
        }
        if (motion.running || visibility == VISIBLE) {
            reset()
        }
        pod = anchor
        titleView = title
        scrollView = scroll
        closing = false
        scrolledOnClose = false

        labelAnchorT = 0f
        labelAnchorAlpha = 0f
        lastLabelAlpha = 0f
        titleAnchorT = 0f
        titleAnchorAlpha = 0f
        lastTitleAlpha = 0f
        overflowAnchorT = 0f
        overflowAnchorAlpha = 0f
        lastOverflowAlpha = 0f

        tiles.clear()
        val previews = anchor.previewIcons
        for (i in icons.indices) {
            tiles.add(Tile(previews.getOrNull(i), icons[i], labels.getOrNull(i)))
        }

        captureOrigin(anchor)
        captureTargets()
        visibility = VISIBLE
        isClickable = true
        motion.snap(0f)
        motion.animate(1f, LibraryMotion.folderOpen, ::onOpened)
    }

    fun reopen() {
        if (!closing && visibility == VISIBLE) return
        val anchor = pod
        closing = false
        isClickable = true

        labelAnchorT = fraction
        labelAnchorAlpha = lastLabelAlpha
        titleAnchorT = fraction
        titleAnchorAlpha = lastTitleAlpha
        overflowAnchorT = fraction
        overflowAnchorAlpha = lastOverflowAlpha

        anchor?.takeIf { it.isAttachedToWindow }?.let { captureOrigin(it) }
        captureTargets()
        visibility = VISIBLE
        motion.animate(1f, LibraryMotion.folderOpen, ::onOpened)
    }

    fun close() {
        if (visibility != VISIBLE && !motion.running) return
        if (closing && motion.running) return
        val wasMidFlight = fraction < 0.999f || motion.running
        closing = true
        isClickable = false

        if (!wasMidFlight) {
            labelAnchorT = 1f
            labelAnchorAlpha = 1f
            titleAnchorT = 1f
            titleAnchorAlpha = 1f
            overflowAnchorT = 0.85f
            overflowAnchorAlpha = 1f
        } else {
            labelAnchorT = fraction
            labelAnchorAlpha = lastLabelAlpha
            titleAnchorT = fraction
            titleAnchorAlpha = lastTitleAlpha
            overflowAnchorT = fraction
            overflowAnchorAlpha = lastOverflowAlpha
        }

        // Re-measure source pod if attached, and capture each visible icon's current on-screen
        // position without snapping scrollView back to row 0.
        pod?.takeIf { it.isAttachedToWindow }?.let { captureOrigin(it) }
        scrolledOnClose = (scrollView?.scrollY ?: 0) > 0
        captureTargets()
        motion.animate(0f, LibraryMotion.folderClose, ::reset)
    }

    private fun captureOrigin(anchor: AppLibraryPodView) {
        // Store grid-local layout coordinates: immune to gridLayer depth scale & press bounce,
        // and aligned with FolderZoom during horizontal page swipes.
        fun boundsInGrid(view: View, out: Rect) {
            out.set(0, 0, view.width, view.height)
            grid.offsetDescendantRectToMyCoords(view, out)
        }

        boundsInGrid(anchor.glassPodBox, origin)
        val miniView = anchor.miniClusterView
        if (miniView != null && miniView.width > 0 && miniView.height > 0) {
            boundsInGrid(miniView, miniClusterRect)
        } else {
            miniClusterRect.set(
                origin.centerX(),
                origin.centerY(),
                origin.right,
                origin.bottom
            )
        }

        val miniSide = anchor.previewIcons.getOrNull(3)?.width?.takeIf { it > 0 }
            ?: (miniClusterRect.width() * 0.46f).roundToInt().coerceAtLeast(1)
        val halfMini = miniSide / 2
        val clusterCx = miniClusterRect.centerX()
        val clusterCy = miniClusterRect.centerY()

        for (tile in tiles) {
            val src = tile.source
            if (src != null && src.width > 0 && src.height > 0) {
                boundsInGrid(src, tile.start)
            } else {
                tile.start.set(
                    clusterCx - halfMini,
                    clusterCy - halfMini,
                    clusterCx + halfMini,
                    clusterCy + halfMini
                )
            }
        }
    }

    private fun captureTargets() {
        val sv = scrollView
        if (sv != null && sv.width > 0 && sv.height > 0) {
            scrollViewport.set(0, 0, sv.width, sv.height)
            offsetDescendantRectToMyCoords(sv, scrollViewport)
        } else {
            scrollViewport.set(0, 0, width, height)
        }

        for (tile in tiles) {
            val icon = tile.target
            if (icon.width <= 0 || icon.height <= 0) {
                tile.endCaptured = false
                continue
            }
            tile.end.set(0, 0, icon.width, icon.height)
            offsetDescendantRectToMyCoords(icon, tile.end)
            tile.endCaptured = true
            tile.visible = scrollViewport.isEmpty ||
                (tile.end.bottom > scrollViewport.top && tile.end.top < scrollViewport.bottom)
        }
    }

    private fun applyGridBlur(radiusPx: Float) {
        val clamped = if (radiusPx >= 0.5f) radiusPx else 0f
        if (abs(clamped - appliedGridBlurPx) < 0.45f && (clamped > 0f) == (appliedGridBlurPx > 0f)) return
        appliedGridBlurPx = clamped
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                grid.setRenderEffect(
                    if (clamped >= 0.5f) {
                        RenderEffect.createBlurEffect(clamped, clamped, Shader.TileMode.CLAMP)
                    } else null
                )
            }
        }
    }

    private fun onOpened() {
        fraction = 1f
        closing = false
        scrolledOnClose = false
        isClickable = true
        lastTitleAlpha = 1f
        lastLabelAlpha = 1f
        lastOverflowAlpha = 1f

        applyGridBlur(0f)
        grid.alpha = 0f
        grid.scaleX = LibraryMotion.folderGridMinScale
        grid.scaleY = LibraryMotion.folderGridMinScale

        titleView?.apply {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
        }
        for (tile in tiles) {
            tile.source?.alpha = 0f
            tile.target.alpha = 1f
            tile.label?.apply {
                alpha = 1f
                translationX = 0f
                translationY = 0f
            }
        }
        invalidate()
    }

    fun reset() {
        motion.cancel()
        closing = false
        scrolledOnClose = false
        visibility = INVISIBLE
        isClickable = false
        fraction = 0f

        applyGridBlur(0f)
        grid.alpha = 1f
        grid.scaleX = 1f
        grid.scaleY = 1f

        pod?.previewIcons?.forEach { it.alpha = 1f }
        for (tile in tiles) {
            tile.source?.alpha = 1f
            tile.target.alpha = 1f
            tile.label?.apply {
                alpha = 1f
                translationX = 0f
                translationY = 0f
            }
        }
        titleView?.apply {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
        }

        tiles.clear()
        pod = null
        lastLabelAlpha = 0f
        lastTitleAlpha = 0f
        lastOverflowAlpha = 0f
    }

    private fun render(value: Float) {
        // Keep raw spring value unclamped for spatial transforms (so Mochi Present's subtle ~1%
        // overshoot shines), while strictly clamping alpha, blur, and clip outputs.
        val rawT = value
        val t = value.coerceIn(0f, 1f)
        fraction = rawT

        // Background App Library grid depth scale & fade
        val gridScale = LibraryMotion.folderGridScale(t)
        val gridAlpha = LibraryMotion.folderGridAlpha(t)
        if (grid.width > 0 && grid.height > 0) {
            grid.pivotX = grid.width * 0.5f
            grid.pivotY = grid.height * 0.5f
        }
        grid.scaleX = gridScale
        grid.scaleY = gridScale
        grid.alpha = gridAlpha
        applyGridBlur(LibraryMotion.folderGridBlurRadiusPx(t, maxGridBlurPx))

        val settledOpen = !motion.running && !closing && rawT >= 0.999f
        val inFlight = !settledOpen && rawT > 0.001f

        val titleAlpha = if (settledOpen) 1f else LibraryMotion.folderTitleAlpha(t, closing, titleAnchorT, titleAnchorAlpha)
        val labelAlpha = if (settledOpen) 1f else LibraryMotion.folderLabelAlpha(t, closing, labelAnchorT, labelAnchorAlpha)
        val overflowAlpha = if (settledOpen) 1f else LibraryMotion.folderOverflowAlpha(t, closing, overflowAnchorT, overflowAnchorAlpha)
        lastTitleAlpha = titleAlpha
        lastLabelAlpha = labelAlpha
        lastOverflowAlpha = overflowAlpha

        titleView?.let { tv ->
            if (settledOpen) {
                tv.alpha = 1f
                tv.scaleX = 1f
                tv.scaleY = 1f
                tv.translationY = 0f
            } else {
                tv.pivotX = 0f
                tv.pivotY = tv.height * 0.5f
                val s = LibraryMotion.folderTitleScale(rawT)
                tv.alpha = titleAlpha
                tv.scaleX = s
                tv.scaleY = s
                tv.translationY = LibraryMotion.folderTitleTranslationY(rawT, titleRisePx)
            }
        }

        var needsTargetCapture = false
        for (tile in tiles) {
            if (!tile.endCaptured && tile.target.width > 0) {
                needsTargetCapture = true
                break
            }
        }
        if (needsTargetCapture) captureTargets()

        for (tile in tiles) {
            val flying = inFlight && tile.visible && tile.endCaptured && !tile.start.isEmpty
            // Hide source pod icon whenever its shared element is flying (zero ghosting).
            // When scrolled off-screen during close, keep source alpha = 1f so it fades in with gridLayer.
            tile.source?.alpha = when {
                settledOpen -> 0f
                flying -> 0f
                t <= 0.001f -> 1f
                !closing && tile.visible -> 0f
                else -> 1f
            }
            tile.target.alpha = if (settledOpen) 1f else 0f

            tile.label?.let { lbl ->
                if (settledOpen) {
                    lbl.alpha = 1f
                    lbl.translationX = 0f
                    lbl.translationY = 0f
                } else if (flying && labelAlpha > 0.005f) {
                    val itemAlpha = if (tile.source != null) 1f else overflowAlpha
                    val pose = LibraryMotion.folderIconPose(
                        tile.start.exactCenterX(), tile.start.exactCenterY(), tile.start.width().toFloat(),
                        tile.end.exactCenterX(), tile.end.exactCenterY(), tile.end.width().toFloat(),
                        rawT,
                        itemAlpha
                    )
                    lbl.alpha = (labelAlpha * pose.alpha).coerceIn(0f, 1f)
                    lbl.translationX = pose.centerX - tile.end.exactCenterX()
                    lbl.translationY = (pose.centerY + pose.size * 0.5f) - tile.end.bottom.toFloat()
                } else {
                    lbl.alpha = 0f
                    lbl.translationX = 0f
                    lbl.translationY = 0f
                }
            }
        }

        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val rawT = fraction
        val t = rawT.coerceIn(0f, 1f)
        val veilFactor = LibraryMotion.folderBackdropAlpha(t)
        if (veilFactor > 0.002f && height > 0) {
            // Luminous wallpaper-preserving frosted glass veil (keeps warm/bright
            // wallpaper tones glowing behind the 4-column icons while stabilizing white labels).
            if (veilGradientH != height) {
                veilGradientH = height
                veilPaint.shader = LinearGradient(
                    0f, 0f, 0f, height.toFloat(),
                    intArrayOf(
                        Color.argb(46, 16, 18, 26),
                        Color.argb(28, 22, 24, 34),
                        Color.argb(52, 12, 14, 22)
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                sheenPaint.shader = LinearGradient(
                    0f, 0f, 0f, height * 0.42f,
                    Color.argb(20, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            val alphaInt = (255f * veilFactor).roundToInt().coerceIn(0, 255)
            veilPaint.alpha = alphaInt
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), veilPaint)
            sheenPaint.alpha = alphaInt
            canvas.drawRect(0f, 0f, width.toFloat(), height * 0.42f, sheenPaint)
        }

        super.dispatchDraw(canvas)

        val settledOpen = !motion.running && !closing && rawT >= 0.999f
        if (settledOpen || rawT <= 0.001f || width == 0) return

        var needsTargetCapture = false
        for (tile in tiles) {
            if (!tile.endCaptured && tile.target.width > 0) {
                needsTargetCapture = true
                break
            }
        }
        if (needsTargetCapture) captureTargets()

        val clipTop = if (scrolledOnClose && scrollViewport.top > 0) {
            val clipFactor = LibraryMotion.smooth(((t - 0.72f) / 0.28f).coerceIn(0f, 1f))
            scrollViewport.top * clipFactor
        } else 0f
        val clipped = clipTop > 0.5f
        if (clipped) {
            canvas.save()
            canvas.clipRect(0f, clipTop, width.toFloat(), height.toFloat())
        }

        // Draw overflow icons first (emerging from behind the 2x2 mini cluster), then preview icons on top.
        drawTilePass(canvas, rawT, previewOnly = false)
        drawTilePass(canvas, rawT, previewOnly = true)

        if (clipped) {
            canvas.restore()
        }
    }

    private fun drawTilePass(canvas: Canvas, rawT: Float, previewOnly: Boolean) {
        for (tile in tiles) {
            val isPreview = tile.source != null
            if (isPreview != previewOnly) continue
            val icon = tile.target
            if (!tile.visible || !tile.endCaptured || icon.width <= 0 || tile.start.isEmpty) continue
            val itemAlpha = if (isPreview) 1f else lastOverflowAlpha
            if (itemAlpha < 0.005f) continue

            val pose = LibraryMotion.folderIconPose(
                tile.start.exactCenterX(), tile.start.exactCenterY(), tile.start.width().toFloat(),
                tile.end.exactCenterX(), tile.end.exactCenterY(), tile.end.width().toFloat(),
                rawT,
                itemAlpha
            )
            if (pose.size <= 0.5f) continue

            val left = pose.centerX - pose.size * 0.5f
            val top = pose.centerY - pose.size * 0.5f
            val scale = pose.size / icon.width.toFloat()

            canvas.save()
            canvas.translate(left, top)
            canvas.scale(scale, scale)
            if (icon.clipToOutline) {
                mask.rewind()
                val r = icon.width * LibraryMotion.iosIconCornerRatio
                mask.addRoundRect(0f, 0f, icon.width.toFloat(), icon.height.toFloat(), r, r, Path.Direction.CW)
                canvas.clipPath(mask)
            }
            if (pose.alpha < 0.995f) {
                val layer = canvas.saveLayerAlpha(
                    0f, 0f, icon.width.toFloat(), icon.height.toFloat(),
                    (pose.alpha * 255f).roundToInt().coerceIn(0, 255)
                )
                icon.draw(canvas)
                canvas.restoreToCount(layer)
            } else {
                icon.draw(canvas)
            }
            canvas.restore()
        }
    }
}
