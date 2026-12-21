package com.shibo.applibrary.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.shibo.applibrary.model.AppCategoryPod
import com.shibo.applibrary.model.AppEntry

/**
 * Exact iOS 26/27 App Library 2x2 category folder pod with AGSL Liquid Glass surface
 * (38dp super-rounded corners, optical edge refraction, chromatic dispersion & interactive highlight).
 */
class AppLibraryPodView(
    context: Context,
    private val pod: AppCategoryPod,
    private val podSizePx: Int,
    private val iosSquircleIcons: Boolean,
    private val onAppClick: (AppEntry, View) -> Unit,
    private val onAppLongClick: (AppEntry, View) -> Unit,
    private val onExpandPod: (AppCategoryPod, View) -> Unit
) : LinearLayout(context) {

    val glassPodBox: LiquidGlassFrameLayout

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false
        clipToPadding = false

        glassPodBox = LiquidGlassFrameLayout(
            context = context,
            cornerRadiusDp = 38f,
            refractionHeightDp = 22f,
            refractionAmountDp = 34f,
            chromaticAberration = 0.45f,
            tintAlpha = 0.22f
        ).apply {
            layoutParams = LayoutParams(podSizePx, podSizePx)
            clipChildren = false
            clipToPadding = false
            IosStyleUtils.attachPressBounce(this, 0.94f)
            setOnClickListener {
                if (pod.apps.isNotEmpty()) {
                    IosStyleUtils.performTapHaptic(this)
                    onExpandPod(pod, this)
                }
            }
        }

        val innerPad = IosStyleUtils.dp(context, 15.5f)
        val cellGap = IosStyleUtils.dp(context, 10.5f)
        val cellSize = ((podSizePx - innerPad * 2 - cellGap) / 2f).toInt().coerceAtLeast(1)

        val slots = arrayOf(
            intArrayOf(innerPad, innerPad),
            intArrayOf(innerPad + cellSize + cellGap, innerPad),
            intArrayOf(innerPad, innerPad + cellSize + cellGap),
            intArrayOf(innerPad + cellSize + cellGap, innerPad + cellSize + cellGap)
        )

        val apps = pod.apps
        val showMiniCluster = apps.size > 4
        val bigCount = if (showMiniCluster) 3 else minOf(apps.size, 4)

        for (i in 0 until bigCount) {
            val entry = apps[i]
            val iconView = buildAppIconView(entry, isMini = false)
            val lp = FrameLayout.LayoutParams(cellSize, cellSize).apply {
                leftMargin = slots[i][0]
                topMargin = slots[i][1]
            }
            glassPodBox.addView(iconView, lp)
        }

        if (showMiniCluster) {
            val miniContainer = FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
                setOnClickListener {
                    IosStyleUtils.performTapHaptic(this)
                    onExpandPod(pod, glassPodBox)
                }
            }
            IosStyleUtils.attachPressBounce(miniContainer, 0.90f)

            val miniGap = IosStyleUtils.dp(context, 4f)
            val miniSize = ((cellSize - miniGap) / 2f).toInt().coerceAtLeast(1)
            val miniOffsets = arrayOf(
                intArrayOf(0, 0),
                intArrayOf(miniSize + miniGap, 0),
                intArrayOf(0, miniSize + miniGap),
                intArrayOf(miniSize + miniGap, miniSize + miniGap)
            )

            val miniApps = apps.drop(3).take(4)
            for (m in miniApps.indices) {
                val miniIcon = ImageView(context).apply {
                    setImageDrawable(miniApps[m].icon)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    if (iosSquircleIcons) {
                        IosStyleUtils.applyIosIconShape(this, 0.25f)
                    }
                }
                val mlp = FrameLayout.LayoutParams(miniSize, miniSize).apply {
                    leftMargin = miniOffsets[m][0]
                    topMargin = miniOffsets[m][1]
                }
                miniContainer.addView(miniIcon, mlp)
            }

            val clusterLp = FrameLayout.LayoutParams(cellSize, cellSize).apply {
                leftMargin = slots[3][0]
                topMargin = slots[3][1]
            }
            glassPodBox.addView(miniContainer, clusterLp)
        }

        addView(glassPodBox)

        val titleView = TextView(context).apply {
            text = pod.title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setShadowLayer(5f, 0f, 1.5f, Color.argb(135, 0, 0, 0))
            layoutParams = LayoutParams(podSizePx + IosStyleUtils.dp(context, 8f), LayoutParams.WRAP_CONTENT).apply {
                topMargin = IosStyleUtils.dp(context, 8f)
            }
            setOnClickListener {
                IosStyleUtils.performTapHaptic(this)
                onExpandPod(pod, glassPodBox)
            }
        }
        addView(titleView)
    }

    fun invalidateGlass() {
        glassPodBox.invalidate()
    }

    private fun buildAppIconView(entry: AppEntry, isMini: Boolean): ImageView {
        return ImageView(context).apply {
            setImageDrawable(entry.icon)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = entry.label
            if (iosSquircleIcons) {
                IosStyleUtils.applyIosIconShape(this, 0.235f)
            }
            if (!isMini) {
                IosStyleUtils.attachPressBounce(this, 0.87f)
                setOnClickListener {
                    IosStyleUtils.performTapHaptic(this)
                    onAppClick(entry, this)
                }
                setOnLongClickListener {
                    IosStyleUtils.performLongPressHaptic(this)
                    onAppLongClick(entry, this)
                    true
                }
            }
        }
    }
}
