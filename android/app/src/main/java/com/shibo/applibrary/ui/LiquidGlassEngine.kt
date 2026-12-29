package com.shibo.applibrary.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Calibrated Kyant0/AndroidLiquidGlass optical presets for native Android Views.
 *
 * Key optical recipe:
 * - High-detail crisp / micro-blurred sampling backdrop (never soupy 25dp blur)
 * - Exact Kyant0 convex SDF lens refraction (`-refractionAmount`) + 7-band spectral dispersion
 * - Kyant0 `vibrancy()` saturation boost (1.45-1.50x) + near-zero flat milky fill
 * - `BlendMode.PLUS` additive 45-degree SDF specular highlight rim + subtle ambient separation
 */
data class LiquidGlassStyle(
    val refractionHeightDp: Float,
    val refractionAmountDp: Float,
    val depthEffect: Float,
    val chromaticAberration: Float,
    val vibrancySaturation: Float,
    val contrast: Float,
    val brightness: Float,
    val whiteTintAlpha: Float,
    val darkTintAlpha: Float,
    val adaptiveBrightTint: Float,
    val glassOpacity: Float,
    val highlightStrokeWidthDp: Float,
    val highlightFalloff: Float,
    val highlightAlpha: Float,
    val ambientStrokeWidthDp: Float,
    val ambientHighlightAlpha: Float
) {
    companion object {
        /** Category Pod: soft natural Kyant0 convex lens + delicate restrained corner glints (anti-glare on snow). */
        val POD = LiquidGlassStyle(
            refractionHeightDp = 14f,
            refractionAmountDp = 22f,
            depthEffect = 0.65f,
            chromaticAberration = 0.42f,
            vibrancySaturation = 1.28f,
            contrast = 1.01f,
            brightness = -0.01f,
            whiteTintAlpha = 0.015f,
            darkTintAlpha = 0.075f,
            adaptiveBrightTint = 0.12f,
            glassOpacity = 0.94f,
            highlightStrokeWidthDp = 0.80f,
            highlightFalloff = 2.60f,
            highlightAlpha = 0.18f,
            ambientStrokeWidthDp = 0.70f,
            ambientHighlightAlpha = 0.12f
        )

        /** Floating Search Pill: silky natural live scroll-behind convex lens & restrained hairline rim. */
        val SEARCH_PILL = LiquidGlassStyle(
            refractionHeightDp = 11f,
            refractionAmountDp = 20f,
            depthEffect = 0.65f,
            chromaticAberration = 0.48f,
            vibrancySaturation = 1.30f,
            contrast = 1.02f,
            brightness = -0.01f,
            whiteTintAlpha = 0.02f,
            darkTintAlpha = 0.10f,
            adaptiveBrightTint = 0.16f,
            glassOpacity = 0.96f,
            highlightStrokeWidthDp = 0.85f,
            highlightFalloff = 2.40f,
            highlightAlpha = 0.26f,
            ambientStrokeWidthDp = 0.75f,
            ambientHighlightAlpha = 0.14f
        )

        /** Active Search Input Bar: calm crystal optics so typed white text stays razor-sharp. */
        val ACTIVE_SEARCH = LiquidGlassStyle(
            refractionHeightDp = 10f,
            refractionAmountDp = 15f,
            depthEffect = 0.45f,
            chromaticAberration = 0.35f,
            vibrancySaturation = 1.22f,
            contrast = 1.01f,
            brightness = -0.02f,
            whiteTintAlpha = 0.015f,
            darkTintAlpha = 0.18f,
            adaptiveBrightTint = 0.16f,
            glassOpacity = 0.95f,
            highlightStrokeWidthDp = 0.85f,
            highlightFalloff = 2.40f,
            highlightAlpha = 0.24f,
            ambientStrokeWidthDp = 0.75f,
            ambientHighlightAlpha = 0.13f
        )

        /** Haptic Touch floating glass context menu card. */
        val CONTEXT_MENU = LiquidGlassStyle(
            refractionHeightDp = 13f,
            refractionAmountDp = 20f,
            depthEffect = 0.55f,
            chromaticAberration = 0.45f,
            vibrancySaturation = 1.26f,
            contrast = 1.02f,
            brightness = -0.03f,
            whiteTintAlpha = 0.02f,
            darkTintAlpha = 0.28f,
            adaptiveBrightTint = 0.14f,
            glassOpacity = 0.97f,
            highlightStrokeWidthDp = 0.85f,
            highlightFalloff = 2.30f,
            highlightAlpha = 0.28f,
            ambientStrokeWidthDp = 0.75f,
            ambientHighlightAlpha = 0.15f
        )
    }
}

