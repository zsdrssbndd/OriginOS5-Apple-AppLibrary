package com.shibo.applibrary.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import kotlin.math.roundToInt
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.shibo.applibrary.model.AppCategoryPod
import com.shibo.applibrary.model.AppEntry

/**
 * Category pod card with tighter concentric corner radius (~16.4%, clamped 24dp-26dp),
 * Kyant0/AndroidLiquidGlass optics, and Mochi scroll-safe 90ms press rhythm + tap pulse.
 */
class AppLibraryPodView(
    context: Context,
    private val pod: AppCategoryPod,
    private val podSizePx: Int,
    private val iosSquircleIcons: Boolean,
    private val onAppClick: (AppEntry, View) -> Unit,
    private val onAppLongClick: (AppEntry, View) -> Unit,
    private val onExpandPod: (AppCategoryPod, AppLibraryPodView) -> Unit
) : LinearLayout(context) {

    val glassPodBox: LiquidGlassFrameLayout
    internal val previewIcons = ArrayList<ImageView>(7)
    internal var miniClusterView: FrameLayout? = null
        private set

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false
        clipToPadding = false

        // Tighter, sleeker concentric corner proportion (~16.4% of pod width, clamped 24dp-26dp)
        // matching outerRadius ≈ innerIconRadius + innerPad.
        val podCornerDp = LibraryMotion.podCornerRadiusDp(podSizePx, resources.displayMetrics.density)

        glassPodBox = LiquidGlassFrameLayout(
            context = context,
            cornerRadiusDp = podCornerDp,
            glassStyle = LiquidGlassStyle.POD
        ).apply {
            layoutParams = LayoutParams(podSizePx, podSizePx)
            clipChildren = false
            clipToPadding = false
            IosStyleUtils.attachPressBounce(this, 0.945f, inScrollContainer = true)
            setOnClickListener {
                if (pod.apps.isNotEmpty()) {
                    IosStyleUtils.performTapHaptic(this)
                    onExpandPod(pod, this@AppLibraryPodView)
                }
            }
        }

        val innerPad = (podSizePx * LibraryMotion.podInnerPadRatio).roundToInt()
        val cellGap = (podSizePx * LibraryMotion.podCellGapRatio).roundToInt()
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
            previewIcons.add(iconView)
            glassPodBox.addView(iconView, lp)
        }

        if (showMiniCluster) {
            val miniContainer = FrameLayout(context).apply {
                contentDescription = "展开${pod.title}，共 ${apps.size} 个 App"
                clipChildren = false
                clipToPadding = false
                setOnClickListener {
                    IosStyleUtils.performTapHaptic(this)
                    onExpandPod(pod, this@AppLibraryPodView)
                }
            }
            miniClusterView = miniContainer
            IosStyleUtils.attachPressBounce(miniContainer, 0.90f, inScrollContainer = true)

            val miniGap = (cellSize * .08f).roundToInt()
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
                    setImageDrawable(miniApps[m].icon.constantState?.newDrawable(resources)?.mutate() ?: miniApps[m].icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    if (iosSquircleIcons) {
                        IosStyleUtils.applyIosIconShape(this, LibraryMotion.iosIconCornerRatio)
                    }
                }
                val mlp = FrameLayout.LayoutParams(miniSize, miniSize).apply {
                    leftMargin = miniOffsets[m][0]
                    topMargin = miniOffsets[m][1]
                }
                previewIcons.add(miniIcon)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setShadowLayer(6f, 0f, 1.5f, Color.argb(145, 0, 0, 0))
            layoutParams = LayoutParams(podSizePx, LayoutParams.WRAP_CONTENT).apply {
                topMargin = IosStyleUtils.dp(context, 6f)
            }
            setOnClickListener {
                IosStyleUtils.performTapHaptic(this)
                onExpandPod(pod, this@AppLibraryPodView)
            }
        }
        addView(titleView)
    }

    fun invalidateGlass() {
        glassPodBox.invalidate()
    }

    private fun buildAppIconView(entry: AppEntry, isMini: Boolean): ImageView {
        return ImageView(context).apply {
            setImageDrawable(entry.icon.constantState?.newDrawable(resources)?.mutate() ?: entry.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = entry.label
            if (iosSquircleIcons) {
                IosStyleUtils.applyIosIconShape(this, LibraryMotion.iosIconCornerRatio)
            }
            if (!isMini) {
                IosStyleUtils.attachPressBounce(this, 0.925f, inScrollContainer = true)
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
