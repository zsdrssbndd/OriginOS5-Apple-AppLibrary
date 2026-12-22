package com.shibo.applibrary.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.util.Log
import android.view.MotionEvent
import android.widget.FrameLayout
import kotlin.math.min
import android.graphics.Matrix
import android.os.SystemClock
import io.github.neoruaa.glasmio.glass.render.optics.NativeGlassRefractionFunctions
import io.github.neoruaa.glasmio.glass.render.optics.NativeGlassSpectralFunctions
import io.github.neoruaa.glasmio.glass.render.optics.CustomGlassChromaticFunctions
import io.github.neoruaa.glasmio.scaffold.HeaderSprings

/** Loaded on the library executor, never in a card constructor or a draw pass. */
object LiquidGlassBackdropCache {
    private const val TAG = "AppleAppLibrary"

    @Volatile
    private var cachedWallpaperBitmap: Bitmap? = null

    @Volatile
    private var lastFetchMs: Long = 0L

    fun current(): Bitmap? = cachedWallpaperBitmap?.takeUnless { it.isRecycled }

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
            lastFetchMs = 0L
        }
        if (blurRadius <= 0 || WallpaperManager.getInstance(context).wallpaperInfo != null) return null
        val source = getWallpaperBitmap(context) ?: return null
        val screenWidth = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val radius = (blurRadius * source.width.toFloat() / screenWidth).toInt().coerceIn(1, 48)
        return fastBoxBlur(source, radius).apply { prepareToDraw() }
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)

        repeat(2) {
            // Horizontal pass
            for (y in 0 until h) {
                val rowOff = y * w
                var rSum = 0
                var gSum = 0
                var bSum = 0
                val div = radius * 2 + 1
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
                val div = radius * 2 + 1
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
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pix, 0, w, 0, 0, w, h)
        }
    }
}