/**
 * Dual-tier wallpaper backdrop cache (loaded on background executor, never on UI draw):
 *
 * 1. `cachedGlassLensBitmap`: high-detail crisp / micro-blurred (~2-3dp, ~540px wide) wallpaper
 *    dedicated to Kyant0 Liquid Glass lenses so real wallpaper edges, snow, branches, and colors
 *    visibly bend and split into spectral chromatic fringes along every glass perimeter.
 * 2. `cachedPageBackdropBitmap`: softly blurred ambient full-screen page wallpaper for `backdropView`.
 */
object LiquidGlassBackdropCache {
    private const val TAG = "AppleAppLibrary"

    @Volatile
    private var cachedGlassLensBitmap: Bitmap? = null

    @Volatile
    private var cachedPageBackdropBitmap: Bitmap? = null

    @Volatile
    private var lastFetchMs: Long = 0L

    /** High-detail micro-blurred wallpaper specifically for Kyant0 Liquid Glass optical lenses. */
    fun currentGlassLensBackdrop(): Bitmap? = cachedGlassLensBitmap?.takeUnless { it.isRecycled }

    /** Softly blurred ambient wallpaper for the full-screen App Library page background. */
    fun currentPageBackdrop(): Bitmap? =
        cachedPageBackdropBitmap?.takeUnless { it.isRecycled } ?: currentGlassLensBackdrop()

    fun current(): Bitmap? = currentGlassLensBackdrop()

