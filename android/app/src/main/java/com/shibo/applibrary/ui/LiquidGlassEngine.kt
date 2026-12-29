package com.shibo.applibrary.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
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
import android.widget.FrameLayout
import io.github.neoruaa.glasmio.glass.render.optics.CustomGlassChromaticFunctions
import io.github.neoruaa.glasmio.glass.render.optics.NativeGlassMaterialFunctions
import io.github.neoruaa.glasmio.glass.render.optics.NativeGlassRefractionFunctions
import io.github.neoruaa.glasmio.glass.render.optics.NativeGlassSpectralFunctions
import io.github.neoruaa.glasmio.scaffold.HeaderSprings
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Glasmio v0.1.7 recovered QuartzCore Liquid Glass material recipes adapted for native Android Views.
 * See docs/Glasmio.md and META-INF/glasmio/ for Apache-2.0 attribution.
 */
data class LiquidGlassStyle(
    val maxLuma: Float,
    val saturation: Float,
    val whiteFillAlpha: Float,
    val darkFillAlpha: Float,
    val outerRefractionOpacity: Float,
    val rimIntensity: Float,
    val glassOpacity: Float
) {
    companion object {
        // Crystal-clear iOS 27 category pod (Glasmio Regular Light inspired: sat 1.20, high clarity, luminous bevel)
        val POD = LiquidGlassStyle(
            maxLuma = 0.90f,
            saturation = 1.20f,
            whiteFillAlpha = 0.14f,
            darkFillAlpha = 0.045f,
            outerRefractionOpacity = 0.34f,
            rimIntensity = 1.05f,
            glassOpacity = 0.84f
        )

        // Floating iOS 27 search pill with live scroll-behind refraction & chroma-preserving maxLuma legibility
        val SEARCH_PILL = LiquidGlassStyle(
            maxLuma = 0.72f,
            saturation = 1.24f,
            whiteFillAlpha = 0.16f,
            darkFillAlpha = 0.11f,
            outerRefractionOpacity = 0.46f,
            rimIntensity = 1.15f,
            glassOpacity = 0.93f
        )

        // Active search input pill (slightly richer smoked frost so typed white text stays razor-sharp)
        val ACTIVE_SEARCH = LiquidGlassStyle(
            maxLuma = 0.60f,
            saturation = 1.16f,
            whiteFillAlpha = 0.09f,
            darkFillAlpha = 0.24f,
            outerRefractionOpacity = 0.28f,
            rimIntensity = 0.96f,
            glassOpacity = 0.91f
        )

        // Haptic Touch floating glass context menu
        val CONTEXT_MENU = LiquidGlassStyle(
            maxLuma = 0.46f,
            saturation = 1.18f,
            whiteFillAlpha = 0.06f,
            darkFillAlpha = 0.38f,
            outerRefractionOpacity = 0.26f,
            rimIntensity = 0.98f,
            glassOpacity = 0.95f
        )
    }
}

/** Loaded on the library executor, never in a card constructor or a draw pass. */
object LiquidGlassBackdropCache {
    private const val TAG = "AppleAppLibrary"

    @Volatile
    private var cachedWallpaperBitmap: Bitmap? = null

    @Volatile
    private var cachedPageBackdropBitmap: Bitmap? = null

    @Volatile
    private var lastFetchMs: Long = 0L

    fun current(): Bitmap? = cachedWallpaperBitmap?.takeUnless { it.isRecycled }

    fun currentPageBackdrop(): Bitmap? = cachedPageBackdropBitmap?.takeUnless { it.isRecycled } ?: current()

    @Synchronized
    fun getWallpaperBitmap(context: Context): Bitmap? {
        val now = SystemClock.elapsedRealtime()
        if (lastFetchMs != 0L && now - lastFetchMs < 30_000L) return current()
        lastFetchMs = now
        cachedWallpaperBitmap = runCatching {
            val wm = WallpaperManager.getInstance(context.applicationContext)
            val drawable = wm.peekDrawable() ?: wm.drawable ?: return@runCatching null
            val dm = context.resources.displayMetrics
            val w = 270
            val h = (w.toLong() * dm.heightPixels / dm.widthPixels.coerceAtLeast(1)).toInt().coerceIn(120, 720)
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
            fastBoxBlur(target, radius = 4)
        }.onFailure {
            Log.w(TAG, "Wallpaper not available, using translucent glass")
        }.getOrNull()
        return current()
    }

