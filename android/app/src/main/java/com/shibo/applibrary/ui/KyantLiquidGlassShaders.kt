/*
 * Copyright 2025 Kyant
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
 * Adapted from Kyant0/AndroidLiquidGlass (backdrop/internal/Shaders.kt, effects/ColorFilter.kt,
 * highlight/HighlightStyle.kt) for native Android View + AGSL RuntimeShader (API 33-35) without
 * Jetpack Compose runtime. See META-INF/kyant-liquid-glass/ for attribution.
 */
package com.shibo.applibrary.ui

/**
 * Exact AGSL shader primitives ported from Kyant0/AndroidLiquidGlass.
 *
 * Guarded against zero-length normalize() degeneracies on mobile GPUs while keeping exact
 * Kyant0 SDF, circleMap, 7-band spectral chromatic dispersion, vibrancy color matrix, and
 * 45-degree SDF specular/ambient highlight equations.
 */
internal object KyantLiquidGlassShaders {

    /**
     * Kyant0 RoundedRectSDF primitives: radiusAt, sdRoundedRect, gradSdRoundedRect, circleMap.
     */
    const val ROUNDED_RECT_SDF = """
        float radiusAt(float2 centeredCoord, float4 radii) {
            if (centeredCoord.x >= 0.0) {
                if (centeredCoord.y <= 0.0) return radii.y;
                else return radii.z;
            } else {
                if (centeredCoord.y <= 0.0) return radii.x;
                else return radii.w;
            }
        }

        float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
            float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
            float outside = length(max(cornerCoord, 0.0)) - radius;
            float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
            return outside + inside;
        }

        float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
            float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
            if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
                float2 pos = max(cornerCoord, 0.0);
                float len = length(pos);
                if (len > 1e-5) {
                    return sign(coord) * (pos / len);
                }
            }
            float gradX = step(cornerCoord.y, cornerCoord.x);
            return sign(coord) * float2(gradX, 1.0 - gradX);
        }

        float circleMap(float x) {
            float clamped = clamp(x, 0.0, 1.0);
            return 1.0 - sqrt(max(0.0, 1.0 - clamped * clamped));
        }
    """

