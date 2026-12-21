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

/**
 * Hardware-accelerated iOS 26/27 Liquid Glass renderer combining:
 * 1) SDF rounded-rect optical lens refraction + 7-band chromatic dispersion (adapted from LiquidVivo / Kyant0/AndroidLiquidGlass)
 * 2) Directional Fresnel specular rim lighting + interactive finger touch highlight + 38dp super-rounded corners (inspired by Glasmio)
 */
object LiquidGlassBackdropCache {
    private const val TAG = "AppleAppLibrary"

    @Volatile
    private var cachedWallpaperBitmap: Bitmap? = null

    @Volatile
    private var lastFetchMs: Long = 0L

    fun getWallpaperBitmap(context: Context): Bitmap? {
        val now = System.currentTimeMillis()
        val existing = cachedWallpaperBitmap
        if (existing != null && !existing.isRecycled && now - lastFetchMs < 30_000L) {
            return existing
        }
        val fetched = runCatching {
            val wm = WallpaperManager.getInstance(context.applicationContext)
            val drawable = wm.peekDrawable() ?: wm.drawable ?: return@runCatching null
            val targetW = 270
            val targetH = 600
            val rawBmp = if (drawable is BitmapDrawable && drawable.bitmap != null) {
                Bitmap.createScaledBitmap(drawable.bitmap, targetW, targetH, true)
            } else {
                Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { bmp ->
                    val c = Canvas(bmp)
                    drawable.setBounds(0, 0, targetW, targetH)
                    drawable.draw(c)
                }
            }
            // Light box blur (radius 4) so curved Liquid Glass edges visibly refract bright wallpaper detail
            fastBoxBlur(rawBmp, radius = 4)
        }.onFailure {
            Log.w(TAG, "Wallpaper peek fallback (using ambient glass gradient): ${it.message}")
        }.getOrNull()

        if (fetched != null) {
            cachedWallpaperBitmap = fetched
            lastFetchMs = now
        }
        return cachedWallpaperBitmap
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

/**
 * Custom FrameLayout that renders authentic iOS 26/27 Liquid Glass via Android 13+ AGSL RuntimeShader:
 * - Real optical edge refraction + 7-band chromatic dispersion (LiquidVivo / AndroidLiquidGlass)
 * - Directional Fresnel specular rim + convex sheen + interactive touch glow (Glasmio)
 * - Super-rounded continuous corners (38dp for pods, full pill for search capsule)
 */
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

            float circleMap(float x) {
                float c = clamp(x, 0.0, 0.999);
                return 1.0 - sqrt(1.0 - c * c);
            }

            half4 sampleBackdrop(float2 localCoord) {
                float2 uv = (screenPos + localCoord) / max(screenSize, float2(1.0));
                float2 clampedUv = clamp(uv, float2(0.002), float2(0.998));
                return backdrop.eval(clampedUv * backdropSize);
            }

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

                // 1. Optical refraction + 7-band chromatic dispersion (LiquidVivo / AndroidLiquidGlass)
                half4 glassColor;
                if (innerDist < refractionHeight) {
                    float edgeT = 1.0 - (innerDist / max(refractionHeight, 1.0));
                    float d = -circleMap(edgeT) * refractionAmount;
                    float2 dir = normalize(grad + 0.35 * normalize(centered + float2(1e-4)));
                    float2 refracted = coord + d * dir;

                    float dispStrength = chromaticAberration * edgeT * ((centered.x * centered.y) / max(halfSize.x * halfSize.y, 1.0));
                    float2 disp = d * dir * dispStrength;

                    half4 c = half4(0.0);
                    half4 cR = sampleBackdrop(refracted + disp);
                    half4 cO = sampleBackdrop(refracted + disp * 0.667);
                    half4 cY = sampleBackdrop(refracted + disp * 0.333);
                    half4 cG = sampleBackdrop(refracted);
                    half4 cC = sampleBackdrop(refracted - disp * 0.333);
                    half4 cB = sampleBackdrop(refracted - disp * 0.667);
                    half4 cP = sampleBackdrop(refracted - disp);

                    c.r = (cR.r + cO.r + cY.r) / 3.5 + cP.r / 7.0;
                    c.g = cO.g / 7.0 + (cY.g + cG.g + cC.g) / 3.5;
                    c.b = (cC.b + cB.b + cP.b) / 3.0;
                    c.a = 1.0;
                    glassColor = c;
                } else {
                    glassColor = sampleBackdrop(coord);
                }

                // 2. Crystal-clear luminous Liquid Glass vibrancy & bright optical lift
                float luma = dot(glassColor.rgb, half3(0.299, 0.587, 0.114));
                glassColor.rgb = mix(half3(luma), glassColor.rgb, 1.32);
                // Bright translucent white crystal tint (replaces dark smoky tint)
                half3 crystalTint = half3(0.96, 0.98, 1.0);
                glassColor.rgb = mix(glassColor.rgb, crystalTint, tintAlpha);
                glassColor.rgb += half3(0.05);

                // 3. Glossy top-down convex liquid glass reflection
                float sheen = pow(smoothstep(halfSize.y * 0.6, -halfSize.y, centered.y), 1.4) * 0.22;
                glassColor.rgb += half3(sheen);

                // 4. Crisp high-contrast Fresnel specular rim (bright top-left + luminous bottom-right)
                float rimMask = smoothstep(4.6, 0.0, innerDist);
                float sharpEdge = smoothstep(2.0, 0.0, innerDist);
                float lightDot = dot(grad, normalize(float2(-0.68, -0.73)));
                float topLeftSpec = pow(max(lightDot, 0.0), 1.35) * 0.92;
                float botRightSpec = pow(max(-lightDot, 0.0), 1.8) * 0.48;
                float ambientRim = 0.24;
                glassColor.rgb += half3(rimMask * (ambientRim + topLeftSpec + botRightSpec) + sharpEdge * 0.18);

                // 5. Ultra-subtle optical edge caustic depth
                float innerDepth = smoothstep(14.0, 4.0, innerDist) * (1.0 - rimMask) * 0.035;
                glassColor.rgb -= half3(innerDepth);

                // 6. Glasmio interactive touch specular highlight
                if (touchGlow > 0.001) {
                    float distToTouch = length(coord - touchPos);
                    float glowRadius = max(size.x, size.y) * 0.65;
                    float glow = exp(-distToTouch * distToTouch / max(glowRadius * glowRadius * 0.22, 1.0));
                    glassColor.rgb += half3(glow * touchGlow * 0.32);
                }

                // Slightly translucent alpha (0.86) so real live blurred wallpaper blends right through
                float glassAlpha = aa * 0.86;
                return half4(clamp(glassColor.rgb, 0.0, 1.0) * glassAlpha, glassAlpha);
            }
        """
    }

    private val screenLoc = IntArray(2)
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
            runtimeShader = runCatching { RuntimeShader(LIQUID_GLASS_AGSL) }.getOrNull()
        }
        initBackdropShader()
    }

    private fun initBackdropShader() {
        val bmp = LiquidGlassBackdropCache.getWallpaperBitmap(context)
        if (bmp != null && !bmp.isRecycled) {
            backdropW = bmp.width.toFloat()
            backdropH = bmp.height.toFloat()
            backdropShader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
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
        touchGlow = glow.coerceIn(0f, 1f)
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

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cornerPx = min(IosStyleUtils.dpF(context, cornerRadiusDp), min(w, h) * 0.5f)
        val shader = runtimeShader
        val bgShader = backdropShader

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && bgShader != null) {
            getLocationOnScreen(screenLoc)
            val dm = resources.displayMetrics
            shader.setInputShader("backdrop", bgShader)
            shader.setFloatUniform("size", w, h)
            shader.setFloatUniform("screenPos", screenLoc[0].toFloat(), screenLoc[1].toFloat())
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
        } else {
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