    // A static wallpaper only needs one additional low-resolution blur per setting.
    // Never capture the launcher itself: icons and widgets must stay out of this layer.
    @Synchronized
    fun preparePageBackdrop(context: Context, blurRadius: Int, changed: Boolean): Bitmap? {
        if (changed) {
            cachedWallpaperBitmap = null
            cachedPageBackdropBitmap = null
            lastFetchMs = 0L
        }
        if (blurRadius <= 0 || WallpaperManager.getInstance(context).wallpaperInfo != null) {
            cachedPageBackdropBitmap = null
            return null
        }
        val source = getWallpaperBitmap(context) ?: return null
        val screenWidth = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val radius = (blurRadius * source.width.toFloat() / screenWidth).toInt().coerceIn(1, 48)
        val blurred = fastBoxBlur(source, radius).apply { prepareToDraw() }
        cachedPageBackdropBitmap = blurred
        return blurred
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        fastBoxBlurInPlace(pix, tmp, w, h, radius, passes = 2)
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
 * Reusable low-resolution offscreen backdrop strip for the floating iOS 27 Liquid Glass search pill.
 * Captures the blurred wallpaper + overlapping scrolled pod rows directly behind the pill (plus a
 * refraction margin so convex lens edges bend nearby colorful icons smoothly around the capsule rim),
 * with zero per-frame allocations at 120Hz.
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

        val marginX = IosStyleUtils.dpF(context, 18f)
        val marginY = IosStyleUtils.dpF(context, 16f)
        val logicalW = capW + marginX * 2f
        val logicalH = capH + marginY * 2f

        // Downsample ~4x for fast CPU/GPU transfer + natural optical softness behind curved glass.
        val downscale = min(0.26f, 260f / logicalW.coerceAtLeast(1f))
        val stripW = (logicalW * downscale).roundToInt().coerceIn(48, 280)
        val stripH = (logicalH * downscale).roundToInt().coerceIn(24, 96)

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

            // Check first whether any pod row actually overlaps the capsule's extended refraction rect.
            val scrollY = scrollView.scrollY.toFloat()
            val scrollOffsetY = scrollView.top + scrollView.translationY - scrollY
            val scrollOffsetX = scrollView.left + scrollView.translationX
            val containerTopInGrid = scrollOffsetY + podGridContainer.top
            val containerLeftInGrid = scrollOffsetX + podGridContainer.left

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
                // No pods behind the pill (rest state / horizontal page swipe): let the GPU shader
                // sample the screen-aligned blurred wallpaper directly at zero CPU cost.
                targetCapsule.clearLiveStripBackdrop()
                return false
            }

            // 1. Draw the exact screen-aligned slice of the blurred wallpaper backdrop (matching screen-space GPU sampling).
            val wp = LiquidGlassBackdropCache.currentPageBackdrop()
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