    /**
     * Kyant0 RoundedRectRefractionWithDispersionShaderString + vibrancy() color controls
     * adapted for screen-space and live local-strip backdrop sampling in native Android Views.
     *
     * Note: Caller passes negative `refractionAmount` (just like Kyant0 Lens.kt: `-refractionAmount`)
     * so `coord + d * grad` refracts inward like a genuine convex optical lens.
     */
    const val REFRACTION_WITH_DISPERSION_AGSL = """
        uniform shader backdrop;
        uniform float2 size;
        uniform float4 cornerRadii;
        uniform float2 screenPos;
        uniform float2 screenScale;
        uniform float2 screenSize;
        uniform float2 backdropSize;
        uniform float density;
        uniform float hasWallpaper;
        uniform float useLocalBackdrop;
        uniform float2 localMargin;
        uniform float2 localExtent;
        uniform float refractionHeight;
        uniform float refractionAmount;
        uniform float depthEffect;
        uniform float chromaticAberration;
        uniform float vibrancySaturation;
        uniform float contrast;
        uniform float brightness;
        uniform float whiteTintAlpha;
        uniform float darkTintAlpha;
        uniform float adaptiveBrightTint;
        uniform float glassOpacity;
        uniform float2 touchPos;
        uniform float touchGlow;

        $ROUNDED_RECT_SDF

        half4 sampleBackdrop(float2 localCoord) {
            float2 uv;
            if (useLocalBackdrop > 0.5) {
                uv = (localCoord + localMargin) / max(localExtent, float2(1.0));
            } else {
                uv = (screenPos + localCoord * screenScale) / max(screenSize, float2(1.0));
            }
            float2 clampedUv = clamp(uv, float2(0.001), float2(0.999));
            return backdrop.eval(clampedUv * backdropSize);
        }

        // Exact Kyant0 ColorFilter.kt colorControlsColorFilter(brightness, contrast, saturation)
        float3 applyKyantVibrancy(float3 rgb, float saturation, float c, float b) {
            float invSat = 1.0 - saturation;
            float rw = 0.213 * invSat;
            float gw = 0.715 * invSat;
            float bw = 0.072 * invSat;
            float t = 0.5 - c * 0.5 + b;
            float3 saturated = float3(
                rgb.r * (rw + saturation) + rgb.g * gw + rgb.b * bw,
                rgb.r * rw + rgb.g * (gw + saturation) + rgb.b * bw,
                rgb.r * rw + rgb.g * gw + rgb.b * (bw + saturation)
            );
            return clamp(saturated * c + float3(t), 0.0, 1.0);
        }

        half4 main(float2 coord) {
            float2 halfSize = size * 0.5;
            float2 centeredCoord = coord - halfSize;
            float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));

            float sd = sdRoundedRect(centeredCoord, halfSize, radius);
            float aa = 1.0 - smoothstep(-0.75, 0.75, sd);
            if (aa <= 0.001) return half4(0.0);

            half4 color;
            float safeHeight = max(1.0, refractionHeight);
            if (-sd >= safeHeight || (hasWallpaper < 0.5 && useLocalBackdrop < 0.5)) {
                color = sampleBackdrop(coord);
            } else {
                float clampedSd = min(sd, 0.0);
                float d = circleMap(1.0 - -clampedSd / safeHeight) * refractionAmount;
                float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
                float centerLen = length(centeredCoord);
                float2 centerDir = centerLen > 1e-5 ? (centeredCoord / centerLen) : float2(0.0);
                float2 rawGrad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * centerDir;
                float rawGradLen = length(rawGrad);
                float2 grad = rawGradLen > 1e-5 ? (rawGrad / rawGradLen) : float2(0.0);

                float2 refractedCoord = coord + d * grad;

                if (chromaticAberration > 0.001) {
                    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / max(halfSize.x * halfSize.y, 1.0));
                    float2 dispersedCoord = d * grad * dispersionIntensity;

                    color = half4(0.0);

                    half4 red = sampleBackdrop(refractedCoord + dispersedCoord);
                    color.r += red.r / 3.5;
                    color.a += red.a / 7.0;

                    half4 orange = sampleBackdrop(refractedCoord + dispersedCoord * (2.0 / 3.0));
                    color.r += orange.r / 3.5;
                    color.g += orange.g / 7.0;
                    color.a += orange.a / 7.0;

                    half4 yellow = sampleBackdrop(refractedCoord + dispersedCoord * (1.0 / 3.0));
                    color.r += yellow.r / 3.5;
                    color.g += yellow.g / 3.5;
                    color.a += yellow.a / 7.0;

                    half4 green = sampleBackdrop(refractedCoord);
                    color.g += green.g / 3.5;
                    color.a += green.a / 7.0;

                    half4 cyan = sampleBackdrop(refractedCoord - dispersedCoord * (1.0 / 3.0));
                    color.g += cyan.g / 3.5;
                    color.b += cyan.b / 3.0;
                    color.a += cyan.a / 7.0;

                    half4 blue = sampleBackdrop(refractedCoord - dispersedCoord * (2.0 / 3.0));
                    color.b += blue.b / 3.0;
                    color.a += blue.a / 7.0;

                    half4 purple = sampleBackdrop(refractedCoord - dispersedCoord);
                    color.r += purple.r / 7.0;
                    color.b += purple.b / 3.0;
                    color.a += purple.a / 7.0;
                } else {
                    color = sampleBackdrop(refractedCoord);
                }
            }

            // Kyant0 vibrancy() + subtle crystal surface tint (zero flat milky mud)
            float3 rgb = applyKyantVibrancy(float3(color.rgb), vibrancySaturation, contrast, brightness);

            // Gentle adaptive readability on very bright/snowy wallpaper without dulling vivid colors
            float luma = dot(rgb, float3(0.213, 0.715, 0.072));
            float brightFactor = smoothstep(0.74, 0.98, luma);
            rgb = mix(rgb, float3(1.0), whiteTintAlpha * (1.0 - 0.65 * brightFactor));
            rgb = mix(rgb, float3(0.06, 0.08, 0.12), darkTintAlpha + brightFactor * adaptiveBrightTint);

            // Subtle finger-tracking optical bloom on tactile press (restrained for snowy wallpapers)
            if (touchGlow > 0.001) {
                float2 focus = (coord - touchPos) / max(1.0, min(size.x * 0.42, 82.0 * density));
                float glow = exp(-dot(focus, focus) * 1.85) * touchGlow;
                rgb = clamp(rgb + float3(glow * 0.09), 0.0, 1.0);
            }

            float hasAnyBackdrop = max(hasWallpaper, useLocalBackdrop);
            float outAlpha = aa * mix(0.54, glassOpacity, hasAnyBackdrop);
            return half4(clamp(rgb, 0.0, 1.0) * outAlpha, outAlpha);
        }
    """

    /**
     * Exact Kyant0 DefaultHighlightShaderString — drawn as a clipped outline stroke with
     * Paint.blendMode = BlendMode.PLUS for the luminous 45-degree cut-glass bevel rim.
     */
    const val DEFAULT_HIGHLIGHT_AGSL = """
        uniform float2 size;
        uniform float4 cornerRadii;
        uniform float4 highlightColor;
        uniform float angle;
        uniform float falloff;

        $ROUNDED_RECT_SDF

        half4 main(float2 coord) {
            float2 halfSize = size * 0.5;
            float2 centeredCoord = coord - halfSize;
            float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));

            float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
            float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
            float2 normal = float2(cos(angle), sin(angle));
            float d = dot(grad, normal);
            float ad = abs(d);
            float intensity = ad > 1e-5 ? pow(ad, falloff) : 0.0;
            float a = highlightColor.a * intensity;
            return half4(highlightColor.rgb * a, a);
        }
    """

    /**
     * Quiet cool-neutral ambient glass edge separation (no bright white additive glare)
     * so glass card contours stay delicate and legible on bright/snowy wallpapers.
     */
    const val AMBIENT_HIGHLIGHT_AGSL = """
        uniform float2 size;
        uniform float4 cornerRadii;
        uniform float angle;
        uniform float falloff;
        uniform float intensityScale;

        $ROUNDED_RECT_SDF

        half4 main(float2 coord) {
            float2 halfSize = size * 0.5;
            float2 centeredCoord = coord - halfSize;
            float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));

            float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
            float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
            float2 normal = float2(cos(angle), sin(angle));
            float ad = abs(dot(grad, normal));
            float directional = ad > 1e-5 ? pow(ad, max(falloff * 0.5, 1.0)) : 0.0;
            float a = (0.55 + 0.45 * directional) * intensityScale;
            float3 edgeTone = float3(0.08, 0.10, 0.14);
            return half4(edgeTone * a, a);
        }
    """
}