/** Glasmio optics sampled in screen coordinates, with a translucent fallback. */
open class LiquidGlassFrameLayout(
    context: Context,
    private val cornerRadiusDp: Float = 38f,
    private val refractionHeightDp: Float = 22f,
    private val refractionAmountDp: Float = 36f,
    private val chromaticAberration: Float = 0.42f,
    private val tintAlpha: Float = 0.24f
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

            half4 sampleBackdrop(float2 localCoord) {
                float2 uv = (screenPos + localCoord * screenScale) / max(screenSize, float2(1.0));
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

                // Anti-aliased shape mask
                float aa = 1.0 - smoothstep(-1.0, 1.0, sd);
                if (aa <= 0.001) return half4(0.0);

                float innerDist = max(-sd, 0.0);
                float2 grad = gradSdRoundedRect(centered, halfSize, min(r * 1.35, min(halfSize.x, halfSize.y)));

                // Glasmio's displacement and seven-band filter; one sample outside the rim.
                float heightPx = max(1.0, min(refractionHeight, r * 0.88));
                float2 normal = nativeGlassDisplacementNormal(grad, float4(1.0, 0.0, 0.0, 1.0));
                float bend = nativeGlassDisplacement(sd, 1.0 / heightPx, -refractionAmount);
                float2 offset = bend * normal;
                float2 point = coord + offset;
                float2 delta = customGlassChromaticVector(offset, centered, halfSize) * chromaticAberration;
                half4 glassColor;
                if (innerDist < heightPx && dot(delta, delta) > 0.08 && hasWallpaper > 0.5) {
                    glassColor = nativeGlassAberrate(point, delta, 0.0);
                } else {
                    glassColor = sampleBackdrop(point);
                }

                // Retain wallpaper hue, attenuate white surfaces for legible foreground text.
                float3 rgb = float3(glassColor.rgb);
                float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
                float bright = smoothstep(0.44, 0.93, luma);
                rgb = mix(float3(luma), rgb, 1.16);
                float3 tint = mix(float3(0.92, 0.96, 1.0), float3(0.09, 0.13, 0.2), bright);
                rgb = mix(rgb, tint, tintAlpha + bright * 0.15);
                float edgeDp = innerDist / density;
                float fresnel = 1.0 - smoothstep(0.05, 1.18, edgeDp);
                float light = dot(normal, float2(-0.6, -0.8));
                float reflection = 0.14 + 0.63 * pow(max(0.0, light), 2.0)
                    + 0.35 * pow(max(0.0, -light), 3.0);
                float depth = (1.0 - smoothstep(0.0, 4.5, edgeDp)) * (1.0 - fresnel);
                rgb += 0.056 * (1.0 - smoothstep(0.0, 0.72, coord.y / size.y)) - depth * 0.062;
                float2 focus = (coord - touchPos) / max(1.0, min(size.x * 0.4, 76.0 * density));
                float glow = exp(-dot(focus, focus) * 1.8) * touchGlow;
                rgb = mix(rgb, float3(1.0), clamp(fresnel * reflection + glow * (0.19 + 0.32 * fresnel), 0.0, 1.0));
                glassColor.rgb = half3(rgb);
                float glassAlpha = aa * mix(0.39, 0.78, hasWallpaper);
                glassAlpha += aa * fresnel * (1.0 - glassAlpha) * reflection;
                return half4(clamp(glassColor.rgb, 0.0, 1.0) * glassAlpha, glassAlpha);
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
        strokeWidth = IosStyleUtils.dpF(context, 1.1f)
    }

    private var runtimeShader: RuntimeShader? = null
    private var backdropShader: Shader? = null
    private var backdropW = 270f
    private var backdropH = 600f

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

    private fun initBackdropShader() {
        val bmp = LiquidGlassBackdropCache.current()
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
                    Color.parseColor("#6E88B4"),
                    Color.parseColor("#4B5F88"),
                    Color.parseColor("#2E3A54")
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
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cornerPx = min(IosStyleUtils.dpF(context, cornerRadiusDp), min(w, h) * 0.5f)
        val shader = runtimeShader
        val bgShader = backdropShader

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated && shader != null && bgShader != null) {
            screenMatrix.reset()
            transformMatrixToGlobal(screenMatrix)
            screenMatrix.getValues(matrixValues)
            try {
                val dm = resources.displayMetrics
                shader.setInputShader("backdrop", bgShader)
                shader.setFloatUniform("size", w, h)
                shader.setFloatUniform("screenPos", matrixValues[Matrix.MTRANS_X], matrixValues[Matrix.MTRANS_Y])
                shader.setFloatUniform("screenScale", matrixValues[Matrix.MSCALE_X], matrixValues[Matrix.MSCALE_Y])
                shader.setFloatUniform("density", dm.density)
                shader.setFloatUniform("hasWallpaper", if (sampledBitmap == null) 0f else 1f)
                shader.setFloatUniform("screenSize", dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
                shader.setFloatUniform("backdropSize", backdropW, backdropH)
                shader.setFloatUniform("cornerRadius", cornerPx)
                shader.setFloatUniform("refractionHeight", IosStyleUtils.dpF(context, refractionHeightDp))
                shader.setFloatUniform("refractionAmount", IosStyleUtils.dpF(context, refractionAmountDp))
                shader.setFloatUniform("chromaticAberration", chromaticAberration)
                shader.setFloatUniform("tintAlpha", tintAlpha)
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
            fallbackRect.set(0f, 0f, w, h)
            fallbackFillPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                Color.argb(96, 48, 54, 70),
                Color.argb(78, 28, 32, 46),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(fallbackRect, cornerPx, cornerPx, fallbackFillPaint)
            fallbackRimPaint.shader = LinearGradient(
                0f, 0f, w, h,
                Color.argb(145, 255, 255, 255),
                Color.argb(45, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(fallbackRect, cornerPx, cornerPx, fallbackRimPaint)
        }
        super.onDraw(canvas)
    }
}