    @Synchronized
    fun getWallpaperBitmap(context: Context): Bitmap? {
        val now = SystemClock.elapsedRealtime()
        if (lastFetchMs != 0L && now - lastFetchMs < 30_000L) return currentGlassLensBackdrop()
        lastFetchMs = now
        cachedGlassLensBitmap = runCatching {
            val wm = WallpaperManager.getInstance(context.applicationContext)
            val drawable = wm.peekDrawable() ?: wm.drawable ?: return@runCatching null
            val dm = context.resources.displayMetrics
            // 540px wide high-detail sampling buffer (~2-3dp optical micro-blur, NOT soupy 25dp mud)
            val w = 540
            val h = (w.toLong() * dm.heightPixels / dm.widthPixels.coerceAtLeast(1)).toInt().coerceIn(240, 1440)
            val target = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(target)
            val raw = (drawable as? BitmapDrawable)?.bitmap
            if (raw != null) {
                val src = if (raw.config == Bitmap.Config.HARDWARE) {
                    raw.copy(Bitmap.Config.ARGB_8888, false) ?: return@runCatching null
                } else raw
                val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
                val dx = (w - src.width * scale) / 2f
                val dy = (h - src.height * scale) / 2f
                canvas.drawBitmap(src, null, RectF(dx, dy, w - dx, h - dy), Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                val copy = drawable.constantState?.newDrawable()?.mutate() ?: return@runCatching null
                copy.setBounds(0, 0, w, h)
                copy.draw(canvas)
            }
            // Gentle 3-pixel micro-blur (~4-5dp at 1080p) makes glass interiors silky smooth while
            // edges still refract real wallpaper silhouettes naturally without harsh artifacts.
            fastBoxBlur(target, radius = 3, passes = 1).apply { prepareToDraw() }
        }.onFailure {
            Log.w(TAG, "Wallpaper not available, using translucent glass")
        }.getOrNull()
        return currentGlassLensBackdrop()
    }

    // Softly blurred ambient page backdrop (separate from crisp lens backdrop).
    // Never capture the launcher itself: icons and widgets must stay out of this layer.
    @Synchronized
    fun preparePageBackdrop(context: Context, blurRadius: Int, changed: Boolean): Bitmap? {
        if (changed) {
            cachedGlassLensBitmap = null
            cachedPageBackdropBitmap = null
            lastFetchMs = 0L
        }
        if (blurRadius <= 0 || WallpaperManager.getInstance(context).wallpaperInfo != null) {
            cachedPageBackdropBitmap = null
            return null
        }
        val lensSource = getWallpaperBitmap(context) ?: return null
        val pageW = 270
        val pageH = (pageW.toLong() * lensSource.height / lensSource.width.coerceAtLeast(1)).toInt().coerceIn(120, 720)
        val downscaled = Bitmap.createScaledBitmap(lensSource, pageW, pageH, true)
        val screenWidth = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val radius = (blurRadius * pageW.toFloat() / screenWidth).toInt().coerceIn(2, 48)
        val blurred = fastBoxBlur(downscaled, radius, passes = 2).apply { prepareToDraw() }
        if (downscaled !== lensSource) downscaled.recycle()
        cachedPageBackdropBitmap = blurred
        return blurred
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int, passes: Int = 2): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        fastBoxBlurInPlace(pix, tmp, w, h, radius, passes = passes)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pix, 0, w, 0, 0, w, h)
        }
    }

    /** Zero-allocation separable box blur operating on caller-owned reusable pixel buffers. */
    internal fun fastBoxBlurInPlace(
        pix: IntArray,
        tmp: IntArray,
        w: Int,
        h: Int,
        radius: Int,
        passes: Int = 1
    ) {
        if (w <= 1 || h <= 1 || radius <= 0) return
        val div = radius * 2 + 1
        repeat(passes) {
            // Horizontal pass
            for (y in 0 until h) {
                val rowOff = y * w
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val c = pix[rowOff + i.coerceIn(0, w - 1)]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (x in 0 until w) {
                    tmp[rowOff + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val addIdx = (x + radius + 1).coerceAtMost(w - 1)
                    val remIdx = (x - radius).coerceAtLeast(0)
                    val cAdd = pix[rowOff + addIdx]
                    val cRem = pix[rowOff + remIdx]
                    rSum += ((cAdd shr 16) and 0xFF) - ((cRem shr 16) and 0xFF)
                    gSum += ((cAdd shr 8) and 0xFF) - ((cRem shr 8) and 0xFF)
                    bSum += (cAdd and 0xFF) - (cRem and 0xFF)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val c = tmp[i.coerceIn(0, h - 1) * w + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (y in 0 until h) {
                    pix[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val addIdx = (y + radius + 1).coerceAtMost(h - 1)
                    val remIdx = (y - radius).coerceAtLeast(0)
                    val cAdd = tmp[addIdx * w + x]
                    val cRem = tmp[remIdx * w + x]
                    rSum += ((cAdd shr 16) and 0xFF) - ((cRem shr 16) and 0xFF)
                    gSum += ((cAdd shr 8) and 0xFF) - ((cRem shr 8) and 0xFF)
                    bSum += (cAdd and 0xFF) - (cRem and 0xFF)
                }
            }
        }
    }
}

/**
 * Reusable crisp offscreen backdrop strip for the floating Liquid Glass search pill.
 * Captures the high-detail wallpaper + overlapping scrolled pod rows directly behind the pill
 * at ~1/2 screen width with very light (~2-3dp) optical softening and zero per-frame allocation,
 * so scrolling colorful app icons visibly curve, magnify, and split into spectral edges inside
 * the capsule's Kyant0 convex lens.
 */
internal class LiveGlassStripCapture(private val context: Context) {
    private var bitmap: Bitmap? = null
    private var canvas: Canvas? = null
    private var shader: BitmapShader? = null
    private var pixBuf = IntArray(0)
    private var tmpBuf = IntArray(0)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val fallbackGradientPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastGradientH = -1

    var capturing = false
        private set

    fun captureBehindCapsule(
        targetCapsule: LiquidGlassFrameLayout,
        scrollView: View,
        podGridContainer: ViewGroup,
        screenWidth: Int,
        screenHeight: Int,
        scrimColor: Int
    ): Boolean {
        if (capturing) return false
        val capW = targetCapsule.width
        val capH = targetCapsule.height
        if (capW <= 0 || capH <= 0 || screenWidth <= 0 || screenHeight <= 0) return false

        // Match softer Kyant0 convex lens refractionAmount (20dp) so inward sampling pulls nearby icons smoothly
        val marginX = IosStyleUtils.dpF(context, 22f)
        val marginY = IosStyleUtils.dpF(context, 18f)
        val logicalW = capW + marginX * 2f
        val logicalH = capH + marginY * 2f

        // Crisp ~1/2 screen resolution (up to 540px wide) so icons keep razor-clear contours for dispersion
        val downscale = min(0.50f, 540f / logicalW.coerceAtLeast(1f))
        val stripW = (logicalW * downscale).roundToInt().coerceIn(96, 540)
        val stripH = (logicalH * downscale).roundToInt().coerceIn(40, 168)

        ensureBuffer(stripW, stripH)
        val bmp = bitmap ?: return false
        val c = canvas ?: return false
        val s = shader ?: return false

        capturing = true
        try {
            val capLeft = targetCapsule.left + targetCapsule.translationX
            val capTop = targetCapsule.top + targetCapsule.translationY
            val sampleLeft = capLeft - marginX
            val sampleTop = capTop - marginY
            val sampleRight = sampleLeft + logicalW
            val sampleBottom = sampleTop + logicalH

            val scrollY = scrollView.scrollY.toFloat()
            val scrollOffsetY = scrollView.top + scrollView.translationY - scrollY
            val scrollOffsetX = scrollView.left + scrollView.translationX
            val containerTopInGrid = scrollOffsetY + podGridContainer.top + podGridContainer.translationY
            val containerLeftInGrid = scrollOffsetX + podGridContainer.left + podGridContainer.translationX

            var hasOverlap = false
            val childCount = podGridContainer.childCount
            for (i in 0 until childCount) {
                val row = podGridContainer.getChildAt(i)
                if (row.visibility != View.VISIBLE) continue
                val rowTopInGrid = containerTopInGrid + row.top + row.translationY
                val rowBottomInGrid = rowTopInGrid + row.height
                if (rowBottomInGrid > sampleTop && rowTopInGrid < sampleBottom) {
                    hasOverlap = true
                    break
                }
            }
            if (!hasOverlap) {
                // No pods behind the pill: GPU shader samples crisp glassLensBackdrop directly at zero CPU cost.
                targetCapsule.clearLiveStripBackdrop()
                return false
            }

            // 1. Draw the crisp high-detail wallpaper lens slice behind the capsule.
            val wp = LiquidGlassBackdropCache.currentGlassLensBackdrop()
            if (wp != null && !wp.isRecycled) {
                val sx0 = ((sampleLeft / screenWidth) * wp.width).roundToInt().coerceIn(0, wp.width - 1)
                val sy0 = ((sampleTop / screenHeight) * wp.height).roundToInt().coerceIn(0, wp.height - 1)
                val sx1 = ((sampleRight / screenWidth) * wp.width).roundToInt().coerceIn(sx0 + 1, wp.width)
                val sy1 = ((sampleBottom / screenHeight) * wp.height).roundToInt().coerceIn(sy0 + 1, wp.height)
                srcRect.set(sx0, sy0, sx1, sy1)
                dstRect.set(0f, 0f, stripW.toFloat(), stripH.toFloat())
                c.drawBitmap(wp, srcRect, dstRect, bmpPaint)
            } else {
                if (lastGradientH != stripH) {
                    lastGradientH = stripH
                    fallbackGradientPaint.shader = LinearGradient(
                        0f, 0f, stripW.toFloat(), stripH.toFloat(),
                        intArrayOf(
                            Color.parseColor("#8A98A8"),
                            Color.parseColor("#677487"),
                            Color.parseColor("#4D586B")
                        ),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                c.drawRect(0f, 0f, stripW.toFloat(), stripH.toFloat(), fallbackGradientPaint)
                if (Color.alpha(scrimColor) > 0) {
                    c.drawColor(scrimColor)
                }
            }

            // 2. Draw ONLY the pod rows currently overlapping the capsule's extended sample rect.
            val scaleX = stripW.toFloat() / logicalW
            val scaleY = stripH.toFloat() / logicalH
            for (i in 0 until childCount) {
                val row = podGridContainer.getChildAt(i)
                if (row.visibility != View.VISIBLE) continue
                val rowTopInGrid = containerTopInGrid + row.top + row.translationY
                val rowBottomInGrid = rowTopInGrid + row.height
                if (rowBottomInGrid <= sampleTop || rowTopInGrid >= sampleBottom) continue

                val saveCount = c.save()
                c.scale(scaleX, scaleY)
                c.translate(
                    containerLeftInGrid + row.left + row.translationX - sampleLeft,
                    rowTopInGrid - sampleTop
                )
                row.draw(c)
                c.restoreToCount(saveCount)
            }

            // 3. Gentle (~4dp) micro-blur on reusable buffers so icons passing behind the pill stay
            // silky and naturally refracted without noisy edge distortion.
            val n = stripW * stripH
            if (pixBuf.size < n) {
                pixBuf = IntArray(n)
                tmpBuf = IntArray(n)
            }
            bmp.getPixels(pixBuf, 0, stripW, 0, 0, stripW, stripH)
            LiquidGlassBackdropCache.fastBoxBlurInPlace(pixBuf, tmpBuf, stripW, stripH, radius = 3, passes = 1)
            bmp.setPixels(pixBuf, 0, stripW, 0, 0, stripW, stripH)

            targetCapsule.setLiveStripBackdrop(
                shader = s,
                stripW = stripW.toFloat(),
                stripH = stripH.toFloat(),
                marginX = marginX,
                marginY = marginY,
                logicalW = logicalW,
                logicalH = logicalH,
                hasDynamicContent = true
            )
            return true
        } finally {
            capturing = false
        }
    }

    private fun ensureBuffer(w: Int, h: Int) {
        val existing = bitmap
        if (existing != null && !existing.isRecycled && existing.width == w && existing.height == h) return
        existing?.recycle()
        val created = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap = created
        canvas = Canvas(created)
        shader = BitmapShader(created, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }
    }

    fun release() {
        shader = null
        canvas = null
        bitmap?.recycle()
        bitmap = null
        pixBuf = IntArray(0)
        tmpBuf = IntArray(0)
    }
}

/**
 * Faithful Kyant0/AndroidLiquidGlass native Android View surface (API 33-35 AGSL RuntimeShader).
 *
 * Pipeline per frame:
 * 1. Exact Kyant0 convex SDF refraction (`-refractionAmount`) + 7-band spectral chromatic dispersion
 *    sampling the crisp high-detail wallpaper lens backdrop (or live scrolling strip behind search pill).
 * 2. Kyant0 `vibrancy()` color controls (1.45-1.50x saturation) + near-zero flat surface tint.
 * 3. Clipped Kyant0 `AmbientHighlightShaderString` (subtle directional contrast for snowy wallpaper)
 *    + `DefaultHighlightShaderString` drawn with `Paint.blendMode = BlendMode.PLUS` at 45 degrees.
 */
open class LiquidGlassFrameLayout(
    context: Context,
    val cornerRadiusDp: Float = 25f,
    private val glassStyle: LiquidGlassStyle = LiquidGlassStyle.POD
) : FrameLayout(context) {

    companion object {
        private const val HIGHLIGHT_ANGLE_RAD = (45.0 * PI / 180.0).toFloat()
    }

    private val screenMatrix = Matrix()
    private val matrixValues = FloatArray(9)
    private var sampledBitmap: Bitmap? = null
    private val highlight = GlassSpring(this, 0f) { value ->
        touchGlow = value.coerceIn(0f, 1f)
        invalidate()
    }

    private val clipPath = Path()
    private val fallbackRect = RectF()
    private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ambientRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val plusRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        blendMode = BlendMode.PLUS
    }
    private val fallbackFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = IosStyleUtils.dpF(context, 1.15f)
    }

    private var lensShader: RuntimeShader? = null
    private var defaultHighlightShader: RuntimeShader? = null
    private var ambientHighlightShader: RuntimeShader? = null
    private var backdropShader: Shader? = null
    private var backdropW = 540f
    private var backdropH = 1200f

    // Optional live local-strip backdrop (used by the floating search pill when pods scroll underneath).
    private var liveStripShader: Shader? = null
    private var liveStripW = 1f
    private var liveStripH = 1f
    private var liveMarginX = 0f
    private var liveMarginY = 0f
    private var liveLogicalW = 1f
    private var liveLogicalH = 1f
    private var liveHasDynamicContent = false

    /**
     * When true (set automatically by MochiPressRhythm for views inside podScrollView), touch glow
     * is driven by the 90ms scroll-safe press rhythm instead of firing immediately on ACTION_DOWN.
     */
    var deferTouchHighlight: Boolean = false

    /**
     * Layout-free horizontal right-edge visual inset in pixels (for smooth search pill width morph
     * entirely inside this view's RenderNode bounds, with zero requestLayout() and zero corner distortion).
     */
    var visualInsetRightPx: Float = 0f
        set(value) {
            val clamped = value.coerceAtLeast(0f)
            if (field != clamped) {
                field = clamped
                invalidateOutline()
                invalidate()
            }
        }

    private var touchX = 0f
    private var touchY = 0f
    private var touchGlow = 0f

    init {
        setWillNotDraw(false)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val w = (view.width - visualInsetRightPx.roundToInt()).coerceAtLeast(0)
                val h = view.height
                if (w > 0 && h > 0) {
                    val r = min(IosStyleUtils.dpF(context, cornerRadiusDp), min(w, h) * 0.5f)
                    outline.setRoundRect(0, 0, w, h, r)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lensShader = runCatching {
                RuntimeShader(KyantLiquidGlassShaders.REFRACTION_WITH_DISPERSION_AGSL)
            }.onFailure {
                Log.w("AppleAppLibrary", "Kyant lens shader unavailable", it)
            }.getOrNull()

            defaultHighlightShader = runCatching {
                RuntimeShader(KyantLiquidGlassShaders.DEFAULT_HIGHLIGHT_AGSL)
            }.onFailure {
                Log.w("AppleAppLibrary", "Kyant default highlight shader unavailable", it)
            }.getOrNull()

            ambientHighlightShader = runCatching {
                RuntimeShader(KyantLiquidGlassShaders.AMBIENT_HIGHLIGHT_AGSL)
            }.onFailure {
                Log.w("AppleAppLibrary", "Kyant ambient highlight shader unavailable", it)
            }.getOrNull()
        }
        initBackdropShader()
    }

    internal fun setLiveStripBackdrop(
        shader: Shader?,
        stripW: Float,
        stripH: Float,
        marginX: Float,
        marginY: Float,
        logicalW: Float,
        logicalH: Float,
        hasDynamicContent: Boolean
    ) {
        liveStripShader = shader
        liveStripW = stripW.coerceAtLeast(1f)
        liveStripH = stripH.coerceAtLeast(1f)
        liveMarginX = marginX
        liveMarginY = marginY
        liveLogicalW = logicalW.coerceAtLeast(1f)
        liveLogicalH = logicalH.coerceAtLeast(1f)
        liveHasDynamicContent = hasDynamicContent
        invalidate()
    }

    internal fun clearLiveStripBackdrop() {
        if (liveStripShader != null) {
            liveStripShader = null
            liveHasDynamicContent = false
            invalidate()
        }
    }

    private fun initBackdropShader() {
        val bmp = LiquidGlassBackdropCache.currentGlassLensBackdrop()
        if (backdropShader != null && sampledBitmap === bmp) return
        sampledBitmap = bmp
        if (bmp != null && !bmp.isRecycled) {
            backdropW = bmp.width.toFloat()
            backdropH = bmp.height.toFloat()
            backdropShader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
            }
        } else {
            backdropW = 540f
            backdropH = 1200f
            backdropShader = LinearGradient(
                0f, 0f, 540f, 1200f,
                intArrayOf(
                    Color.parseColor("#8B9CB5"),
                    Color.parseColor("#657795"),
                    Color.parseColor("#42506A")
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    fun updateTouchHighlight(x: Float, y: Float, glow: Float) {
        touchX = x
        touchY = y
        if (highlight.target != glow) {
            highlight.animate(
                glow,
                if (glow > 0f) MochiMotionTokens.PressDown else MochiMotionTokens.PressRelease
            )
        }
        invalidate()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!deferTouchHighlight) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    updateTouchHighlight(ev.x, ev.y, 1f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    updateTouchHighlight(ev.x, ev.y, 0f)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDetachedFromWindow() {
        highlight.snap(0f)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        initBackdropShader()
        val w = (width.toFloat() - visualInsetRightPx).coerceAtLeast(0f)
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cornerPx = min(IosStyleUtils.dpF(context, cornerRadiusDp), min(w, h) * 0.5f)
        val shader = lensShader
        val useLive = liveStripShader != null
        val activeBgShader = if (useLive) liveStripShader else backdropShader

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            canvas.isHardwareAccelerated &&
            shader != null &&
            activeBgShader != null
        ) {
            screenMatrix.reset()
            transformMatrixToGlobal(screenMatrix)
            screenMatrix.getValues(matrixValues)
            try {
                val dm = resources.displayMetrics
                val dynamicBoost = if (useLive && liveHasDynamicContent) 1.12f else 1.0f
                val refHeightPx = IosStyleUtils.dpF(context, glassStyle.refractionHeightDp)
                // Kyant0 passes negative refractionAmount so `coord + d * grad` refracts inward like a convex lens.
                val refAmountPx = -IosStyleUtils.dpF(context, glassStyle.refractionAmountDp) * dynamicBoost

                shader.setInputShader("backdrop", activeBgShader)
                shader.setFloatUniform("size", w, h)
                shader.setFloatUniform("cornerRadii", cornerPx, cornerPx, cornerPx, cornerPx)
                shader.setFloatUniform("screenPos", matrixValues[Matrix.MTRANS_X], matrixValues[Matrix.MTRANS_Y])
                shader.setFloatUniform("screenScale", matrixValues[Matrix.MSCALE_X], matrixValues[Matrix.MSCALE_Y])
                shader.setFloatUniform("screenSize", dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
                shader.setFloatUniform(
                    "backdropSize",
                    if (useLive) liveStripW else backdropW,
                    if (useLive) liveStripH else backdropH
                )
                shader.setFloatUniform("density", dm.density)
                shader.setFloatUniform("hasWallpaper", if (sampledBitmap == null && !useLive) 0f else 1f)
                shader.setFloatUniform("useLocalBackdrop", if (useLive) 1f else 0f)
                shader.setFloatUniform("localMargin", liveMarginX, liveMarginY)
                shader.setFloatUniform("localExtent", liveLogicalW, liveLogicalH)
                shader.setFloatUniform("refractionHeight", refHeightPx)
                shader.setFloatUniform("refractionAmount", refAmountPx)
                shader.setFloatUniform("depthEffect", glassStyle.depthEffect)
                shader.setFloatUniform("chromaticAberration", glassStyle.chromaticAberration * dynamicBoost)
                shader.setFloatUniform("vibrancySaturation", glassStyle.vibrancySaturation)
                shader.setFloatUniform("contrast", glassStyle.contrast)
                shader.setFloatUniform("brightness", glassStyle.brightness)
                shader.setFloatUniform("whiteTintAlpha", glassStyle.whiteTintAlpha)
                shader.setFloatUniform("darkTintAlpha", glassStyle.darkTintAlpha)
                shader.setFloatUniform("adaptiveBrightTint", glassStyle.adaptiveBrightTint)
                shader.setFloatUniform("glassOpacity", glassStyle.glassOpacity)
                shader.setFloatUniform("touchPos", touchX, touchY)
                shader.setFloatUniform("touchGlow", touchGlow)

                lensPaint.shader = shader
                canvas.drawRect(0f, 0f, w, h, lensPaint)

                // Clipped Kyant0 SDF highlight passes (subtle ambient contrast + BlendMode.PLUS 45° bevel)
                drawKyantHighlightRim(canvas, w, h, cornerPx)
                return
            } catch (e: RuntimeException) {
                lensShader = null
                lensPaint.shader = null
                Log.w("AppleAppLibrary", "Falling back to simple glass", e)
            }
        }

        // Crisp translucent software fallback (also rendered cleanly when pods are captured into
        // the floating search pill's offscreen strip buffer).
        fallbackRect.set(0f, 0f, w, h)
        val isDarkSurface = glassStyle.darkTintAlpha >= 0.18f
        fallbackFillPaint.shader = if (isDarkSurface) {
            LinearGradient(
                0f, 0f, 0f, h,
                Color.argb(142, 28, 32, 44),
                Color.argb(132, 18, 22, 32),
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                0f, 0f, w, h,
                Color.argb(46, 255, 255, 255),
                Color.argb(28, 232, 238, 248),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(fallbackRect, cornerPx, cornerPx, fallbackFillPaint)
        fallbackRimPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(
                Color.argb(72, 255, 255, 255),
                Color.argb(24, 20, 24, 32),
                Color.argb(56, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(fallbackRect, cornerPx, cornerPx, fallbackRimPaint)
        super.onDraw(canvas)
    }

    private fun drawKyantHighlightRim(canvas: Canvas, w: Float, h: Float, cornerPx: Float) {
        val ambShader = ambientHighlightShader
        val hlShader = defaultHighlightShader
        if (ambShader == null && hlShader == null) return

        clipPath.rewind()
        clipPath.addRoundRect(0f, 0f, w, h, cornerPx, cornerPx, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(clipPath)
        try {
            // 1. Subtle AmbientHighlight (SRC_OVER) for bright/snowy wallpaper edge separation
            if (ambShader != null && glassStyle.ambientHighlightAlpha > 0.005f) {
                ambShader.setFloatUniform("size", w, h)
                ambShader.setFloatUniform("cornerRadii", cornerPx, cornerPx, cornerPx, cornerPx)
                ambShader.setFloatUniform("angle", HIGHLIGHT_ANGLE_RAD)
                ambShader.setFloatUniform("falloff", glassStyle.highlightFalloff)
                ambShader.setFloatUniform("intensityScale", glassStyle.ambientHighlightAlpha)
                ambientRimPaint.shader = ambShader
                // 2x strokeWidth clipped to outline keeps the full stroke cleanly inside the rounded perimeter
                ambientRimPaint.strokeWidth =
                    IosStyleUtils.dpF(context, glassStyle.ambientStrokeWidthDp).coerceAtLeast(1f) * 2f
                canvas.drawRoundRect(0f, 0f, w, h, cornerPx, cornerPx, ambientRimPaint)
            }

            // 2. Kyant0 DefaultHighlight with BlendMode.PLUS for delicate restrained 45-degree corner glints
            if (hlShader != null && glassStyle.highlightAlpha > 0.005f) {
                val activeAlpha = (glassStyle.highlightAlpha + touchGlow * 0.10f).coerceIn(0f, 1f)
                hlShader.setFloatUniform("size", w, h)
                hlShader.setFloatUniform("cornerRadii", cornerPx, cornerPx, cornerPx, cornerPx)
                hlShader.setFloatUniform("highlightColor", 1f, 1f, 1f, activeAlpha)
                hlShader.setFloatUniform("angle", HIGHLIGHT_ANGLE_RAD)
                hlShader.setFloatUniform("falloff", glassStyle.highlightFalloff)
                plusRimPaint.shader = hlShader
                plusRimPaint.strokeWidth =
                    IosStyleUtils.dpF(context, glassStyle.highlightStrokeWidthDp).coerceAtLeast(1f) * 2f
                canvas.drawRoundRect(0f, 0f, w, h, cornerPx, cornerPx, plusRimPaint)
            }
        } catch (e: RuntimeException) {
            defaultHighlightShader = null
            ambientHighlightShader = null
            plusRimPaint.shader = null
            ambientRimPaint.shader = null
            Log.w("AppleAppLibrary", "Kyant highlight shader disabled", e)
        } finally {
            canvas.restoreToCount(save)
        }
    }
}