            // 3. Apply a lightweight in-place optical blur to the colorful icons passing behind the pill,
            // matching iOS 27's softly frosted liquid lens refraction (zero per-frame allocation).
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
 * Glasmio v0.1.7 Liquid Glass View surface powered by Android AGSL RuntimeShader (API 33–35),
 * supporting both screen-aligned wallpaper sampling and live scroll-behind strip refraction.
 */
open class LiquidGlassFrameLayout(
    context: Context,
    private val cornerRadiusDp: Float = 38f,
    private val refractionHeightDp: Float = 22f,
    private val refractionAmountDp: Float = 36f,
    private val chromaticAberration: Float = 0.42f,
    private val tintAlpha: Float = 0.24f,
    private val glassStyle: LiquidGlassStyle = LiquidGlassStyle.POD
) : FrameLayout(context) {

    companion object {
        private const val LIQUID_GLASS_AGSL = """
            uniform shader backdrop;
            uniform float2 size;
            uniform float2 screenPos;
            uniform float2 screenScale;
            uniform float density;
            uniform float hasWallpaper;
            uniform float2 screenSize;
            uniform float2 backdropSize;
            uniform float cornerRadius;
            uniform float refractionHeight;
            uniform float refractionAmount;
            uniform float chromaticAberration;
            uniform float tintAlpha;
            uniform float maxLuma;
            uniform float saturation;
            uniform float whiteFillAlpha;
            uniform float darkFillAlpha;
            uniform float outerRefractionOpacity;
            uniform float rimIntensity;
            uniform float glassOpacity;
            uniform float useLocalBackdrop;
            uniform float2 localMargin;
            uniform float2 localExtent;
            uniform float2 touchPos;
            uniform float touchGlow;

            float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
                float2 q = abs(coord) - (halfSize - float2(radius));
                return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
            }

            float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
                float2 q = abs(coord) - (halfSize - float2(radius));
                if (q.x >= 0.0 || q.y >= 0.0) {
                    return sign(coord) * normalize(max(q, 0.0) + float2(1e-5));
                } else {
                    float gx = step(q.y, q.x);
                    return sign(coord) * float2(gx, 1.0 - gx);
                }
            }

            $NativeGlassRefractionFunctions
            $CustomGlassChromaticFunctions
            $NativeGlassMaterialFunctions

            half4 sampleBackdrop(float2 localCoord) {
                float2 uv;
                if (useLocalBackdrop > 0.5) {
                    uv = (localCoord + localMargin) / max(localExtent, float2(1.0));
                } else {
                    uv = (screenPos + localCoord * screenScale) / max(screenSize, float2(1.0));
                }
                float2 clampedUv = clamp(uv, float2(0.002), float2(0.998));
                return backdrop.eval(clampedUv * backdropSize);
            }

            half4 nativeGlassSample(float2 coordinate, float radius) {
                return sampleBackdrop(coordinate);
            }
            $NativeGlassSpectralFunctions

            half4 main(float2 coord) {
                float2 halfSize = size * 0.5;
                float2 centered = coord - halfSize;
                float r = min(cornerRadius, min(halfSize.x, halfSize.y));
                float sd = sdRoundedRect(centered, halfSize, r);

                // Anti-aliased shape coverage
                float aa = 1.0 - smoothstep(-0.85, 0.85, sd);
                if (aa <= 0.001) return half4(0.0);

                float innerDist = max(-sd, 0.0);
                float2 grad = gradSdRoundedRect(centered, halfSize, min(r * 1.32, min(halfSize.x, halfSize.y)));

                // 1. Inner refraction + Glasmio seven-band chromatic aberration in the curved rim zone.
                float heightPx = max(1.0, min(refractionHeight, r * 0.90));
                float2 normal = nativeGlassDisplacementNormal(grad, float4(1.0, 0.0, 0.0, 1.0));
                float bend = nativeGlassDisplacement(sd, 1.0 / heightPx, -refractionAmount);
                float2 offset = bend * normal;
                float2 innerPoint = coord + offset;
                float2 delta = customGlassChromaticVector(offset, centered, halfSize) * chromaticAberration;
                half4 glassColor;
                if (innerDist < heightPx && dot(delta, delta) > 0.06 && (hasWallpaper > 0.5 || useLocalBackdrop > 0.5)) {
                    glassColor = nativeGlassAberrate(innerPoint, delta, 0.0);
                } else {
                    glassColor = sampleBackdrop(innerPoint);
                }

                // 2. Glasmio v0.1.7 outer-refraction meniscus blend right along the curved perimeter.
                float outerWidthPx = max(1.5, min(heightPx * 0.34, 6.5 * density));
                float outerW = nativeGlassRefractionWeight(sd, -outerWidthPx, 0.0, outerRefractionOpacity);
                if (outerW > 0.005) {
                    float2 outerPoint = coord - offset * 0.42;
                    half4 outerColor = sampleBackdrop(outerPoint);
                    glassColor = mix(glassColor, outerColor, half(outerW));
                }

                // 3. Glasmio v0.1.7 recovered QuartzCore pre-face maxLuma transform + chroma correction.
                float3 rgb = float3(glassColor.rgb);
                rgb = nativeGlassMaxLumaAdjust(rgb, maxLuma);
                rgb = nativeGlassSaturate(rgb, saturation);

                // 4. Luminous iOS 27 Regular Light / adaptive glass face fill (no muddy flat gray).
                float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
                float extremeBright = smoothstep(0.68, 0.98, luma);
                // Luminous white glass sheen on normal/dark backdrops; gentle contrast stabilization on snow/white.
                float3 lightSheen = float3(0.97, 0.985, 1.0);
                float3 darkStabilizer = float3(0.08, 0.10, 0.14);
                rgb = mix(rgb, lightSheen, whiteFillAlpha * (1.0 - 0.55 * extremeBright));
                rgb = mix(rgb, darkStabilizer, darkFillAlpha + extremeBright * tintAlpha * 0.38);

                // 5. Ultra-crisp 360° iOS 27 glass bevel & diagonal Fresnel specular rim.
                float edgeDp = innerDist / max(density, 1.0);
                float fresnelOuter = 1.0 - smoothstep(0.0, 1.25, edgeDp);
                float fresnelInner = (1.0 - smoothstep(0.65, 3.8, edgeDp)) * (1.0 - fresnelOuter * 0.65);

                // Diagonal illumination (bright top-left & bottom-right specular arcs + continuous 360° contour).
                float lightDiag = dot(normal, normalize(float2(-0.62, -0.78)));
                float topLeftArc = pow(max(0.0, lightDiag), 2.1);
                float bottomRightArc = pow(max(0.0, -lightDiag), 2.4);
                float specular = (0.24 + 0.74 * topLeftArc + 0.52 * bottomRightArc) * rimIntensity;

                // Subtle dark separation edge right at outer 0.5dp so bright rim pops on snowy/beige wallpapers.
                float outerSep = (1.0 - smoothstep(0.0, 0.55, edgeDp)) * (0.06 + 0.10 * extremeBright);
                // Gentle vertical top glass sheen & subtle bevel inner depth.
                float topSheen = 0.048 * (1.0 - smoothstep(0.0, 0.55, coord.y / max(size.y, 1.0)));
                float bevelDepth = (1.0 - smoothstep(0.9, 5.2, edgeDp)) * 0.032;
                rgb = rgb + topSheen - bevelDepth - outerSep;

                // 6. Finger-tracking liquid glass specular bloom (illuminates interior + nearest Fresnel rim).
                float2 focus = (coord - touchPos) / max(1.0, min(size.x * 0.38, 78.0 * density));
                float glow = exp(-dot(focus, focus) * 1.75) * touchGlow;
                float rimHighlight = clamp(
                    fresnelOuter * specular + fresnelInner * (0.12 + 0.16 * (topLeftArc + bottomRightArc)) * rimIntensity
                        + glow * (0.20 + 0.42 * fresnelOuter),
                    0.0,
                    0.96
                );
                rgb = mix(rgb, float3(1.0), rimHighlight);

                float hasAnyBackdrop = max(hasWallpaper, useLocalBackdrop);
                float baseAlpha = mix(0.46, glassOpacity, hasAnyBackdrop);
                float glassAlpha = aa * clamp(baseAlpha + fresnelOuter * (1.0 - baseAlpha) * min(specular, 1.0), 0.0, 1.0);
                return half4(clamp(rgb, 0.0, 1.0) * glassAlpha, glassAlpha);
            }
        """
    }

    private val screenMatrix = Matrix()
    private val matrixValues = FloatArray(9)
    private var sampledBitmap: Bitmap? = null
    private val highlight = GlassSpring(this, 0f) { value ->
        touchGlow = value.coerceIn(0f, 1f)
        invalidate()
    }
    private val fallbackRect = RectF()
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = IosStyleUtils.dpF(context, 1.15f)
    }

    private var runtimeShader: RuntimeShader? = null
    private var backdropShader: Shader? = null
    private var backdropW = 270f
    private var backdropH = 600f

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
     * Layout-free horizontal right-edge visual inset in pixels (for smooth search pill width morph
     * entirely inside this view's RenderNode bounds, with zero requestLayout() and zero corner distortion).
     */
    var visualInsetRightPx: Float = 0f
        set(value) {
            val clamped = value.coerceAtLeast(0f)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    private var touchX = 0f
    private var touchY = 0f
    private var touchGlow = 0f

    init {
        setWillNotDraw(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimeShader = runCatching { RuntimeShader(LIQUID_GLASS_AGSL) }
                .onFailure { Log.w("AppleAppLibrary", "Glass shader unavailable", it) }.getOrNull()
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
        val bmp = LiquidGlassBackdropCache.currentPageBackdrop()
        if (backdropShader != null && sampledBitmap === bmp) return
        sampledBitmap = bmp
        if (bmp != null && !bmp.isRecycled) {
            backdropW = bmp.width.toFloat()
            backdropH = bmp.height.toFloat()
            backdropShader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
            }
        } else {
            backdropW = 270f
            backdropH = 600f
            backdropShader = LinearGradient(
                0f, 0f, 270f, 600f,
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
            highlight.animate(glow, if (glow > 0f) HeaderSprings.interactive else HeaderSprings.geometry)
        }
        invalidate()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                updateTouchHighlight(ev.x, ev.y, 1f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                updateTouchHighlight(ev.x, ev.y, 0f)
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
        val shader = runtimeShader
        val useLive = liveStripShader != null
        val activeBgShader = if (useLive) liveStripShader else backdropShader

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated && shader != null && activeBgShader != null) {
            screenMatrix.reset()
            transformMatrixToGlobal(screenMatrix)
            screenMatrix.getValues(matrixValues)
            try {
                val dm = resources.displayMetrics
                // Boost optical bend slightly when colorful pods are actively scrolling behind the search pill.
                val dynamicBoost = if (useLive && liveHasDynamicContent) 1.18f else 1.0f
                shader.setInputShader("backdrop", activeBgShader)
                shader.setFloatUniform("size", w, h)
                shader.setFloatUniform("screenPos", matrixValues[Matrix.MTRANS_X], matrixValues[Matrix.MTRANS_Y])
                shader.setFloatUniform("screenScale", matrixValues[Matrix.MSCALE_X], matrixValues[Matrix.MSCALE_Y])
                shader.setFloatUniform("density", dm.density)
                shader.setFloatUniform("hasWallpaper", if (sampledBitmap == null && !useLive) 0f else 1f)
                shader.setFloatUniform("screenSize", dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
                shader.setFloatUniform(
                    "backdropSize",
                    if (useLive) liveStripW else backdropW,
                    if (useLive) liveStripH else backdropH
                )
                shader.setFloatUniform("cornerRadius", cornerPx)
                shader.setFloatUniform("refractionHeight", IosStyleUtils.dpF(context, refractionHeightDp))
                shader.setFloatUniform("refractionAmount", IosStyleUtils.dpF(context, refractionAmountDp) * dynamicBoost)
                shader.setFloatUniform("chromaticAberration", chromaticAberration * dynamicBoost)
                shader.setFloatUniform("tintAlpha", tintAlpha)
                shader.setFloatUniform("maxLuma", glassStyle.maxLuma)
                shader.setFloatUniform("saturation", glassStyle.saturation)
                shader.setFloatUniform("whiteFillAlpha", glassStyle.whiteFillAlpha)
                shader.setFloatUniform("darkFillAlpha", glassStyle.darkFillAlpha)
                shader.setFloatUniform("outerRefractionOpacity", glassStyle.outerRefractionOpacity)
                shader.setFloatUniform("rimIntensity", glassStyle.rimIntensity)
                shader.setFloatUniform("glassOpacity", glassStyle.glassOpacity)
                shader.setFloatUniform("useLocalBackdrop", if (useLive) 1f else 0f)
                shader.setFloatUniform("localMargin", liveMarginX, liveMarginY)
                shader.setFloatUniform("localExtent", liveLogicalW, liveLogicalH)
                shader.setFloatUniform("touchPos", touchX, touchY)
                shader.setFloatUniform("touchGlow", touchGlow)
                shaderPaint.shader = shader
                canvas.drawRect(0f, 0f, w, h, shaderPaint)
                return
            } catch (e: RuntimeException) {
                runtimeShader = null
                shaderPaint.shader = null
                Log.w("AppleAppLibrary", "Falling back to simple glass", e)
            }
        }
        run {
            // Luminous iOS 27 software fallback (also rendered cleanly when pods are captured into
            // the search pill's offscreen strip buffer).
            fallbackRect.set(0f, 0f, w, h)
            val isDarkSurface = glassStyle.darkFillAlpha >= 0.25f
            fallbackFillPaint.shader = if (isDarkSurface) {
                LinearGradient(
                    0f, 0f, 0f, h,
                    Color.argb(156, 36, 40, 52),
                    Color.argb(144, 24, 28, 38),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    0f, 0f, w, h,
                    Color.argb(66, 255, 255, 255),
                    Color.argb(44, 232, 238, 248),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(fallbackRect, cornerPx, cornerPx, fallbackFillPaint)
            fallbackRimPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    Color.argb(185, 255, 255, 255),
                    Color.argb(68, 255, 255, 255),
                    Color.argb(148, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(fallbackRect, cornerPx, cornerPx, fallbackRimPaint)
        }
        super.onDraw(canvas)
    }
}
